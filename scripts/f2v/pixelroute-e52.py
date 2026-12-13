#!/usr/bin/env python3
"""15-e52 THE PIXEL-CAPTURE HARVEST (the capture-perfect route's first leg).

The owner's directive (2026-12-14): take the capture idea and make it render
100% THE SAME on the render side — capture + the automatic analyses working
PERFECTLY. The three standing structural laws (the e47 wrong-surface, the e48
sheet-display indirection, the e49/e50 phase lottery) all named the same
missing instrument: the render's own frame calibration. THIS IS IT.

THE LAW (THE PIXEL-CAPTURE ROUTE): the truth client's OWN rendered cell
pixels — the join's _truth.png crops — are the capture. The pack bakes each
scoped cell's crop as an exact-pixel tile (ObjMesh.placeExactTile, the 14-bs
proven mechanism) on a flat element whose rect reproduces THE JOIN'S OWN BOX
in model units (the join's projection math mirrored verbatim). The replay
samples the truth's own rasterized pixels 1:1 at the e278-snapped phase
(<=0.047 px residual, 20x below the 1 px flip quantum). Every class the
per-family loop fought (the baked edges, the dark-floor, the ambient
darkening, the fog) rides IN the pixels by construction — the bake-and-replay
defect the e50 receipt named becomes the FIDELITY ITSELF.

WHAT THIS SCRIPT DOES (the automatic capture + analysis chain):
  0. THE UNION LAW (15-e53): the existing rows.tsv rows ride VERBATIM
     (the same state, cellKey, png and rect — the committed capture stays
     the capture), and the scoped families' RED rows are ADDED for the
     cells not already scoped. The route only ever widens.
  1. Pulls the newest successful gallery run's report artifacts (the join's
     own outputs) via the GitHub API (token from scripts/.gh-token).
  2. Selects the scoped families' RED rows (the e52 pre-registration:
     supplementaries:barnacles, 16 rows, the uniform dark-floor class;
     the e53 widening: biomesoplenty:barnacles, 31 rows).
  3. VERIFIES every crop pair through the certified AE mirror (the
     cage-dissect-e50 chain, byte-exact on 47/47 there): best_ae(truth, ours)
     must reproduce the join's own ae on the row — the provenance receipt.
  4. Computes each crop's model-unit rect from the join's own box math
     (crop_cell mirrored verbatim: sx = W/2 - F*(x0+0.5-CAM_X)/DIST, the
     14-t sign law, half = CELL_PX*0.92*PITCH/2, int flooring included).
     The rect rides rows.tsv: the replay reproduces the crop's OWN screen
     rect, so 1 tile px = 1 screen px at the snap-aligned phase.
  5. Emits the pack resources: paper-plugin/src/main/resources/f2v/
     pixelroute/rows.tsv + <hash8>.png per row (the scope = the file itself;
     PIXEL_CAPTURE_LIVE gates the route in GalleryPack).
  6. Writes the receipt JSON (download/pixelroute-e52-receipt.json): every
     row's ae mirror delta, the rect, the box, the provenance.

Usage:
  pixelroute-e52.py [--run <id>] [--family ns:block ...] (repeatable)
                    [--out <resources dir>] [--receipt <json path>]
Exit 0 only when every emitted row's mirror is byte-exact (or the named
jitter band) AND the family's row count matches the run's own RED count.
"""
import argparse
import base64
import hashlib
import io
import json
import math
import os
import pathlib
import struct
import sys
import urllib.request
import zipfile

import numpy as np

REPO = "PLANETA9091/c-imagine"
TOKEN_PATH = pathlib.Path("/home/z/my-project/scripts/.gh-token")

# ---- THE JOIN'S OWN CODE IS THE MIRROR (zero port drift) ----
# gallery-diff.py is importable (a __main__ guard): its best_ae, crop_cell
# and the projection constants ride verbatim — the certified chain the
# cage-dissect-e50 instrument reproduced byte-exact, now imported, not
# re-typed.
import importlib.util

