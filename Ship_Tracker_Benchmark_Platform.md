# Ship Tracker Benchmark Platform

## Goal

Build a high-throughput vessel tracking platform that compares two
backend architectures under identical workloads:

1.  **Database-backed architecture**
2.  **In-memory architecture**

The comparison should measure throughput, latency, scalability, resource
utilization, recovery behavior, and operational complexity.

------------------------------------------------------------------------

# Functional Requirements

The system shall:

-   Ingest vessel position updates from one or more interfaces.
-   Support very high throughput with burst traffic.
-   Maintain the latest state of every vessel.
-   Support geospatial queries.
-   Stream live updates to connected clients.
-   Store history (database architecture only).
-   Collect detailed performance metrics.
-   Support replaying recorded traffic.
-   Allow switching between backend implementations without changing
    APIs.

------------------------------------------------------------------------

# High-Level Architecture

``` text
                 +----------------------+
                 | Interface Service    |
                 +----------+-----------+
                            |
                            v
                      Kafka Topic
                            |
          +-----------------+-----------------+
          |                                   |
          |                                   |
          v                                   v
 DB Architecture                     Memory Architecture
```

The ingestion pipeline is identical for both architectures.

Only the storage/query implementation changes.

------------------------------------------------------------------------

# Common Services

## Interface Service

Responsibilities:

-   Receive updates (UDP/TCP/AIS/REST)
-   Parse protocol
-   Validate data
-   Normalize to common model
-   Publish to Kafka

Output:

``` text
TrackObservation
```

------------------------------------------------------------------------

## Kafka

Acts as the event backbone.

Responsibilities:

-   Burst absorption
-   Ordering
-   Replay
-   Decoupling services

Partition key:

``` text
ShipId (or MMSI)
```

to preserve ordering per vessel.

------------------------------------------------------------------------

## WebSocket Gateway

Responsibilities:

-   Subscribe to track updates
-   Manage client sessions
-   Filter updates by viewport
-   Push live updates

------------------------------------------------------------------------

## UI

Features:

-   Interactive map
-   Live vessel positions
-   Zoom/pan
-   Geospatial search
-   Selected vessel details
-   Performance dashboard

------------------------------------------------------------------------

# Architecture A - Database

``` text
Kafka
   |
Track Manager
   |
   +---- Redis (Current State)
   |
   +---- PostGIS
   |
   +---- History Database
```

Responsibilities:

-   Maintain latest vessel state
-   Persist current state
-   Persist history
-   Support geospatial queries via PostGIS

Recommended technologies:

-   PostgreSQL + PostGIS
-   Redis
-   ClickHouse or TimescaleDB (history)

------------------------------------------------------------------------

# Architecture B - In-Memory

``` text
Kafka
   |
Track Manager
   |
   +---- Kafka Track Updates
                  |
                  v
          Geo Service
                  |
                  v
        WebSocket Gateway
```

Characteristics:

-   No database required for current state.
-   Each service maintains its own local cache.
-   Services rebuild state by replaying Kafka after restart.

Geo Service responsibilities:

-   Maintain in-memory spatial index
-   Execute geospatial queries
-   Publish query results

Possible spatial indexes:

-   R-Tree
-   QuadTree
-   KD Tree
-   H3
-   S2 Geometry
-   Geohash

------------------------------------------------------------------------

# Common API

Both implementations must expose identical REST APIs.

``` text
GET /tracks
GET /tracks/{id}
GET /tracks/in-area
GET /tracks/in-radius
GET /tracks/nearest
```

------------------------------------------------------------------------

# Common Data Model

## TrackObservation

``` text
shipId
timestamp
latitude
longitude
speed
heading
source
```

## Track

``` text
shipId
lastUpdate
latitude
longitude
speed
heading
course
status
confidence
```

------------------------------------------------------------------------

# Benchmark Workloads
need to be able to configure name, number of vessels, update rate, burst size, and duration.

Example burst:
``` text
Test1: 300 vessels, 20 update/sec, 40 sec burst every 1 minute, 30 minute duration
```

------------------------------------------------------------------------

# Replay Generator

Support:

-   AIS replay
-   Synthetic vessel generation
-   Random/fixed routes
-   Burst mode
-   Configurable update rates

------------------------------------------------------------------------

# Performance Metrics

Expose Prometheus metrics for:

## Throughput

-   updates/sec
-   queries/sec
-   websocket messages/sec

## Latency

Measure:

-   Interface receive
-   Kafka publish
-   Kafka consume
-   Track update
-   Geo query
-   WebSocket send
-   Client receive

Report:

-   Average
-   P50
-   P90
-   P95
-   P99
-   Max

## Resources

-   CPU
-   Memory
-   Heap
-   RSS
-   GC
-   Threads

## Kafka

-   Consumer lag
-   Producer latency
-   Rebalances
-   Partition utilization

## Database (DB Architecture)

-   Write latency
-   Query latency
-   Disk usage
-   Connections
-   Storage size

## In-Memory

-   Cache size
-   Tracked vessels
-   Spatial index size
-   Replay duration
-   Cache rebuild duration

## Geo

-   Query latency
-   Objects indexed
-   Updates/sec

## WebSocket

-   Connected clients
-   Messages/sec
-   Bytes/sec

------------------------------------------------------------------------

# End-to-End Timing

Track timestamps through the entire pipeline:

``` text
Received
Validated
KafkaPublished
KafkaConsumed
TrackUpdated
GeoUpdated
WebSocketSent
ClientReceived
```

------------------------------------------------------------------------

# Recovery Tests

Database:

-   Restart services
-   Measure recovery

Memory:

-   Restart services
-   Replay Kafka
-   Rebuild cache
-   Measure warm-up

------------------------------------------------------------------------

# Scalability Tests

Vary:

-   Number of vessels
-   Update rate
-   Burst size
-   UI clients
-   Concurrent geo queries

------------------------------------------------------------------------

# Grafana Dashboard

Include:

-   Throughput
-   Latency
-   CPU
-   Memory
-   Kafka lag
-   WebSocket throughput
-   DB metrics
-   Cache metrics
-   Recovery metrics

------------------------------------------------------------------------

# Design Principles

-   Event-driven
-   Horizontally scalable
-   Stateless where possible
-   Asynchronous communication
-   Pluggable storage
-   Identical APIs
-   Prometheus metrics
-   Configurable benchmarks

------------------------------------------------------------------------

# Success Criteria

Compare:

-   Maximum throughput
-   End-to-end latency
-   Geo query latency
-   CPU
-   Memory
-   Kafka performance
-   Recovery time
-   Cache rebuild time
-   Scalability
-   Operational complexity
