#!/usr/bin/env bash
# Exercise only acceptance on 5444 and a clean restore target on 5445.
set -euo pipefail
cd "$(dirname "$0")/../.."
root="$PWD"
qa="$root/.trellis/.runtime/teams-acceptance"
target="$root/.trellis/.runtime/teams-restore"
if [[ ${1:-} = --archive ]]; then
  # Preserve the old restore state and its volumes. A future drill must use a new Compose project.
  if [[ -L "$target" || ! -s "$target/restored" || -e "$target/run.pid" || -e "$target/ready" ]]; then
    echo 'Only a stopped recovery drill can be archived.' >&2; exit 1
  fi
  source scripts/production/environment.sh restore
  active=$(compose ps --status running -q)
  [[ -z "$active" ]] || { echo 'Stop the restore instance with --infra first.' >&2; exit 1; }
  archive=$(mktemp -d "$root/.trellis/.runtime/archived-drill.XXXXXX")
  mkdir "$archive/next"
  openssl rand -hex 6 > "$archive/next/volume-id"
  mv "$target" "$archive/teams-restore"
  mv "$archive/next" "$target"
  if [[ -s "$archive/teams-restore/kit" ]]; then
    kit=$(cat "$archive/teams-restore/kit")
    link="$kit/.trellis/.runtime/teams-restore"
    if [[ "$kit" = "$root/.trellis/.runtime/drill-kit."*/Cimi-Teams-* && -L "$link" && "$(readlink "$link")" == "$target" ]]; then
      ln -sfn "$archive/teams-restore" "$link"
    fi
  fi
  echo "Preserved $compose_project and $archive/teams-restore"
  exit 0
