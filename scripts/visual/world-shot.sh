#!/bin/bash
# 15-e30i THE WORLD-VISIBLE SHOT LAW — shot.sh + the loading-overlay guard.
# The #727 class: the walk's first pages shot the Mojang loading overlay
# (the settle law cannot see it — two identical frames, the light poke is a
# no-op on a static overlay), and the whole pages went garbage-red. This
# wrapper verifies the frame carries world content and re-shoots (bounded,
# 5s waits — the overlay's dismissal window measured ~20s after
# SUCCESSFULLY_LOADED) before accepting; after 4 overlay frames it fails
# LOUD — the client's world is not rendering, the shard must not ship
# garbage rows.
OUT=$(realpath -m "$1")
TRIES=0
bash scripts/visual/shot.sh "$OUT"
while [ "$TRIES" -lt 3 ]; do
  if python3 scripts/visual/overlay-check.py "$OUT" --quiet; then
    exit 0
  fi
  TRIES=$((TRIES+1))
  echo "SHOT-OVERLAY: $OUT caught a flat/loading frame (try $TRIES) — wait 5s + re-shoot"
  sleep 5
  bash scripts/visual/shot.sh "$OUT"
done
if python3 scripts/visual/overlay-check.py "$OUT" --quiet; then
  exit 0
fi
python3 scripts/visual/overlay-check.py "$OUT"
echo "WORLD-SHOT: $OUT never left the overlay/flat state after 4 shots — the client's world is not rendering"
exit 1
