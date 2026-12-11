#!/usr/bin/env python3
"""15-e35 THE DISCRIMINATOR DIG (the e34b pre-registered lever (c)).

THE QUESTION: the funnel's interior perpendicular planes DIE (the 26-row
red family, ae 61k-191k) while the green machines' interior planes RENDER
(create 97.5% green with its machine interiors). What measured feature
separates the dying plane rows from the living ones?

THE DATA (the gallery 48825760532 artifacts):
  --verdict   verdict-summary.json (the shards' red rows, the ae values)
  --pack      the seed-captured-meshes unpack (quads/rows.tsv + quads/*.tsv
              + quads/textures/*.png + quads/sprite-aliases.tsv)

THE COHORTS:
  DYING       every belt_funnel state (the red family's own meshes)
  RED-OTHER   the other red states whose meshes carry interior planes
              (timber_brace, cage, palm_door, ... — the same-law class?)
  LIVING      green states (captured, never red) whose meshes carry
              interior perpendicular planes — the machines

THE ROW LAW (the e34 emitter selector, replicated verbatim): a flat rect
(one axis span < ZERO_DIM), thin axis x/y (z-const rows skip — the
proven-live front-parallel class), the plane rides STRICTLY INSIDE the
mesh bbox on the thin axis (the boundary planes are the proven-live
wall-floor class).

THE FEATURES per interior row: sprite family, material col, c2 col, thin
axis, the normalized plane position on the thin axis, the plane's spans
on the other axes, the uv window (position + span), the tile alpha inside
the window (the opaque texel share — the e21 law's own axis), the
shade/alpha/light columns.

THE OUTPUT: the per-cohort feature tables + the separation read (which
features split dying from living) — the discriminator named per receipt.
"""
import argparse
import collections
import json
import os
import sys

from PIL import Image

ZERO_DIM = 1e-6          # the e34 law's own threshold (DEPLANE_ZERO_DIM)
BBOX_EPS = 1e-9          # the e34 law's own boundary epsilon


def read_tsv(path):
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.rstrip("\n")
            if line and not line.startswith("#"):
                yield line.split("\t")


def mesh_verts(row):
    vs = []
    for i in range(4):
        o = 3 + i * 5
        vs.append((float(row[o]), float(row[o + 1]), float(row[o + 2])))
    return vs


def row_span(vs):
    return [max(v[k] for v in vs) - min(v[k] for v in vs) for k in range(3)]


def mesh_bbox(rows):
    bbox = None
    for r in rows:
        if len(r) < 23:
            continue
        try:
            vs = mesh_verts(r)
        except ValueError:
            continue
        for (x, y, z) in vs:
            if bbox is None:
                bbox = [x, x, y, y, z, z]
            else:
                bbox[0] = min(bbox[0], x); bbox[1] = max(bbox[1], x)
                bbox[2] = min(bbox[2], y); bbox[3] = max(bbox[3], y)
                bbox[4] = min(bbox[4], z); bbox[5] = max(bbox[5], z)
    return bbox


def interior_perp_rows(rows):
    """The e34 selector: the interior perpendicular (x/y-const) flat rects."""
    bbox = mesh_bbox(rows)
    if bbox is None:
        return []
    out = []
    for r in rows:
        if len(r) < 23:
            continue
        try:
            vs = mesh_verts(r)
        except ValueError:
            continue
        span = row_span(vs)
        if min(span) >= ZERO_DIM:
            continue
        k = span.index(min(span))
        if k == 2:                       # z-const: the proven-live class
            continue
        lo = min(v[k] for v in vs)
        hi = max(v[k] for v in vs)
        b_lo, b_hi = bbox[k * 2], bbox[k * 2 + 1]
        if lo <= b_lo + BBOX_EPS or hi >= b_hi - BBOX_EPS:
            continue                     # the boundary class rides verbatim
        out.append((r, vs, span, k, lo, hi, bbox))
    return out


