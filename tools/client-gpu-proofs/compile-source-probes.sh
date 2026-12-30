#!/usr/bin/env bash
# Compile the original-source observation sidecars against the owner's
# authorized local NeoForge 1.21.1 compiler classpath. Never fetch game assets.
set -Eeuo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
: "${JAVA_HOME:?Set JAVA_HOME to JDK 21}"
: "${CIM_SOURCE_CLASSPATH:?Set CIM_SOURCE_CLASSPATH to local original NeoForge 1.21.1 Java classpath}"
out="${1:?Output directory}"
mkdir -p "$out"; out="$(cd "$out" && pwd)"
for lane in atlas state base-model shape item-particle; do
  p="$here/probes/$lane"
  mkdir -p "$out/$lane/classes"
  mapfile -t sources < <(find "$p/src/main/java" -type f -name '*.java' -print)
  "$JAVA_HOME/bin/javac" --release 21 -proc:none -cp "$CIM_SOURCE_CLASSPATH" -d "$out/$lane/classes" "${sources[@]}"
  "$JAVA_HOME/bin/jar" cf "$out/cim-native-$lane-proof.jar" -C "$out/$lane/classes" . -C "$p/src/main/resources" META-INF
done
