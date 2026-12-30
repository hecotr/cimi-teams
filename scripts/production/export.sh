#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
umask 077
export COPYFILE_DISABLE=1
revision=$(cat .trellis/.runtime/teams-production/ready)
[[ "$revision" =~ ^[0-9]{8}-[0-9]{6}\.[a-zA-Z0-9]+$ ]] || exit 2
release=".trellis/.runtime/teams-releases"
(cd "$release/$revision" && shasum -a 256 --quiet -c SHA256SUMS)
output="$PWD/outputs/cimi-teams-$revision"
mkdir -p "$output"
name="Cimi-Teams-$revision"
temp=$(mktemp -d "$PWD/.trellis/.runtime/export.XXXXXX")
trap 'rm -rf -- "$temp"' EXIT
stage="$temp/$name"
# Copy only the built bundle and these operator scripts, never a profile or backup.
mkdir -p "$stage/$release" "$stage/scripts/production" "$temp/extract"
cp -R "$release/$revision" "$stage/$release/"
printf '%s\n' "$revision" > "$stage/$release/latest"
cp scripts/production/{environment,initialize,account,start,run,replica,check,stop,backup,restore,rollout}.sh scripts/production/compose.yaml "$stage/scripts/production/"
cp scripts/production/RUNBOOK.md "$stage/README.md"
(cd "$stage" && find . -type f -print0 | xargs -0 shasum -a 256 > "$temp/PACKAGE.sha256" && mv "$temp/PACKAGE.sha256" .)
archive="$name.tar.gz"
tar -C "$temp" -czf "$temp/$archive" "$name"
tar -C "$temp/extract" -xzf "$temp/$archive"
(
  cd "$temp/extract/$name"
  shasum -a 256 --quiet -c PACKAGE.sha256
  for file in scripts/production/*.sh; do bash -n "$file"; done
  cd "$release/$revision"
  shasum -a 256 --quiet -c SHA256SUMS
  node --check gateway.mjs
  node --check worker/dist/main.js
)
mv "$temp/$archive" "$output/$archive"
(cd "$output" && shasum -a 256 "$archive" > "$archive.sha256" && ls -lh "$archive" && cat "$archive.sha256")
