#!/usr/bin/env bash
# Builds the capture client mod (javac + jar; no Gradle: the runtime is Mojang-named, so plain javac against the
# NeoForge 21.1.265 client jars and the mods is enough). Output: $OUT/capture-mod/cimcapture-0.1.0.jar
set -eu
HERE=$(cd "$(dirname "$0")" && pwd)
REPO=$(cd "$HERE/../../.." && pwd)
CIM_WORK=${CIM_WORK:-/run/media/btw/cim-extra/work}
TRUTH=${TRUTH:-/home/btw/hud-work/truth}
WORK=${WORK:-$CIM_WORK/capture-client}
MODS=${MODS_SRC:-$CIM_WORK/local-server/mods}
MOD_EXCLUDE=${MOD_EXCLUDE:-'^cimlive-'}
B=$WORK/mod-build
# Create's nested jars (Flywheel, Ponder, Registrate) come from the Create jar of the same mod set, so the compile
# classpath matches the runtime set (6.0.9 and 6.0.10 bundle different Ponder versions).
CREATE_JAR=$(ls "$MODS"/create-1.21.1-*.jar 2>/dev/null | head -n 1)
[ -n "$CREATE_JAR" ] || { echo "no create-1.21.1-*.jar in $MODS"; exit 1; }
rm -rf "$B" "$WORK/nested"; mkdir -p "$B/classes" "$WORK/nested"
SRG=$TRUTH/nfc/libraries/net/minecraft/client/1.21.1-20240808.144430/client-1.21.1-20240808.144430-srg.jar
NF=$TRUTH/nfc/libraries/net/neoforged/neoforge/21.1.265
# Compile classpath: the launch-line jars, the Mojang-named game jars, every mod jar, and Create's nested jars.
{
  tr ' :' '\n\n' < "$TRUTH/client/launch.txt" | grep '^/.*\.jar$'
  echo "$SRG"; echo "$NF/neoforge-21.1.265-client.jar"; echo "$NF/neoforge-21.1.265-universal.jar"
  for j in "$MODS"/*.jar; do if echo "$(basename "$j")" | grep -Eq "$MOD_EXCLUDE"; then :; else echo "$j"; fi; done
  unzip -l "$CREATE_JAR" | awk '{print $4}' | grep '^META-INF/jarjar/.*\.jar$' | \
    while read -r e; do unzip -o -q -j "$CREATE_JAR" "$e" -d "$WORK/nested"; done
  for j in "$WORK"/nested/*.jar; do echo "$j"; done
} | awk '!s[$0]++' | paste -sd: > "$B/cp.txt"
SRC=$REPO/tools/render-capture/src/dev/cim/rendercapture
javac -d "$B/classes" --release 21 -nowarn -cp "$(cat "$B/cp.txt")" \
  "$SRC/CaptureVertexConsumer.java" "$SRC/CaptureBufferSource.java" \
  $(find "$HERE/capture-mod/src" -name '*.java')
cp -r "$HERE/capture-mod/resources/META-INF" "$B/classes/"
jar --create --file "$B/cimcapture-0.1.0.jar" -C "$B/classes" .
echo "built $B/cimcapture-0.1.0.jar"
