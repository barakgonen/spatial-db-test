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
than opinions: a synthetic traffic generator, and native recurring query
subscriptions (camera field-of-view cones, radar coverage zones) that run
*inside* both backends and compare their independent results (see
[Benchmark tools](#benchmark-tools)).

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

    UI -->|"POST /camera-fov-subscription, multiple named cameras"| DB
    UI -->|"POST /camera-fov-subscription, multiple named cameras"| MEM
    DB -->|produce CameraFovResultMessage, per camera| K7[("Kafka<br/>camera-fov-results-db")]
    MEM -->|produce CameraFovResultMessage, per camera| K8[("Kafka<br/>camera-fov-results-memory")]
    K7 --> QRM[query-results-manager]
    K8 --> QRM
    QRM -->|produce CameraFovAnalysis| K9[("Kafka<br/>camera-fov-analysis")]
    K9 --> WS
    WS -->|"STOMP /topic/camera-fov-analysis"| UI

    UI -->|"POST /radar-zones"| RG
    RG -->|confines spawn/roam to zone circle| RG
    RG -->|forward POST /radar-zones| DB
    RG -->|forward POST /radar-zones| MEM
    DB -->|produce RadarZoneResultMessage, per zone| K10[("Kafka<br/>radar-zone-results-db")]
    MEM -->|produce RadarZoneResultMessage, per zone| K11[("Kafka<br/>radar-zone-results-memory")]
    K10 --> QRM
    K11 --> QRM
    QRM -->|produce RadarZoneAnalysis, per zone| K12[("Kafka<br/>radar-zone-analysis")]
    K12 --> WS
    WS -->|"STOMP /topic/radar-zone-analysis"| UI

    Prom[Prometheus] -.scrape /actuator/prometheus.-> IS
    Prom -.-> DB
    Prom -.-> MEM
    Prom -.-> WS
    Prom -.-> RG
    Prom -.-> QRM
    Graf[Grafana] --> Prom
```

### Modules

| Module | Role |
|---|---|
| `common` | Shared `TrackObservation`/`Track` models, Kafka topic constants, `TrackQueryService` interface + `AbstractTrackController` (identical REST APIs including `/tracks/in-fov` and `/tracks/in-radar-zone`), and two parallel recurring-subscription building blocks shared by both architectures: camera field-of-view (`CameraFovSubscriptionManager`) and radar zones (`RadarZoneSubscriptionManager`) - both hold a *map* of independently-scheduled named entries, so multiple cameras or radars can run concurrently |
| `interface-service` | Ingests observations over REST, validates, normalizes, publishes to Kafka |
| `db-service` | Architecture A: Kafka consumer → Postgres/PostGIS + Redis + history; serves geo queries via `ST_Within`/`ST_DWithin`/KNN `<->`/`ST_Azimuth`; runs its own recurring camera-FOV and (multiple concurrent) radar-zone subscriptions against PostGIS |
| `memory-service` | Architecture B: Kafka consumer with always-replay-on-restart, `ConcurrentHashMap` + hand-rolled grid spatial index (bearing calc via a standard great-circle formula); runs its own recurring camera-FOV and radar-zone subscriptions against the grid index |
| `websocket-gateway` | Bridges Kafka → UI: consumes `track-updates-*`, `camera-fov-analysis`, and `radar-zone-analysis`, pushes to the UI over STOMP/WebSocket. This bridge is identical regardless of which Kafka topic is behind it |
| `replay-generator` | Synthetic vessel traffic generator; REST control API. Also owns radar zone definitions (`/radar-zones`) - confines new vessel spawn/roam to a zone's circle and forwards the same config to db-service/memory-service so their detection queries start in lockstep |
| `query-results-manager` | Consumes both architectures' raw camera-FOV- and radar-zone-query result streams, correlates the latest pair per query type (per *camera/zone name*, since several can be active at once), computes query time / start-time drift / target-set diff, publishes the comparison |
| `ui` | Static Leaflet + STOMP.js frontend (nginx), no build step |
| `monitoring/` | Prometheus scrape config + Grafana provisioning/dashboard |

### Kafka topics

| Topic | Producer | Consumers | Key |
|---|---|---|---|
| `track-observations` | interface-service | db-service, memory-service | `shipId` |
| `track-updates-db` | db-service | websocket-gateway | `shipId` |
| `track-updates-memory` | memory-service | websocket-gateway | `shipId` |
| `camera-fov-results-db` | db-service | query-results-manager | camera name |
| `camera-fov-results-memory` | memory-service | query-results-manager | camera name |
| `camera-fov-analysis` | query-results-manager | websocket-gateway | camera name |
| `radar-zone-results-db` | db-service | query-results-manager | zone name |
| `radar-zone-results-memory` | memory-service | query-results-manager | zone name |
| `radar-zone-analysis` | query-results-manager | websocket-gateway | zone name |

### REST API (identical on `db-service` and `memory-service`)

```
GET  /tracks
GET  /tracks/{shipId}
GET  /tracks/in-area?minLat=&minLon=&maxLat=&maxLon=
GET  /tracks/in-radius?lat=&lon=&radiusKm=
GET  /tracks/nearest?lat=&lon=&limit=
GET  /tracks/in-fov?cameraLat=&cameraLon=&courseDeg=&halfAngleDeg=&maxRangeKm=
GET  /tracks/in-radar-zone?centerLat=&centerLon=&minRangeKm=&maxRangeKm=

POST   /camera-fov-subscription   {name, cameraLat, cameraLon, courseDeg, halfAngleDeg, maxRangeKm, intervalMillis}
DELETE /camera-fov-subscription/{name}
GET    /camera-fov-subscription

POST   /radar-zones               {name, centerLat, centerLon, minRangeKm, maxRangeKm, intervalMillis}
DELETE /radar-zones/{name}
GET    /radar-zones
```

`/tracks/in-fov` answers "what's currently in this camera's field of view":
targets within `maxRangeKm` of `(cameraLat, cameraLon)` whose bearing from
the camera falls within `±halfAngleDeg` of `courseDeg` (0=North, clockwise;
correctly wraps through 0/360 - e.g. course=0, halfAngleDeg=15 matches
bearings in `[345,360) ∪ [0,15]`). db-service computes bearing via PostGIS's
`ST_Azimuth`; memory-service uses a standard great-circle bearing formula —
both apply the identical wraparound test, verified to return byte-identical
target sets across a live 80-vessel test.

`/tracks/in-radar-zone` answers "what's currently in this radar's coverage":
targets between `minRangeKm` (near-field blind zone, 0 for none) and
`maxRangeKm` of `(centerLat, centerLon)`, in every direction.

Both `/camera-fov-subscription` and `/radar-zones` are multi-valued: each
named camera/zone is independently scheduled, so several can run
concurrently. The two differ in who owns them: cameras are defined directly
on `db-service`/`memory-service` from the UI; `replay-generator`'s own
`/radar-zones` (same request shape as the backends') is the one that also
confines vessel generation and forwards the config to both backends — see
[Benchmark tools](#benchmark-tools).

## Running it

Requires Docker + Docker Compose, Java 21, Maven.

```bash
./run.sh
```

This builds all Maven modules, then `docker compose up --build`.

| Service | URL |
|---|---|
| UI | http://localhost:8080 |
| interface-service | http://localhost:8081 |
| db-service | http://localhost:8082 |
| memory-service | http://localhost:8083 |
| websocket-gateway | http://localhost:8084 (STOMP endpoint `/ws`) |
| replay-generator | http://localhost:8085 |
| query-results-manager | http://localhost:8086 |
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

The "which is faster and more correct to query" question, modeled as a
native recurring capability of each backend rather than an external poller:
the UI sends a camera config directly to both `db-service` and
`memory-service`; each queries its **own** storage on its **own** schedule
for that camera's angular cone (bearing ± half-angle, within a max range)
and publishes a `CameraFovResultMessage` to its own Kafka topic. Multi-valued
like Radar Zones - any number of named cameras can run concurrently, each
independently scheduled and independently compared. A camera "moves" by
re-POSTing its name with new coordinates, which replaces just that camera's
schedule.

```mermaid
sequenceDiagram
    participant U as User (UI)
    participant DB as db-service
    participant PG as PostGIS
    participant MEM as memory-service
    participant GRID as Grid Index
    participant KDB as Kafka (camera-fov-results-db)
    participant KMEM as Kafka (camera-fov-results-memory)
    participant QRM as query-results-manager
    participant KA as Kafka (camera-fov-analysis)
    participant WS as websocket-gateway

    U->>DB: POST /camera-fov-subscription {name, cameraLat, cameraLon, courseDeg, halfAngleDeg, maxRangeKm, intervalMillis}
    U->>MEM: POST /camera-fov-subscription {same config}

    Note over DB,MEM: each camera independently scheduled - multiple cameras run concurrently

    par DB: recurring query for this camera
        loop every intervalMillis
            DB->>PG: ST_DWithin(range) AND bearing via ST_Azimuth within cone [wraps 0/360]
            PG-->>DB: matching rows
            DB->>KDB: publish CameraFovResultMessage(camera=name)
        end
    and Memory: recurring query for this camera
        loop every intervalMillis
            MEM->>GRID: shipIdsNear(range) -> exact distance filter
            MEM->>MEM: bearing via great-circle formula, same wraparound cone test
            MEM->>KMEM: publish CameraFovResultMessage(camera=name)
        end
    end

    KDB->>QRM: consume, keyed by camera name
    KMEM->>QRM: consume, keyed by camera name
    QRM->>QRM: per-camera: dbQueryTimeMs, memoryQueryTimeMs,<br/>startTimeDeltaMs, onlyInDb, onlyInMemory, matched
    QRM->>KA: publish CameraFovAnalysis(camera=name)
    KA->>WS: consume
    WS->>U: STOMP /topic/camera-fov-analysis (routed to the matching camera's UI card by name)
```

### 3. Radar Zones — multiple concurrent zones, traffic generated inside them

Same per-name multi-subscription pattern as Camera FOV, but `replay-generator`
owns the zone definitions instead of the UI talking to the backends directly,
because defining a zone also shapes where vessels are generated. Correlation
in `query-results-manager` is keyed by zone name, same as Camera FOV.

```mermaid
sequenceDiagram
    participant U as User (UI)
    participant RG as replay-generator
    participant DB as db-service
    participant MEM as memory-service
    participant QRM as query-results-manager
    participant WS as websocket-gateway

    U->>RG: POST /radar-zones {name, centerLat, centerLon, minRangeKm, maxRangeKm, intervalMillis}
    RG->>RG: RadarZoneRegistry.upsert(zone) - new vessels now spawn/roam inside this circle
    RG->>DB: forward POST /radar-zones {same config}
    RG->>MEM: forward POST /radar-zones {same config}

    Note over DB,MEM: each zone independently scheduled - multiple zones run concurrently, un-affected by each other

    par DB: recurring query for this zone
        loop every intervalMillis
            DB->>DB: ST_DWithin(max) AND NOT ST_DWithin(min)
            DB->>DB: publish RadarZoneResultMessage(zone=name) to radar-zone-results-db
        end
    and Memory: recurring query for this zone
        loop every intervalMillis
            MEM->>MEM: shipIdsNear(max) -> exact min/max distance filter
            MEM->>MEM: publish RadarZoneResultMessage(zone=name) to radar-zone-results-memory
        end
    end

    DB-->>QRM: consume, keyed by zone name
    MEM-->>QRM: consume, keyed by zone name
    QRM->>QRM: per-zone: dbQueryTimeMs, memoryQueryTimeMs,<br/>startTimeDeltaMs, onlyInDb, onlyInMemory, matched
    QRM->>WS: publish RadarZoneAnalysis(zone=name) via radar-zone-analysis
    WS->>U: STOMP /topic/radar-zone-analysis (routed to the matching zone's UI card by zone name)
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

### Vessel traffic generator

Controlled via `replay-generator`'s REST API. Simulates vessels moving
(dead-reckoning + heading jitter), posting to `interface-service` in
configurable bursts. Each currently-defined radar zone (see
[Radar Zones](#radar-zones) below) gets its own vessel count and reporting
rate in `radarZoneWorkloads` — a zone's vessels are generated confined to
its circle, and each zone's group ticks on its own independent schedule, so
different radars can be exercised at different rates in the same run. At
least one radar zone must exist first; referencing an unknown zone name
returns 400.

```bash
curl -X POST http://localhost:8085/radar-zones -H 'Content-Type: application/json' -d '{
  "name": "radar-north", "centerLat": 42.0, "centerLon": 16.0,
  "minRangeKm": 0, "maxRangeKm": 150, "intervalMillis": 1000
}'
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

### Camera FOV Subscription

Same idea, angular-cone query shape, multi-valued like Radar Zones — define
as many cameras as you like. A camera "moves" by re-POSTing its name with
new coordinates, replacing just that camera's schedule.

```bash
curl -X POST http://localhost:8082/camera-fov-subscription -H 'Content-Type: application/json' -d '{
  "name": "camera-alpha", "cameraLat": 38.5, "cameraLon": 15.0,
  "courseDeg": 0, "halfAngleDeg": 15, "maxRangeKm": 200, "intervalMillis": 1000
}'
curl -X POST http://localhost:8083/camera-fov-subscription -H 'Content-Type: application/json' -d '{
  "name": "camera-alpha", "cameraLat": 38.5, "cameraLon": 15.0,
  "courseDeg": 0, "halfAngleDeg": 15, "maxRangeKm": 200, "intervalMillis": 1000
}'
curl http://localhost:8082/camera-fov-subscription              # list active cameras
curl -X DELETE http://localhost:8082/camera-fov-subscription/camera-alpha
curl -X DELETE http://localhost:8083/camera-fov-subscription/camera-alpha

curl http://localhost:8086/analysis/camera-fov/status   # {cameraName: CameraFovAnalysis, ...}
```

### Radar Zones

Multi-valued and owned by `replay-generator` — this is the one that also
shapes traffic generation. Define as many as you like; each is
independently detected and compared.

```bash
curl -X POST http://localhost:8085/radar-zones -H 'Content-Type: application/json' -d '{
  "name": "radar-north", "centerLat": 42.0, "centerLon": 16.0,
  "minRangeKm": 0, "maxRangeKm": 150, "intervalMillis": 1000
}'
curl -X POST http://localhost:8085/radar-zones -H 'Content-Type: application/json' -d '{
  "name": "radar-south", "centerLat": 37.0, "centerLon": 13.0,
  "minRangeKm": 10, "maxRangeKm": 120, "intervalMillis": 1000
}'
curl http://localhost:8085/radar-zones               # list active zones
curl -X DELETE http://localhost:8085/radar-zones/radar-north

curl http://localhost:8086/analysis/radar-zones/status   # {zoneName: RadarZoneAnalysis, ...}
```

Once one or more zones exist, reference them by name in a benchmark's
`radarZoneWorkloads` to give each its own vessel count and reporting rate —
see [Vessel traffic generator](#vessel-traffic-generator) above.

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
    Zone" button), each drawn as its own colored coverage circle (plus a
    dashed inner ring if it has a min range); each zone is a collapsible
    card with a live DB-vs-Memory comparison and a trash-can icon to remove it
  - *Cameras*: define any number of named cameras (type coordinates or
    click "Click map to place camera", form collapsed behind a "+ Add
    Camera" button), each drawn as its own colored FOV cone (polygon) plus
    a camera marker; each camera is a collapsible card with a live
    DB-vs-Memory comparison (query time, target counts,
    common/only-in-db/only-in-memory) and a trash-can icon to remove it
  - *Simulation Settings*: one vessel-count + reporting-rate row per radar
    zone (every defined zone is included by default); a trash icon on a row
    excludes that zone from *this* run without deleting the zone itself,
    and a "+ Add to benchmark" control brings an excluded zone back in
  - **&#9654; Play** / **&#9632; Stop** buttons start/stop the run, with a
    live progress bar and percentage (elapsed vs. `totalDurationSec`,
    computed server-side by `replay-generator` and included in every
    `/benchmarks/status` response as `progressPercent`)
- Link to Grafana

## Metrics & Grafana

Every service exposes `/actuator/prometheus`; Prometheus scrapes all six
Java services every 5s. The provisioned Grafana dashboard ("Ship Tracker
Benchmark Platform") includes: ingest throughput, websocket message rate,
per-service CPU/heap, `getById`/`inRadius` query latency, connected clients,
memory-architecture cache/index size and rebuild duration, and two sets of
three panels (query time by service, query start-time delta between the two
independent schedules, target-set mismatch count) — one set each for the
Camera FOV Subscription and Radar Zones, both broken out by camera/zone name
(a `camera`/`zone` Prometheus tag), since several can be active at once.
Mismatch count should be ~0 throughout; nonzero is a real correctness
signal, not just a speed difference.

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
