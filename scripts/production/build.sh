#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
umask 077
if [[ -z "${JAVA_HOME:-}" && -x /opt/homebrew/opt/openjdk@17/bin/java ]]; then
  export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
fi
releases="$PWD/.trellis/.runtime/teams-releases"
mkdir -p "$releases"
target=$(mktemp -d "$releases/$(date +%Y%m%d-%H%M%S).XXXXXX")
echo "Building $target"
for dir in worker prototype/cimi-teams-v5; do
  if [[ ! -d "$dir/node_modules" || "$dir/package-lock.json" -nt "$dir/node_modules/.package-lock.json" ]]; then
    npm --prefix "$dir" ci --no-audit --no-fund
  fi
done
(cd cimiteam-controller && ./mvnw -B -ntp -pl teams-app -am package -DskipTests)
cp cimiteam-controller/teams-app/target/teams-app-*-exec.jar "$target/teams.jar"
npm --prefix worker run build
mkdir -p "$target/worker" "$target/contracts/events"
cp contracts/events/mailbox-ready.schema.json "$target/contracts/events/"
cp worker/package*.json "$target/worker/"
cp -R worker/dist "$target/worker/"
rm -rf "$target/worker/dist/test"
cp scripts/production/{accounts.mjs,gateway.mjs,login.html,package.json,package-lock.json} "$target/"
for dir in "$target" "$target/worker"; do
  npm --prefix "$dir" ci --omit=dev --no-audit --no-fund
done
CIMI_CONTROL_IDS=1 VITE_CIMI_LIVE=1 VITE_CIMI_SEED=0 npm --prefix prototype/cimi-teams-v5 run build -- --outDir "$target/web"
mv "$target/web/index.html" "$target/index.html"
(cd "$target" && find . -type f -print0 | xargs -0 shasum -a 256 > ../manifest.$$ && mv ../manifest.$$ SHA256SUMS)
basename "$target" > "$releases/latest.$$"
mv "$releases/latest.$$" "$releases/latest"
echo "Ready $target"
