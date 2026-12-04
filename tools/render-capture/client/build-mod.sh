#!/usr/bin/env bash
# Builds the capture client mod (javac + jar; no Gradle: the runtime is Mojang-named, so plain javac against the
# NeoForge 21.1.265 client jars and the mods is enough). Output: $OUT/capture-mod/cimcapture-0.1.0.jar
set -eu
HERE=$(cd "$(dirname "$0")" && pwd)
REPO=$(cd "$HERE/../../.." && pwd)
CIM_WORK=${CIM_WORK:-/run/media/btw/cim-extra/work}
TRUTH=${TRUTH:-/home/btw/hud-work/truth}
WORK=${WORK:-$CIM_WORK/capture-client}
B=$WORK/mod-build
rm -rf "$B"; mkdir -p "$B/classes" "$WORK/nested"
SRG=$TRUTH/nfc/libraries/net/minecraft/client/1.21.1-20240808.144430/client-1.21.1-20240808.144430-srg.jar
NF=$TRUTH/nfc/libraries/net/neoforged/neoforge/21.1.265
# Compile classpath: the launch-line jars, the Mojang-named game jars, every mod jar, and Create's nested jars.
{
  tr ' :' '\n\n' < "$TRUTH/client/launch.txt" | grep '^/.*\.jar$'
  echo "$SRG"; echo "$NF/neoforge-21.1.265-client.jar"; echo "$NF/neoforge-21.1.265-universal.jar"
  for j in "$CIM_WORK"/local-server/mods/*.jar; do case "$(basename "$j")" in sable-*|create-aeronautics-*|cimlive-*) ;; *) echo "$j";; esac; done
  if [ ! -f "$WORK/nested/.done" ]; then
    unzip -l "$CIM_WORK/local-server/mods/create-1.21.1-6.0.10.jar" | awk '{print $4}' | grep '^META-INF/jarjar/.*\.jar$' | \
      while read -r e; do unzip -o -q -j "$CIM_WORK/local-server/mods/create-1.21.1-6.0.10.jar" "$e" -d "$WORK/nested"; done
    touch "$WORK/nested/.done"
  fi
  for j in "$WORK"/nested/*.jar; do echo "$j"; done
} | awk '!s[$0]++' | paste -sd: > "$B/cp.txt"
SRC=$REPO/tools/render-capture/src/dev/cim/rendercapture
javac -d "$B/classes" --release 21 -nowarn -cp "$(cat "$B/cp.txt")" \
  "$SRC/CaptureVertexConsumer.java" "$SRC/CaptureBufferSource.java" \
  "$HERE/capture-mod/src/dev/cim/rendercapture/client/CaptureClientMod.java"
cp -r "$HERE/capture-mod/resources/META-INF" "$B/classes/"
jar --create --file "$B/cimcapture-0.1.0.jar" -C "$B/classes" .
echo "built $B/cimcapture-0.1.0.jar"
