#!/usr/bin/env bash
# Local macOS operator utility. run.sh remains suitable for a foreground supervisor.
set -euo pipefail
cd "$(dirname "$0")/../.."
mode=${1:-production}
case "$mode" in production|acceptance|restore) ;; *) echo 'Unknown profile' >&2; exit 2;; esac
state="$PWD/.trellis/.runtime/teams-$mode"
revision=${2:-}
if [[ -z "$revision" ]]; then
  if [[ -s "$state/revision" ]]; then revision=$(cat "$state/revision")
  else revision=$(cat .trellis/.runtime/teams-releases/latest); fi
fi
[[ "$revision" =~ ^[0-9]{8}-[0-9]{6}\.[a-zA-Z0-9]+$ ]] || exit 2
if [[ -e "$state/run.pid" ]]; then
  echo 'Instance already running or still stopping. Check before starting.' >&2
  exit 1
fi
umask 077
mkdir -p "$state/logs"
screen -dmS "cimi-teams-$mode" bash -c 'exec scripts/production/run.sh "$1" "$2" >"$3/logs/launcher.log" 2>&1' _ "$mode" "$revision" "$state"
for i in {1..200}; do
  if [[ -s "$state/ready" && "$(cat "$state/ready")" = "$revision" ]]; then
    exec scripts/production/check.sh "$mode"
  fi
  # macOS screen can list active sessions while returning status 1.
  if (( i > 3 )) && [[ "$(screen -ls || true)" != *".cimi-teams-$mode"* ]]; then break; fi
  sleep 1
done
echo "Startup failed or timed out. Check $state/logs/launcher.log" >&2
exit 1
