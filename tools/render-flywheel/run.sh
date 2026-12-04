#!/usr/bin/env bash
# Stage 4 harness: one Create shaft visual through a recording VisualizationContext. No window, no GL.
#
# Inputs (paths are environment, nothing is downloaded):
#   MC_CP        NeoForge 21.1.x merged jar and libraries (see tools/render-capture/README.md). LWJGL jars
#                are removed from it here, so any LWJGL class load fails with NoClassDefFoundError.
#   CREATE_JAR   Create 6.0.10 mod jar (Flywheel, Ponder and Registrate are jar-in-jar, see FLYWHEEL_DIR).
#   FLYWHEEL_DIR directory with the nested jars: flywheel-neoforge-1.21.1-1.0.6.jar,
#                ponder-neoforge-1.0.82+mc1.21.1.jar, Registrate-MC1.21-1.3.0+67.jar.
#   JAVA_HOME    optional. Defaults to a JDK 21 (NeoForge 21.1 target).
# Usage:
#   run.sh check        oracle, recording and guard checks (exit 1 on failure)
#   run.sh bench        benchmarks (see Bench.java)
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
mode=${1:-check}
shift || true
: "${MC_CP:?set MC_CP to the NeoForge merged jar plus libraries}"
: "${CREATE_JAR:?set CREATE_JAR to the Create 6.0.10 jar}"
: "${FLYWHEEL_DIR:?set FLYWHEEL_DIR to the extracted nested jars}"
jh=${JAVA_HOME:-/usr/lib/jvm/java-21-openjdk}
out=${HARNESS_OUT:-$here/build}
nolwjgl=$(tr ':' '\n' <<<"$MC_CP" | grep -v 'org/lwjgl' | paste -sd: -)
cp_all="$nolwjgl:$CREATE_JAR:$FLYWHEEL_DIR/flywheel-neoforge-1.21.1-1.0.6.jar:$FLYWHEEL_DIR/ponder-neoforge-1.0.82+mc1.21.1.jar:$FLYWHEEL_DIR/Registrate-MC1.21-1.3.0+67.jar"
rm -rf "$out"
mkdir -p "$out"
"$jh/bin/javac" -d "$out/main" --release 21 -proc:none -implicit:none -sourcepath "$here/src" -cp "$cp_all" $(find "$here/src" -name '*.java')
case "$mode" in
  check)
    "$jh/bin/java" --add-opens java.base/java.lang=ALL-UNNAMED \
      -Xlog:class+load:file="$out/classload.txt":uptime \
      -cp "$out/main:$cp_all" dev.cim.renderflywheel.Check "$@"
    rc=$?
    ;;
  bench)
    "$jh/bin/java" --add-opens java.base/java.lang=ALL-UNNAMED \
      -Xlog:class+load:file="$out/classload-bench.txt":uptime \
      -cp "$out/main:$cp_all" dev.cim.renderflywheel.Bench "$@"
    rc=$?
    ;;
  *)
    echo "usage: run.sh check|bench" >&2
    exit 2
    ;;
esac
# GL guard on the class-load log: fail if any GL or LWJGL class was defined.
log=$out/classload.txt
[ "$mode" = bench ] && log=$out/classload-bench.txt
if grep -E 'org\.lwjgl|blaze3d\.systems\.RenderSystem|blaze3d\.platform\.(GlStateManager|Window)|GLFW' "$log" >"$out/gl-guard-hits.txt"; then
  echo "GUARD FAIL: GL or LWJGL classes loaded (see $out/gl-guard-hits.txt)" >&2
  rc=1
else
  echo "GUARD PASS: no org.lwjgl, RenderSystem, GlStateManager, Window or GLFW class in $log"
fi
if grep -q 'net\.minecraft\.core\.MappedRegistry source' "$log"; then echo "GUARD POSITIVE CONTROL: class-load log records loaded classes (MappedRegistry present)"; else echo "GUARD POSITIVE CONTROL FAIL: MappedRegistry missing from class-load log" >&2; rc=1; fi
echo "loaded-class counts by root package (class-load log):"
for pfx in com.simibubi.create dev.engine_room.flywheel com.simibubi.create.foundation net.createmod.catnip net.minecraft.client com.mojang.blaze3d org.lwjgl; do
  printf '  %-28s %s\n' "$pfx" "$(grep ' source: ' "$log" | sed -E 's/^\[[^]]*\] ([^ ]+) source: .*/\1/' | grep -c "^$pfx\.")"
done
echo "class-load summary (top packages, all loaded classes):"
grep ' source: ' "$log" | sed -E 's/^\[[^]]*\] ([^ ]+) source: .*/\1/' | awk -F. '{print $1"."$2"."$3}' | sort | uniq -c | sort -rn | head -25 || true
exit $rc
