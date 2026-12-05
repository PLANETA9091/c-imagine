#!/usr/bin/env bash
# 14-e332/e335 THE CLIENT BAKE PROBE: build the javaagent jar (javac + ASM,
# the probe rides the ours client's launch line as -javaagent). The probe
# compiles against the CLIENT JAR directly (the 26.3 client is
# unobfuscated — the direct ModelDebugName/QuadCollection API replaces the
# e334's reflection, which died on the PRIVATE ModelDiscovery$ModelWrapper
# class).
# Usage: build-bake-probe.sh <clientJar> [outJar]
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SRC="$ROOT/f2v/bake-probe"
CLIENT_JAR="${1:?usage: build-bake-probe.sh <clientJar> [outJar]}"
OUT_JAR="${2:-$ROOT/f2v/bake-probe/bake-probe.jar}"
ASM_CP="${ASM_CP:-}"
if [ -z "$ASM_CP" ]; then
  ASM_CP="$(find /tmp/my-project/artifacts "$A" 2>/dev/null -name 'asm-9*.jar' | head -1):$(find /tmp/my-project/artifacts "$A" 2>/dev/null -name 'asm-tree-9*.jar' | head -1)"
fi
[ -n "$ASM_CP" ] || { echo "ERROR: asm jars not found (set ASM_CP)"; exit 2; }
[ -f "$CLIENT_JAR" ] || { echo "ERROR: client jar missing: $CLIENT_JAR"; exit 2; }
BUILD="$(mktemp -d)"
trap 'rm -rf "$BUILD"' EXIT
javac --release 25 -nowarn -cp "$ASM_CP:$CLIENT_JAR" -d "$BUILD" \
    "$SRC/BakeProbeAgent.java" "$SRC/BakeProbe.java"
cat > "$BUILD/MANIFEST.MF" <<EOF
Premain-Class: net.cim.probe.BakeProbeAgent
Can-Retransform-Classes: true
EOF
# the asm classes ship INSIDE the agent jar (a shaded copy — the client's
# classpath must not see a second asm)
while IFS= read -r jarfile; do
  [ -n "$jarfile" ] && unzip -q -o "$jarfile" -d "$BUILD" 'org/objectweb/asm/*' || true
done < <(echo "$ASM_CP" | tr ':' '\n')
jar --create --file "$OUT_JAR" --manifest "$BUILD/MANIFEST.MF" -C "$BUILD" .
echo "bake-probe agent: $OUT_JAR ($(wc -c < "$OUT_JAR") bytes)"
