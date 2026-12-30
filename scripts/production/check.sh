#!/usr/bin/env bash
source "$(dirname "$0")/environment.sh" "${1:-production}"
kill -0 "$(cat "$STATE/run.pid")"
test -s "$STATE/ready"
node -e 'const age=Date.now()-Number(require("fs").readFileSync(process.env.STATE+"/heartbeat","utf8")); if(!(age>=0 && age<35000)) process.exit(1)'
openssl x509 -in "$STATE/cert.pem" -checkend 86400 -noout
curl -fsS --max-time 10 --cacert "$STATE/cert.pem" "$ISSUER/" | grep -q 'action="/auth/login"'
test "$(curl -sS --max-time 10 --cacert "$STATE/cert.pem" -o /dev/null -w '%{http_code}' "$ISSUER/api/v1/me")" = 401
curl -fsS --max-time 10 "http://127.0.0.1:$TEAMS_HTTP_PORT/actuator/health" | grep -q '"status":"UP"'
test "$(compose ps --status running -q | wc -l | tr -d ' ')" = 3
for service in postgres redis kafka; do
  test "$(docker inspect --format '{{.State.Health.Status}}' "$(compose ps -q "$service")")" = healthy
done
grep -q '"event":"worker.ready".*"driver":"teams"' "$STATE/logs/worker.log"
echo "Ready $ISSUER · $(cat "$STATE/ready")"
