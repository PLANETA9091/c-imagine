#!/usr/bin/env python3
"""Offline fixtures A-J (+extras) for orbit-readout.py (agent-180 SS10).

Step-0 schema pinning (agent-180 SS9 Step 0), from real pulls of
49338769618 (target) + 49173357434 (baseline) via `gh run download`
into /tmp/opencode/run49338769618{,-step0 trees}, 2026-12-14:

- verdict-summary.json: {"shards": {"0".."15": {"gate": int(0/1),
  "join_pages": int, "reds": ["state ae=N", ...]}}, "coverage": "see log",
  "join_census": {...}, "law": str, "registry_census": {...},
  "capture_integrity": {...}}. Per-shard gate.json mirrors shards[si]
  ({shard, gate, join_pages, reds}). Real target: shard "2" gate=1,
  join_pages=0, all other shards gate=0 -- explained by the failed
  `gallery truth s2` / `gallery ours s2` jobs (MG-3e PASS shape).
- diag-torch/night + join-fluid/item rows: top-level {cells, skipped,
  red, dynamic, spill, animated, family_demoted, dissolved_race, gate,
  verdict (page verdict), rows:[{page,col,row,state,ae,shift,verdict,
  luma_norm,luma_fit,luma_mode,luma_scale,dyn_spill,dyn_family,
  self_ae}]}. Flip night/torch rows are PAGE-verdict counts.
- Baseline fluid RED set (p0+p1, complete): exactly 8 --
  mekanism:chlorine, ethene, flowing_chlorine, flowing_ethene,
  flowing_hydrofluoric_acid, flowing_hydrogen, hydrofluoric_acid,
  hydrogen. Target 49338769618: all 36 fluid rows ANIMATED (82 PASS real).
- Baseline torch: unfiltered RED/SPILL rows number in the dozens
  (agent-11 partial shards 0-9: RED33+SPILL3 rows; agent-77 full census:
  61 of 71 torch REDs are non-window). The spec's RED3+SPILL1 shape is
  the *window* subset (bare id contains "_window", agent-77 census):
  create:acacia_window RED, acacia_window_pane[3-arm] RED,
  bamboo_window_pane[3-arm] RED, acacia_window_pane[1-arm] SPILL.
  86-1 encodes that filter (TORCH_WINDOW_TOKEN) and records the
  unfiltered split in evidence. Real target: acacia_window +
  bamboo pane cleared, both acacia_window_pane states unmoved (86 FAIL).
- orbit-<tag>.json: {subject:{tag,kind,ns,page,cell,state_exact,
  state_match,gate_class,legit_flat,legit_reason,bbox,bbox_source,dyn},
  angles:[{name,az,el,tpv...,verdict(GREEN/RED/ANIMATED/STRUCTURAL),
  ae,gate,budget_per_px,shift,global_shift,inner_area,crop,self_ae,
  error?}], receipts:{nochannel:{pass,path(placed>=1|delta-gate|
  page-lane-done),placed,picked[],cmds,no_pack_cmd_warnings,
  no_pack_cmd_warning_lines,delta_gate_lines,page_lane_done_lines},
  anti_px:{pass,refs[{cmd,stateId,modelRef}],px_refs,
  compound_pixel_states,missing_resolved_cmds}, quad_count:{pass,
  status(pass|mismatch|N/A-named|structural|no-cmds),capture,
  zero_area,served,delta,rows[],route?}, facet:{pass,waived,
  legit_flat,legit_reason,distinct_count,depth_blocks,source}},
  structural_errors[], false_receipts[], red_angles[],
  animated_angles[], structural_angles[], verdict}.
  Real pilot: orbit-supp-timber-brace.json PRESENT but
  ORBIT-STRUCTURAL on all six angles (missing shot PNGs), pjoin rc=3,
  budget_per_px=38.17 (within 0.2 of 38.2), all four receipts pass
  with nochannel path="placed>=1". F4 therefore keys on the path
  *field* (orbit-diff's nochannel note prose mentions page-lane on
  every receipt -- a whole-text scan false-fires, Step-0 proven).
  Tolerant alias lookup (case-insensitive) is used only for receipt
  sub-fields (pass/delta/capture/zero_area/served/status/route/waived)
  via the RECEIPT_ALIASES/FIELD_ALIASES tables in orbit-readout.py.
- resolved.tsv: NOT present in gallery-report-*/wall-*-meta-*/
  gallery-verdict artifacts of the minimal pull; the real file is
  visual-gallery.resolved.tsv (seed-pack). Locator accepts
  resolved.tsv / *.resolved.tsv / *resolved*.tsv (basename-filtered).
- class-summary.json: list of {class,ns,pages,eff,green,red,
  green_pct,skipped,demoted,state} (flip-report.py output shape).

Spec-text discrepancies resolved in favour of the concrete cases
(flagged for coordinator):
 1. Exit precedence: SS3.5 heading says 1>3>2>0, but fixture A and the
    SS3.5 consequence (real 49338769618 must exit 2) both require FAIL
    (2) to outrank INCONCLUSIVE (3) when a FAIL arbiter exists.
    Implemented 1 > 2 > 3 > 0 with strict-HOLD MANUAL -> 2, HOLD-by-
    INCONCLUSIVE-only -> 3 (SS7 parenthetical, fixture I/E shapes).
 2. Merge verdict on FAIL arbiters: SS7 rollup FAIL (140's narrative
    "HOLD" dispositioned to FAIL once readouts exist; fixture A's
    "HOLD->FAIL rollup" wording). Real pull: merge_gate FAIL.
 3. Fixture E shorthand names 81-2 INCONCLUSIVE; per SS6.1 algorithm
    81-2 is target-only (resolved scan) and the baseline-dependent
    81 check is 81-4. Tests assert 81-4 (and 82-1/86-1/86-2 per spec).
 4. 86-1 window filter (above); MG-1 remote half unchecked ->
    INCONCLUSIVE, merge-base sub MANUAL unless --main-sha verifies.

No network, no `gh` (fixture J removes it from PATH). Fixture B builds
a local bare git origin so --check-remote/--main-sha verify offline.
"""
import json
import os
import pathlib
import shutil
import subprocess
import sys
import tempfile

