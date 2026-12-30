# Sourced by the launcher and the maintenance commands.
set -euo pipefail
umask 077
cd "$(dirname "${BASH_SOURCE[0]}")/../.."
export ROOT="$PWD"
export MODE="${1:-production}"
case "$MODE" in
  production) prefix=3; export PORT=5443 ;;
  acceptance) prefix=4; export PORT=5444 ;;
  restore) prefix=5; export PORT=5445 ;;
  *) echo 'Expected production, acceptance or restore' >&2; exit 2 ;;
esac
export STATE="$ROOT/.trellis/.runtime/teams-$MODE"
mkdir -p "$STATE/files" "$STATE/logs"
chmod 700 "$STATE"
export PGPORT="${prefix}5432" TEAMS_REDIS_PORT="${prefix}6379" BROKER_PORT="${prefix}9092"
export TEAMS_HTTP_PORT="${prefix}8080" TEAMS_GRPC_PORT="${prefix}9090" KEY_PORT="${prefix}8081"
export TEAMS_DB_USERNAME=teams TEAMS_REDIS_HOST=127.0.0.1
export TEAMS_DB_URL="jdbc:postgresql://127.0.0.1:$PGPORT/teams"
export TEAMS_KAFKA_BOOTSTRAP="127.0.0.1:$BROKER_PORT"
export TEAMS_GRPC_ADDRESS="127.0.0.1:$TEAMS_GRPC_PORT" TEAMS_WORKER_DRIVER=teams
export TEAMS_WORKSPACE_STORAGE_DIR="$STATE/files" TEAMS_WORKER_TOKEN_FILE="$STATE/worker.jwt"
export TEAMS_JWK_SET_URI="http://127.0.0.1:$KEY_PORT/keys"
export ISSUER="https://127.0.0.1:$PORT"
if [[ -x /opt/homebrew/opt/openssl/bin/openssl ]]; then PATH=/opt/homebrew/opt/openssl/bin:$PATH; fi
if [[ ! -f "$STATE/secrets.env" ]]; then
  for key in DB_ADMIN_PASSWORD TEAMS_DB_PASSWORD SPRING_DATA_REDIS_PASSWORD; do
    printf '%s=%s\n' "$key" "$(openssl rand -hex 32)"
  done >"$STATE/keys.$$"
  ln "$STATE/keys.$$" "$STATE/secrets.env"
  rm "$STATE/keys.$$"
fi
set -a
source "$STATE/secrets.env"
set +a
if [[ ! -f "$STATE/cert.pem" ]]; then
  openssl req -x509 -nodes -newkey rsa:3072 -keyout "$STATE/key.pem" -out "$STATE/cert.pem" \
    -days 365 -subj "/CN=Cimi Teams $MODE" -addext 'subjectAltName=IP:127.0.0.1,DNS:localhost' 2>"$STATE/logs/cert.log"
fi
if [[ -z "${JAVA_HOME:-}" && -x /opt/homebrew/opt/openjdk@17/bin/java ]]; then
  export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
fi
compose_project="cimi-teams-$MODE"
if [[ "$MODE" == restore && -f "$STATE/volume-id" ]]; then
  volume_id=$(cat "$STATE/volume-id")
  [[ "$volume_id" =~ ^[0-9a-f]{12}$ ]] || { echo 'Invalid restore volume identifier' >&2; exit 1; }
  compose_project="$compose_project-$volume_id"
fi
compose() { docker compose --project-name "$compose_project" -f "$ROOT/scripts/production/compose.yaml" "$@"; }
