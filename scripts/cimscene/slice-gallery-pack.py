#!/usr/bin/env python3
"""Select a real captured-geometry gallery page from an existing CI pack.

This is a test-fixture extractor, NOT a renderer: it preserves every selected
paper dispatch entry, model JSON and textures byte for byte (dispatch entries retain identical
model node values after container serialization). No resampling, coordinate
fitting or screenshot tiles. Unrelated assets are omitted to avoid loading a
whole modpack on a local test client. A receipt records source hashes,
selected CMDs, copied resource hashes, and unresolved external vanilla assets.
"""
import argparse
import hashlib
import json
import pathlib
import re
import zipfile

PAPER = "assets/minecraft/items/paper.json"


def digest(data):
    return hashlib.sha256(data).hexdigest()


def filehash(path, algorithm="sha256"):
    h = hashlib.new(algorithm)
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def page_cells(path):
    rows = {}
    for line in path.read_text().splitlines()[1:]:
        p = line.split("\t")
        if p[0] == "cell":
            rows[tuple(p[1:4])] = p[4].lower()
    if not rows:
        raise ValueError(f"{path}: no real cells")
    return rows


def refs(node):
    if isinstance(node, dict):
        if node.get("type") in ("minecraft:model", "model"):
            yield node["model"]
        for v in node.values():
            yield from refs(v)
    elif isinstance(node, list):
        for v in node:
            yield from refs(v)


def resource(ref, channel, extension):
    ns, path = ref.split(":", 1) if ":" in ref else ("minecraft", ref)
    if ".." in path.split("/") or not re.fullmatch(r"[a-z0-9_.-]+", ns):
        raise ValueError(f"invalid resource {ref}")
    return f"assets/{ns}/{channel}/{path}{extension}"