sys.dont_write_bytecode = True
HERE = pathlib.Path(__file__).resolve().parent
SCRIPT = HERE / "orbit-readout.py"
DEFAULT_SHA = "0dc7f55fda60dbdbfc9e1e76adfdf25cca27c5f6"
DEFAULT_BRANCH = "integration/workers-81-87-20261214"
PILOT_STATE = ("supplementaries:timber_brace[flipped=true,has_block=true,"
               "light_level=1,waterlogged=false]")
FLUID8 = ["mekanism:chlorine", "mekanism:ethene", "mekanism:flowing_chlorine",
          "mekanism:flowing_ethene", "mekanism:flowing_hydrofluoric_acid",
          "mekanism:flowing_hydrogen", "mekanism:hydrofluoric_acid",
          "mekanism:hydrogen"]
WIN4 = [("create:acacia_window", "RED"),
        ("create:acacia_window_pane[east=true,north=true,south=true,waterlogged=false,west=false]", "RED"),
        ("create:bamboo_window_pane[east=true,north=true,south=true,waterlogged=false,west=false]", "RED"),
        ("create:acacia_window_pane[east=true,north=false,south=false,waterlogged=false,west=false]", "SPILL")]
NIGHT_ROWS = [("create:acacia_window", "GREEN"),
              ("create:analog_lever[face=floor,facing=south]", "RED"),
              ("create:barrel", "GREEN"),
              ("create:acacia_window_pane[east=true,north=false,south=false,waterlogged=false,west=false]", "SPILL")]

RESULTS = []


def expect(name, cond, detail=""):
    RESULTS.append((name, bool(cond)))
    print(f"  {'OK' if cond else 'FAIL'}: {name}" + ("" if cond or not detail else f" -- {detail}"))
    return bool(cond)


def wjson(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=1) + "\n", encoding="utf-8")


def wtext(path, text):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8")


def jrow(state, verdict, page="gallery-create-p0"):
    return {"page": page, "col": 0, "row": 0, "state": state, "ae": 1000,
            "shift": [0, 0], "verdict": verdict, "luma_norm": False,
            "luma_fit": False, "luma_mode": False, "luma_scale": 1.0,
            "dyn_spill": verdict == "SPILL", "dyn_family": False,
            "self_ae": [0, 0]}