class TileCache:
    def __init__(self, tex_dir, aliases):
        self.tex_dir = tex_dir
        self.aliases = aliases          # native sprite -> ~digest
        self.tiles = {}

    def tile_for(self, sprite):
        t = self.tiles.get(sprite)
        if t is not None:
            return t
        base = self.aliases.get(sprite, sprite.lstrip("~"))
        path = os.path.join(self.tex_dir, f"{base.lstrip('~')}.png")
        tile = None
        if os.path.isfile(path):
            try:
                tile = Image.open(path).convert("RGBA")
            except Exception:
                tile = None
        self.tiles[sprite] = tile
        return tile

    def window_alpha(self, sprite, u0, v0, u1, v1):
        """The uv window's opaque-texel share + the alpha histogram."""
        tile = self.tile_for(sprite)
        if tile is None:
            return None
        tw, th = tile.size
        px0 = int(round(u0 * tw / 16.0)); px1 = int(round(u1 * tw / 16.0))
        py0 = int(round(v0 * th / 16.0)); py1 = int(round(v1 * th / 16.0))
        px0 = max(0, min(tw - 1, px0)); px1 = max(px0 + 1, min(tw, px1))
        py0 = max(0, min(th - 1, py0)); py1 = max(py0 + 1, min(th, py1))
        px = tile.load()
        total = opaque = 0
        for ty in range(py0, py1):
            for tx in range(px0, px1):
                a = px[tx, ty][3]
                total += 1
                if a == 255:
                    opaque += 1
        return {"total": total, "opaque": opaque,
                "share": opaque / total if total else None}


def row_features(r, vs, k, bbox, tiles):
    span = row_span(vs)
    axes = sorted(range(3), key=lambda i: span[i])
    thin_lo = min(v[k] for v in vs)
    thin_hi = max(v[k] for v in vs)
    b_lo, b_hi = bbox[k * 2], bbox[k * 2 + 1]
    norm_pos = ((thin_lo + thin_hi) / 2.0 - b_lo) / max(1e-9, b_hi - b_lo)
    # the other two axes' spans + their own interior test
    others = [a for a in range(3) if a != k]
    other_touch = 0
    for a in others:
        a_lo = min(v[a] for v in vs); a_hi = max(v[a] for v in vs)
        if a_lo <= bbox[a * 2] + BBOX_EPS or a_hi >= bbox[a * 2 + 1] - BBOX_EPS:
            other_touch += 1
    us = [0.0] * 4
    vv = [0.0] * 4
    try:
        for i in range(4):
            us[i] = float(r[3 + i * 5 + 3])
            vv[i] = float(r[3 + i * 5 + 4])
    except (ValueError, IndexError):
        return None
    u0, u1 = min(us), max(us)
    v0, v1 = min(vv), max(vv)
    alpha = tiles.window_alpha(r[0], u0, v0, u1, v1)
    try:
        mat = r[1]
        c2 = r[2]
        shades = [float(r[23 + i]) for i in range(12)]
        alphas = [float(r[35 + i]) for i in range(4)]
        lights = (r[39], r[40])
    except (ValueError, IndexError):
        mat = c2 = "?"
        shades = alphas = []
        lights = ("?", "?")
    return {
        "sprite": r[0], "mat": mat, "c2": c2, "axis": "xy"[k] if k in (0, 1) else "z",
        "norm_pos": round(norm_pos, 4),
        "span_others": [round(span[a], 3) for a in others],
        "other_touch": other_touch,
        "uv": (round(u0, 2), round(v0, 2), round(u1, 2), round(v1, 2)),
        "uv_span": (round(u1 - u0, 2), round(v1 - v0, 2)),
        "alpha": alpha,
        "shade_min": min(shades) if shades else None,
        "alpha_min": min(alphas) if alphas else None,
        "lights": lights,
    }


