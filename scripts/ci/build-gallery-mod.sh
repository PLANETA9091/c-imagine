#!/usr/bin/env bash
# Retry Maven rate limits, never compilation errors. Preserve Gradle's status.
set -eu
log=$(mktemp)
trap 'rm -f "$log"' EXIT
for delay in 10 30 0; do
  if gradle build --no-daemon -p "$1" >"$log" 2>&1; then
    cat "$log"
    exit 0
  else
    rc=$?
  fi
  cat "$log" >&2
  if [ "$delay" -eq 0 ] || ! grep -Fq 'Received status code 429' "$log"; then
    exit "$rc"
  fi
  echo "Dependency service rate-limited the $1 build; retrying in ${delay}s" >&2
  sleep "$delay"
done
