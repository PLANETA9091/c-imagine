#!/usr/bin/env bash
# AppCDS for the c-imagine layer JVM (OURS / Paper-hosted NeoForge layer).
#
# Usage:  source scripts/layer-cds.sh <classpath> <archive-path>
#   Sets CDS_OPTS to the JVM flags to add. On the first run (no archive yet)
#   it adds -XX:ArchiveClassesAtExit so the JVM dumps the loaded classes when it
#   exits; on later runs it adds -XX:SharedArchiveFile with -Xshare:auto, so a
#   stale or mismatched archive is ignored instead of failing the boot.
#
# The archive is tied to the exact classpath and JDK build. Delete it (or it is
# rejected automatically) after a jar or JDK change. Keep it outside the layer
# world directory so it is never committed.
#
# Not verified on a stand: the dump happens at JVM exit, so the first boot must
# end with a clean shutdown for the archive to be written.

CDS_CP="${1:?classpath}"
CDS_ARCHIVE="${2:?archive path}"
CDS_OPTS=""
if [ -f "$CDS_ARCHIVE" ]; then
  CDS_OPTS="-XX:SharedArchiveFile=$CDS_ARCHIVE -Xshare:auto"
else
  mkdir -p "$(dirname "$CDS_ARCHIVE")"
  CDS_OPTS="-XX:ArchiveClassesAtExit=$CDS_ARCHIVE -Xshare:auto"
fi
export CDS_OPTS
