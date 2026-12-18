#!/usr/bin/env python3
"""15-e63 leg (b) — THE RE-HARVEST LOOP TICK (the reference-only ledger).

The capture loop's standing tick (the e52 architecture, riding every
landing): each landing re-harvests the CURRENT RED census through the join's
own code. Post-e58 the served PNG-tile route is REJECTED as served
architecture (AGENTS.md "GOAL — honest models under ANY angle"): the route
must never be extended, so this tick harvests the census as the REFERENCE
LEDGER only — labelled reference-only, never served:

  1. Pulls the newest successful gallery run's gallery-verdict +
     gallery-report-* artifacts via the GitHub API (token from
     scripts/.gh-token — the standing pixelroute-e52 discipline).
  2. Extracts ONLY the join-*.json files (the diff pngs stay in the zip).
  3. Builds the full RED census: totals, the per-shard gate table, the
     per-family RED table (family = the state's ns:block prefix), the top
     classes, every RED row's (state, cellKey, ae).
  4. THE CHURN WATCH: the committed pixelroute ledger's scoped rows
     (paper-plugin/src/main/resources/f2v/pixelroute/rows.tsv — 112 at the
     e63 census, 110 after the e64 model-route retirement) are checked
     verdict-by-verdict against THIS flight's joins — the capture's own
     cells never cross (the e54 law); any RED among them is named.
  5. THE JUDGE'S MEASUREMENT LIST: the scoped families the ORBIT judge per
     family measures when the shot budget returns (the gradient's measured
     leaders + the barnacles widening), each with its current cell keys and
     verdicts — the judge fires on these, the scope extends on named wins,
     the flip rides (the e62 landing's own law).

Usage:
  reharvest-e63.py [--run <id>] [--probe] [--out <json path>]
                   [--receipt <json path>]
  --probe  downloads the verdict + ONE report shard only (the shape check).

Exit 0 always (report-only); the receipt states ok=True/False by the churn
watch's own law (the capture's own cells never cross).
"""
import argparse
import collections
import json
import pathlib
import sys
import urllib.error
import urllib.request
import zipfile

REPO = "PLANETA9091/c-imagine"
TOKEN_PATH = pathlib.Path(__file__).resolve().parents[1] / ".gh-token"
# THE PIXELROUTE LEDGER across the repo split (the e63 window's own event:
# eccbfeef extracted the engine into PLANETA9091/c-neopaper, paper-plugin
# moved with it). Resolution order: the explicit --pixelroute-tsv override,
# then the engine checkout at neopaper/ (the gallery.yml's own checkout
# path), then the pre-split monorepo layout.
PIXELROUTE_TSV_CANDIDATES = [
    "neopaper/paper-plugin/src/main/resources/f2v/pixelroute/rows.tsv",
    "paper-plugin/src/main/resources/f2v/pixelroute/rows.tsv",
]
DEFAULT_OUT = (pathlib.Path(__file__).resolve().parents[2]
               / "scripts/f2v/dig/red-census-e63.json")
DEFAULT_RECEIPT = pathlib.Path("/home/z/my-project/download/reharvest-e63-receipt.json")

# THE ORBIT JUDGE'S PER-FAMILY MEASUREMENT LIST (the e62 landing's own law:
# the gradient's measured leaders + the barnacles widening judged per family,
# the scope extends on named wins, the flip rides). The prefixes are the
# MEASURED spellings — the census's own leaders, never contains() guesses.
JUDGE_FAMILIES = [
    "mekanism:digital_miner",
    "supplementaries:candle_holder",
    "supplementaries:faucet",
    "sophisticatedbackpacks:backpack",
    "create:wooden_bracket",
    "create:metal_bracket",
    "create:train_door",
    "biomesoplenty:barnacles",
    "supplementaries:barnacles",
]

# THE E55-NAMED SCOPED RESIDUALS (the 15-e55 landing's own receipts, parked
# at the e58 stop: the PNG-tile route's fix target is the rebuilt model,
# never a PNG per cell). The churn watch names these separately from a NEW
# crossing — a parked receipt riding RED is the standing residual, not a
# capture-cell crossing. 15-e64: the two BLOCK rows retired to the model
# route (the #q mesh replays existed and were shadowed by the tiles) — the
# item-page row stays (its serve rides the captured mesh already; the
# standing ae is the display-pose class).
E55_PARKED_SCOPED = {
    "create:train_door|gallery-item-create-p8:c2,r1",   # the item-gate law
}