def flip_rows(target):
    item_c = {"class": "item", "ns": "create", "pages": 10, "eff": 699,
              "green": 646, "red": 50, "green_pct": 92.418, "skipped": 0,
              "demoted": 3, "state": "NEAR (>=90%)"}
    item_m = {"class": "item", "ns": "mekanism", "pages": 5, "eff": 381,
              "green": 366, "red": 13, "green_pct": 96.063, "skipped": 0,
              "demoted": 2, "state": "NEAR (>=90%)"}
    if target:
        fluid = {"class": "fluid", "ns": "mekanism", "pages": 2, "eff": 36,
                 "green": 0, "red": 0, "green_pct": 0.0, "skipped": 0,
                 "demoted": 36, "state": "GATED (0 red, 36 demoted report-only)"}
        torch = {"class": "torch", "ns": "create", "pages": 16, "eff": 16,
                 "green": 16, "red": 0, "green_pct": 100.0, "skipped": 0,
                 "demoted": 0, "state": "FLIP-CANDIDATE (0 red)"}
    else:
        fluid = {"class": "fluid", "ns": "mekanism", "pages": 2, "eff": 36,
                 "green": 0, "red": 8, "green_pct": 0.0, "skipped": 0,
                 "demoted": 28, "state": "MEASURED"}
        torch = {"class": "torch", "ns": "create", "pages": 16, "eff": 16,
                 "green": 5, "red": 11, "green_pct": 31.25, "skipped": 0,
                 "demoted": 0, "state": "MEASURED"}
    night = {"class": "night", "ns": "create", "pages": 16, "eff": 16,
             "green": 8, "red": 8, "green_pct": 50.0, "skipped": 0,
             "demoted": 0, "state": "MEASURED"}
    block_c = {"class": "block", "ns": "create", "pages": 408, "eff": 16548,
               "green": 16148, "red": 263, "green_pct": 97.583, "skipped": 14841,
               "demoted": 137, "state": "NEAR (>=90%)"}
    block_s = {"class": "block", "ns": "supplementaries", "pages": 245,
               "eff": 10205, "green": 9663, "red": 297, "green_pct": 94.689,
               "skipped": 8640, "demoted": 245, "state": "NEAR (>=90%)"}
    return [item_c, item_m, fluid, torch, night, block_c, block_s]


def orbit_obj(mode):
    angles = []
    for nm in ("front", "back", "left", "right", "top", "iso"):
        a = {"name": nm, "verdict": "GREEN", "ae": 10, "gate": 100,
             "budget_per_px": 38.17, "shift": [0, 0], "global_shift": [0, 0],
             "self_ae": [0, 0], "inner_area": 2500}
        if mode == "s1i" and nm != "front":
            a["verdict"] = "RED"
            a["ae"] = 500
        angles.append(a)
    receipts = {
        "nochannel": {"pass": True, "path": "placed>=1", "placed": 1,
                      "picked": [{"cmd": "1.0", "state": PILOT_STATE}],
                      "cmds": ["1.0"], "no_pack_cmd_warnings": 0,
                      "no_pack_cmd_warning_lines": []},
        "anti_px": {"pass": True, "refs": [{"cmd": "1.0", "stateId": PILOT_STATE,
                                            "modelRef": "c-imagine:gallery/g1"}],
                    "px_refs": [], "compound_pixel_states": []},
        "quad_count": {"pass": True, "status": "pass", "capture": 4,
                       "zero_area": 1, "served": 3, "delta": 0, "rows": []},
        "facet": {"pass": True, "waived": False, "legit_flat": False,
                  "distinct_count": 3, "depth_blocks": 1.0},
    }
    obj = {"subject": {"tag": "supp-timber-brace", "kind": "block",
                       "ns": "supplementaries", "page": 226, "cell": [1, -48, 9],
                       "state_exact": PILOT_STATE, "state_match": PILOT_STATE,
                       "gate_class": "block", "legit_flat": False,
                       "legit_reason": "", "bbox": [1.0, 1.0, 1.0],
                       "dyn": True},
           "angles": angles, "receipts": receipts, "structural_errors": [],
           "false_receipts": [], "red_angles": [], "animated_angles": [],
           "structural_angles": [], "verdict": "ORBIT-GREEN"}
    if mode == "s1i":
        obj["verdict"] = "ORBIT-RED"
        obj["red_angles"] = ["back", "left", "right", "top", "iso"]
    elif mode == "structural":
        obj["verdict"] = "ORBIT-STRUCTURAL"
        obj["angles"][0]["verdict"] = "STRUCTURAL"
        obj["angles"][0]["ae"] = None
        obj["angles"][0]["error"] = "unreadable shot (missing front.png)"
        obj["structural_angles"] = ["front"]
        obj["structural_errors"] = ["unreadable shot (missing front.png)"]
    elif mode == "falsifier5":
        obj["verdict"] = "ORBIT-FALSE"
        obj["false_receipts"] = ["anti_px"]
        obj["receipts"]["anti_px"] = {
            "pass": False,
            "refs": [{"cmd": "1.0", "stateId": PILOT_STATE,
                      "modelRef": "c-imagine:gallery/px7"}],
            "px_refs": ["c-imagine:gallery/px7"],
            "compound_pixel_states": []}
    return obj


def build_baseline(root):
    wjson(root / "v" / "class-summary.json", flip_rows(False))
    wjson(root / "r" / "join-fluid-mekanism-p0.json",
          {"rows": [jrow(s, "RED", "gallery-fluid-mekanism-p0") for s in FLUID8] +
                    [jrow("mekanism:brine", "ANIMATED", "gallery-fluid-mekanism-p0"),
                     jrow("mekanism:basic_fluid_tank", "GREEN", "gallery-fluid-mekanism-p0")]})
    torch_rows = [jrow(s, v) for s, v in WIN4] + \
        [jrow("create:analog_lever[face=floor,facing=south]", "RED"),
         jrow("create:birch_window", "GREEN")]
    wjson(root / "r" / "diag-torch-create-p0.json", {"rows": torch_rows})
    wjson(root / "r" / "diag-night-create-p0.json",
          {"rows": [jrow(s, v) for s, v in NIGHT_ROWS]})


