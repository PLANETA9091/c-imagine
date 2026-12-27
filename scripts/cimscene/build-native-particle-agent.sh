#!/usr/bin/env bash
# Build the isolated diagnostic javaagent, against ASM in the installed test client.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
LIBS="${1:?ASM library root}"
OUT="${2:?output directory}"
J="${JAVA_HOME:?Java 21 home}/bin"
mkdir -p "$OUT/classes" "$OUT/fat"
ASM="$(find "$LIBS/org/ow2/asm/asm" -name 'asm-*.jar' | sort -V | tail -1)"
TREE="$(find "$LIBS/org/ow2/asm/asm-tree" -name 'asm-tree-*.jar' | sort -V | tail -1)"
test -f "$ASM"; test -f "$TREE"
"$J/javac" --release 21 -cp "$ASM:$TREE" -d "$OUT/classes" "$ROOT"/scripts/cimscene/native-particle-agent/*.java
"$J/jar" cf "$OUT/sink.jar" -C "$OUT/classes" dev/cim/instrument/NativeParticleCapture.class
(cd "$OUT/fat"; "$J/jar" xf "$ASM"; "$J/jar" xf "$TREE"; rm -f module-info.class META-INF/MANIFEST.MF)
mkdir -p "$OUT/fat/dev/cim/instrument"
cp "$OUT/classes/dev/cim/instrument/NativeParticleAgent"*.class "$OUT/fat/dev/cim/instrument/"
printf 'Premain-Class: dev.cim.instrument.NativeParticleAgent\n' > "$OUT/manifest"
"$J/jar" cfm "$OUT/agent.jar" "$OUT/manifest" -C "$OUT/fat" .
