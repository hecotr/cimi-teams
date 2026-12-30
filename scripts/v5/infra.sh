#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
exec docker compose -p cimi-v5 -f cimiteam-controller/docker-compose.yml -f scripts/v5/compose.yaml "$@"
