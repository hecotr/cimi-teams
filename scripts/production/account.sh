#!/usr/bin/env bash
source "$(dirname "$0")/environment.sh" "${1:-production}"
case "${2:-}" in add|rotate) ;; *) echo 'Usage: account.sh production add|rotate username [display-name]' >&2; exit 2;; esac
bundle="$ROOT/.trellis/.runtime/teams-releases/$(cat "$STATE/revision")"
node "$bundle/accounts.mjs" "$2" "${3:?Username required}" "${4:-}"