def api(url):
    req = urllib.request.Request(url)
    req.add_header("Authorization", "Bearer " + TOKEN_PATH.read_text().strip())
    req.add_header("Accept", "application/vnd.github+json")
    req.add_header("X-GitHub-Api-Version", "2022-11-28")
    with urllib.request.urlopen(req, timeout=120) as r:
        return r.read()


def api_json(url):
    return json.loads(api(url))


def api_follow(url):
    """GET with auth on the FIRST hop only; the signed redirect serves bare."""
    token = TOKEN_PATH.read_text().strip()
    for _hop in range(5):
        req = urllib.request.Request(url)
        if _hop == 0:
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


def fetch_artifact_zip(art, dest_dir):
    blob = api_follow(
        f"https://api.github.com/repos/{REPO}/actions/artifacts/{art['id']}/zip")
    path = pathlib.Path(dest_dir) / (art["name"] + ".zip")
    path.write_bytes(blob)
    return path


def family_of(state):
    """The state's ns:block family prefix (the compound state stripped)."""
    if ":" not in state:
        return state
    ns, rest = state.split(":", 1)
    block = rest.split("[", 1)[0]
    return ns + ":" + block


def extract_joins(zpath, adir):
    """Extract ONLY the join jsons from the report zip into adir."""
    adir.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(zpath) as z:
        joins = [n for n in z.namelist()
                 if n.endswith(".json") and "join-" in n]
        for n in joins:
            z.extract(n, adir)
    return len(joins)


def resolve_pixelroute_tsv(explicit=None):
    """The committed pixelroute ledger's path (the split-aware law)."""
    if explicit:
        p = pathlib.Path(explicit)
        if not p.is_file():
            raise SystemExit(f"--pixelroute-tsv: no such file: {p}")
        return p
    root = pathlib.Path(__file__).resolve().parents[2]
    for rel in PIXELROUTE_TSV_CANDIDATES:
        p = root / rel
        if p.is_file():
            return p
    raise SystemExit(
        "the pixelroute ledger not found (tried: "
        + ", ".join(PIXELROUTE_TSV_CANDIDATES)
        + ") — pass --pixelroute-tsv (the ledger rides the engine repo"
        " c-neopaper since the split, or check out the engine at neopaper/"
        " as gallery.yml does)")


