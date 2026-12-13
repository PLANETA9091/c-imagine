#!/usr/bin/env bash
# Package the installable CRUSSTY module.
#
# Outputs (in dist/):
#   module-imagine.zip                  manual install: unzip -d <server>/modules
#   imagine-v<ver>-<platform>.tar.gz    CRUSSTY install bundle (crussty install)
#   cim-paper-plugin.jar                Paper-side bridge plugin (copy to plugins/)
#   SHA256SUMS                          checksums for the release assets
#
# Module dir layout (matches CRUSSTY's module scanner):
#   module.json          {"id":"imagine","version":...,"main":"libimagine.so"}
#   libimagine.so        the native module (crates/imagine, release build)
#   cim-bootstrap.jar    the Java bootstrap embedded in/next to the module
#   cimlive-1.0.0.jar    the cimlive mod (live-mod/, NeoForge 1.21.1); the loader
#                        installs it into <server>/mods/ (crates/imagine bundled.rs)
#   cim-paper-plugin.jar optional; the Paper bridge (CIM_PAPER_PLUGIN_JAR)
#
# Prerequisite: the cimlive jar must exist. Build it first with
#   gradle build --no-daemon -p live-mod
# or point CIM_CIMLIVE_JAR at a built cimlive jar.
#
# Env:
#   CIM_VERSION          override the manifest/native version (default: module.json)
#   CIM_PLATFORM         CRUSSTY platform tag (default: linux-x64)
#   CIM_BOOTSTRAP_JAR    prebuilt cim-bootstrap.jar (else built here)
#   CIM_CIMLIVE_JAR      prebuilt cimlive jar
#   CIM_PAPER_PLUGIN_JAR optional cim-paper-plugin.jar to ship
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DIST="$ROOT/dist"
MOD_DIR="$DIST/imagine"

cd "$ROOT"

VERSION="${CIM_VERSION:-}"
if [ -z "$VERSION" ]; then
  VERSION="$(sed -n 's/.*"version"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' \
    "$ROOT/module.json" 2>/dev/null | head -n1)"
fi
[ -n "$VERSION" ] || VERSION="0.1.0"
PLATFORM="${CIM_PLATFORM:-linux-x64}"
TARBALL="$DIST/imagine-v${VERSION}-${PLATFORM}.tar.gz"

rm -rf "$MOD_DIR"
mkdir -p "$MOD_DIR"

# 1) Java bootstrap (skipped when CI already staged it via CIM_BOOTSTRAP_JAR).
#    The native build embeds exactly this jar, so export it before cargo runs.
if [ -n "${CIM_BOOTSTRAP_JAR:-}" ]; then
  cp "$CIM_BOOTSTRAP_JAR" "$MOD_DIR/cim-bootstrap.jar"
else
  bash "$ROOT/scripts/build-bootstrap.sh"
  cp "$ROOT/java/cim-bootstrap/build/cim-bootstrap.jar" "$MOD_DIR/cim-bootstrap.jar"
fi
CIM_BOOTSTRAP_JAR="$MOD_DIR/cim-bootstrap.jar"
export CIM_BOOTSTRAP_JAR

# 1b) cimlive (NeoForge mod). Required: a module zip without it cannot run live menus.
CIMLIVE_NAME="cimlive-1.0.0.jar"
CIMLIVE_JAR="${CIM_CIMLIVE_JAR:-$ROOT/live-mod/build/libs/$CIMLIVE_NAME}"
if [ ! -f "$CIMLIVE_JAR" ]; then
  echo "error: cimlive jar not found: $CIMLIVE_JAR" >&2
  echo "       build it: gradle build --no-daemon -p live-mod   (or set CIM_CIMLIVE_JAR)" >&2
  exit 1
fi
cp "$CIMLIVE_JAR" "$MOD_DIR/$CIMLIVE_NAME"

