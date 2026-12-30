#!/usr/bin/env bash
source "$(dirname "$0")/environment.sh" "${1:-production}"
if [[ -e "$STATE/run.pid" || -e "$STATE/ready" || ! -s "$STATE/revision" ]]; then
  echo 'Stop this instance with stop.sh first, leaving storage online.' >&2; exit 1
fi
backups="$ROOT/.trellis/.runtime/teams-backups"
mkdir -p "$backups"
snapshot=$(mktemp -d "$backups/$MODE-$(date +%Y%m%d-%H%M%S).XXXXXX")
compose exec -T postgres pg_dump -U teams -d teams -Fc --no-owner > "$snapshot/db.dump"
cp -R "$STATE/accounts" "$STATE/files" "$STATE/revision" "$snapshot/"
(cd "$snapshot" && find db.dump revision accounts files -type f -print0 | xargs -0 shasum -a 256 > SHA256SUMS)
echo "$snapshot"