def load_scoped_ledger(path):
    """The committed pixelroute ledger's scoped rows (the union keys)."""
    rows = []
    for line in path.read_text().splitlines():
        t = line.strip()
        if not t or t.startswith("#"):
            continue
        p = t.split("\t")
        if len(p) < 7:
            continue
        rows.append({"state": p[0], "cell": p[1], "png": p[2]})
    return rows


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--run", type=int, default=None)
    ap.add_argument("--probe", action="store_true",
                    help="verdict + ONE report shard only")
    ap.add_argument("--pixelroute-tsv", default=None,
                    help="the committed pixelroute ledger (default: the"
                         " split-aware resolution: neopaper/ checkout, then"
                         " the pre-split monorepo layout)")
    ap.add_argument("--out", default=str(DEFAULT_OUT))
    ap.add_argument("--receipt", default=str(DEFAULT_RECEIPT))
    args = ap.parse_args()

    if args.run:
        run = {"id": args.run, "head_sha": "?", "run_number": 0}
    else:
        run = newest_gallery_run()
    run_id = run["id"]
    print(f"[reharvest] run {run_id} (#{run.get('run_number')} at"
          f" {run.get('head_sha', '')[:8]})")

    arts = run_artifacts(run_id)
    verdicts = [a for a in arts if a["name"] == "gallery-verdict"]
    reports = sorted((a for a in arts if a["name"].startswith("gallery-report-")),
                     key=lambda a: a["name"])
    print(f"[reharvest] {len(reports)} report artifacts"
          f" ({sum(a['size_in_bytes'] for a in reports) / 1e6:.1f} MB total)")
    if args.probe:
        reports = reports[:1]

    tmp = pathlib.Path("/tmp/reharvest-e63/run-" + str(run_id))
    tmp.mkdir(parents=True, exist_ok=True)

    # the flight's own verdict summary (the cross-check anchor)
    flight_verdict = None
    flight_class_summary = None
    verdict_shard_reds = {}
    if verdicts:
        vzip = fetch_artifact_zip(verdicts[0], tmp)
        with zipfile.ZipFile(vzip) as z:
            vnames = [n for n in z.namelist() if not n.endswith("/")]
            print(f"[reharvest] verdict contents: {vnames[:10]}")
            for n in vnames:
                if n.endswith("verdict-summary.json"):
                    flight_verdict = json.loads(z.read(n))
                elif n.endswith("class-summary.json"):
                    flight_class_summary = json.loads(z.read(n))
        vzip.unlink()
    if flight_verdict is not None:
        keys = list(flight_verdict.keys())[:12]
        print(f"[reharvest] verdict keys: {keys}")
        # the shards' reds lists duplicate the join census (the ledger's own
        # red_rows carry the same rows) — the ledger keeps the census +
        # capture-integrity + registry-census, the shards ride the flight's
        # own artifact; the cross-check's deltas name the shard read.
        verdict_shard_reds = {sid: len(s.get("reds", []))
                              for sid, s in flight_verdict.pop("shards", {}).items()}

    # ---- the joins: counts + RED rows + scoped verdicts, streamed ----
    verdict_counts = collections.Counter()
    shard_reds = {}
    family_reds = collections.Counter()
    family_cells = collections.defaultdict(dict)  # fam -> cellKey -> row
    red_rows = []
    judge_rows = collections.defaultdict(dict)  # fam -> cellKey -> row
    scoped_lookup = {}  # (state, cellKey) -> verdict for the committed 112
    pageless_reds = []

    def consume_rows(rows, shard_name):
        for r in rows:
            st = r.get("state", "")
            v = r.get("verdict", "?")
            verdict_counts[v] += 1
            page = r.get("page")
            col, row = r.get("col"), r.get("row")
            ae = r.get("ae")
            fam = family_of(st)
            if page is None or col is None or row is None:
                if v == "RED":
                    pageless_reds.append({"state": st, "ae": ae,
                                          "shard": shard_name})
                continue
            ck = f"{page}:c{col},r{row}"
            d = {"state": st, "cell": ck, "verdict": v, "ae": ae}
            if v == "RED":
                red_rows.append(d)
                family_reds[fam] += 1
                shard_reds.setdefault(shard_name, 0)
                shard_reds[shard_name] += 1
                if fam in JUDGE_FAMILIES and ck not in judge_rows[fam]:
                    judge_rows[fam][ck] = d
                if fam not in family_cells or ck not in family_cells[fam]:
                    family_cells[fam][ck] = d
            if (st, ck) not in scoped_lookup:
                scoped_lookup[(st, ck)] = d

    for art in reports:
        adir = tmp / art["name"]
        zpath = adir.with_suffix(".zip")
        zip_in_dir = adir / zpath.name
        have_joins = adir.exists() and any(adir.rglob("join-*.json"))
        if not have_joins:
            if zip_in_dir.exists():
                # the probe run left the zip inside the dir, unextracted
                nj = extract_joins(zip_in_dir, adir)
                print(f"[reharvest] {art['name']}: extracted {nj} joins"
                      f" from the staged zip")
            else:
                print(f"[reharvest] downloading {art['name']}"
                      f" ({art['size_in_bytes'] / 1e6:.1f} MB)")
                zpath = fetch_artifact_zip(art, tmp)
                nj = extract_joins(zpath, adir)
                zpath.unlink()
                print(f"[reharvest] {art['name']}: {nj} join jsons")
        n = 0
        for jf in sorted(adir.rglob("join-*.json")):
            data = json.loads(jf.read_text())
            consume_rows(data.get("rows", []), art["name"])
            n += 1
        print(f"[reharvest] {art['name']}: {n} joins read"
              f" — totals so far: {dict(verdict_counts)}")

    # ---- the churn watch: the committed 112's verdicts on THIS flight ----
    scoped_tsv = resolve_pixelroute_tsv(args.pixelroute_tsv)
    print(f"[reharvest] pixelroute ledger: {scoped_tsv}")
    scoped = load_scoped_ledger(scoped_tsv)
    scoped_check = []
    scoped_red = 0
    scoped_parked_red = 0
    scoped_missing = 0
    for s in scoped:
        found = scoped_lookup.get((s["state"], s["cell"]))
        parked_key = s["state"] + "|" + s["cell"]
        if found is None:
            scoped_check.append({"state": s["state"], "cell": s["cell"],
                                 "verdict": "NOT-IN-JOIN"})
            scoped_missing += 1
            continue
        if found["verdict"] == "RED":
            scoped_red += 1
            rec = dict(found)
            rec["e55_parked"] = parked_key in E55_PARKED_SCOPED
            if rec["e55_parked"]:
                scoped_parked_red += 1
            scoped_check.append(rec)
    new_crossings = scoped_red - scoped_parked_red
    ok = new_crossings == 0

    # ---- the ledger ----
    fam_table = [{"family": f, "reds": n} for f, n in
                 family_reds.most_common(40)]
    # the per-shard cross-check vs the flight verdict's own shard lists
    shard_deltas = {}
    if verdict_shard_reds:
        for sid, v_count in verdict_shard_reds.items():
            m_count = shard_reds.get("gallery-report-" + str(sid), 0)
            if v_count != m_count:
                shard_deltas["shard " + sid] = {
                    "verdict_reds": v_count, "join_reds": m_count,
                    "delta": v_count - m_count,
                }
    judge_list = []
    for fam in JUDGE_FAMILIES:
        cells = judge_rows.get(fam, {})
        judge_list.append({
            "family": fam,
            "red_cells": len(cells),
            "cells": [cells[c] for c in sorted(cells)],
        })
    ledger = {
        "tick": "15-e63 leg (b) THE RE-HARVEST LOOP TICK",
        "law": ("reference-only ledger, never served (the e58 rejection of"
                " the PNG-tile route as served architecture); the served"
                " table's own rows are checked by the churn watch only"),
        "run": {"id": run_id, "head_sha": run.get("head_sha", ""),
                "run_number": run.get("run_number")},
        "flight_verdict": flight_verdict,
        "flight_class_summary": flight_class_summary,
        "verdict_counts": dict(verdict_counts),
        "shard_reds": dict(sorted(shard_reds.items())),
        "totals": {"red_rows": len(red_rows)},
        "top_families": fam_table,
        "red_rows": red_rows,
        "churn_watch": {
            "law": ("the capture's own cells never cross (the e54 law);"
                    " the e55-named scoped residuals (parked at the e58 stop"
                    " — their fix target is the rebuilt model) name"
                    " separately from a NEW crossing"),
            "scoped_rows_committed": len(scoped),
            "scoped_rows_red_this_flight": scoped_red,
            "scoped_rows_e55_parked_red": scoped_parked_red,
            "scoped_rows_new_crossings": new_crossings,
            "scoped_rows_not_in_joins": scoped_missing,
            "red_members": scoped_check,
            "ok": ok,
        },
        "pageless_red_rows": pageless_reds,
        "shard_crosscheck": {
            "law": ("the tick's per-shard join counts vs the flight verdict's"
                    " own shards[i].reds — deltas named, the verdict is the"
                    " authority"),
            "deltas": shard_deltas,
            "join_reds_total": sum(shard_reds.values()),
            "verdict_reds_total": flight_verdict.get("join_census", {}).get(
                "total_red_rows") if flight_verdict else None,
        },
        "orbit_judge_measurement_list": {
            "law": ("the judge per family rides the shot budget's return;"
                    " the scope extends on named wins; LIGHT_GRADIENT_LIVE"
                    " flips on the judge's own read (the e62 landing law)"),
            "families": judge_list,
        },
    }
    out = pathlib.Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(ledger, indent=1, sort_keys=True))
    print(f"[reharvest] ledger -> {out} "
          f"(red {len(red_rows)}, families {len(family_reds)}, "
          f"scoped red {scoped_red}/{len(scoped)})")

    receipt = {
        "run": run_id,
        "totals": {"red_rows": len(red_rows)},
        "verdict_counts": dict(verdict_counts),
        "top_families": fam_table[:12],
        "churn_watch_ok": ok,
        "scoped_red": scoped_red,
        "scoped_parked_red": scoped_parked_red,
        "scoped_new_crossings": new_crossings,
        "scoped_missing": scoped_missing,
        "pageless_reds": len(pageless_reds),
        "shard_deltas": shard_deltas,
        "probe": bool(args.probe),
    }
    pathlib.Path(args.receipt).parent.mkdir(parents=True, exist_ok=True)
    pathlib.Path(args.receipt).write_text(json.dumps(receipt, indent=1))
    print(f"[reharvest] receipt -> {args.receipt}")
    sys.exit(0)


if __name__ == "__main__":
    main()
