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
than opinions: a synthetic traffic generator, and a native recurring
sector-query subscription that runs *inside* both backends and compares
their independent results (see [Benchmark tools](#benchmark-tools)).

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

    UI -->|"POST /sector-subscription"| DB
    UI -->|"POST /sector-subscription"| MEM
    DB -->|produce QueryResultMessage| K4[("Kafka<br/>sector-query-results-db")]
    MEM -->|produce QueryResultMessage| K5[("Kafka<br/>sector-query-results-memory")]
    K4 --> QRM[query-results-manager]
    K5 --> QRM
    QRM -->|produce SectorQueryAnalysis| K6[("Kafka<br/>sector-query-analysis")]
    K6 --> WS
    WS -->|"STOMP /topic/sector-analysis"| UI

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
| `common` | Shared `TrackObservation`/`Track` models, Kafka topic constants, `TrackQueryService` interface + `AbstractTrackController` (identical REST APIs), and the sector-subscription building blocks (`SectorSubscriptionManager`, `AbstractSectorSubscriptionController`, `QueryResultMessage`, `SectorQueryAnalysis`) shared by both architectures |
| `interface-service` | Ingests observations over REST, validates, normalizes, publishes to Kafka |
| `db-service` | Architecture A: Kafka consumer → Postgres/PostGIS + Redis + history; serves geo queries via `ST_Within`/`ST_DWithin`/KNN `<->`; runs its own recurring sector subscription against PostGIS |
| `memory-service` | Architecture B: Kafka consumer with always-replay-on-restart, `ConcurrentHashMap` + hand-rolled grid spatial index; runs its own recurring sector subscription against the grid index |
| `websocket-gateway` | Bridges Kafka → UI: consumes `track-updates-*` and `sector-query-analysis`, pushes to the UI over STOMP/WebSocket. This bridge is identical regardless of which Kafka topic is behind it |
| `replay-generator` | Synthetic vessel traffic generator; REST control API |
| `query-results-manager` | Consumes both architectures' raw sector-query result streams, correlates the latest pair, computes query time / start-time drift / target-set diff, publishes the comparison |
| `ui` | Static Leaflet + STOMP.js frontend (nginx), no build step |
| `monitoring/` | Prometheus scrape config + Grafana provisioning/dashboard |

### Kafka topics

| Topic | Producer | Consumers | Key |
|---|---|---|---|
| `track-observations` | interface-service | db-service, memory-service | `shipId` |
| `track-updates-db` | db-service | websocket-gateway | `shipId` |
| `track-updates-memory` | memory-service | websocket-gateway | `shipId` |
| `sector-query-results-db` | db-service | query-results-manager | sector name |
| `sector-query-results-memory` | memory-service | query-results-manager | sector name |
| `sector-query-analysis` | query-results-manager | websocket-gateway | sector name |

### REST API (identical on `db-service` and `memory-service`)

```
GET  /tracks
GET  /tracks/{shipId}
GET  /tracks/in-area?minLat=&minLon=&maxLat=&maxLon=
GET  /tracks/in-radius?lat=&lon=&radiusKm=
GET  /tracks/nearest?lat=&lon=&limit=

POST   /sector-subscription   {name, minLat, minLon, maxLat, maxLon, intervalMillis}
DELETE /sector-subscription
GET    /sector-subscription
```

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

### 2. Sector Subscription — the DB-vs-memory query comparison

The "which is faster and more correct to query" question, modeled as a
native recurring capability of each backend rather than an external poller:
the UI sends the sector config directly to both `db-service` and
`memory-service`; each queries its **own** storage on its **own** schedule
and publishes a `QueryResultMessage` to its own Kafka topic.
`query-results-manager` correlates the latest message from each side and
publishes the comparison — delivered to the UI through the exact same
Kafka-topic → `websocket-gateway` → STOMP path the live tracks already use.

```mermaid
sequenceDiagram
    participant U as User (UI)
    participant DB as db-service
    participant PG as PostGIS
    participant MEM as memory-service
    participant GRID as Grid Index
    participant KDB as Kafka (sector-query-results-db)
    participant KMEM as Kafka (sector-query-results-memory)
    participant QRM as query-results-manager
    participant KA as Kafka (sector-query-analysis)
    participant WS as websocket-gateway

    U->>DB: POST /sector-subscription {sector, intervalMillis}
    U->>MEM: POST /sector-subscription {sector, intervalMillis}

    par DB architecture, on its own timer
        loop every intervalMillis
            DB->>DB: queryStartTime = now
            DB->>PG: ST_Within(geom, envelope) [GIST index]
            PG-->>DB: matching rows
            DB->>DB: queryEndTime = now
            DB->>KDB: publish QueryResultMessage(architecture=db, targetIds, queryStartTime, queryEndTime)
        end
    and Memory architecture, on its own timer
        loop every intervalMillis
            MEM->>MEM: queryStartTime = now
            MEM->>GRID: shipIdsInArea() -> exact bbox filter
            GRID-->>MEM: candidate shipIds
            MEM->>MEM: queryEndTime = now
            MEM->>KMEM: publish QueryResultMessage(architecture=memory, targetIds, queryStartTime, queryEndTime)
        end
    end

    KDB->>QRM: consume (latest-per-architecture correlation)
    KMEM->>QRM: consume
    QRM->>QRM: dbQueryTimeMs, memoryQueryTimeMs,<br/>startTimeDeltaMs, onlyInDb, onlyInMemory, matched
    QRM->>KA: publish SectorQueryAnalysis
    KA->>WS: consume
    WS->>U: STOMP /topic/sector-analysis
```

### 3. Recovery behavior — durability vs. replay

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

Controlled via `replay-generator`'s REST API. Simulates N vessels moving
(dead-reckoning + heading jitter), posting to `interface-service` in
configurable bursts.

```bash
curl -X POST http://localhost:8085/benchmarks/start -H 'Content-Type: application/json' -d '{
  "name": "test1",
  "vesselCount": 300,
  "updateRatePerSecPerVessel": 20,
  "burstDurationSec": 40,
  "burstIntervalSec": 60,
  "totalDurationSec": 1800
}'
curl -X POST http://localhost:8085/benchmarks/stop
curl http://localhost:8085/benchmarks/status
```

### Sector Subscription

Started directly on each backend (not through replay-generator) — that's
the point: the recurring query is a native capability of each architecture,
not an external client polling it.

```bash
curl -X POST http://localhost:8082/sector-subscription -H 'Content-Type: application/json' -d '{
  "name": "sector1", "minLat": 32, "minLon": 0, "maxLat": 45, "maxLon": 30, "intervalMillis": 1000
}'
curl -X POST http://localhost:8083/sector-subscription -H 'Content-Type: application/json' -d '{
  "name": "sector1", "minLat": 32, "minLon": 0, "maxLat": 45, "maxLon": 30, "intervalMillis": 1000
}'
curl -X DELETE http://localhost:8082/sector-subscription
curl -X DELETE http://localhost:8083/sector-subscription

# the correlated comparison, same data the UI/Grafana read:
curl http://localhost:8086/analysis/status
```

`analysis/status` (and the live `/topic/sector-analysis` STOMP stream)
returns each side's raw `QueryResultMessage` (targetIds, queryStartTime,
queryEndTime), plus the derived `dbQueryTimeMs`, `memoryQueryTimeMs`,
`startTimeDeltaMs`, `commonCount`, `onlyInDb`, `onlyInMemory`, and `matched`.

## UI features (http://localhost:8080)

- Live map (Leaflet) with both architectures' vessels shown simultaneously
  (independently toggleable), colored blue (DB) / red (Memory)
- **Comparison lines**: for every vessel present in both, a dashed line
  colored by lag severity connects the two positions, with an arrowhead
  pointing at whichever side is more up to date
- Click any vessel for live-updating details (position, speed, heading,
  pipeline timestamps)
- Geospatial search against either backend over the current map viewport
- Vessel traffic benchmark control panel
- Sector Subscription panel: starts/stops the recurring query on both
  backends directly, draws the sector on the map, and shows a live
  comparison table (query time each side, start-time drift, common/only-in
  target counts) plus a plain-English "N is faster" / mismatch verdict,
  fed live over STOMP
- Link to Grafana

## Metrics & Grafana

Every service exposes `/actuator/prometheus`; Prometheus scrapes all six
Java services every 5s. The provisioned Grafana dashboard ("Ship Tracker
Benchmark Platform") includes: ingest throughput, websocket message rate,
per-service CPU/heap, `getById`/`inRadius` query latency, connected clients,
memory-architecture cache/index size and rebuild duration, and three Sector
Subscription panels — query time by service, query start-time delta between
the two independent schedules, and target-set mismatch count (should be ~0;
nonzero is a real correctness signal, not just a speed difference).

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
- `query-results-manager` correlates "whatever's latest from each side,"
  not per-named-subscription — correct for the platform's one-subscription-
  at-a-time usage pattern, but would need per-sector correlation keys to
  support multiple concurrent subscriptions
