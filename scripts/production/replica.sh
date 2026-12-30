#!/usr/bin/env bash
# Optional independent consumer for a single-partition installation. Run in the foreground.
source "$(dirname "$0")/environment.sh" "${1:?Specify instance}"
key=${2:?Specify a distinct replica id}
[[ "$key" =~ ^[a-z0-9][a-z0-9-]{0,31}$ ]] || exit 2
revision=$(cat "$STATE/ready")
[[ "$revision" =~ ^[0-9]{8}-[0-9]{6}\.[a-zA-Z0-9]+$ ]] || exit 2
bundle="$ROOT/.trellis/.runtime/teams-releases/$revision"
(cd "$bundle" && shasum -a 256 --quiet -c SHA256SUMS)
export TEAMS_WORKER_ID="teams-$MODE-$key" TEAMS_WORKER_REPLICA="$key"
export TEAMS_WORKER_HEARTBEAT_FILE="$STATE/heartbeat-$key"
# Use an OS advisory lock to avoid two processes reconciling each other's live leases.
exec perl -MFcntl=:flock -e '
  open(my $lock, ">>", shift) or die $!;
  flock($lock, LOCK_EX|LOCK_NB) or die "Replica already running\n";
  $^F = fileno($lock);
  fcntl($lock, Fcntl::F_SETFD(),0) or die $!;
  exec @ARGV or die $!;
' "$STATE/replica-$key.lock" node "$bundle/worker/dist/main.js"
