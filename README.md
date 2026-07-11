# Ship Tracker Benchmark Platform

A vessel-tracking platform that runs **two independent backend architectures
side by side** against identical traffic, so they can be directly compared:

- **`db-service`** — PostGIS (geospatial queries) + Redis (hot current-state
  cache) + Postgres history table
- **`memory-service`** — a hand-rolled in-memory grid spatial index, with
  full state rebuilt by replaying Kafka on every restart

Both expose byte-identical REST APIs (same controller code, different
storage underneath), so any REST client — or the bundled UI — can query
either one interchangeably. See [`Ship_Tracker_Benchmark_Platform.md`](Ship_Tracker_Benchmark_Platform.md)
for the original design spec this implements.

## Why this exists

The concrete question this platform is built to answer: **for AIS-style
vessel tracking, is a geospatial database or a custom in-memory index the
better choice** — on throughput, query latency, correctness, and recovery
behavior? It ships two built-in benchmark tools to generate evidence rather
than opinions: a synthetic traffic generator (vessels confined to named
radar zones, purely a geometry concern), and a native recurring camera
field-of-view query subscription that runs *inside* both backends and
compares their independent results (see [Benchmark tools](#benchmark-tools)).
Radar zones themselves never query either backend - they only shape where
traffic is generated; cameras are the sole mechanism for the DB-vs-memory
query comparison, which is the actual purpose of this project.

## Architecture

```mermaid
graph LR
    RG["replay-generator<br/>(traffic generator)"] -->|"POST /observations"| IS[interface-service]
    IS -->|produce| K1[("Kafka<br/>track-observations")]
    K1 --> DB[db-service]
    K1 --> MEM[memory-service]
    DB --> PG[("Postgres + PostGIS<br/>tracks, track_history")]
    DB --> R[("Redis<br/>hot current-state cache")]
    DB -->|produce| K2[("Kafka<br/>track-updates-db")]
    MEM -->|produce| K3[("Kafka<br/>track-updates-memory")]
    K2 --> WS[websocket-gateway]
    K3 --> WS
    WS -->|STOMP| UI[Browser UI]

    UI -->|"POST /camera-fov-subscription, single source of truth"| QM[query-manager]
    QM -->|produce CameraQueryEvent, per camera, own timer, monotonic eventId| K6[("Kafka<br/>camera-query-events")]
    K6 --> DB
    K6 --> MEM
    DB -->|produce CameraFovResultMessage, eventId + result| K7[("Kafka<br/>camera-fov-results-db")]
    MEM -->|produce CameraFovResultMessage, eventId + result| K8[("Kafka<br/>camera-fov-results-memory")]
    K7 --> QRM[query-results-manager]
    K8 --> QRM
    QRM -->|produce CameraFovAnalysis, correlated by eventId| K9[("Kafka<br/>camera-fov-analysis")]
    K9 --> WS
    WS -->|"STOMP /topic/camera-fov-analysis"| UI

    UI -->|"POST /radar-zones"| RG
    RG -->|confines vessel spawn/roam to zone circle - no query, geometry only| RG

    Prom[Prometheus] -.scrape /actuator/prometheus.-> IS
    Prom -.-> DB
    Prom -.-> MEM
    Prom -.-> WS
    Prom -.-> RG
    Prom -.-> QRM
    Prom -.-> QM
    Graf[Grafana] --> Prom
```

### Modules

| Module | Role |
|---|---|
| `common` | Shared `TrackObservation`/`Track` models, Kafka topic constants, `TrackQueryService` interface + `AbstractTrackController` (identical REST APIs including `/tracks/in-fov` and `/tracks/in-radar-zone`), `CameraFovConfig`/`CameraQueryEvent`/`CameraFovResultMessage`/`CameraFovAnalysis` (the camera query pipeline's shared message types), and `RadarZoneConfig` (pure geometry - name/center/maxRangeKm, no query behavior, used only by `replay-generator` to confine traffic generation) |
| `interface-service` | Ingests observations over REST, validates, normalizes, publishes to Kafka |
| `query-manager` | Single source of truth for camera definitions (`/camera-fov-subscription`) and the *only* clock driving camera queries: one timer per camera, resolving dynamic rotation centrally, publishing a `CameraQueryEvent` (with a per-camera monotonic `eventId`) that both backends react to - replaces the old design where each backend ran its own independent, drifting per-camera schedule |
| `db-service` | Architecture A: Kafka consumer → Postgres/PostGIS + Redis + history; serves geo queries via `ST_Within`/`ST_DWithin`/KNN `<->`/`ST_Azimuth`; reacts to `camera-query-events` and answers each one against PostGIS. Optionally batches its Postgres writes - see [Write batching](#write-batching-db-service) |
| `memory-service` | Architecture B: Kafka consumer with always-replay-on-restart, `ConcurrentHashMap` + hand-rolled grid spatial index (bearing calc via a standard great-circle formula); reacts to `camera-query-events` and answers each one against the grid index |
| `websocket-gateway` | Bridges Kafka → UI: consumes `track-updates-*` and `camera-fov-analysis`, pushes to the UI over STOMP/WebSocket. This bridge is identical regardless of which Kafka topic is behind it |
| `replay-generator` | Synthetic vessel traffic generator; REST control API. Also owns radar zone definitions (`/radar-zones`) - pure geometry that confines new vessel spawn/roam to a zone's circle; zones never query db-service/memory-service |
| `query-results-manager` | Consumes both architectures' raw camera-FOV-query result streams, correlates them by **(camera name, eventId)** - an exact 1:1 match for the same query round, not an approximation of "whatever's latest from each side" - computes query time / start-time drift / target-set diff, publishes the comparison |
| `ui` | Static Leaflet + STOMP.js frontend (nginx), no build step |
| `monitoring/` | Prometheus scrape config + Grafana provisioning/dashboard |

### Kafka topics

| Topic | Producer | Consumers | Key |
|---|---|---|---|
| `track-observations` | interface-service | db-service, memory-service | `shipId` |
| `track-updates-db` | db-service | websocket-gateway | `shipId` |
| `track-updates-memory` | memory-service | websocket-gateway | `shipId` |
| `camera-query-events` | query-manager | db-service, memory-service | camera name |
| `camera-fov-results-db` | db-service | query-results-manager | camera name |
| `camera-fov-results-memory` | memory-service | query-results-manager | camera name |
| `camera-fov-analysis` | query-results-manager | websocket-gateway | camera name |

### REST API (identical on `db-service` and `memory-service`)

```
GET  /tracks
GET  /tracks/{shipId}
GET  /tracks/in-area?minLat=&minLon=&maxLat=&maxLon=
GET  /tracks/in-radius?lat=&lon=&radiusKm=
GET  /tracks/nearest?lat=&lon=&limit=
GET  /tracks/in-fov?cameraLat=&cameraLon=&courseDeg=&halfAngleDeg=&maxRangeKm=
GET  /tracks/in-radar-zone?centerLat=&centerLon=&minRangeKm=&maxRangeKm=
```

`/tracks/in-fov` answers "what's currently in this camera's field of view":
targets within `maxRangeKm` of `(cameraLat, cameraLon)` whose bearing from
the camera falls within `±halfAngleDeg` of `courseDeg` (0=North, clockwise;
correctly wraps through 0/360 - e.g. course=0, halfAngleDeg=15 matches
bearings in `[345,360) ∪ [0,15]`). db-service computes bearing via PostGIS's
`ST_Azimuth`; memory-service uses a standard great-circle bearing formula —
both apply the identical wraparound test, verified to return byte-identical
target sets across a live 80-vessel test. Neither backend schedules this
query itself anymore - see [query-manager's API](#camera-fov-subscription)
below for the recurring version.

`/tracks/in-radar-zone` answers "what's currently in this radar's coverage":
targets between `minRangeKm` (near-field blind zone, 0 for none) and
`maxRangeKm` of `(centerLat, centerLon)`, in every direction. This is a
one-shot geo query, unrelated to the `/radar-zones` traffic-generation API
below - db-service and memory-service don't know about named radar zones.

### `query-manager` REST API

```
POST   /camera-fov-subscription   {name, cameraLat, cameraLon, courseDeg, halfAngleDeg, maxRangeKm, intervalMillis, dynamic}
DELETE /camera-fov-subscription/{name}
GET    /camera-fov-subscription
```

The single source of truth for camera definitions - db-service and
memory-service no longer expose this endpoint themselves, or know a camera
exists until query-manager's timer fires and they receive a
`CameraQueryEvent` for it over Kafka (see
[sequence diagram 2](#2-camera-fov-subscription--multiple-named-cameras-each-an-angular-field-of-view)).
Multi-valued: each named camera gets its own independent timer inside
query-manager, so several can run concurrently, each producing its own live
DB-vs-memory comparison. This is the platform's only recurring query
subscription - `replay-generator`'s separate `/radar-zones` API (see
[Benchmark tools](#benchmark-tools)) is pure traffic-generation geometry
with no query behavior at all.

## Running it

Requires Docker + Docker Compose, Java 21, Maven.

```bash
./run.sh
```

This builds all Maven modules, then `docker compose up --build`.

For a full clean slate (wipes Postgres, Kafka, and Redis - all accumulated
tracks/history/cache gone, radar zones/cameras/benchmark config gone too
since those live in-process, not on disk):

```bash
./restart.sh
```

`docker compose down -v --remove-orphans`, then `mvn clean package` (not
just `package` - see the Maven incremental-compiler lesson below), then
`docker compose up --build`. Useful after a long session of test runs has
left `db-service`'s Postgres holding stale historical rows that
`memory-service` no longer has (see the operational note below) - `run.sh`
alone won't clear that, since Postgres's volume survives a normal restart.

| Service | URL |
|---|---|
| UI | http://localhost:8080 |
| interface-service | http://localhost:8081 |
| db-service | http://localhost:8082 |
| memory-service | http://localhost:8083 |
| websocket-gateway | http://localhost:8084 (STOMP endpoint `/ws`) |
| replay-generator | http://localhost:8085 |
| query-results-manager | http://localhost:8086 |
| query-manager | http://localhost:8087 |
| Prometheus | http://localhost:9090 |
| Grafana | http://localhost:3000 (admin/admin) |
| Kafka (external) | localhost:29092 |
| Postgres | localhost:5432 |
| Redis | localhost:6379 |

All containers run with `restart: unless-stopped`, so the stack survives a
Docker daemon restart without manual intervention.

## Sequence diagrams

### 1. Live ingest → both architectures → UI

The same observation stream feeds both backends independently and in
parallel — this is what makes the comparison apples-to-apples.

```mermaid
sequenceDiagram
    participant RG as replay-generator
    participant IS as interface-service
    participant K as Kafka (track-observations)
    participant DB as db-service
    participant PG as Postgres/PostGIS
    participant R as Redis
    participant MEM as memory-service
    participant KDB as Kafka (track-updates-db)
    participant KMEM as Kafka (track-updates-memory)
    participant WS as websocket-gateway
    participant UI as Browser UI

    RG->>IS: POST /observations (batch)
    IS->>IS: validate, stamp receivedAt/validatedAt
    IS->>K: publish TrackObservation (key=shipId)

    par DB architecture (Architecture A)
        K->>DB: consume observation
        DB->>PG: INSERT track_history
        DB->>PG: UPSERT tracks (trigger recomputes geom)
        DB->>R: SET track:{shipId}
        DB->>KDB: publish Track
    and Memory architecture (Architecture B)
        K->>MEM: consume observation
        MEM->>MEM: upsert ConcurrentHashMap + grid index
        MEM->>KMEM: publish Track
    end

    KDB->>WS: consume
    KMEM->>WS: consume
    WS->>UI: STOMP /topic/tracks/db
    WS->>UI: STOMP /topic/tracks/memory
    UI->>UI: move marker, redraw db-vs-memory lag line/arrow
```

### 2. Camera FOV Subscription — multiple named cameras, each an angular field of view

The "which is faster and more correct to query" question, driven by a
**single shared clock** rather than two independent ones: the UI registers
a camera with `query-manager` only (the sole source of truth for camera
definitions); `query-manager` runs one timer per camera and, on every tick,
resolves the camera's current course (rotating it if `dynamic`) and
publishes one `CameraQueryEvent` - tagged with a per-camera monotonic
`eventId` (1, 2, 3, ...) - that **both** `db-service` and `memory-service`
react to. Each queries its own storage for that exact event's parameters and
publishes a `CameraFovResultMessage` carrying the same `eventId` back.
`query-results-manager` correlates by **(camera name, eventId)** - an exact
1:1 match for the identical query round, not an approximation of "whatever's
latest from each side." Any number of named cameras can run concurrently,
each with its own timer inside `query-manager` and its own independent
comparison - this is the platform's only recurring query subscription; radar
zones (below) are traffic-generation geometry only. A camera "moves" by
re-POSTing its name with new coordinates to `query-manager`, which replaces
just that camera's schedule.

Because `query-manager` resolves the course centrally and puts it directly
in the event, a `dynamic` camera's rotation (1&deg;/sec clockwise, wrapping
at 360, computed from elapsed time since the camera was created) is
guaranteed byte-identical on both sides for a given `eventId` - there's no
independent-clock drift to account for on the angle, unlike `startTimeDeltaMs`
(Kafka consumer processing lag between the two sides reacting to the same
event, which still exists and is still measured).

```mermaid
sequenceDiagram
    participant U as User (UI)
    participant QM as query-manager
    participant K1 as Kafka (camera-query-events)
    participant DB as db-service
    participant PG as PostGIS
    participant MEM as memory-service
    participant GRID as Grid Index
    participant KDB as Kafka (camera-fov-results-db)
    participant KMEM as Kafka (camera-fov-results-memory)
    participant QRM as query-results-manager
    participant KA as Kafka (camera-fov-analysis)
    participant WS as websocket-gateway

    U->>QM: POST /camera-fov-subscription {name, cameraLat, cameraLon, courseDeg, halfAngleDeg, maxRangeKm, intervalMillis, dynamic}
    QM->>QM: start this camera's own timer

    loop every intervalMillis, this camera only
        QM->>QM: eventId++, resolve effectiveCourseDeg<br/>(rotates if dynamic, else = courseDeg)
        QM->>K1: publish CameraQueryEvent(camera, eventId, effectiveCourseDeg, ...)
        K1->>DB: consume
        K1->>MEM: consume

        par DB reacts to this event
            DB->>PG: ST_DWithin(range) AND bearing via ST_Azimuth within cone [wraps 0/360]
            PG-->>DB: matching rows
            DB->>KDB: publish CameraFovResultMessage(camera, eventId, result)
        and Memory reacts to this event
            MEM->>GRID: shipIdsNear(range) -> exact distance filter
            MEM->>MEM: bearing via great-circle formula, same wraparound cone test
            MEM->>KMEM: publish CameraFovResultMessage(camera, eventId, result)
        end

        KDB->>QRM: consume, keyed by (camera, eventId)
        KMEM->>QRM: consume, keyed by (camera, eventId)
        QRM->>QRM: once both arrive for this eventId: dbQueryTimeMs,<br/>memoryQueryTimeMs, startTimeDeltaMs, onlyInDb, onlyInMemory, matched
        QRM->>KA: publish CameraFovAnalysis(camera, eventId)
        KA->>WS: consume
        WS->>U: STOMP /topic/camera-fov-analysis (routed to the matching camera's UI card by name)
    end
```

### 3. Radar Zones — traffic-generation geometry, no query behavior

Deliberately the simplest recurring concept in the platform: a radar zone is
just a name and a coverage circle. It never talks to `db-service` or
`memory-service` at all - `replay-generator` is the only consumer, using it
purely to decide where a benchmark's vessels are allowed to spawn and roam.
The DB-vs-memory query comparison is entirely Camera FOV's responsibility
(diagram 2 above).

```mermaid
sequenceDiagram
    participant U as User (UI)
    participant RG as replay-generator
    participant IS as interface-service

    U->>RG: POST /radar-zones {name, centerLat, centerLon, maxRangeKm}
    RG->>RG: RadarZoneRegistry.upsert(zone) - pure geometry, no query, no schedule

    U->>RG: POST /benchmarks/start {radarZoneWorkloads: [{zoneName, vesselCount, updateRatePerSecPerVessel}, ...]}
    RG->>RG: spawn vesselCount VesselSimulators per zone,<br/>uniformly within its circle (sqrt(random) radius sampling)
    loop every zone's own tick period, during burst windows
        RG->>RG: advance each vessel, steer back toward<br/>center on reaching the zone's maxRangeKm
        RG->>IS: POST /observations (batch) - see diagram 1 for what happens next
    end
```

### 4. Recovery behavior — durability vs. replay

The core reliability argument for each side: db-service relies on Postgres
durability, memory-service rebuilds entirely from Kafka on every start.

```mermaid
sequenceDiagram
    participant Op as Operator
    participant DB as db-service
    participant PG as Postgres
    participant MEM as memory-service
    participant K as Kafka (track-observations)

    Note over Op,DB: Restart DB architecture
    Op->>DB: docker compose restart db-service
    DB->>PG: reconnect (HikariCP)
    DB-->>Op: ready almost instantly - state was durable in Postgres all along

    Note over Op,MEM: Restart Memory architecture
    Op->>MEM: docker compose restart memory-service
    MEM->>K: onPartitionsAssigned -> seekToBeginning (ConsumerSeekAware)
    loop replay entire topic history
        K-->>MEM: historical observations
        MEM->>MEM: rebuild ConcurrentHashMap + grid index
    end
    MEM->>MEM: caught up to captured end-offset -> ReplayState.markReady()
    Note right of MEM: /tracks/** returns 503 until ready
    MEM-->>Op: ready (rebuild duration exposed via /actuator/health and Grafana)
```

## Benchmark tools

### Radar Zones

Owned entirely by `replay-generator`, and deliberately dumb: a name and a
coverage circle, nothing else. No query interval, no DB/memory comparison -
radar zones exist purely to tell the traffic generator where vessels are
allowed to spawn and roam. Define as many as you like.

```bash
curl -X POST http://localhost:8085/radar-zones -H 'Content-Type: application/json' -d '{
  "name": "radar-north", "centerLat": 42.0, "centerLon": 16.0, "maxRangeKm": 150
}'
curl -X POST http://localhost:8085/radar-zones -H 'Content-Type: application/json' -d '{
  "name": "radar-south", "centerLat": 37.0, "centerLon": 13.0, "maxRangeKm": 120
}'
curl http://localhost:8085/radar-zones               # list active zones
curl -X DELETE http://localhost:8085/radar-zones/radar-north
```

### Camera FOV Subscription

This is the platform's actual DB-vs-memory comparison mechanism - an
angular-cone query, triggered by `query-manager`'s single per-camera timer
and answered independently by both backends for every event. Define as many
cameras as you like; one POST is enough (no more dual-POST to both
backends - `query-manager` is the only place a camera is registered). A
camera "moves" by re-POSTing its name with new coordinates, replacing just
that camera's schedule. Add `"dynamic": true` to rotate the cone 1&deg;/sec
clockwise instead of holding a fixed `courseDeg`.

```bash
curl -X POST http://localhost:8087/camera-fov-subscription -H 'Content-Type: application/json' -d '{
  "name": "camera-alpha", "cameraLat": 38.5, "cameraLon": 15.0,
  "courseDeg": 0, "halfAngleDeg": 15, "maxRangeKm": 200, "intervalMillis": 1000, "dynamic": false
}'
curl http://localhost:8087/camera-fov-subscription              # list active cameras
curl -X DELETE http://localhost:8087/camera-fov-subscription/camera-alpha

curl http://localhost:8086/analysis/camera-fov/status   # {cameraName: CameraFovAnalysis, ...} - each entry now carries the eventId it answers
```

### Vessel traffic generator

Controlled via `replay-generator`'s REST API. Simulates vessels moving
(dead-reckoning + heading jitter), posting to `interface-service` in
configurable bursts. Each radar zone defined above gets its own vessel count
and reporting rate in `radarZoneWorkloads` — a zone's vessels are generated
confined to its circle, and each zone's group ticks on its own independent
schedule, so different radars can be exercised at different rates in the
same run. At least one radar zone must exist first; referencing an unknown
zone name returns 400.

```bash
curl -X POST http://localhost:8085/benchmarks/start -H 'Content-Type: application/json' -d '{
  "name": "test1",
  "radarZoneWorkloads": [
    {"zoneName": "radar-north", "vesselCount": 100, "updateRatePerSecPerVessel": 5}
  ],
  "burstDurationSec": 40,
  "burstIntervalSec": 60,
  "totalDurationSec": 1800
}'
curl -X POST http://localhost:8085/benchmarks/stop
curl http://localhost:8085/benchmarks/status
```

`/benchmarks/status` includes a server-computed `progressPercent` (elapsed vs.
`totalDurationSec`, capped at 100) alongside `elapsedSec`, `observationsSent`,
`inBurst`, and a per-zone `zones` breakdown — this is what drives the UI's
progress bar, polled every 2s.

## UI features (http://localhost:8080)

- Live map (Leaflet) with both architectures' vessels shown simultaneously
  (independently toggleable), colored blue (DB) / red (Memory)
- **Comparison lines**: for every vessel present in both, a dashed line
  colored by lag severity connects the two positions, with an arrowhead
  pointing at whichever side is more up to date
- Click any vessel for live-updating details (position, speed, heading,
  pipeline timestamps)
- **Simulation panel** — a single sidebar section covering everything
  needed to set up and run a benchmark:
  - *Radar Zones*: define any number of named zones (type coordinates or
    click "Click map to place radar", form collapsed behind a "+ Add Radar
    Zone" button), each drawn as its own colored coverage circle; each zone
    is a collapsible card showing its center/range and a trash-can icon to
    remove it. Pure traffic-generation geometry - no query, no comparison.
    "Export zones" downloads the current `GET /radar-zones` list as JSON;
    "Import zones" re-POSTs each entry from a chosen JSON file (upsert
    semantics, so it can also be used to bulk-update existing zones) -
    both go straight through the same `/radar-zones` API, no dedicated
    export/import endpoints needed
  - *Cameras*: define any number of named cameras (type coordinates or
    click "Click map to place camera", form collapsed behind a "+ Add
    Camera" button), each drawn as its own colored FOV cone (polygon) plus
    a camera marker; each camera is a collapsible card with a live
    DB-vs-Memory comparison and a trash-can icon to remove it. The card
    shows the query number (`eventId`, also visible as a `#N` badge in the
    header even while collapsed) and local receive time of the latest
    round, query time and target count per side, start-time delta, common
    count, and - not just counts - the **actual shipIds** that differ,
    listed separately under "Only in DB" / "Only in Memory" (capped at 20
    shown, with a "+N more" suffix; the count itself is always the true,
    uncapped total). A "Dynamic" checkbox marks a camera as rotating - its
    card gets a &#128260; badge and a live "current course" readout, and its
    cone visibly rotates on the map on every incoming analysis message
    (driven by the live `effectiveCourseDeg`, not a separate client-side
    timer).
    "Export cameras" / "Import cameras" mirror the Radar Zones ones, except
    import POSTs each camera to *both* `db-service` and `memory-service`
    (matching the add-form's own dual-POST behavior)
  - *Simulation Settings*: one vessel-count + reporting-rate row per radar
    zone (every defined zone is included by default); a trash icon on a row
    excludes that zone from *this* run without deleting the zone itself,
    and a "+ Add to benchmark" control brings an excluded zone back in. A
    simulation is built of radars *and* cameras, so "Export settings" /
    "Import settings" cover the whole thing in one file, not just the
    radar-zone workload: the run name, burst timing, each included zone's
    vessel count/rate *plus that zone's full geometry* (not just its name),
    and every currently-defined camera's full config. On import, both
    radar zones and cameras referenced in the file get created if they
    don't exist locally yet (from the embedded geometry/config) before
    their settings are applied - so a single exported file is portable to
    an environment that has nothing defined yet
  - **&#9654; Play** / **&#9632; Stop** buttons start/stop the run, with a
    live progress bar and percentage (elapsed vs. `totalDurationSec`,
    computed server-side by `replay-generator` and included in every
    `/benchmarks/status` response as `progressPercent`)
- **Query Log panel** — a running table of every completed camera FOV
  comparison round, across all cameras, most recent first: receive time,
  camera name, query number (`eventId`), query time and target count per
  side, start-time delta, common count, the actual shipIds only in DB /
  only in Memory (truncated in the cell with a hover tooltip showing the
  full list), and a match/mismatch mark (mismatched rows highlighted). A
  live **success rate** line above the table shows the matched/total
  percentage for whatever's currently in view. A **camera filter**
  dropdown (auto-populated from every camera name ever seen in the log,
  including ones since removed, so historical data stays reachable) scopes
  the table, the success rate, and the CSV export all to one camera at a
  time - or leave it on "All cameras" for the combined view. Kept
  client-side only, capped at 1000 rows total (oldest dropped first,
  regardless of camera) so a long-running session doesn't grow the tab's
  memory unbounded. "Export CSV" downloads whatever the current filter
  shows (ISO timestamps, semicolon-joined shipId lists so commas inside a
  cell don't collide with the CSV delimiter); "Clear log" empties
  everything without affecting the backend or any cards
- Live Stats also shows each side's **writes/sec** and **queries/sec**,
  polled client-side straight from `/actuator/prometheus` every 3s and
  rate-computed the same way `rate()` does server-side (diff two counter
  reads, divide by elapsed seconds) - see below for what's counted
- Link to Grafana

## Metrics & Grafana

Every service exposes `/actuator/prometheus`; Prometheus scrapes all seven
Java services every 5s. The provisioned Grafana dashboard ("Ship Tracker
Benchmark Platform") includes: ingest throughput, websocket message rate,
per-service CPU/heap, `getById`/`inRadius` query latency, connected clients,
memory-architecture cache/index size and rebuild duration, and three panels
for the Camera FOV Subscription (query time by service, query start-time
delta between the two sides reacting to the same query-manager event,
target-set mismatch count), broken out by camera name (a `camera` Prometheus
tag), since several can be active at once. Mismatch count should be ~0
throughout; nonzero is a real correctness signal, not just a speed
difference. Radar zones don't appear here - they don't query either
backend, so there's nothing to measure.

**Write/query operation counters** — `store.write.operations` (a plain
Micrometer `Counter`, no tags) increments once per track-observation
processed by each backend's Kafka consumer, i.e. one per committed write
regardless of how many underlying SQL statements or data-structure updates
that takes. `store.query.operations` (tagged by `operation`, e.g.
`tracks.getAll`, `tracks.inRadius`, `cameraFov`) increments once per served
read - every `/tracks/*` REST call (instrumented once, in
`AbstractTrackController`, covering both backends) plus every reactive
Camera FOV query answered in response to a query-manager event. Two Grafana
panels ("Write Operations" / "Query Operations", both `sum(rate(...[1m]))
by (application)`) plot these side by side by architecture; the same raw
counters back the Live Stats writes/sec · queries/sec readout in the UI.
memory-service's write count also includes replay-on-restart catch-up, so
expect a large spike immediately after any memory-service restart, not just
during live traffic.

## Write batching (db-service)

`db-service` normally opens one Postgres transaction per observation (one
`INSERT` into `track_history`, one upsert into `tracks`). `db-write-batch`
in `db-service/application.yml` lets it instead buffer incoming observations
in memory and flush them as a single batch, either every `interval-millis`
or once `max-size` observations pile up, whichever comes first:

```yaml
db-write-batch:
  enabled: false      # opt-in - existing per-observation behavior unless turned on
  interval-millis: 100
  max-size: 500        # safety cap: flush early if this many arrive before the timer fires
```

Turn it on by setting `enabled: true` and rebuilding/restarting db-service
(`mvn -pl common,db-service -am clean package -DskipTests` then
`docker compose up --build -d db-service`). With it on, `track_history`
still gets one row per observation - only the number of round trips to
Postgres drops - but `tracks`/Redis/the `track-updates-db` websocket publish
only take the *latest* observation per shipId in each flush, since any
earlier one in the same window would have been immediately overwritten by
it anyway. Under a synthetic load test (1000 obs/sec across 20 vessels),
this cut `store_write_operations_total` on db-service from ~1000/sec to
~10/sec - one flush per `interval-millis` window, independent of input
rate, instead of one per observation - directly visible on the "Write
Operations" Grafana panel and the Live Stats writes/sec readout described
above (with batching on, one increment there means one flush, not one
observation - the whole point is watching that number drop).

**Tradeoffs, not free lunch:**
- `tracks`/Redis/the live map lag db-service's true ingest by up to
  `interval-millis` - memory-service has no such lag (still updates
  immediately per observation) - so the two architectures' *current-state*
  views can differ by that window while batching is on. This is expected,
  not a correctness bug; `track_history` (the durable record of every
  observation) is unaffected either way.
- Kafka offsets are only acknowledged once a flush actually lands in
  Postgres (manual ack, via a dedicated container factory in
  `ObservationConsumerKafkaConfig` - see its Javadoc for why it can't reuse
  Spring Boot's default one), not right after the message is read. A crash
  mid-buffer causes Kafka to redeliver the unflushed observations on
  restart rather than silently dropping them - the durability guarantee is
  preserved, just deferred to flush time instead of per-message.
- `hibernate.jdbc.batch_size`/`order_inserts`/`order_updates` are set
  unconditionally in `application.yml` to let `saveAll()` actually send
  multi-row JDBC batches; this only has an effect when db-write-batch is on
  (single-row `save()` calls have nothing to batch).

## Known v1 scope simplifications

Documented intentionally, not silently dropped:

- Ingestion is REST-only (spec also lists UDP/TCP)
- Traffic is synthetic only (no real AIS file replay)
- Recovery/scalability tests are manual (`docker compose restart <service>`
  + curl/Grafana), not automated test runners
- Viewport filtering for live pushes happens client-side in the UI, not via
  per-session server-side STOMP destinations
- `ClientReceived` pipeline timing (the very last hop) isn't captured —
  would need a client-side telemetry beacon
- **Lesson learned during development**: Maven's incremental compiler can
  silently skip recompiling a changed file in some edit sequences, leaving
  a stale `.class` in `target/classes` (and therefore in the Docker image)
  even though `mvn package` reports success and the source is correct. This
  bit the Camera FOV multi-camera rewrite - the deployed jar kept running
  old single-camera code with no build error anywhere. If a container's
  observed behavior doesn't match the source (e.g. an old log message
  format, a REST response shaped like a prior version), don't trust a
  green build - `mvn clean install` (not just `install`) before concluding
  it's a logic bug.
- **Operational note, not a code bug**: `db-service`'s Postgres data lives
  on a persistent Docker volume and outlives Kafka; `memory-service` has no
  persistent storage and is entirely defined by Kafka's current contents.
  Resetting Kafka alone (e.g. recreating the container) without also
  truncating `tracks`/`track_history` and flushing Redis leaves db-service
  serving a mix of fresh and stale (pre-reset) rows while memory-service is
  fully fresh — this looks like a correctness bug in a query comparison but
  is actually a real, demonstrable difference in the two architectures'
  reset/durability semantics. For a clean comparison after a long test
  session, reset both: recreate `kafka`, `TRUNCATE tracks, track_history`,
  `redis-cli FLUSHALL`, then restart `db-service`/`memory-service`.
- **Fixed during development**: `websocket-gateway` used Spring's default
  512KB STOMP send-buffer-size-limit. A benchmark run with several hundred
  vessels at multiple updates/sec/vessel can burst past that in well under a
  second if the browser's JS event loop can't drain fast enough, and Spring
  responds by forcibly terminating the session (`Buffer size ... exceeds the
  allowed limit 524288`) rather than degrading gracefully - this showed up
  as one architecture's live map/stats silently freezing at 0 while the
  other kept working, even though both backends were healthy and answering
  queries correctly the whole time. Fixed by raising
  `WebSocketTransportRegistration.sendBufferSizeLimit` to 8MB (and
  `sendTimeLimit` to 20s) in `WebSocketConfig`, giving a slow client enough
  slack to catch up between a run's burst windows instead of getting cut off.
- **Fixed during development**: `db-service`/`memory-service`'s
  `WebMvcConfigurer.addCorsMappings("/**")` CORS setup (which does open up
  every `@RestController` endpoint, e.g. `/tracks/*`) does **not** cover
  Spring Boot Actuator endpoints - Actuator registers its own
  `WebMvcEndpointHandlerMapping` outside the regular Spring MVC dispatch
  path that `CorsRegistry` hooks into, so `/actuator/prometheus` was still
  same-origin-only. This silently broke the UI's client-side writes/sec ·
  queries/sec readout (the `fetch()` call failed with no visible error,
  just a stuck `-`) despite `curl` working fine, since `curl` doesn't
  enforce CORS. Fixed with a separate `management.endpoints.web.cors.*`
  block in each service's `application.yml`.
- **Fixed during development**: db-service's default
  `kafkaListenerContainerFactory` couldn't be overridden the "normal" way
  (a `@Bean` requesting Spring Boot's autoconfigured
  `ConsumerFactory<Object, Object> kafkaConsumerFactory`) to switch it to
  manual ack for write batching - Spring Boot's own bean for it carries
  `@ConditionalOnMissingBean(ConsumerFactory.class)`, and that check is
  type-erasure-based: it treats *any* `ConsumerFactory` bean, regardless of
  generic parameters, as "one already exists." `CameraQueryEventKafkaConfig`
  already registers a `ConsumerFactory<String, CameraQueryEvent>` bean
  elsewhere in db-service, so Spring Boot silently skipped creating its
  default one, and the override bean failed to start with "No qualifying
  bean of type ConsumerFactory<Object, Object>." Fixed in
  `ObservationConsumerKafkaConfig` by building a standalone
  `ConsumerFactory`/container factory pair from
  `KafkaProperties.buildConsumerProperties()` instead of trying to reuse
  the (silently-absent) autoconfigured one.