def build_target(root, *, sha, branch, conclusion="success", failed_jobs=False,
                 orbit="green", npe=False, corrupt_class=False, dup_class=False,
                 verdict_summary="ok", with_orbit=True):
    jobs = []
    if failed_jobs:
        jobs = [
            {"name": "gallery truth s2", "databaseId": 111, "conclusion": "failure",
             "steps": [{"name": "orbit truth - pilot subjects (agent-110 O6)",
                        "conclusion": "failure"}]},
            {"name": "gallery ours s2", "databaseId": 222, "conclusion": "failure",
             "steps": [{"name": "orbit replay - pilot subjects (agent-110 galleryisopage one-cell)",
                        "conclusion": "failure"}]},
            {"name": "gallery verdict (coverage gate + shard gates)",
             "databaseId": 333, "conclusion": "failure",
             "steps": [{"name": "THE COVERAGE GATE + the merged shard verdict",
                        "conclusion": "failure"}]},
        ]
    else:
        jobs = [{"name": "gallery truth s2", "databaseId": 111,
                 "conclusion": "success", "steps": []},
                {"name": "gallery verdict (coverage gate + shard gates)",
                 "databaseId": 333, "conclusion": "success", "steps": []}]
    wjson(root / "meta" / "run-view.json",
          {"status": "completed", "conclusion": conclusion, "headSha": sha,
           "headBranch": branch, "event": "workflow_dispatch",
           "createdAt": "2026-12-14T16:44:53Z",
           "url": f"https://github.com/PLANETA9091/c-imagine/actions/runs/999"})
    wjson(root / "meta" / "jobs.json", {"jobs": jobs})
    wjson(root / "meta" / "artifacts.json",
          {"artifacts": [{"name": "gallery-verdict", "size_in_bytes": 10, "expired": False},
                         {"name": "gallery-report-2", "size_in_bytes": 10, "expired": False}]})
    if corrupt_class:
        wtext(root / "v" / "class-summary.json", '[{"class": "item", "ns": "cre')
    else:
        wjson(root / "v" / "class-summary.json", flip_rows(True))
    if dup_class:
        alt = flip_rows(True)
        alt[0] = dict(alt[0], green=1)
        wjson(root / "v2" / "class-summary.json", alt)
    if verdict_summary == "ok":
        vs = {"shards": {str(i): {"gate": 0, "join_pages": 10, "reds": []}
                         for i in range(16)},
              "coverage": "ok", "law": "15-e32"}
    elif verdict_summary == "failed-explained":
        vs = {"shards": {str(i): {"gate": 0, "join_pages": 10, "reds": []}
                         for i in range(16)},
              "coverage": "see log", "law": "15-e32"}
        vs["shards"]["2"] = {"gate": 1, "join_pages": 0, "reds": []}
    else:  # empty
        vs = {}
    wjson(root / "v" / "verdict-summary.json", vs)
    wjson(root / "r" / "gate.json", {"shard": "2", "gate": 0, "join_pages": 3, "reds": []})
    wjson(root / "r" / "join-fluid-mekanism-p0.json",
          {"rows": [jrow(s, "ANIMATED", "gallery-fluid-mekanism-p0") for s in FLUID8] +
                    [jrow("mekanism:brine", "ANIMATED", "gallery-fluid-mekanism-p0"),
                     jrow("mekanism:basic_fluid_tank", "GREEN", "gallery-fluid-mekanism-p0")]})
    cleared = [(s, "GREEN") for s, _v in WIN4]
    wjson(root / "r" / "diag-torch-create-p0.json",
          {"rows": [jrow(s, v) for s, v in cleared] +
                    [jrow("create:analog_lever[face=floor,facing=south]", "RED"),
                     jrow("create:birch_window", "GREEN")]})
    wjson(root / "r" / "diag-night-create-p0.json",
          {"rows": [jrow(s, v) for s, v in NIGHT_ROWS]})
    wtext(root / "m" / "resolved.tsv",
          "create:widget@gallery-item-create-p3:c1,r2\t1.0\tc-imagine:gallery/g1\t0\t0\tfalse\n"
          "create:widget@gallery-item-create-p3:c2,r2\t2.0\tc-imagine:gallery/g2\t0\t0\tfalse\n"
          "create:plain\t3.0\tc-imagine:gallery/g3\t0\t0\tfalse\n")
    boot = ("[INFO] f2v gallerypage-item create p3 -> placed=10 nochannel=0 cells=10\n")
    if npe:
        boot += ('[ERROR] f2v gallery: Cannot invoke "java.lang.Float.floatValue" '
                 'because "x" is null (galleryPageItem)\n')
    wtext(root / "m" / "boot.log", boot)
    if with_orbit:
        wjson(root / "r" / "orbit-supp-timber-brace.json", orbit_obj(orbit))
    else:
        wtext(root / "r" / "pjoin-orbit" / "00001.rc", "3\n")
        wtext(root / "r" / "pjoin-orbit" / "00001.log",
              "orbit-diff: ORBIT-STRUCTURAL tag=supp-timber-brace -> gallery-report/orbit-supp-timber-brace.json\n")


