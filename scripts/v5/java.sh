#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../../cimiteam-controller"
export TEAMS_HTTP_PORT=18080 TEAMS_GRPC_PORT=19090 TEAMS_REDIS_HOST=127.0.0.1 TEAMS_REDIS_PORT=16379
export TEAMS_DB_URL=jdbc:postgresql://127.0.0.1:15432/${CIMI_V5_DATABASE:-cimi_v5} TEAMS_DB_USERNAME=cimi TEAMS_DB_PASSWORD=cimi
export TEAMS_KAFKA_BOOTSTRAP=127.0.0.1:19092 TEAMS_JWK_SET_URI=http://127.0.0.1:5186/local/jwks
export TEAMS_WORKSPACE_STORAGE_DIR="${TEAMS_WORKSPACE_STORAGE_DIR:-$PWD/../.trellis/.runtime/v5-files}"
exec "${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar teams-app/target/teams-app-*-exec.jar \
  --management.otlp.metrics.export.enabled=false --server.address=127.0.0.1 --spring.grpc.server.address=127.0.0.1 \
  --teams.outbox.enabled=true --teams.mailbox.debounce-ms=0 \
  --teams.mcp.server-url=http://127.0.0.1:18080/mcp
