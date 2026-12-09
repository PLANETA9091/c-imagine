#!/usr/bin/env bash
# Fetch one prior-run truth archive for fluid-face sampling.
set -euo pipefail
echo "Fetching $2 (artifact $1)" >&2
curl -fsSL --retry 3 --connect-timeout 15 --max-time 180 --remove-on-error \
  -H "Authorization: Bearer $GH_TOKEN" \
  "$GITHUB_API_URL/repos/${GITHUB_REPOSITORY}/actions/artifacts/$1/zip" -o "$2"
