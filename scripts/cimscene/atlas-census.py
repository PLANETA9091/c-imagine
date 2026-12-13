#!/usr/bin/env python3
"""15-e30 THE ATLAS CENSUS — the same-code cross-boot A/B at the atlas level.

The e29 pre-registered instrument: the belt funnel/tunnel family regressed
+41 on the e27 flight with every static lever measured dead on the real
data (the faces ride raw captured refs, the truth captures byte-identical
via the seed cache hit, the atlas dims identical, the float-uv edge flip
arithmetically impossible). The only surviving lever is the atlas RESHUFFLE
itself. The client's own TextureAtlas#dumpContents writes the sprite-names
txt (name\\tx=..\\ty=..\\tw=..\\th=.., sorted by name) per atlas — one boot
per shard, so the wall's own shard boots ARE the same-code A/B: the same
pack, the same code, N boots; the sprites' exact (x,y) cells either agree
across every boot (the packing is deterministic — the reshuffle lever dies)
or the moved cells name the nondeterminism (the DynamicAtlasTree slot law
becomes the named mechanism).

Report-only by contract: absent dumps, partial dumps or moved cells NEVER
gate — the census is a measurement instrument, the pixel gates live
elsewhere. Runs in the verdict job over the shard reports (ours leg:
reports/gallery-report-*/atlas-dump) and the truth metas (truth leg:
truth-meta/wall-truth-meta-*/truth-atlas-dump).
"""

from __future__ import annotations

import argparse
import hashlib
import json
import re
from pathlib import Path

ROW = re.compile(r"^(?P<name>\S+)\tx=(?P<x>-?\d+)\ty=(?P<y>-?\d+)\tw=(?P<w>-?\d+)\th=(?P<h>-?\d+)\s*$")

# the e28 flight's regressed family (the default --belt substrings)
BELT_DEFAULT = ["belt_funnel", "tunnel"]


def parse_dump_dir(d: Path) -> dict:
    """One boot's dump: {atlas_stem: {sprite: [x, y, w, h]}} + the row-count
    + the txt byte digest (the strongest cross-boot receipt is the digest
    identity)."""
    atlas: dict[str, dict[str, list[int]]] = {}
    digest = hashlib.sha256()
    rows = 0
    for txt in sorted(d.glob("*.txt")):
        stem = txt.name[: -len(".txt")]
        parsed = {}
        raw = txt.read_bytes()
        # Compare the named files, not just the concatenated matching rows.
        for field in (txt.name.encode("utf-8"), raw):
            digest.update(len(field).to_bytes(8, "big"))
            digest.update(field)
        for line in raw.decode("utf-8", "replace").splitlines():
            m = ROW.fullmatch(line)
            if not m:
                continue
            parsed[m["name"]] = [int(m["x"]), int(m["y"]), int(m["w"]), int(m["h"])]
            rows += 1
        atlas[stem] = parsed
    return {"atlas": atlas, "rows": rows, "digest": digest.hexdigest()[:16]}


def main() -> int:
    ap = argparse.ArgumentParser(description="the atlas dump census (report-only)")
    ap.add_argument("dirs", nargs="*", help="boot dump dirs (atlas-dump or truth-atlas-dump)")
    ap.add_argument("--json", dest="out", default=None, help="write the census JSON here")
    ap.add_argument("--belt", nargs="*", default=BELT_DEFAULT,
                    help="sprite-name substrings forming the tracked family")
    args = ap.parse_args()

    boots: dict[str, dict] = {}
    for d in sorted(args.dirs):
        p = Path(d)
        if not p.is_dir() or not any(p.glob("*.txt")):
            continue
        capture = parse_dump_dir(p)
        if capture["rows"]:
            boots[str(p.resolve())] = capture

    receipt: dict = {
        "contract": "15-e30 the atlas dump census — the same-code cross-boot A/B (report-only, never gates)",
        "belt_substrings": args.belt,
        "boots_seen": len(boots),
        "verdict": "ABSENT",
        "belt_family": {},
        "movers": {},
        "boot_digests": {k: v["digest"] for k, v in boots.items()},
        "boot_rows": {k: v["rows"] for k, v in boots.items()},
    }

    if boots:
        # the strongest receipt: byte-identical txts across every boot
        digests = {v["digest"] for v in boots.values()}
        if len(boots) == 1:
            receipt["verdict"] = "INSUFFICIENT: only one usable boot"
        elif len(digests) == 1:
            receipt["verdict"] = "BYTE-IDENTICAL across %d boots" % len(boots)
        else:
            receipt["verdict"] = "TXT-DIFFERS across %d boots (%d distinct digests)" % (
                len(boots), len(digests))

        # per-atlas sprite-set comparison across boots
        movers: dict[str, dict[str, dict[str, list]]] = {}
        atlases = sorted({a for v in boots.values() for a in v["atlas"]})
        for a in atlases:
            per_boot = {k: v["atlas"].get(a, {}) for k, v in boots.items()}
            sprites = sorted({s for m in per_boot.values() for s in m})
            for s in sprites:
                cells = {k: m.get(s) for k, m in per_boot.items()}
                present = {k: c for k, c in cells.items() if c is not None}
                if len(present) < len(boots):
                    movers.setdefault(a, {})[s] = {
                        "kind": "absent-in-some-boots",
                        "cells": present,
                    }
                else:
                    uniq = {tuple(c) for c in present.values()}
                    if len(uniq) > 1:
                        movers.setdefault(a, {})[s] = {
                            "kind": "moved",
                            "cells": {k: list(c) for k, c in present.items()},
                        }
        receipt["movers"] = movers

        # the tracked family's exact cells per boot (the e28/e29 work item)
        family = {}
        for s in sorted({s for v in boots.values() for m in v["atlas"].values() for s in m}):
            if any(b in s for b in args.belt):
                family[s] = {k: v["atlas"]["minecraft_textures_atlas_blocks.png"].get(s)
                             for k, v in boots.items()
                             if s in v["atlas"].get("minecraft_textures_atlas_blocks.png", {})}
        receipt["belt_family"] = family

        if movers:
            receipt["verdict"] += " — %d atlas(es) with moved/absent sprites" % len(movers)

    print("atlas-census: %s" % receipt["verdict"])
    for s, cells in sorted(receipt["belt_family"].items()):
        uniq = {tuple(c) for c in cells.values() if c is not None}
        if len(uniq) > 1:
            mark = "MOVED"
        elif len(cells) < len(boots) or len(boots) < 2:
            mark = "INSUFFICIENT"
        else:
            mark = "IDENT"
        print("  belt %-42s %s %s" % (s, mark, sorted(uniq)))
    if args.out:
        Path(args.out).parent.mkdir(parents=True, exist_ok=True)
        json.dump(receipt, open(args.out, "w"), indent=1)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
