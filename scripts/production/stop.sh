#!/usr/bin/env bash
source "$(dirname "$0")/environment.sh" "${1:-production}"
if [[ -f "$STATE/run.pid" ]]; then
  pid=$(cat "$STATE/run.pid")
  command=$(ps -p "$pid" -o command= || true)
  if [[ "$command" != *"production/run.sh"* ]]; then
    echo "No matching launcher for $STATE/run.pid" >&2
    exit 1
  fi
  kill -TERM "$pid"
  for i in {1..45}; do
    if [[ ! -e "$STATE/run.pid" ]]; then break; fi
    sleep 1
  done
  if [[ -e "$STATE/run.pid" ]]; then echo 'Launcher is still stopping' >&2; exit 1; fi
fi
if [[ "${2:-}" = --infra ]]; then compose stop; fi
