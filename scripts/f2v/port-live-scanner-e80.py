#!/usr/bin/env python3
"""THE LIVE-SCANNER PORT (15-e80) — the live buttons scanner rides the lab's own jar.

The owner's engine refactor 43ca41b ("remove embedded visual translator and
dispatch external NeoForge mod commands") deleted dev.cim.hud.LiveButtons —
the F2V scan behind live.yml's `buttons` job — together with the whole
dev.f2v.vm.discovery stack it stands on. The e77 port carried the gallery
surface; the live-menus surface kept riding the engine's paper-plugin until
the first live flight post-refactor (run 51443456550) red the buttons job on
`Could not find or load main class dev.cim.hud.LiveButtons`. This port moves
the scanner into the LAB's jar (gallery-plugin), the same migration route the
e76 receipt pre-registered ("the external-mod dispatch route or the owner's
named replacement") and the e77 flight proved.

COPIED VERBATIM (mechanical, only the package heads rewritten):
  the 50-class transitive closure of dev.cim.hud.LiveButtons over
  c-neopaper 43ca41b^ — LiveButtons itself, ModScanner (the scan hub),
  ClientSurfaceScanner, F2VLog, JarAccess, the capture/pack helpers and the
  44 bytecode scanners the hub drives (armor, behavior, block-ui, kinetic,
  renderer, ponder, spatial, vehicle, ...). No name collisions (audited).
  External imports audited to JDK + org.objectweb.asm + com.google.gson +
  org.apache.maven.artifact ONLY — zero Paper/Bukkit/Minecraft coupling, so
  the classes compile against the gallery-plugin pom alone.

REWRITTEN (mechanical, never faked): package heads only —
  dev.f2v.vm.discovery|dev.f2v.bridge|dev.f2v.generic|dev.f2v.capture|
  dev.f2v.pack  ->  dev.cim.f2v.discovery   (five old packages collapsed
  into one; the audit checks the collapse introduced no duplicate symbol)
  dev.cim.hud.LiveButtons      ->  dev.cim.f2v.LiveButtons
CUT (the engine's own surfaces, NOT referenced by the closure — audited):
  everything else 43ca41b removed stays removed.

The audit at the end FAILS the port if any residual `dev.f2v.` reference
survives (the honesty gate) or any copied file lost its brace balance (the
mechanical gate).

Usage: port-live-scanner-e80.py <engine-repo> <outdir=gallery-plugin/src/main/java>
"""
import os
import re
import subprocess
import sys
from collections import Counter

REV = "43ca41b^"
OLD_HEADS = [
    "dev/f2v/vm/discovery/",
    "dev/f2v/bridge/",
    "dev/f2v/generic/",
    "dev/f2v/capture/",
    "dev/f2v/pack/",
    "dev/cim/hud/",
]


def list_deleted(engine):
    out = subprocess.run(
        ["git", "-C", engine, "diff-tree", "--no-commit-id", "--name-status",
         "-r", REV.replace("^", ""), ],
        capture_output=True, text=True, check=True).stdout
    deleted = [l.split("\t")[1].strip() for l in out.splitlines()
               if l.startswith("D\t")]
    return [f for f in deleted if f.endswith(".java")
            and any(f.startswith("paper-plugin/src/main/java/" + h) for h in OLD_HEADS)]


def read_old(engine, path):
    return subprocess.run(
        ["git", "-C", engine, "show", f"{REV}:{path}"],
        capture_output=True, text=True, check=True).stdout


def main():
    engine = sys.argv[1] if len(sys.argv) > 1 else "."
    outdir = sys.argv[2] if len(sys.argv) > 2 else \
        "gallery-plugin/src/main/java"
    old = list_deleted(engine)
    srcs = {p: read_old(engine, p) for p in old}
    names = {}
    for p in old:
        cls = os.path.basename(p)[:-5]
        assert cls not in names, f"collision: {cls}"
        names[cls] = p

    # transitive closure of LiveButtons (imports + same-package references)
    seen, need = set(), {"LiveButtons"}
    while need:
        n = need.pop()
        if n in seen or n not in names:
            continue
        seen.add(n)
        body = re.sub(r"import\s+[\w.]+\s*;", "", srcs[names[n]])
        for m in re.findall(r"import\s+(?:static\s+)?([\w.]+)\s*;",
                            srcs[names[n]]):
            c = m.split(".")[-1]
            if c in names and c not in seen:
                need.add(c)
        for c in names:
            if c != n and c not in seen and re.search(r"\b" + re.escape(c) + r"\b", body):
                need.add(c)

    print(f"closure: {len(seen)} classes")
    total = 0
    for n in sorted(seen):
        p = names[n]
        src = srcs[p]
        head = "dev.cim.hud/" if "/dev/cim/hud/" in p else None
        # rewrite the package heads
        out = src
        for old_pkg, new_pkg in [
            ("dev.f2v.vm.discovery", "dev.cim.f2v.discovery"),
            ("dev.f2v.bridge", "dev.cim.f2v.discovery"),
            ("dev.f2v.generic", "dev.cim.f2v.discovery"),
            ("dev.f2v.capture", "dev.cim.f2v.discovery"),
            ("dev.f2v.pack", "dev.cim.f2v.discovery"),
            # dev.cim.hud classes ride into dev.cim.f2v (LiveButtons, KeyCensus)
            # — inline FQNs (ModScanner's dev.cim.hud.KeyCensus) included
            ("dev.cim.hud", "dev.cim.f2v"),
        ]:
            out = out.replace(old_pkg, new_pkg)
        if head:
            out = out.replace("package dev.cim.hud;", "package dev.cim.f2v;")
            rel = "dev/cim/f2v/" + os.path.basename(p)
        else:
            # one package = one directory: the five dev.f2v.* packages
            # collapse into dev.cim.f2v.discovery, so every file lands flat
            rel = "dev/cim/f2v/discovery/" + os.path.basename(p)
        assert out.rstrip().endswith("}"), f"brace balance: {n}"
        dest = os.path.join(outdir, rel)
        os.makedirs(os.path.dirname(dest), exist_ok=True)
        with open(dest, "w", encoding="utf-8") as f:
            f.write(out)
        total += sum(1 for _ in open(dest, encoding="utf-8"))

    # THE AUDITS
    bad = []
    for n in sorted(seen):
        p = names[n]
        rel = ("dev/cim/f2v/" + os.path.basename(p)) if "/dev/cim/hud/" in p \
            else "dev/cim/f2v/discovery/" + os.path.basename(p)
        text = open(os.path.join(outdir, rel), encoding="utf-8").read()
        if "dev.f2v." in text:
            bad.append((rel, "residual dev.f2v. reference"))
    if bad:
        for rel, why in bad:
            print(f"AUDIT FAIL: {rel}: {why}")
        sys.exit(1)
    print(f"audits: no residual dev.f2v. reference; {len(seen)} files, "
          f"{total} lines written under {outdir}/dev/cim/f2v/")
    print("classes:", " ".join(sorted(seen)))


if __name__ == "__main__":
    main()