def make_git_fixture(base):
    bare = base / "origin.git"
    work = base / "work"
    bare.mkdir(parents=True)
    work.mkdir(parents=True)
    def git(*args, cwd):
        subprocess.run(["git", "-c", "user.email=t@t", "-c", "user.name=t", *args],
                       cwd=str(cwd), check=True, capture_output=True, text=True)
    git("init", "--bare", "-q", str(bare), cwd=base)
    git("init", "-q", "-b", "test-tip", cwd=work)
    git("commit", "-q", "--allow-empty", "-m", "ancestor", cwd=work)
    anc = subprocess.run(["git", "rev-parse", "HEAD"], cwd=str(work),
                         capture_output=True, text=True, check=True).stdout.strip()
    git("commit", "-q", "--allow-empty", "-m", "tip", cwd=work)
    tip = subprocess.run(["git", "rev-parse", "HEAD"], cwd=str(work),
                         capture_output=True, text=True, check=True).stdout.strip()
    git("remote", "add", "origin", str(bare), cwd=work)
    git("push", "-q", "origin", "test-tip", cwd=work)
    return work, tip, anc, "test-tip"


def run_readout(label, tgt, base, report_dir, *, sha, branch, gitwork=None,
                anc=None, battery=None, gyml=None, strict=True, attest=True,
                check_remote=True, extra=None, env=None, use_subject_tsv=None):
    argv = [sys.executable, str(SCRIPT), "local", "--out", str(tgt),
            "--expect-sha", sha, "--expect-branch", branch,
            "--report-json", str(report_dir / f"{label}.json"),
            "--report-md", str(report_dir / f"{label}.md")]
    if base:
        argv += ["--baseline-dir", str(base)]
    if gitwork:
        argv += ["--ref-dir", str(gitwork)]
    if anc:
        argv += ["--main-sha", anc]
    if battery:
        argv += ["--battery-json", str(battery)]
    if gyml:
        argv += ["--gallery-yml", str(gyml)]
    if check_remote:
        argv.append("--check-remote")
    if attest:
        argv.append("--attest-postmerge")
    if strict:
        argv.append("--strict-merge-gate")
    if use_subject_tsv:
        argv += ["--subjects-tsv", str(use_subject_tsv)]
    if extra:
        argv += extra
    r = subprocess.run(argv, capture_output=True, text=True, env=env)
    report, md = None, ""
    jp = report_dir / f"{label}.json"
    mp = report_dir / f"{label}.md"
    if jp.is_file():
        report = json.loads(jp.read_text(encoding="utf-8"))
    if mp.is_file():
        md = mp.read_text(encoding="utf-8")
    return r.returncode, report, md, r.stdout, r.stderr


def find_check(report, cid):
    if report is None:
        return None
    for c in report["merge_gate"]["items"]:
        if c["id"] == cid:
            return c
    for arb in report["arbiters"].values():
        for c in arb.get("checks", []) or []:
            if c["id"] == cid:
                return c
        for subj in arb.get("subjects", []) or []:
            for c in subj["checks"]:
                if c["id"] == cid:
                    return c
    return None


def status_of(report, cid):
    c = find_check(report, cid)
    return c["status"] if c else None


def arb_verdict(report, key):
    return report["arbiters"][key]["verdict"] if report else None


def md_has_ids(md, label):
    missing = [i for i in ("81-1", "82-1", "86-1", "111-0", "111-5", "MG-1", "MG-7")
               if i not in md]
    expect(f"{label}: md contains check ids", not missing, f"missing {missing}")


