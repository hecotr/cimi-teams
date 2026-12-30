#!/usr/bin/env bash
# Upgrade an existing local instance only. Keep the old data and bundle for a recovery drill.
set -euo pipefail
cd "$(dirname "$0")/../.."
mode=${1:?Specify production or acceptance}
case "$mode" in production|acceptance) ;; *) exit 2;; esac
state="$PWD/.trellis/.runtime/teams-$mode"
releases="$PWD/.trellis/.runtime/teams-releases"
next=${2:-$(cat "$releases/latest")}
[[ "$next" =~ ^[0-9]{8}-[0-9]{6}\.[a-zA-Z0-9]+$ ]] || exit 2
(cd "$releases/$next" && shasum -a 256 --quiet -c SHA256SUMS)
scripts/production/check.sh "$mode"
old=$(cat "$state/ready")
if [[ "$next" = "$old" ]]; then exit 0; fi
scripts/production/stop.sh "$mode"
if ! snapshot=$(scripts/production/backup.sh "$mode"); then
  scripts/production/start.sh "$mode" "$old"
  exit 1
fi
echo "Before upgrade $old backup $snapshot"
# Migrations may be forward-only. Never automatically roll the database back in place.
scripts/production/start.sh "$mode" "$next"
