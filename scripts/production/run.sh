#!/usr/bin/env bash
source "$(dirname "$0")/environment.sh" "${1:-production}"
releases="$ROOT/.trellis/.runtime/teams-releases"
revision="${2:-$(cat "$releases/latest")}"
[[ "$revision" =~ ^[0-9]{8}-[0-9]{6}\.[a-zA-Z0-9]+$ ]] || exit 2
bundle="$releases/$revision"
(cd "$bundle" && shasum -a 256 --quiet -c SHA256SUMS)
if [[ -e "$STATE/run.pid" ]] && kill -0 "$(cat "$STATE/run.pid")" 2>/dev/null; then
  echo "$MODE already running" >&2; exit 1
fi
node --input-type=module <<'JS'
import {createServer} from 'node:net'
import {once} from 'node:events'
for (const name of ['PORT','KEY_PORT','TEAMS_HTTP_PORT','TEAMS_GRPC_PORT']) {
  const server = createServer().listen(Number(process.env[name]),'127.0.0.1')
  await once(server,'listening')
  server.close()
}
JS
if [[ "$MODE" = restore && ! -f "$STATE/restored" ]]; then
  echo 'Restore a backup before starting this instance' >&2; exit 1
fi
openssl x509 -checkend 3600 -noout -in "$STATE/cert.pem"
compose up -d --wait --wait-timeout 100
echo $$ > "$STATE/run.pid"
stop() {
  trap - EXIT TERM INT HUP
  rm -f "$STATE/ready" "$STATE/heartbeat"
  for child in "${worker:-}" "${gateway:-}" "${controller:-}"; do
    if [[ -n "$child" ]]; then kill "$child" 2>/dev/null || true; fi
  done
  wait || true
  rm -f "$STATE/run.pid" "$TEAMS_WORKER_TOKEN_FILE"
}
trap stop EXIT
trap 'exit 0' INT TERM HUP
wait_ready() {
  local pid=$1 label=$2
  shift 2
  for i in {1..100}; do
    if ! kill -0 "$pid" 2>/dev/null; then break; fi
    if "$@" > /dev/null 2>&1; then return; fi
    sleep 1
  done
  echo "Startup failed. See $STATE/logs/$label.log" >&2
  exit 1
}
unset TEAMS_WORKER_REPLICA
export TEAMS_WORKER_HEARTBEAT_FILE="$STATE/heartbeat"
export TEAMS_WORKER_ID="teams-$MODE"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -Xms128m -Xmx768m -jar "$bundle/teams.jar" \
  --spring.profiles.active=production --server.address=127.0.0.1 --spring.grpc.server.address=127.0.0.1 \
  --teams.roles=all --teams.outbox.enabled=true --teams.mailbox.debounce-ms=0 \
  --teams.mcp.server-url="http://127.0.0.1:$TEAMS_HTTP_PORT/mcp" \
  --management.otlp.metrics.export.enabled=false \
  --spring.security.oauth2.resourceserver.jwt.issuer-uri="$ISSUER" \
  --spring.security.oauth2.resourceserver.jwt.audiences=cimi-teams >"$STATE/logs/java.log" 2>&1 &
controller=$!
wait_ready "$controller" java curl -fsS --max-time 2 "http://127.0.0.1:$TEAMS_HTTP_PORT/actuator/health"
if [[ "$MODE" != restore ]]; then node "$bundle/accounts.mjs" bootstrap; fi
node "$bundle/gateway.mjs" >"$STATE/logs/gateway.log" 2>&1 &
gateway=$!
wait_ready "$gateway" gateway curl --cacert "$STATE/cert.pem" -fsS --max-time 2 "$ISSUER/"
node "$bundle/worker/dist/main.js" >"$STATE/logs/worker.log" 2>&1 &
worker=$!
wait_ready "$worker" worker grep -Fq '"worker.ready"' "$STATE/logs/worker.log"
echo "$revision" > "$STATE/revision"
echo "$revision" > "$STATE/ready"
echo "Ready $ISSUER · $revision"
while kill -0 "$worker" && kill -0 "$gateway" && kill -0 "$controller"; do sleep 2; done
exit 1