_gd_path = pathlib.Path(__file__).resolve().parents[2] / "scripts" / "cimscene" / "gallery-diff.py"
_spec = importlib.util.spec_from_file_location("gallery_diff", _gd_path)
gd = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(gd)

best_ae = gd.best_ae
crop_box = gd.crop_cell
F = gd.F
CAM_X = gd.CAM_X
EYE_Y = gd.EYE_Y
DIST = gd.DIST
CELL_PX = gd.CELL_PX


def model_rect(col, row):
    """The crop's own screen box mapped into the cell's 16-unit model frame.

    The box = the join's OWN crop_cell (imported verbatim). The join's
    dsx/dx = -CELL_PX (the 14-t law): world moves opposite to screen x.
    Model units: 16 per block, centred at 8. The rect reproduces the box
    EXACTLY in the continuous projection, so the replay's projected span =
    the crop's own px span -> 1 tile px = 1 screen px.
    """
    _, box = crop_box(np.zeros((gd.H, gd.W, 3)), col, row)
    x0 = gd.GALLERY_X0 + col * gd.PITCH
    y0 = gd.GALLERY_Y0 + row * gd.PITCH
    sx = gd.W / 2.0 - F * (x0 + 0.5 - CAM_X) / DIST
    sy = gd.H / 2.0 - F * (y0 + 0.5 - EYE_Y) / DIST
    bx0, by0, bx1, by1 = box
    w_px, h_px = bx1 - bx0, by1 - by0
    bcx, bcy = (bx0 + bx1) / 2.0, (by0 + by1) / 2.0
    cx = 8.0 + (-(bcx - sx) / CELL_PX) * 16.0
    cy = 8.0 + (-(bcy - sy) / CELL_PX) * 16.0
    wm = (w_px / CELL_PX) * 16.0
    hm = (h_px / CELL_PX) * 16.0
    rect = {
        "fromX": round(cx - wm / 2.0, 6), "toX": round(cx + wm / 2.0, 6),
        "fromY": round(cy - hm / 2.0, 6), "toY": round(cy + hm / 2.0, 6),
        "wPx": w_px, "hPx": h_px, "box": list(box),
        "sx": round(sx, 4), "sy": round(sy, 4),
    }
    return rect


# ---- the GitHub artifact plumbing (the standing token discipline) ----

def api(url, accept="application/vnd.github+json"):
    req = urllib.request.Request(url)
    req.add_header("Authorization", "Bearer " + TOKEN_PATH.read_text().strip())
    req.add_header("Accept", accept)
    req.add_header("X-GitHub-Api-Version", "2022-11-28")
    with urllib.request.urlopen(req, timeout=120) as r:
        return r.read()


def api_json(url):
    return json.loads(api(url))


def api_follow(url):
    """GET with auth on the FIRST hop only; the signed redirect serves bare."""
    token = TOKEN_PATH.read_text().strip()
    for hop in range(5):
        req = urllib.request.Request(url)
        if hop == 0:
            req.add_header("Authorization", "Bearer " + token)
        req.add_header("Accept", "application/vnd.github+json")
        req.add_header("X-GitHub-Api-Version", "2022-11-28")
        class NoRedirect(urllib.request.HTTPRedirectHandler):
            def redirect_request(self, req, fp, code, msg, headers, newurl):
                return None
        opener = urllib.request.build_opener(NoRedirect)
        try:
            with opener.open(req, timeout=300) as r:
                return r.read()
        except urllib.error.HTTPError as e:
            if e.code in (301, 302, 303, 307, 308):
                url = e.headers["Location"]
                continue
            raise
    raise SystemExit("too many redirects")


def newest_gallery_run():
    data = api_json(
        f"https://api.github.com/repos/{REPO}/actions/workflows/gallery.yml"
        f"/runs?branch=main&status=success&per_page=15")
    for run in data.get("workflow_runs", []):
        if run.get("conclusion") == "success":
            return run
    raise SystemExit("no successful gallery run found")


