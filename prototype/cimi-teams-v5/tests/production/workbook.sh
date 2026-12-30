#!/bin/sh
set -eu
: "${1:?Usage: sh workbook.sh REPORT_DIRECTORY}"
runtime="${CODEX_NODE_RUNTIME:-$HOME/.cache/codex-runtimes/codex-primary-runtime/dependencies/node}"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
ln -s "$runtime/node_modules" "$work/node_modules"
cp "$(dirname "$0")/workbook.mjs" "$work/"
"$runtime/bin/node" "$work/workbook.mjs" "$1" "$work"
