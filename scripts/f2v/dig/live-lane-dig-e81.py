#!/usr/bin/env python3
"""THE LIVE-LANE DIG (15-e81) — the transitive closure of the deleted live lane.

The owner's engine refactor 43ca41b deleted dev.cim.hud.LiveBridge (the
[cim-live] paper * emitter) together with the CimPlugin live-lane driving
sequence (CIM_LIVETEST / CIM_LIVETEST_PLACE / CIM_LIVETEST_BLOCK). The e80
receipt pre-registered the third port: the live lane rides the LAB's jar
(gallery-plugin), wired across the plugin boundary to the thin plugin's
surviving bridge surfaces.

This dig computes, MECHANICALLY over c-neopaper 43ca41b^ (the last revision
where the lane existed):
  1. the transitive closure of the lane's entry classes (imports +
     same-package name references — the e80 house algorithm),
  2. every external import of every closure class (the compile-coupling
     audit: JDK / bukkit / gson / engine),
  3. every reference to the still-alive engine surfaces (dev.cim.paper.*)
     — the cross-plugin boundary the port must wire,
  4. every reference to classes the refactor deleted but the closure does
     NOT include (would be a port hole).

Usage: live-lane-dig-e81.py <engine-repo>
"""
import re
import subprocess
import sys
from collections import defaultdict

REV = "43ca41b^"
PKG_DIR = "paper-plugin/src/main/java"

# The lane's entry seeds: HudBootstrap exposes liveSelfTest/livePlaceTest/
# liveBlockTest/liveScanDone/liveReady (the driving sequence's surfaces),
# LiveBridge is the emitter core CarrierApply feeds.
SEEDS = ["HudBootstrap", "LiveBridge"]


def run(*args):
    return subprocess.run(args, capture_output=True, text=True, check=True).stdout


def list_plugin_java(engine):
    out = run("git", "-C", engine, "ls-tree", "-r", "--name-only", REV)
    return [l.strip() for l in out.splitlines()
            if l.startswith(PKG_DIR) and l.endswith(".java")]


def read_old(engine, path):
    return run("git", "-C", engine, "show", f"{REV}:{path}")


def main():
    engine = sys.argv[1] if len(sys.argv) > 1 else "."
    paths = list_plugin_java(engine)
    srcs = {}
    pkg_of = {}
    for p in paths:
        cls = p.split("/")[-1][:-5]
        assert cls not in srcs, f"class-name collision at 43ca41b^: {cls} ({p})"
        srcs[cls] = read_old(engine, p)
        pkg_of[cls] = p[len(PKG_DIR) + 1:].rsplit("/", 1)[0].replace("/", ".")

    # transitive closure over imports + same-package name references
    seen, need = set(), set(SEEDS)
    while need:
        n = need.pop()
        if n in seen or n not in srcs:
            continue
        seen.add(n)
        body = re.sub(r"import\s+[\w.]+\s*;", "", srcs[n])
        for m in re.findall(r"import\s+(?:static\s+)?([\w.]+)\s*;", srcs[n]):
            c = m.split(".")[-1]
            if c in srcs and c not in seen:
                need.add(c)
        for c in srcs:
            if c != n and c not in seen and re.search(r"\b" + re.escape(c) + r"\b", body):
                need.add(c)

    print(f"=== closure of {SEEDS}: {len(seen)} classes ===")
    ext = defaultdict(set)
    engine_refs = defaultdict(set)
    for n in sorted(seen):
        body = srcs[n]
        for m in re.findall(r"^import\s+(?:static\s+)?([\w.]+)\s*;", body, re.M):
            ext[n].add(m)
        for m in re.findall(r"\b(dev\.cim\.(?:paper|worldgen)\.[A-Za-z_]+)", body):
            engine_refs[n].add(m)
        print(f"  {pkg_of[n]}.{n}  ({len(body.splitlines())} lines)")

    print("\n=== external imports by family ===")
    fam = defaultdict(set)
    for n, imps in ext.items():
        for i in imps:
            head = i.split(".")[0]
            key = ("jdk" if head in {"java", "javax"} else
                   "bukkit" if head == "org.bukkit" else
                   "paper" if head in {"io.papermc"} else
                   "gson" if head == "com.google" else
                   head)
            fam[key].add(i)
    for k in sorted(fam):
        print(f"  [{k}] {len(fam[k])} distinct")
        for i in sorted(fam[k]):
            print(f"      {i}")

    print("\n=== engine-surface references (dev.cim.paper/worldgen FQNs) ===")
    hits = {n: v for n, v in engine_refs.items() if v}
    if not hits:
        print("  (none)")
    for n, v in sorted(hits.items()):
        for i in sorted(v):
            alive = run("git", "-C", engine, "cat-file", "-e",
                        f"HEAD:{PKG_DIR}/{i.replace('.', '/')}.java")
            print(f"  {n} -> {i}  [alive at HEAD: {alive == ''}]")

    # port holes: classes referenced by the closure that the refactor deleted
    deleted = []
    out = run("git", "-C", engine, "diff-tree", "--no-commit-id", "--name-status",
              "-r", REV.replace("^", ""))
    for l in out.splitlines():
        if l.startswith("D\t") and l.endswith(".java") and PKG_DIR in l:
            deleted.append(l.split("\t")[1].strip())
    deleted_names = {p.split("/")[-1][:-5]: p for p in deleted}
    holes = sorted(set(deleted_names) - seen)
    print(f"\n=== deleted-but-not-in-closure (port holes only if referenced): "
          f"{len(holes)} of {len(deleted)} deletions outside the closure ===")
    for h in holes[:10]:
        print(f"  {h}")


if __name__ == "__main__":
    main()
