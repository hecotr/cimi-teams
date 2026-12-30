#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
umask 077
run="$PWD/.trellis/.runtime/v5-local"
mkdir -p "$run"
chmod 700 "$run"
export TEAMS_WORKER_TOKEN_FILE="$run/worker.jwt"
export TEAMS_KAFKA_BOOTSTRAP=127.0.0.1:19092 TEAMS_GRPC_ADDRESS=127.0.0.1:19090
export CIMI_V5_DATABASE="${CIMI_V5_DATABASE:-cimi_v5}"
if [[ ! "$CIMI_V5_DATABASE" =~ ^cimi_v5(_[a-z0-9_]+)?$ ]]; then
  echo "数据库名应为 cimi_v5 或以 cimi_v5_ 开头的本地测试库" >&2
  exit 2
fi
if [[ -z "${JAVA_HOME:-}" && -x /opt/homebrew/opt/openjdk@17/bin/java ]]; then
  export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
fi
if [[ -z "${JAVA_HOME:-}" && -x /usr/libexec/java_home ]]; then
  JAVA_HOME=$(/usr/libexec/java_home -v 17)
  export JAVA_HOME
fi
if ! "${JAVA_HOME:+$JAVA_HOME/bin/}java" -version 2>&1 | grep -q 'version "17\.'; then
  echo '请将 JAVA_HOME 设为 JDK 17 的目录。' >&2
  exit 2
fi
node --input-type=module <<'JS'
import {createServer} from 'node:net'
import {once} from 'node:events'
if (parseInt(process.versions.node)<22) throw Error('请使用 Node 22 或更新版本')
for(const port of [5186,18080,19090]) {
  const server=createServer()
  server.listen(port,'127.0.0.1')
  try { await once(server,'listening') }
  catch { throw Error('本地端口已占用 ' + port) }
  finally { server.close() }
}
JS
scripts/v5/infra.sh up -d
for dir in worker prototype/cimi-teams-v5; do
  if [[ ! -d "$dir/node_modules" || "$dir/package-lock.json" -nt "$dir/node_modules/.package-lock.json" ]]; then
    npm --prefix "$dir" ci
  fi
done
npm --prefix worker run build
npm --prefix prototype/cimi-teams-v5 run build:local
(cd cimiteam-controller && ./mvnw -B -ntp -pl teams-app -am package -DskipTests) >"$run/build.log" 2>&1 || {
  tail -50 "$run/build.log"
  exit 1
}
for i in {1..45}; do
  if scripts/v5/infra.sh exec -T postgres pg_isready -U cimi -d cimi_teams >/dev/null; then break; fi
  sleep 1
done
if ! scripts/v5/infra.sh exec -T postgres psql -U cimi cimi_teams -Atc "select datname from pg_database where datname='$CIMI_V5_DATABASE'" | grep -qx "$CIMI_V5_DATABASE"; then
  scripts/v5/infra.sh exec -T postgres createdb -U cimi "$CIMI_V5_DATABASE"
fi

stop_apps() {
  trap - EXIT INT TERM
  for child in "${worker_pid:-}" "${java_pid:-}" "${gateway_pid:-}"; do
    if [[ -n "$child" ]]; then
      kill -TERM "$child" 2>/dev/null || true
      wait "$child" || true
    fi
  done
  rm -f "$TEAMS_WORKER_TOKEN_FILE"
}
trap stop_apps EXIT
trap 'exit 0' INT TERM
node scripts/v5/local-gateway.mjs >"$run/gateway.log" 2>&1 &
gateway_pid=$!
scripts/v5/java.sh >"$run/java.log" 2>&1 &
java_pid=$!
ready() {
  local child="$1" log="$2"
  shift 2
  for i in {1..100}; do
    kill -0 "$child" 2>/dev/null || break
    if "$@" >/dev/null 2>&1; then return; fi
    sleep 1
  done
  tail -40 "$run/$log.log"
  echo "$log 启动未完成。日志保存在 $run" >&2
  return 1
}
ready "$gateway_pid" gateway curl -fsS --max-time 2 http://127.0.0.1:5186/local/jwks
ready "$java_pid" java curl -fsS --max-time 2 http://127.0.0.1:18080/actuator/health
scripts/v5/infra.sh exec -T postgres psql -U cimi "$CIMI_V5_DATABASE" -v ON_ERROR_STOP=1 < scripts/v5/fixtures.sql
node worker/dist/main.js >"$run/worker.log" 2>&1 &
worker_pid=$!
ready "$worker_pid" worker grep -Fq '"worker.ready"' "$run/worker.log"
curl -fsS http://127.0.0.1:5186/api/v1/me >/dev/null
printf 'Cimi Teams 已就绪  http://127.0.0.1:5186/\n日志目录 %s\n按 Ctrl+C 退出，数据卷保留。\n' "$run"
while kill -0 "$worker_pid" && kill -0 "$java_pid" && kill -0 "$gateway_pid"; do sleep 2; done
echo "服务意外退出，请查看 $run 中的日志。" >&2
exit 1
