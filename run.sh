#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"

echo "==> Building all services (mvn package)..."
mvn -T 1C -pl common,interface-service,db-service,memory-service,websocket-gateway,replay-generator,query-results-manager,query-manager -am package -DskipTests

echo "==> Building images and starting the stack..."
docker compose up --build "$@"