def build(seed, page, out):
    source_dir = seed / "f2v"
    source_zip = source_dir / "pack.zip"
    source_sha1 = filehash(source_zip, "sha1")
    if source_sha1 != (source_dir / "pack.sha1").read_text().strip():
        raise ValueError("source pack SHA1 does not match the seed receipt")
    source_page = seed / "scenes" / page.name
    cells = page_cells(page)
    if page_cells(source_page) != cells:
        raise ValueError("CI and local page cells/state identity differ")
    # Context hashes select the actual captured mesh for each known position.
    context = source_page.with_suffix(".ctx.tsv")
    ctx = {}
    if context.exists():
        for line in context.read_text().splitlines():
            p = line.split("\t")
            if len(p) >= 4 and tuple(p[:3]) in cells:
                ctx[tuple(p[:3])] = p[3]
    states = set(cells.values())
    context_keys = set(ctx.values())
    manifest_path = source_dir / "visual-gallery.resolved.tsv"
    selected = []
    for line in manifest_path.read_text().splitlines():
        if not line or line.startswith("#"):
            continue
        p = line.split("\t")
        if len(p) < 3:
            raise ValueError("invalid resolved row")
        bare = re.split(r"[#@]", p[0], maxsplit=1)[0].lower()
        suffix = p[0].partition("#")[2]
        if bare in states or suffix in context_keys:
            if p[2].startswith("c-imagine:gallery/px"):
                raise ValueError("screenshot tile cannot be served")
            selected.append(p)
    by_state = {p[0].lower() for p in selected}
    missing = states - {re.split(r"[#@]", s, maxsplit=1)[0] for s in by_state}
    if missing:
        raise ValueError(f"missing resolved states {sorted(missing)}")
    q_by_state = {p[0].split("#q", 1)[0].lower() for p in selected if "#q" in p[0]}
    if states - q_by_state:
        raise ValueError(f"missing captured geometry for {sorted(states-q_by_state)}")
    available_context_keys = {p[0].partition("#")[2] for p in selected}
    missing_ctx = context_keys - available_context_keys
    if missing_ctx:
        raise ValueError(f"unresolved position-specific captures {sorted(missing_ctx)}")
    if len(ctx) != len(cells):
        raise ValueError("context capture is incomplete")
    cmds = {float(p[1]) for p in selected}
    out.mkdir(parents=True, exist_ok=True)
    copied = {}
    external = set()
    with zipfile.ZipFile(source_zip) as z:
        names = set(z.namelist())
        if len(names) != len(z.infolist()):
            raise ValueError("source pack contains duplicate resource paths")
        paper = json.loads(z.read(PAPER))
        entries = paper["model"]["entries"]
        if paper["model"]["type"] != "minecraft:range_dispatch":
            raise ValueError("paper dispatch is not range_dispatch")
        selected_nodes = [e for e in entries if float(e["threshold"]) in cmds]
        if {float(e["threshold"]) for e in selected_nodes} != cmds:
            raise ValueError("selected CMD not present in paper")
        paper["model"]["entries"] = selected_nodes
        # Copy resource closure exactly. Vanilla model/texture dependencies
        # absent from the source pack resolve through the vanilla client.
        textures = set()
        visited = set()

        def add(name):
            if name in copied:
                return
            if name not in names:
                if name.startswith("assets/minecraft/"):
                    external.add(name)
                    return
                raise ValueError(f"unresolved nonvanilla asset {name}")
            copied[name] = z.read(name)

        def model(ref):
            if ref.startswith("c-imagine:gallery/px"):
                raise ValueError("screenshot tile dependency")
            if ref in visited:
                return
            visited.add(ref)
            name = resource(ref, "models", ".json")
            add(name)
            if name not in copied:
                return
            obj = json.loads(copied[name])
            if "parent" in obj and obj["parent"] not in ("builtin/generated", "builtin/entity"):
                model(obj["parent"])
            for tex in obj.get("textures", {}).values():
                if isinstance(tex, str) and not tex.startswith("#"):
                    textures.add(tex)
                    tname = resource(tex, "textures", ".png")
                    add(tname)
                    if tname + ".mcmeta" in names:
                        add(tname + ".mcmeta")

        for ref in refs(paper):
            model(ref)
        # Preserve resolved reference models too: the gallery plugin may
        # inspect them independently of paper dispatch.
        for p in selected:
            model(p[2])
        add("pack.mcmeta")
        # Keep matching source directory/single atlas rules. Other palette
        # and single entries belong to resources intentionally not selected.
        for atlas in ("assets/minecraft/atlases/blocks.json", "assets/minecraft/atlases/items.json"):
            if atlas not in names:
                continue
            obj = json.loads(z.read(atlas))
            obj["sources"] = [s for s in obj["sources"]
                              if s["type"].split(":")[-1] == "directory" or
                              (s["type"].split(":")[-1] == "single" and s.get("resource") in textures)]
            copied[atlas] = json.dumps(obj,separators=(",",":")).encode()
        copied[PAPER] = json.dumps(paper,separators=(",",":")).encode()
        pack = out / "pack.zip"
        with zipfile.ZipFile(pack, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=5) as w:
            for name,data in sorted(copied.items()):
                w.writestr(name,data)
        receipt = {"schema": "gallery-captured-model-slice-v1",
                   "source_pack_sha256": filehash(source_zip),
                   "source_pack_sha1": source_sha1,
                   "local_manifest_sha256": filehash(page),
                   "ci_manifest_sha256": filehash(source_page),
                   "states": len(states), "cells": len(cells),
                   "captured_states": len(states & q_by_state),
                   "resolved_rows": len(selected), "cmds": sorted(cmds),
                   "context_cells": len(ctx), "source_context_sha256": filehash(context) if context.exists() else None,
                   "exact_copied_resources": {n:digest(data) for n,data in copied.items()
                       if n not in (PAPER,"assets/minecraft/atlases/blocks.json","assets/minecraft/atlases/items.json")},
                   "external_vanilla_assets": sorted(external)}
    (out/context.name).write_bytes(context.read_bytes())
    (out/"visual-gallery.resolved.tsv").write_text(
        "\n".join("\t".join(r) for r in selected)+"\n")
    (out/"pack.sha1").write_text(filehash(pack, "sha1")+"\n")
    (out/"slice-receipt.json").write_text(json.dumps(receipt,sort_keys=True,indent=2)+"\n")
    print(f"captured {receipt['captured_states']}/{len(states)} states, {len(selected)} rows, {len(copied)} resources, {pack.stat().st_size} bytes")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--seed",type=pathlib.Path,required=True)
    parser.add_argument("--page",type=pathlib.Path,required=True)
    parser.add_argument("--out",type=pathlib.Path,required=True)
    args = parser.parse_args()
    build(args.seed,args.page,args.out)


if __name__ == "__main__":
    main()
