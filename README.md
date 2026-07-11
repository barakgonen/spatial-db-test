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
better choice** — on throughput, query latency, and recovery behavior? It
ships two built-in benchmark tools to generate evidence rather than opinions:
a synthetic traffic generator and a repeating sector-query comparator (see
[Benchmark tools](#benchmark-tools)).

## Architecture

```mermaid
graph LR
    RG["replay-generator<br/>(traffic + sector-query benchmarks)"] -->|"POST /observations"| IS[interface-service]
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
    RG -->|"GET /tracks/in-area"| DB
    RG -->|"GET /tracks/in-area"| MEM
    Prom[Prometheus] -.scrape /actuator/prometheus.-> IS
    Prom -.-> DB
    Prom -.-> MEM
    Prom -.-> WS
    Prom -.-> RG
    Graf[Grafana] --> Prom
```

### Modules

| Module | Role |
|---|---|
| `common` | Shared `TrackObservation`/`Track` models, Kafka topic constants, `TrackQueryService` interface + `AbstractTrackController` — the mechanism that keeps both architectures' REST APIs byte-identical |
| `interface-service` | Ingests observations over REST, validates, normalizes, publishes to Kafka |
| `db-service` | Architecture A: Kafka consumer → Postgres/PostGIS + Redis + history; serves geo queries via `ST_Within`/`ST_DWithin`/KNN `<->` |
| `memory-service` | Architecture B: Kafka consumer with always-replay-on-restart, `ConcurrentHashMap` + hand-rolled grid spatial index |
| `websocket-gateway` | Consumes both `track-updates-*` topics, pushes live updates to the UI over STOMP/WebSocket |
| `replay-generator` | Synthetic vessel traffic generator + the sector-query latency benchmark; REST control API for both |
| `ui` | Static Leaflet + STOMP.js frontend (nginx), no build step |
| `monitoring/` | Prometheus scrape config + Grafana provisioning/dashboard |

### Kafka topics

| Topic | Producer | Consumers | Key |
|---|---|---|---|
| `track-observations` | interface-service | db-service, memory-service | `shipId` |
| `track-updates-db` | db-service | websocket-gateway | `shipId` |
| `track-updates-memory` | memory-service | websocket-gateway | `shipId` |

### REST API (identical on `db-service` and `memory-service`)

```
GET /tracks
GET /tracks/{shipId}
GET /tracks/in-area?minLat=&minLon=&maxLat=&maxLon=
GET /tracks/in-radius?lat=&lon=&radiusKm=
GET /tracks/nearest?lat=&lon=&limit=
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

### 2. Sector Query Benchmark — the DB-vs-memory query comparison

This is the tool for the "which is faster to query" question: same sector,
same interval, both engines, measured client-side (real network + server
round trip).

```mermaid
sequenceDiagram
    participant U as User (UI or curl)
    participant RG as replay-generator (SectorQueryRunner)
    participant DB as db-service
    participant PG as PostGIS
    participant MEM as memory-service
    participant GRID as Grid Index

    U->>RG: POST /sector-query/start {sector, intervalMillis}

    loop every intervalMillis
        RG->>DB: GET /tracks/in-area?sector
        DB->>PG: ST_Within(geom, envelope) [GIST index]
        PG-->>DB: matching rows
        DB-->>RG: tracks[] (+ measured latency)

        RG->>MEM: GET /tracks/in-area?sector
        MEM->>GRID: shipIdsInArea() -> exact bbox filter
        GRID-->>MEM: candidate shipIds
        MEM-->>RG: tracks[] (+ measured latency)

        RG->>RG: record sector_query_latency{architecture} timer<br/>+ sector_query_result_count{architecture} gauge
    end

    U->>RG: GET /sector-query/status (polled ~1s)
    RG-->>U: {db: {avg, max, count}, memory: {avg, max, count}}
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

Both are controlled via `replay-generator`'s REST API and from the UI's
sidebar panels.

### Vessel traffic generator

Simulates N vessels moving (dead-reckoning + heading jitter), posting to
`interface-service` in configurable bursts.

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

### Sector Query Benchmark

Repeatedly queries one fixed bounding box on both backends and compares
latency + result count.

```bash
curl -X POST http://localhost:8085/sector-query/start -H 'Content-Type: application/json' -d '{
  "name": "sector1",
  "minLat": 32, "minLon": 0, "maxLat": 45, "maxLon": 30,
  "intervalMillis": 500
}'
curl -X POST http://localhost:8085/sector-query/stop
curl http://localhost:8085/sector-query/status
```

`status` returns per-architecture sample count, avg/last/max latency (ms),
last result count, and error count — the same numbers driving the UI panel
and the Grafana "Sector Query Latency" panels.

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
- Sector Query Benchmark control panel with a live DB-vs-Memory comparison
  table and a plain-English "N is faster" verdict
- Link to Grafana

## Metrics & Grafana

Every service exposes `/actuator/prometheus`; Prometheus scrapes all five
Java services every 5s. The provisioned Grafana dashboard ("Ship Tracker
Benchmark Platform") includes: ingest throughput, websocket message rate,
per-service CPU/heap, `getById`/`inRadius` query latency, connected clients,
memory-architecture cache/index size and rebuild duration, and the three
Sector Query Benchmark panels (avg latency, P99/max latency, result-count
parity check).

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
