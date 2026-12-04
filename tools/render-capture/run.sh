#!/usr/bin/env bash
# Compile and run the render-capture harness: a standalone JVM, no server, no window, no GL.
#
# Inputs (nothing is downloaded or hardcoded):
#   MC_CP          colon-separated classpath. First the NeoForge 21.1.x merged jar (Mojang names,
#                  client and server classes), then its libraries, Guava >= 31 and LWJGL 3.3.x.
#   LWJGL_NATIVES  directory with unpacked lwjgl-*-natives-linux jars (needed by RenderSystem).
#   MOD_JAR        poc only: a 1.21.1 NeoForge mod jar that contains the model class.
# Optional: CAPTURE_OUT (build output dir, default tools/render-capture/build).
#
# Usage:
#   run.sh test                      unit tests for the capture consumer
#   run.sh poc [modelClass] [texture]   capture a model's ModelPart geometry, print quads and costs
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
mode=${1:-test}
shift || true
: "${MC_CP:?set MC_CP to the NeoForge merged jar plus libraries, see README.md}"
out=${CAPTURE_OUT:-$here/build}
cp_all="$MC_CP${MOD_JAR:+:$MOD_JAR}"
rm -rf "$out"
mkdir -p "$out"
javac -d "$out/main" --release 21 -cp "$cp_all" $(find "$here/src" -name '*.java')
case "$mode" in
  test)
    javac -d "$out/test" --release 21 -cp "$out/main:$cp_all" $(find "$here/test" -name '*.java')
    java -cp "$out/test:$out/main:$cp_all" dev.cim.rendercapture.CaptureVertexConsumerTest
    ;;
  poc)
    : "${LWJGL_NATIVES:?set LWJGL_NATIVES to the unpacked natives dir, see README.md}"
    : "${MOD_JAR:?set MOD_JAR to a 1.21.1 mod jar that has the model class, see README.md}"
    java -Djava.awt.headless=true -Dorg.lwjgl.librarypath="$LWJGL_NATIVES" \
      -cp "$out/main:$cp_all" dev.cim.rendercapture.CapturePoc "$@"
    ;;
  *)
    echo "usage: run.sh test|poc" >&2
    exit 2
    ;;
esac
