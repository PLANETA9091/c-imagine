#!/usr/bin/env bash
# Start a vanilla 26.3 client on a private Xvfb display with the cimtest resource pack enabled.
# usage: run-client.sh DISPLAY_NUM GAME_DIR [WORLD_FOLDER]
#   DISPLAY_NUM  X display number for a private Xvfb (e.g. 94). Never the real screen.
#   GAME_DIR     private game directory (created). Pack is copied into GAME_DIR/resourcepacks/cimtest.
#   WORLD_FOLDER optional singleplayer world folder under GAME_DIR/saves (quick play).
# Writes GAME_DIR/xvfb.pid and GAME_DIR/launcher.pid (the java PID under systemd-run --scope).
# The world must already exist for WORLD_FOLDER. Create it in the client GUI first:
# the dedicated server jar was deliberately not used for world generation.
set -euo pipefail

N=${1:?display number}
GAME=${2:?game dir}
WORLD=${3:-}

HERE=$(cd "$(dirname "$0")" && pwd)
CLIENT_JAR=$HOME/hud-work/client263/client.jar
VERSION_JSON=$HOME/.local/share/horizon-launcher/linked-minecraft/versions/26.3/26.3.json
LIBS=$HOME/.local/share/ModrinthApp/meta/libraries
ASSETS=$HOME/.local/share/ModrinthApp/meta/assets
RUN=$GAME/xdg-runtime

mkdir -p "$GAME/natives" "$GAME/resourcepacks" "$RUN"
chmod 700 "$RUN"
rm -rf "$GAME/resourcepacks/cimtest"
# PACK_SRC selects the pack (default: production pack/; test: negctl-pack/).
cp -r "${PACK_SRC:-$HERE/pack}" "$GAME/resourcepacks/cimtest"

if [ ! -f "$GAME/options.txt" ]; then
  cat > "$GAME/options.txt" <<'EOF'
onboardAccessibility:false
pauseOnLostFocus:false
skipMultiplayerWarning:true
fullscreen:false
resourcePacks:["file/cimtest"]
EOF
fi

if ! kill -0 "$(cat "$GAME/xvfb.pid" 2>/dev/null)" 2>/dev/null; then
  nice -n 19 Xvfb ":$N" -screen 0 1280x720x24 +extension GLX -noreset -nolisten tcp \
    >"$GAME/xvfb.log" 2>&1 </dev/null &
  echo $! > "$GAME/xvfb.pid"
  sleep 2
fi

mapfile -d '' ARGS < <(python3 -I "$HERE/launch_args.py" "$VERSION_JSON" "$LIBS" "$CLIENT_JAR" \
  "$GAME" "$ASSETS" "$GAME/natives" "$WORLD")

# systemd-run talks to the user manager over the session bus, so it runs with the
# real environment; only the client itself gets the private display and runtime dir.
systemd-run --user --scope -q -p MemoryMax=4G -- \
  nice -n 19 env -i HOME="$HOME" PATH="$PATH" LANG=C.UTF-8 \
  DISPLAY=":$N" XDG_RUNTIME_DIR="$RUN" SDL_VIDEODRIVER=x11 \
  /usr/bin/java "${ARGS[@]}" >"$GAME/client.out" 2>&1 &
echo $! > "$GAME/launcher.pid"

echo "xvfb.pid=$(cat "$GAME/xvfb.pid") launcher.pid=$(cat "$GAME/launcher.pid") display=:$N game=$GAME"
