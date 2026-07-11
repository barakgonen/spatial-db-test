#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"

echo "==> Stopping the stack and wiping all volumes (Postgres, Kafka, Redis - full clean slate)..."
docker compose down -v --remove-orphans

echo "==> Rebuilding all services from clean (mvn clean package)..."
mvn -T 1C -pl common,interface-service,db-service,memory-service,websocket-gateway,replay-generator,query-results-manager,query-manager -am clean package -DskipTests

echo "==> Building images and starting the stack fresh..."
docker compose up --build "$@"