def main():
    with tempfile.TemporaryDirectory(prefix="orbit-readout-test-") as tdname:
        td = pathlib.Path(tdname)
        gitwork, tip_sha, anc_sha, git_branch = make_git_fixture(td / "gitfix")
        gyml = td / "gallery.yml"
        wtext(gyml, "- name: orbit join - pilot subjects\n"
                    "  run: pjoin 0 python3 scripts/cimscene/orbit-diff.py join --subjects x\n")
        battery = td / "battery.json"
        wjson(battery, {"tip": tip_sha, "ci_run_id": "424242",
                        "commands": [{"cmd": "F2vPack --selftest", "exit": 0},
                                     {"cmd": "LiveLight --selftest", "exit": 0},
                                     {"cmd": "test-gallery-diff.py", "exit": 0}]})
        reports = td / "reports"
        reports.mkdir()

        def fresh(label, **kw):
            tgt, base = td / label / "tgt", td / label / "base"
            build_target(tgt, **kw)
            build_baseline(base)
            return tgt, base

        def btree(label, **over):
            kw = dict(sha=tip_sha, branch=git_branch)
            kw.update(over)
            return fresh(label, **kw)

        # ---- fixture A: pilot-failure replica
        tgt, base = fresh("A", sha=DEFAULT_SHA, branch=DEFAULT_BRANCH,
                          conclusion="failure", failed_jobs=True,
                          orbit="green", with_orbit=False, npe=True,
                          verdict_summary="failed-explained")
        rc, rep, md, so, _se = run_readout("A", tgt, base, reports,
                                           sha=DEFAULT_SHA, branch=DEFAULT_BRANCH)
        expect("A: exit 2", rc == 2, f"rc={rc} out={so}")
        expect("A: 111-0 FAIL (artifact present, orbit absent)",
               status_of(rep, "111-0") == "FAIL")
        expect("A: 81-1 FAIL (Float.floatValue NPE)", status_of(rep, "81-1") == "FAIL")
        expect("A: 111 FAIL + 81 FAIL",
               arb_verdict(rep, "111_orbit") == "FAIL" and arb_verdict(rep, "81_e58") == "FAIL")
        expect("A: merge FAIL rollup (140 HOLD dispositioned)",
               rep and rep["merge_gate"]["verdict"] == "FAIL" and
               status_of(rep, "MG-3a") == "FAIL")
        expect("A: 3 failed jobs recorded",
               rep and len(rep["jobs"]["failed"]) == 3, str(rep and rep["jobs"]))
        expect("A: MG-3e PASS (shard-2 gate explained by s2 jobs)",
               status_of(rep, "MG-3e") == "PASS")
        md_has_ids(md, "A")

        # ---- fixture B: all-green
        tgt, base = btree("B")
        rc, rep, md, so, se = run_readout("B", tgt, base, reports, sha=tip_sha,
                                          branch=git_branch, gitwork=gitwork,
                                          anc=anc_sha, battery=battery, gyml=gyml)
        expect("B: exit 0", rc == 0, f"rc={rc} err={se} out={so}")
        expect("B: all arbiters PASS",
               rep and all(arb_verdict(rep, k) == "PASS" for k in
                           ("81_e58", "82_fs1", "86_livelight", "111_orbit")))
        expect("B: merge PASS", rep and rep["merge_gate"]["verdict"] == "PASS")
        expect("B: MG-1/MG-2/MG-5 PASS",
               status_of(rep, "MG-1") == "PASS" and status_of(rep, "MG-2") == "PASS"
               and status_of(rep, "MG-5") == "PASS")
        expect("B: live_status UNPROVEN in json + md",
               rep and rep["arbiters"]["86_livelight"]["live_status"] == "UNPROVEN"
               and "UNPROVEN" in md)
        fluid_row = next((r for r in rep["flip_rows"]["requested"]
                          if r["class"] == "fluid"), {}) if rep else {}
        expect("B: demotion never rendered green",
               fluid_row.get("state") != "GATED-GREEN (0 red)" and
               "GATED-GREEN" not in str(fluid_row.get("state", "")) and
               fluid_row.get("red") == 0 and fluid_row.get("demoted") == 36,
               str(fluid_row))
        expect("B: stdout shape",
               so.splitlines()[:5] == ["81_e58 PASS", "82_fs1 PASS",
                                       "86_livelight PASS", "111_orbit PASS",
                                       "merge_gate PASS"] and len(so.splitlines()) == 7,
               so)
        md_has_ids(md, "B")
        # determinism: identical bytes on re-run (no --stamp)
        rc2, rep2, md2, _so2, _se2 = run_readout("B2", tgt, base, reports,
                                                 sha=tip_sha, branch=git_branch,
                                                 gitwork=gitwork, anc=anc_sha,
                                                 battery=battery, gyml=gyml)
        b1 = (reports / "B.json").read_bytes()
        b2 = (reports / "B2.json").read_bytes()
        # report paths differ only by filename in values? paths are tree paths, identical.
        expect("B: deterministic json bytes", b1 == b2 and rc2 == 0)
        expect("B: deterministic md bytes",
               (reports / "B.md").read_bytes() == (reports / "B2.md").read_bytes())

        # ---- fixture C: S1(i) baseline
        tgt, base = btree("C", orbit="s1i")
        rc, rep, md, _so, _se = run_readout("C", tgt, base, reports, sha=tip_sha,
                                            branch=git_branch, gitwork=gitwork,
                                            anc=anc_sha, battery=battery, gyml=gyml)
        c1115 = find_check(rep, "111-5") if rep else None
        expect("C: 111 PASS under S1(i) non-front RED baseline",
               arb_verdict(rep, "111_orbit") == "PASS" and status_of(rep, "111-5") == "PASS")
        expect("C: S1(i) named in 111-5 evidence",
               bool(c1115 and "S1(i)" in c1115["actual"]))
        expect("C: exit 0 strict", rc == 0, f"rc={rc}")

        # ---- fixture D: structural
        tgt, base = btree("D", orbit="structural")
        rc, rep, md, _so, _se = run_readout("D", tgt, base, reports, sha=tip_sha,
                                            branch=git_branch, gitwork=gitwork,
                                            anc=anc_sha, battery=battery, gyml=gyml)
        expect("D: 111-2 FAIL + 111 FAIL + exit 2",
               status_of(rep, "111-2") == "FAIL" and
               arb_verdict(rep, "111_orbit") == "FAIL" and rc == 2)

        # ---- fixture E: missing baseline
        tgt, base = btree("E")
        rc, rep, md, _so, _se = run_readout("E", tgt, None, reports, sha=tip_sha,
                                            branch=git_branch, gitwork=gitwork,
                                            anc=anc_sha, battery=battery, gyml=gyml)
        expect("E: 82-1/86-1/86-2 INCONCLUSIVE (81-4 is the baseline-dependent 81 check)",
               status_of(rep, "82-1") == "INCONCLUSIVE" and
               status_of(rep, "86-1") == "INCONCLUSIVE" and
               status_of(rep, "86-2") == "INCONCLUSIVE" and
               status_of(rep, "81-4") == "INCONCLUSIVE",
               str([(i, status_of(rep, i)) for i in ("81-4", "82-1", "86-1", "86-2")]))
        expect("E: exit 3 + merge HOLD",
               rc == 3 and rep and rep["merge_gate"]["verdict"] == "HOLD")

        # ---- fixture F: corrupt + duplicate class-summary
        tgt, base = btree("F1", corrupt_class=True)
        rc, rep, md, _so, _se = run_readout("F1", tgt, base, reports, sha=tip_sha,
                                            branch=git_branch, gitwork=gitwork,
                                            anc=anc_sha, battery=battery, gyml=gyml)
        expect("F1: FLIP-1 INCONCLUSIVE on truncated class-summary",
               status_of(rep, "FLIP-1") == "INCONCLUSIVE")
        expect("F1: exit 3, 111 still PASS",
               rc == 3 and arb_verdict(rep, "111_orbit") == "PASS", f"rc={rc}")
        tgt, base = btree("F2", dup_class=True)
        rc, rep, md, _so, _se = run_readout("F2", tgt, base, reports, sha=tip_sha,
                                            branch=git_branch, gitwork=gitwork,
                                            anc=anc_sha, battery=battery, gyml=gyml)
        expect("F2: FLIP-1 INCONCLUSIVE on differing duplicate copies",
               status_of(rep, "FLIP-1") == "INCONCLUSIVE" and rc == 3)

        # ---- fixture G: falsifier 5
        tgt, base = btree("G", orbit="falsifier5")
        rc, rep, md, _so, _se = run_readout("G", tgt, base, reports, sha=tip_sha,
                                            branch=git_branch, gitwork=gitwork,
                                            anc=anc_sha, battery=battery, gyml=gyml)
        c1114 = find_check(rep, "111-4") if rep else None
        expect("G: 111-4 FAIL via F5 (GREEN angle + px7 ref)",
               status_of(rep, "111-4") == "FAIL" and bool(c1114) and
               "F5" in c1114["actual"] and
               any("px7" in str(x) for x in
                   c1114["evidence"]["values"].get("F5_px_refs", [])))
        expect("G: 111 FAIL + exit 2",
               arb_verdict(rep, "111_orbit") == "FAIL" and rc == 2)

        # ---- fixture H: verdict gate explained / empty summary
        tgt, base = btree("H1", failed_jobs=True, verdict_summary="failed-explained")
        rc, rep, md, _so, _se = run_readout("H1", tgt, base, reports, sha=tip_sha,
                                            branch=git_branch, gitwork=gitwork,
                                            anc=anc_sha, battery=battery, gyml=gyml)
        expect("H1: MG-3e PASS (named failed shard gate explained by truth-s2)",
               status_of(rep, "MG-3e") == "PASS")
        tgt, base = btree("H2", verdict_summary="empty")
        rc, rep, md, _so, _se = run_readout("H2", tgt, base, reports, sha=tip_sha,
                                            branch=git_branch, gitwork=gitwork,
                                            anc=anc_sha, battery=battery, gyml=gyml)
        expect("H2: MG-3e INCONCLUSIVE on empty summary; merge HOLD",
               status_of(rep, "MG-3e") == "INCONCLUSIVE" and
               rep and rep["merge_gate"]["verdict"] == "HOLD" and rc == 3)

        # ---- fixture I: battery absent, unattested
        tgt, base = btree("I")
        rc, rep, md, _so, _se = run_readout("I", tgt, base, reports, sha=tip_sha,
                                            branch=git_branch, gitwork=gitwork,
                                            anc=anc_sha, battery=None, gyml=gyml,
                                            attest=False)
        expect("I: arbiters PASS but merge HOLD strict (MG-2 INC, MG-6 MANUAL), exit 2",
               rep and all(arb_verdict(rep, k) == "PASS" for k in
                           ("81_e58", "82_fs1", "86_livelight", "111_orbit")) and
               rep["merge_gate"]["verdict"] == "HOLD" and rc == 2 and
               status_of(rep, "MG-2") == "INCONCLUSIVE" and
               status_of(rep, "MG-6") == "MANUAL")
        rc, rep, md, _so, _se = run_readout("I2", tgt, base, reports, sha=tip_sha,
                                            branch=git_branch, gitwork=gitwork,
                                            anc=anc_sha, battery=None, gyml=gyml,
                                            attest=False, strict=False)
        expect("I2: non-strict exit 0", rc == 0, f"rc={rc}")

        # ---- fixture J: local-offline, no gh on PATH, bogus CIM_REPO
        tgt, base = btree("J")
        tinybin = td / "tinybin"
        tinybin.mkdir()
        git_real = shutil.which("git")
        os.symlink(git_real, tinybin / "git")
        env = dict(os.environ)
        env["PATH"] = str(tinybin)
        env["CIM_REPO"] = "/nonexistent/definitely-not-a-repo"
        env.pop("GH_TOKEN", None)
        rc, rep, md, _so, se = run_readout("J", tgt, base, reports, sha=tip_sha,
                                           branch=git_branch, gitwork=gitwork,
                                           anc=anc_sha, battery=battery, gyml=gyml,
                                           env=env)
        expect("J: identical verdicts to B offline (exit 0)",
               rc == 0 and rep and all(arb_verdict(rep, k) == "PASS" for k in
                                       ("81_e58", "82_fs1", "86_livelight", "111_orbit"))
               and rep["merge_gate"]["verdict"] == "PASS",
               f"rc={rc} err={se[:300]}")

        # ---- extras: usage errors exit 1; --subject / --subjects-tsv modes
        r = subprocess.run([sys.executable, str(SCRIPT), "local", "--out", str(tgt),
                            "--subject", "x", "--subjects-tsv", str(gyml)],
                           capture_output=True, text=True)
        expect("X1: --subject + --subjects-tsv mutual exclusion exit 1", r.returncode == 1)
        r = subprocess.run([sys.executable, str(SCRIPT), "notanumber"],
                           capture_output=True, text=True)
        expect("X2: non-numeric run id exit 1", r.returncode == 1)
        tgt, base = btree("L")
        rc, rep, md, _so, _se = run_readout("L", tgt, base, reports, sha=tip_sha,
                                            branch=git_branch, gitwork=gitwork,
                                            anc=anc_sha, battery=battery, gyml=gyml,
                                            extra=["--subject", "supp-timber-brace"])
        expect("L: --subject TAG-only mode 111 PASS",
               arb_verdict(rep, "111_orbit") == "PASS" and rc == 0, f"rc={rc}")
        tsv = td / "subjects.tsv"
        wtext(tsv, "tag\tkind\tns\tpage\tx\ty\tz\tstate_match\tbbox_dx\tbbox_dy\tbbox_dz\tgate_class\tlegit_flat\tlegit_reason\tnote\n"
                   f"supp-timber-brace\tblock\tsupplementaries\t226\t1\t-48\t9\t{PILOT_STATE}\t1\t1\t1\tblock\t0\t\tpilot\n")
        tgt, base = btree("M")
        rc, rep, md, _so, _se = run_readout("M", tgt, base, reports, sha=tip_sha,
                                            branch=git_branch, gitwork=gitwork,
                                            anc=anc_sha, battery=battery, gyml=gyml,
                                            use_subject_tsv=tsv)
        expect("M: --subjects-tsv mode 111 PASS + exit 0",
               arb_verdict(rep, "111_orbit") == "PASS" and rc == 0, f"rc={rc}")
        # script selftest must stay green too
        r = subprocess.run([sys.executable, str(SCRIPT), "--selftest"],
                           capture_output=True, text=True)
        expect("X3: orbit-readout.py --selftest rc0", r.returncode == 0,
               r.stdout[-300:] + r.stderr[-300:])

    fails = [n for n, ok in RESULTS if not ok]
    print(f"test-orbit-readout: {len(RESULTS) - len(fails)}/{len(RESULTS)} OK" +
          (f"; FAILURES: {fails}" if fails else ""))
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main())