fi
output="$root/prototype/cimi-teams-v5/test-results/production"
mkdir -p "$output/checks"
unset CIMI_TRACE CIMI_DRILL
revision=$(cat "$qa/ready")
batch=$(cat "$output/batch.txt")
[[ "$batch" =~ ^[a-z0-9]+$ ]]
case "${1:-}" in ''|--readback|--from-kit) ;; *) exit 2;; esac
queue_action=--readback
if [[ ${1:-} != --readback ]]; then
  if [[ -e "$target/restored" || -e "$target/run.pid" || -e "$target/accounts" ]]; then
    echo "Keep the prior drill data. Use --readback only for the same restored snapshot." >&2
    exit 1
  fi
  restore_root=$root
  if [[ ${1:-} = --from-kit ]]; then
    # Start from a new unpacking. Keep only the restore profile in its regular state location.
    package="$root/outputs/cimi-teams-$revision"
    name="Cimi-Teams-$revision"
    (cd "$package" && shasum -a 256 --quiet -c "$name.tar.gz.sha256")
    work=$(mktemp -d "$root/.trellis/.runtime/drill-kit.XXXXXX")
    tar -xzf "$package/$name.tar.gz" -C "$work"
    restore_root="$work/$name"
    (cd "$restore_root" && shasum -a 256 --quiet -c PACKAGE.sha256)
    cmp "$root/.trellis/.runtime/teams-releases/$revision/SHA256SUMS" "$restore_root/.trellis/.runtime/teams-releases/$revision/SHA256SUMS"
    mkdir -p "$target"
    chmod 700 "$target"
    ln -s "$target" "$restore_root/.trellis/.runtime/teams-restore"
    echo "$restore_root" > "$target/kit"
    cp "$package/$name.tar.gz.sha256" "$output/checks/kit.log"
  fi
  scripts/production/check.sh acceptance
  grep -F '"event":"turn.acked"' "$qa/logs/worker.log" > "$output/checks/worker-ack.log"
  queue_action=verify
  (cd prototype/cimi-teams-v5 && CIMI_URL=https://127.0.0.1:5444 node tests/production/queue-recovery.mjs prepare)
  scripts/production/verify.sh dispatch-touch
  stop_started=$(date +%s)
  scripts/production/stop.sh acceptance
  trap 'if [[ ! -e "$qa/run.pid" ]]; then scripts/production/start.sh acceptance "$revision"; fi' EXIT
  snapshot=$(scripts/production/backup.sh acceptance)
  echo "Snapshot $snapshot"
  scripts/production/start.sh acceptance "$revision"
  trap - EXIT
  restore_started=$(date +%s)
  "$restore_root/scripts/production/restore.sh" "$snapshot"
  "$restore_root/scripts/production/start.sh" restore "$revision"
  restored_ready=$(date +%s)
fi
snapshot=$(cat "$target/restored")
[[ "$(cat "$snapshot/revision")" == "$revision" && "$(cat "$target/ready")" == "$revision" ]]
(
  set -e
  scripts/production/check.sh acceptance
  scripts/production/check.sh restore
  (cd "$snapshot" && shasum -a 256 --quiet -c SHA256SUMS)
  diff -qr "$snapshot/files" "$target/files"
  diff -qr "$snapshot/accounts" "$target/accounts"
  cd prototype/cimi-teams-v5
  CIMI_URL=https://127.0.0.1:5444 node tests/production/queue-recovery.mjs "$queue_action" "${snapshot##*/}"
  CIMI_DRILL=1 CIMI_URL=https://127.0.0.1:5445 node tests/production/queue-recovery.mjs "$queue_action" "${snapshot##*/}"
  CIMI_URL=https://127.0.0.1:5444 node tests/production/recovery.mjs
  export CIMI_DRILL=1 CIMI_URL=https://127.0.0.1:5445
  node tests/production/recovery.mjs
  node tests/production/access.mjs
  node tests/replay.mjs
  node tests/production/interruption.mjs
) 2>&1 | tee "$output/checks/recovery.log"
grep -F '"event":"turn.acked"' "$target/logs/worker.log" > "$output/checks/restore-ack.log"
python3 - "$snapshot" "$output" "$batch" "$revision" "${stop_started:-}" "${restore_started:-}" "${restored_ready:-}" <<'PY'
import datetime, json, sys
from pathlib import Path
backup, out = map(Path, sys.argv[1:3])
checks = (out / 'checks/recovery.log').read_text()
assert checks.count('PASS verified ten scenarios') == 2
assert 'PASS concurrent and serial replay' in checks
queue = json.loads((out/'checks/queue-recovery.json').read_text())
assert queue['pass'] and queue['snapshot'] == backup.name
assert (queue['batch'], queue['revision']) == (sys.argv[3], sys.argv[4])
assert all(queue['copies'][key]['pass'] for key in ('restarted', 'restored'))
assert any(json.loads(x).get('ack')=='DONE' for x in (out/'checks/restore-ack.log').read_text().splitlines())
meta = dict(verified=True, at=datetime.datetime.now().astimezone().isoformat(), batch=sys.argv[3], revision=sys.argv[4],
            backup=backup.name, packageVerified=(out/'checks/kit.log').exists() and sys.argv[4] in (out/'checks/kit.log').read_text(),
            files=sum(p.is_file() for p in (backup/'files').rglob('*')),
            accountFiles=sum(p.is_file() for p in (backup/'accounts').rglob('*')),
            postgresqlDumpBytes=(backup/'db.dump').stat().st_size, verifiedCopies=['restarted','restored'],
            checks=['SHA256', 'accounts', 'files', 'login', 'logout', 'teams-worker', 'access-control', 'ten-cases',
                    'failure-retry', 'goal-history', 'team-memory', 'new-chat-after-restore', 'queue-recovery'])
meta['queueRecovery'] = dict(queueId=queue['queueId'], dispatchBatch=queue['dispatchBatch'],
                             evidence='checks/queue-recovery.json')
if all(sys.argv[5:8]):
    start, restart, ready = map(int, sys.argv[5:8])
    meta['timingsSeconds'] = dict(stopBackupRestart=restart-start, restoreToReady=ready-restart)
(out/'recovery.json').write_text(json.dumps(meta,indent=2))
print('PASS',meta)
PY
