#!/usr/bin/env bash
# Compile and run the render-capture harness: a standalone JVM, no server, no window, no GL.
#
# Inputs (nothing is downloaded or hardcoded):
#   MC_CP          colon-separated classpath. First the NeoForge 21.1.x merged jar (Mojang names,
#                  client and server classes), then its libraries, Guava >= 31 and LWJGL 3.3.x.
#   LWJGL_NATIVES  directory with unpacked lwjgl-*-natives-linux jars (needed by RenderSystem).
#   MOD_JAR        poc only: a 1.21.1 NeoForge mod jar that contains the model class.
#                  pose, pose-bench, guard-selftest: the Ecologics 2.3.3 jar (required).
# Optional: CAPTURE_OUT (build output dir, default tools/render-capture/build).
#
# Usage:
#   run.sh test                         unit tests for the capture consumer
#   run.sh poc [modelClass] [texture]   capture a model's ModelPart geometry, print quads and costs
#   run.sh pose                         stage 2: run the real SquirrelModel.setupAnim for the cases in
#                                       oracle/cases.tsv, check the poses against the hand-derived
#                                       oracle (oracle/squirrel_setupanim_oracle.py), check the
#                                       display transforms against vanilla matrices, and enforce the
#                                       client-class guard. Needs MOD_JAR. LWJGL_NATIVES not needed.
#   run.sh pose-bench [runs]            stage 2 benchmark: setupAnim and pose extraction per instance,
#                                       one JVM per run (default 3), guard on every run.
#   run.sh guard-selftest               proves the guard fails when a forbidden class is loaded.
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

# Stage 2 sources (src-pose) need the Ecologics jar and run on Java 21, the NeoForge target.
JDK21=${JDK21:-/usr/lib/jvm/java-21-openjdk}
pose_compile() {
  : "${MOD_JAR:?set MOD_JAR to the Ecologics 2.3.3 jar, see README.md}"
  [ -x "$JDK21/bin/javac" ] || { echo "Java 21 not found at $JDK21 (set JDK21)" >&2; exit 2; }
  mkdir -p "$out/pose"
  "$JDK21/bin/javac" -d "$out/pose" --release 21 -sourcepath "" -implicit:none -nowarn \
    -cp "$out/main:$cp_all" $(find "$here/src-pose" -name '*.java')
}

# Client-class guard: fails if a GL, window or Minecraft-client class loads. Reads a -Xlog:class+load log.
guard_check() {
  local log=$1 hits
  hits=$(grep -E '\] (org\.lwjgl[^ ]*|com\.mojang\.blaze3d\.systems\.[^ ]*|com\.mojang\.blaze3d\.platform\.[^ ]*|net\.minecraft\.client\.Minecraft) source:' "$log" || true)
  if [ -n "$hits" ]; then
    echo "GUARD FAIL: forbidden classes loaded (org.lwjgl, blaze3d systems/platform, or Minecraft client):" >&2
    echo "$hits" | head -20 >&2
    return 1
  fi
  echo "guard: no org.lwjgl, blaze3d.systems (incl. RenderSystem), blaze3d.platform or Minecraft class loaded ($(grep -c ' source: ' "$log") class loads logged)"
}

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
  pose)
    pose_compile
    res=${POSE_OUT:-$out/pose-out}
    rm -rf "$res"; mkdir -p "$res"
    cases="$here/oracle/cases.tsv"
    # Harness case spec: name:limbSwing:harnessLimbSwingAmount:ageInTicks:netHeadYaw:headPitch:baby
    specs=()
    while IFS=$'\t' read -r name L A T Y P baby hA expect; do
      [ "$name" = name ] && continue
      specs+=("$name:$L:$hA:$T:$Y:$P:$baby")
    done < "$cases"
    # No -Dorg.lwjgl.librarypath: the pose path must not need the natives at all.
    "$JDK21/bin/java" -Djava.awt.headless=true -Xlog:class+load:file="$res/classload.log:uptime" \
      -Xlog:class+init=info:file="$res/classinit.log:uptime" \
      -cp "$out/pose:$out/main:$cp_all" dev.cim.rendercapture.SquirrelPoseCheck "$res" "${specs[@]}" | tee "$res/check.txt"
    guard_check "$res/classload.log"
    grep -E '\] (net\.minecraft\.client|samebutdifferent\.ecologics\.client|com\.mojang\.blaze3d)[^ ]* source:' "$res/classload.log" \
      | sed -E 's/^\[[^]]*\] //; s/ source:.*//' | grep -v 'Lambda' | sort -u > "$res/client-classes-loaded.txt"
    grep -oE "Initializing '[^']+'" "$res/classinit.log" | sed -E "s/Initializing '//; s/'$//; s#/#.#g" \
      | grep -E '^(net\.minecraft\.client|samebutdifferent\.ecologics\.client|com\.mojang\.blaze3d)' | grep -v 'Lambda' | sort -u > "$res/client-classes-initialized.txt" || true
    echo "client classes loaded: $(wc -l < "$res/client-classes-loaded.txt") (list in $res/client-classes-loaded.txt); initialized: $(wc -l < "$res/client-classes-initialized.txt") (list in $res/client-classes-initialized.txt)"
    python3 -I "$here/oracle/squirrel_setupanim_oracle.py" "$res" "$cases" --exact-cos | tee "$res/oracle.txt"
    echo "results in $res"
    ;;
  pose-bench)
    pose_compile
    runs=${1:-3}
    res=${POSE_OUT:-$out/pose-out}
    mkdir -p "$res"
    for r in $(seq 1 "$runs"); do
      "$JDK21/bin/java" -Djava.awt.headless=true -Xlog:class+load:file="$res/bench-classload-$r.log:uptime" \
        -cp "$out/pose:$out/main:$cp_all" dev.cim.rendercapture.SquirrelPoseBench "$res/bench-run$r.txt" | tee "$res/bench-stdout-$r.txt"
      guard_check "$res/bench-classload-$r.log"
    done
    ;;
  guard-selftest)
    pose_compile
    res="$out/guard-selftest"
    rm -rf "$res"; mkdir -p "$res"
    "$JDK21/bin/java" -Djava.awt.headless=true -Dstage2.forceLoad=com.mojang.blaze3d.systems.RenderSystem \
      -Xlog:class+load:file="$res/classload.log:uptime" \
      -cp "$out/pose:$out/main:$cp_all" dev.cim.rendercapture.SquirrelPoseCheck "$res" A:0.5:0.7:12.3:20.0:-10.0:0 > /dev/null
    if guard_check "$res/classload.log" 2>/dev/null; then
      echo "GUARD SELF-TEST FAIL: guard did not fire on a forced RenderSystem load" >&2
      exit 1
    fi
    echo "guard self-test: forced RenderSystem load was rejected, as required"
    ;;
  *)
    echo "usage: run.sh test|poc|pose|pose-bench|guard-selftest" >&2
    exit 2
    ;;
esac
