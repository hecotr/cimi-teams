#!/usr/bin/env bash
# Writes business data only to the isolated acceptance profile.
set -euo pipefail
cd "$(dirname "$0")/../.."
scripts/production/check.sh acceptance
ready="$PWD/.trellis/.runtime/teams-acceptance/ready"
revision=$(cat "$ready")
for name in oncall porter; do
  if [[ ! -s "${ready%/*}/initial/$name.txt" ]]; then
    scripts/production/account.sh acceptance add "$name" "交接专员 $name"
  fi
done
export CIMI_URL=https://127.0.0.1:5444 CIMI_TRACE=1
export CIMI_AUDIT_URL="$CIMI_URL"
unset CIMI_DRILL
cd prototype/cimi-teams-v5
out=test-results/production
mkdir -p "$out/observations" "$out/archive"
results="$out/runs.tsv"
if [[ ! -s "$out/fixture.json" ]]; then node tests/production/setup.mjs; fi
if [[ $# = 0 ]]; then
  set -- access navigation journeys keyboard view-conflict onboarding workspace-ui sharing capacity routine-ui goal-ui files-ui task-ui channel-ui acceptance continuity goals decisions workflow participation governance evaluation handoff resources draft-trial team-memory lifecycle failure automation conversations operations runtime timed geometry deep-tasks deep-chat deep-assets platform-ui refresh-chat refresh-conflict suggestion-cards dispatch-boundaries dispatch-dependency dispatch
fi
failed=0
for suite in "$@"; do
  [[ "$(cat "$ready")" = "$revision" ]]
  case "$suite" in
    acceptance) args=(tests/acceptance.mjs) ;;
    geometry) args=(tests/audit/geometry.mjs "$(cat "$out/batch.txt")") ;;
    runtime) args=(tests/replay.mjs) ;;
    timed) args=(tests/routines-api.mjs) ;;
    deep-chat|deep-tasks|deep-assets|suggestion-cards|dispatch-boundaries|dispatch-dependency|refresh-chat|refresh-conflict|dispatch-touch|dispatch|platform-ui|access|navigation|journeys|keyboard|view-conflict|capacity|goal-ui|routine-ui|workspace-ui|sharing|files-ui|task-ui|channel-ui|continuity|decisions|goals|workflow|participation|governance|evaluation|handoff|resources|draft-trial|team-memory|lifecycle|failure|automation|onboarding|conversations|operations)
      args=("tests/production/$suite.mjs") ;;
    *) echo "Unknown suite $suite" >&2; exit 2 ;;
  esac
  stamp=$(date +%Y%m%d-%H%M%S)
  echo "$stamp $suite $revision"
  if [[ -e "$out/observations/$suite.jsonl" ]]; then
    mv "$out/observations/$suite.jsonl" "$out/archive/$suite-$stamp.jsonl"
  fi
  log="$out/$suite.log"
  if [[ -f "$log" ]]; then mv "$log" "$out/archive/$suite-$stamp.log"; fi
  code=0
  node "${args[@]}" >"$log" 2>&1 || code=$?
  if [[ "$suite" = runtime && $code = 0 ]]; then node tests/continuation.mjs >>"$log" 2>&1 || code=$?; fi
  [[ "$(cat "$ready")" = "$revision" ]]
  printf '%s\t%s\t%s\t%s\t%s\n' "$revision" "$suite" "$stamp" "$(date +%Y%m%d-%H%M%S)" "$code" >>"$results"
  if [[ $code != 0 ]]; then
    echo "FAILED $suite"
    tail -12 "$log" | cut -c1-230
    failed=1
  else
    echo "PASSED $suite"
  fi
done
exit "$failed"
