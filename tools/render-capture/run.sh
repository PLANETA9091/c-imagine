#!/usr/bin/env bash
# Compile and run the render-capture harness: a standalone JVM, no server, no window, no GL context.
#
# Inputs (nothing is downloaded or hardcoded):
#   MC_CP          colon-separated classpath. First the NeoForge 21.1.x merged jar (Mojang names, client and
#                  server classes), then its libraries, Guava >= 31, LWJGL 3.3.x and the Mixin-free NeoForge set.
#   LWJGL_NATIVES  directory with the unpacked liblwjgl*.so files (RenderSystem loads liblwjgl.so in its static init).
#   BAKE_JARS      bake/ber modes: colon-separated jars, first the vanilla client resources jar, then mod jars
#                  (Create and its nested jars, BOP). Nested jars (META-INF/jarjar) must be extracted and listed.
#   MOD_JAR        poc mode: a 1.21.1 mod jar that contains the model class.
# Optional: CAPTURE_OUT (build output dir, default tools/render-capture/build).
#
# Modes:
#   test                              CaptureVertexConsumer unit tests, then the box-oracle test (boots the vanilla classes)
#   poc <modelClass> <textureId>      capture a ModelPart; the texture id is supplied, not derived
#   bake [blockId...]                 headless block-model bake, quad counts per block state (needs BAKE_JARS)
#   bake-test                         bake checks (counts, ranges, PartialModel binding; needs BAKE_JARS)
#   ber                               one Create kinetic BlockEntityRenderer.render() into the capture source (needs BAKE_JARS)
#   ber-test                          the BER capture equals the baked quads of the same state (needs BAKE_JARS)
#
# Guard: every mode that boots the client classes records the JVM class-load log, and the run fails if any
# org.lwjgl.opengl class was loaded. RenderSystem is loaded by RenderType (static init), so it is reported, not
# rejected.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
mode=${1:-test}
shift || true
: "${MC_CP:?set MC_CP to the NeoForge merged jar plus libraries, see README.md}"
out=${CAPTURE_OUT:-$here/build}
cp_all="$MC_CP${MOD_JAR:+:$MOD_JAR}"
rm -rf "$out"
mkdir -p "$out"
javac -d "$out/main" --release 21 -implicit:none -sourcepath "$here/src" -cp "$cp_all" $(find "$here/src" -name '*.java')
# Overlay (replaces Mixin-only placeholders) and service providers (Catnip client hooks) go first on the classpath.
mkdir -p "$out/overlay"
javac -d "$out/overlay" --release 21 -cp "$cp_all" $(find "$here/overlay" -name '*.java')
run_cp="$out/overlay:$out/main:$here/headless-services:$cp_all"
run_java() {
  local log="$out/classload-$mode.log"
  java -Djava.awt.headless=true --enable-native-access=ALL-UNNAMED \
    -Dorg.lwjgl.librarypath="${LWJGL_NATIVES:?set LWJGL_NATIVES, see README.md}" \
    -Xlog:class+load:file="$log":uptime \
    -cp "${EXTRA_CP:+$EXTRA_CP:}$run_cp" "$@"
  local status=$?
  if grep -q 'org.lwjgl.opengl' "$log"; then
    echo "GUARD FAILED: org.lwjgl.opengl class loaded during $mode (see $log)" >&2
    grep 'org.lwjgl.opengl' "$log" | head -5 >&2
    exit 1
  fi
  echo "GUARD ok: no org.lwjgl.opengl class loaded; RenderSystem loaded: $(grep -c 'com.mojang.blaze3d.systems.RenderSystem ' "$log" || true)" >&2
  return $status
}
case "$mode" in
  test)
    javac -d "$out/test" --release 21 -cp "$out/main:$cp_all" $(find "$here/test" -name '*.java')
    java -cp "$out/test:$out/main:$cp_all" dev.cim.rendercapture.CaptureVertexConsumerTest
    EXTRA_CP="$out/test" run_java dev.cim.rendercapture.CubeOracleTest
    ;;
  poc)
    : "${MOD_JAR:?set MOD_JAR to a 1.21.1 mod jar that has the model class, see README.md}"
    if [ "$#" -lt 2 ]; then
      echo "usage: run.sh poc <modelClass> <textureId>" >&2
      exit 2
    fi
    run_java dev.cim.rendercapture.CapturePoc "$@"
    ;;
  bake)
    : "${BAKE_JARS:?set BAKE_JARS, see README.md}"
    run_java dev.cim.rendercapture.BlockBakeProbe "$@"
    ;;
  bake-test|ber|ber-test)
    : "${BAKE_JARS:?set BAKE_JARS, see README.md}"
    mkdir -p "$out/test"
    javac -d "$out/test" --release 21 -cp "$run_cp" $(find "$here/test" -name '*.java')
    case "$mode" in
      bake-test) EXTRA_CP="$out/test" run_java dev.cim.rendercapture.BakeTest ;;
      ber) run_java dev.cim.rendercapture.BerCaptureProbe ;;
      ber-test) EXTRA_CP="$out/test" run_java dev.cim.rendercapture.BerTest ;;
    esac
    ;;
  *)
    echo "usage: run.sh test|poc|bake|bake-test|ber|ber-test" >&2
    exit 2
    ;;
esac
