#!/usr/bin/env bash
# Boots the REAL NeoForge 21.1.265 client (MC 1.21.1, launchTarget forgeclient, BootstrapLauncher) under a
# private Xvfb with Mesa llvmpipe. No window on any real display; WAYLAND_DISPLAY unset.
# The launch line is the truth client's launch.txt with only these changes: username, gameDir, natives,
# no quick-join. Optional capture mod: CAPTURE_JAR (linked into the private mods dir).
# Usage: run-client.sh            (env: CIM_WORK, DISP, RUN, OUT, CATALOG, CATALOG_BUDGET_MS, CAPTURE_JAR, MEM_MAX, TIMEOUT_S,
#                                  MODS_SRC (mod set, default $CIM_WORK/local-server/mods), MOD_EXCLUDE, JAVA_BIN (default java))
set -eu
CIM_WORK=${CIM_WORK:-/run/media/btw/cim-extra/work}
TRUTH=${TRUTH:-/home/btw/hud-work/truth/client}
DISP=${DISP:-:97}
RUN=${RUN:-$CIM_WORK/capture-client/run}
MODS_SRC=${MODS_SRC:-$CIM_WORK/local-server/mods}
JAVA_BIN=${JAVA_BIN:-java}
OUT=${OUT:-$CIM_WORK/capture-client/out}
CATALOG=${CATALOG:-$CIM_WORK/capture-client/catalog}
CATALOG_BUDGET_MS=${CATALOG_BUDGET_MS:-480000}
MEM_MAX=${MEM_MAX:-4G}
TIMEOUT_S=${TIMEOUT_S:-420}
mkdir -p "$RUN/mods" "$RUN/logs" "$RUN/xdg" "$RUN/tmp" "$OUT"; chmod 700 "$RUN/xdg"
[ -f "$TRUTH/launch.txt" ] || { echo "missing $TRUTH/launch.txt"; exit 1; }
# Flywheel backend (client config): FLYWHEEL_BACKEND=off forces the non-Flywheel path (Create BER emits geometry);
# unset keeps the config default (DEFAULT, Flywheel instancing on), where Create's BER is a no-op.
FWCFG=$RUN/config/flywheel-client.toml
if [ -n "${FLYWHEEL_BACKEND:-}" ]; then
  mkdir -p "$RUN/config"
  if [ -f "$FWCFG" ]; then sed -i -e 's/^backend = .*/backend = "'"$FLYWHEEL_BACKEND"'"/' "$FWCFG"; else printf 'backend = "%s"\n' "$FLYWHEEL_BACKEND" > "$FWCFG"; fi
fi
# Private Xvfb on $DISP (pid file in RUN; started only if not running)
if [ -f "$RUN/xvfb.pid" ] && kill -0 "$(cat "$RUN/xvfb.pid")" 2>/dev/null; then echo "xvfb $DISP already running"; else
  ( exec Xvfb "$DISP" -screen 0 1280x720x24 +extension GLX +render -noreset -nolisten tcp ) > "$RUN/logs/xvfb.log" 2>&1 &
  echo $! > "$RUN/xvfb.pid"; sleep 3
fi
# Mods: MODS_SRC minus MOD_EXCLUDE (default: only the c-imagine server layer, cimlive). Sable and Create Aeronautics
# are in the default set; they need Create 6.0.9 (Sable's trains mixin targets CarriageContraptionEntity.control, which
# 6.0.10 changed). Stale links from an earlier set are removed first.
MOD_EXCLUDE=${MOD_EXCLUDE:-'^cimlive-'}
rm -f "$RUN"/mods/*.jar
for j in "$MODS_SRC"/*.jar; do n=$(basename "$j"); if echo "$n" | grep -Eq "$MOD_EXCLUDE"; then continue; else ln -sfn "$j" "$RUN/mods/$n"; fi; done
if [ -n "${CAPTURE_JAR:-}" ]; then ln -sfn "$CAPTURE_JAR" "$RUN/mods/$(basename "$CAPTURE_JAR")"; fi
LINE=$(sed -e 's|^java |'"$JAVA_BIN"' -Xmx2500M -Djava.io.tmpdir='"$RUN"'/tmp -XX:-UsePerfData -Dcim.capture.out='"$OUT"' -Dcim.catalog.out='"$CATALOG"' -Dcim.catalog.budget_ms='"$CATALOG_BUDGET_MS"' |' \
  -e 's/--username cimviewer/--username CimCapture/' \
  -e 's#--gameDir [^ ]*#--gameDir '"$RUN"'#' \
  -e 's#--quickPlayMultiplayer [^ ]*##' \
  -e "s#$TRUTH/natives#$RUN/natives#g" "$TRUTH/launch.txt")
echo "$LINE" > "$RUN/launch-line.txt"
cd "$TRUTH"
T0=$(date +%s%3N)
echo "start_epoch_ms=$T0" > "$OUT/timing.txt"
# foreground run; the capture mod ends the process; TIMEOUT_S is a safety net (SIGTERM to this java only)
set +e
timeout -k 15 "$TIMEOUT_S" systemd-run --user --scope -q -p MemoryMax="$MEM_MAX" nice -n 19 \
  env -u WAYLAND_DISPLAY TMPDIR="$RUN/tmp" DISPLAY="$DISP" XDG_RUNTIME_DIR="$RUN/xdg" __GLX_VENDOR_LIBRARY_NAME=mesa LIBGL_ALWAYS_SOFTWARE=1 GALLIUM_DRIVER=llvmpipe \
  bash -c "$LINE" > "$RUN/logs/client-stdout.log" 2>&1
RC=$?
set -e
echo "exit_code=$RC wall_ms=$(( $(date +%s%3N) - T0 ))" | tee -a "$OUT/timing.txt"