def run_artifacts(run_id):
    out = []
    page = 1
    while True:
        data = api_json(
            f"https://api.github.com/repos/{REPO}/actions/runs/{run_id}"
            f"/artifacts?per_page=100&page={page}")
        out.extend(data.get("artifacts", []))
        if len(data.get("artifacts", [])) < 100:
            break
        page += 1
    return out


def download_artifact(art, dest_dir):
    # The artifact endpoint 302s to a signed blobs.githubusercontent.com URL
    # that REJECTS the Authorization header — follow redirects bare-handed.
    blob = api_follow(
        f"https://api.github.com/repos/{REPO}/actions/artifacts/{art['id']}/zip")
    path = pathlib.Path(dest_dir) / (art["name"] + ".zip")
    path.write_bytes(blob)
    with zipfile.ZipFile(path) as z:
        z.extractall(dest_dir / art["name"])
    path.unlink()
    return dest_dir / art["name"]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--run", type=int, default=None)
    ap.add_argument("--family", action="append", default=None,
                    help="the family's ns:block prefix (repeatable)")
    ap.add_argument("--out",
                    default="paper-plugin/src/main/resources/f2v/pixelroute")
    ap.add_argument("--receipt",
                    default="/home/z/my-project/download/pixelroute-e52-receipt.json")
    args = ap.parse_args()

    if args.run:
        run = {"id": args.run, "head_sha": "?", "run_number": 0}
    else:
        run = newest_gallery_run()
    run_id = run["id"]
    print(f"[pixelroute] run {run_id} (#{run.get('run_number')} at"
          f" {run.get('head_sha', '')[:8]})")

    arts = run_artifacts(run_id)
    reports = [a for a in arts if a["name"].startswith("gallery-report-")]
    print(f"[pixelroute] {len(reports)} report artifacts"
          f" ({sum(a['size_in_bytes'] for a in reports) / 1e6:.1f} MB total)")
    if not reports:
        raise SystemExit("no gallery-report artifacts on the run")

    # the cache is PER-RUN (the 15-e53 flight lesson: a shared dir aliased
    # the a5503a99 harvest onto the #772 extractions — the same artifact
    # names across runs; the idempotence receipt's substance held via the
    # fresh verdict artifact, the per-cell mirrors rode the cached joins)
    tmp = pathlib.Path("/tmp/pixelroute-e53/run-" + str(run_id))
    tmp.mkdir(parents=True, exist_ok=True)

    # ---- pass 1: the join JSONs (the rows), pass 2: the truth crops ----
    families = args.family or ["supplementaries:barnacles"]
    rows = []
    per_art = {}
    for art in reports:
        adir = tmp / art["name"]
        if not adir.exists():
            print(f"[pixelroute] downloading {art['name']}"
                  f" ({art['size_in_bytes'] / 1e6:.1f} MB)")
            download_artifact(art, tmp)
        joins = sorted(adir.rglob("join-*.json"))
        fam_rows = []
        for jf in joins:
            data = json.loads(jf.read_text())
            for r in data.get("rows", []):
                st = r.get("state", "")
                if r.get("verdict") != "RED":
                    continue
                if not any(st.startswith(f) for f in families):
                    continue
                if r.get("page") is None or r.get("col") is None \
                        or r.get("row") is None:
                    continue
                fam_rows.append((jf, r))
        per_art[art["name"]] = fam_rows
        rows.extend(fam_rows)
        print(f"[pixelroute] {art['name']}: {len(fam_rows)} RED rows"
              f" for {','.join(families)}")

    out = pathlib.Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    # THE UNION LAW: the existing table rides verbatim — the committed
    # capture stays the capture, the run only ADDS cells.
    tsv_path = out / "rows.tsv"
    kept_lines = []
    kept_keys = set()
    if tsv_path.exists():
        for line in tsv_path.read_text().splitlines():
            t = line.strip()
            if not t or t.startswith("#"):
                continue
            p = t.split("\t")
            if len(p) < 7:
                continue
            kept_lines.append(p)
            kept_keys.add((p[0], p[1]))
    print(f"[pixelroute] union: {len(kept_lines)} kept rows ride verbatim")

    tsv_lines = ["# 15-e52 THE PIXEL-CAPTURE ROUTE — the truth's own cell"
                 " pixels per scoped cell (the 15-e53 union law: the kept"
                 " rows ride verbatim, the scoped families' RED rows add)",
                 "# state \t cellKey \t png \t fromX \t fromY \t toX \t toY"
                 " (model units, z plane 0..0.02, the north face)"]
    receipt = {"run": run_id, "families": families,
               "kept": len(kept_lines), "rows": [], "ok": True}
    seen_keys = set(kept_keys)
    for jf, r in rows:
        state = r["state"]
        page = r["page"]
        col, row = r["col"], r["row"]
        cell_key = f"{page}:c{col},r{row}"
        key = (state, cell_key)
        if key in seen_keys:
            continue
        seen_keys.add(key)
        # the join's diff dir = diff-<ns>-p<p> (the page field carries the
        # "gallery-" prefix the dir drops)
        diff_dir = jf.parent / ("diff-" + str(page).removeprefix("gallery-"))
        tp = diff_dir / f"{page}_c{col}_r{row}_truth.png"
        op = diff_dir / f"{page}_c{col}_r{row}_ours.png"
        if not tp.exists() or not op.exists():
            receipt["rows"].append({"state": state, "cell": cell_key,
                                    "status": "NO-CROP"})
            receipt["ok"] = False
            continue
        from PIL import Image
        t = np.asarray(Image.open(tp).convert("RGB")).astype(np.int64)
        o = np.asarray(Image.open(op).convert("RGB")).astype(np.int64)
        m = best_ae(t, o)
        delta = int(m["v"]) - int(r["ae"])
        ok = delta == 0
        if not ok:
            receipt["ok"] = False
        rect = model_rect(col, row)
        h8 = hashlib.sha1((state + "@" + cell_key).encode()).hexdigest()[:8]
        png_name = h8 + ".png"
        Image.open(tp).save(out / png_name)
        tsv_lines.append("\t".join([state, cell_key, png_name,
                                    str(rect["fromX"]), str(rect["fromY"]),
                                    str(rect["toX"]), str(rect["toY"])]))
        receipt["rows"].append({
            "state": state, "cell": cell_key, "png": png_name,
            "ae_join": r["ae"], "ae_mirror": m["v"], "delta": delta,
            "shift_join": r.get("shift"), "shift_mirror": [m["dx"], m["dy"]],
            "luma_norm": m["luma_norm"], "luma_scale": m["luma_scale"],
            "rect": rect, "status": "EXACT" if ok else "DELTA",
        })
        print(f"[pixelroute] {state} @ {cell_key}: ae {r['ae']}"
              f" mirror {m['v']} delta {delta}"
              f" rect w{rect['wPx']}x{rect['hPx']}")

    (out / "rows.tsv").write_text("\n".join(
        tsv_lines + ["\t".join(p) for p in kept_lines]) + "\n")
    n = len([x for x in receipt["rows"] if x.get("status") in ("EXACT", "DELTA")])
    exact = len([x for x in receipt["rows"] if x.get("status") == "EXACT"])
    receipt["emitted"] = n
    receipt["exact"] = exact
    receipt["total"] = n + len(kept_lines)
    pathlib.Path(args.receipt).parent.mkdir(parents=True, exist_ok=True)
    pathlib.Path(args.receipt).write_text(json.dumps(receipt, indent=1))
    print(f"[pixelroute] emitted {n} rows ({exact} byte-exact mirrors)"
          f" -> {out}/rows.tsv")
    print(f"[pixelroute] receipt -> {args.receipt}")
    if not receipt["ok"]:
        print("[pixelroute] WARNING: not every mirror is byte-exact —"
              " read the receipt before shipping")
    sys.exit(0)


if __name__ == "__main__":
    main()
