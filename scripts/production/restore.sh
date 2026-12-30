#!/usr/bin/env bash
set -euo pipefail
snapshot=$(cd "${1:?Pass the backup directory}" && pwd)
source "$(dirname "$0")/environment.sh" restore
if [[ -e "$STATE/run.pid" || -e "$STATE/restored" || -e "$STATE/accounts" || -n "$(ls -A "$STATE/files")" ]]; then
  echo 'Restore requires an empty, stopped drill instance.' >&2; exit 1
fi
(cd "$snapshot" && shasum -a 256 --quiet -c SHA256SUMS)
compose up -d --wait --wait-timeout 100
if [[ $(compose exec -T postgres psql -U teams -d teams -Atc "SELECT count(*) FROM pg_tables WHERE schemaname='public'") != 0 ]]; then
  echo 'Target already contains data. Refusing to replace it.' >&2; exit 1
fi
compose exec -T postgres pg_restore --single-transaction --exit-on-error --no-owner -U teams -d teams < "$snapshot/db.dump"
cp -R "$snapshot/accounts" "$snapshot/files" "$STATE/"
cp "$snapshot/revision" "$STATE/revision"
echo "$snapshot" > "$STATE/restored"
echo "Restored. Start with scripts/production/run.sh restore $(cat "$STATE/revision")"