# 1c) Paper bridge plugin (optional here, shipped as a separate release asset).
PLUGIN_NAME="cim-paper-plugin.jar"
if [ -n "${CIM_PAPER_PLUGIN_JAR:-}" ]; then
  if [ ! -f "$CIM_PAPER_PLUGIN_JAR" ]; then
    echo "error: paper plugin jar not found: $CIM_PAPER_PLUGIN_JAR" >&2
    exit 1
  fi
  cp "$CIM_PAPER_PLUGIN_JAR" "$MOD_DIR/$PLUGIN_NAME"
fi

# 2) Native module (release). Build.rs embeds $CIM_BOOTSTRAP_JAR.
cargo build -p imagine --release
cp "$ROOT/target/release/libimagine.so" "$MOD_DIR/libimagine.so"

# 3) Manifest (root module.json is the single source of truth).
if [ -f "$ROOT/module.json" ]; then
  cp "$ROOT/module.json" "$MOD_DIR/module.json"
else
  cat > "$MOD_DIR/module.json" <<'JSON'
{
  "id": "imagine",
  "version": "0.1.0",
  "main": "libimagine.so"
}
JSON
fi
# CIM_VERSION is authoritative when set (the release filename and the manifest
# must agree so 'crussty install' reports what it downloaded).
if [ -n "${CIM_VERSION:-}" ] && command -v python3 >/dev/null 2>&1; then
  VERSION="$VERSION" python3 - "$MOD_DIR/module.json" <<'PY'
import json, os, sys
path = sys.argv[1]
with open(path, encoding="utf-8") as handle:
    manifest = json.load(handle)
manifest["version"] = os.environ["VERSION"]
with open(path, "w", encoding="utf-8") as handle:
    json.dump(manifest, handle, indent=2)
    handle.write("\n")
PY
fi

# 4a) Zip (module dir ships as a single archive; CRUSSTY extracts zip modules).
rm -f "$DIST/module-imagine.zip"
(cd "$DIST" && zip -r module-imagine.zip imagine >/dev/null)

# 4b) CRUSSTY install bundle: a tar.gz whose single top-level entry is imagine/
#     (crussty's installer strips the first path component into modules/<id>/).
rm -f "$TARBALL"
tar -czf "$TARBALL" -C "$DIST" imagine

# 4c) Standalone plugin asset for the release page (also inside both archives).
if [ -f "$MOD_DIR/$PLUGIN_NAME" ]; then
  cp "$MOD_DIR/$PLUGIN_NAME" "$DIST/$PLUGIN_NAME"
else
  rm -f "$DIST/$PLUGIN_NAME"
fi

# 5) Contract check: archives must carry every file the loader needs.
ZIP_LIST="$(unzip -Z1 "$DIST/module-imagine.zip")"
for want in imagine/module.json imagine/libimagine.so imagine/cim-bootstrap.jar "imagine/$CIMLIVE_NAME"; do
  if ! grep -qxF "$want" <<<"$ZIP_LIST"; then
    echo "error: module-imagine.zip is missing $want" >&2
    exit 1
  fi
done
TAR_LIST="$(tar -tzf "$TARBALL")"
for want in imagine/module.json imagine/libimagine.so imagine/cim-bootstrap.jar "imagine/$CIMLIVE_NAME"; do
  if ! grep -qxF "$want" <<<"$TAR_LIST"; then
    echo "error: $TARBALL is missing $want" >&2
    exit 1
  fi
done

# 6) Checksums for the release assets.
SUMS=("$DIST/module-imagine.zip" "$TARBALL")
if [ -f "$DIST/$PLUGIN_NAME" ]; then
  SUMS+=("$DIST/$PLUGIN_NAME")
fi
(cd "$DIST" && sha256sum "${SUMS[@]##*/}" > SHA256SUMS)

echo "packaged: $DIST/module-imagine.zip"
echo "packaged: $TARBALL"
if [ -f "$DIST/$PLUGIN_NAME" ]; then
  echo "packaged: $DIST/$PLUGIN_NAME"
fi
echo "checksums: $DIST/SHA256SUMS"
unzip -l "$DIST/module-imagine.zip"