def state_meshes(rows_tsv):
    """state -> the distinct mesh hashes (a state may carry several)."""
    out = collections.defaultdict(set)
    for parts in read_tsv(rows_tsv):
        if len(parts) < 1 or "#" not in parts[0]:
            continue
        state, qh = parts[0].split("#q", 1)
        out[state].add(qh)
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--verdict", required=True)
    ap.add_argument("--pack", required=True)
    ap.add_argument("--out", default="/tmp/gv35/dig")
    ap.add_argument("--limit-meshes", type=int, default=0,
                    help="cap the living cohort's mesh count (0 = all)")
    args = ap.parse_args()
    quads = os.path.join(args.pack, "quads")
    tex_dir = os.path.join(quads, "textures")
    aliases = {}
    alias_path = os.path.join(quads, "sprite-aliases.tsv")
    if os.path.isfile(alias_path):
        for parts in read_tsv(alias_path):
            if len(parts) >= 2:
                aliases[parts[0]] = parts[1]
    tiles = TileCache(tex_dir, aliases)
    sm = state_meshes(os.path.join(quads, "rows.tsv"))
    print(f"states with meshes: {len(sm)}")

    # the verdict's red states (state -> the max ae across shards)
    v = json.load(open(args.verdict, encoding="utf-8"))
    red = {}
    for sid, s in v["shards"].items():
        for r in s["reds"]:
            txt = r if isinstance(r, str) else str(r)
            if " ae=" in txt:
                st, ae = txt.rsplit(" ae=", 1)
                ae = int(ae)
                if st not in red or ae > red[st]:
                    red[st] = ae
    print(f"red states (union across shards): {len(red)}")

    os.makedirs(args.out, exist_ok=True)
    tsv_path = os.path.join(args.out, "interior-rows.tsv")
    cohorts = collections.Counter()
    green_seen = 0
    hdr = ["state", "cohort", "ae", "mesh", "sprite", "mat", "c2", "axis",
           "norm_pos", "span_a", "span_b", "other_touch",
           "u0", "v0", "u1", "v1", "alpha_total", "alpha_opaque",
           "shade_min", "alpha_min", "light0", "light1"]
    with open(tsv_path, "w", encoding="utf-8") as f:
        f.write("\t".join(hdr) + "\n")
        for state, hashes in sorted(sm.items()):
            is_funnel = "belt_funnel" in state
            is_red = state in red
            if is_funnel:
                cohort = "DYING"
            elif is_red:
                cohort = "RED-OTHER"
            else:
                # the LIVING cohort: ALL green create states (the named
                # contradiction — the machines' interiors render) plus a
                # deterministic 1-in-N sample of the rest (the bounded scan)
                green_seen += 1
                if state.startswith("create:") or green_seen % 7 == 0:
                    cohort = "LIVING"
                else:
                    continue
            for qh in sorted(hashes):
                path = os.path.join(quads, f"{qh}.tsv")
                if not os.path.isfile(path):
                    continue
                rows = [r for r in read_tsv(path)]
                inter = interior_perp_rows(rows)
                if not inter:
                    continue
                if cohort == "LIVING":
                    cohorts["LIVING"] += 1
                for (r, vs, span, k, lo, hi, bbox) in inter:
                    feat = row_features(r, vs, k, bbox, tiles)
                    if feat is None:
                        continue
                    cohorts[cohort] += 1
                    a = feat["alpha"] or {}
                    line = [state, cohort, str(red.get(state, "")), qh,
                            feat["sprite"], feat["mat"], feat["c2"], feat["axis"],
                            str(feat["norm_pos"]),
                            str(feat["span_others"][0]), str(feat["span_others"][1]),
                            str(feat["other_touch"]),
                            *[str(x) for x in feat["uv"]],
                            str(a.get("total", "")), str(a.get("opaque", "")),
                            str(feat["shade_min"]), str(feat["alpha_min"]),
                            feat["lights"][0], feat["lights"][1]]
                    f.write("\t".join(line) + "\n")
    print("row cohorts:", dict(cohorts))
    print("wrote", tsv_path)


if __name__ == "__main__":
    main()
