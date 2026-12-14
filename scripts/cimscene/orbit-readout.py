#!/usr/bin/env python3
"""Orbit readout automation (agent-180 spec; agent-140 pilot regression).

Given a gallery run id (pull mode, via `gh` list-form subprocesses into
scratch) or a `local` already-pulled tree (offline), emit deterministic
`orbit-readout.json` + `orbit-readout.md` grading arbiters 81 (e58),
82 (F-S1), 86 (LiveLight) and 111 (orbit pilot), plus the
integration->main merge gate (MG-1..MG-7).

Exit codes: 0 all arbiters PASS (merge PASS if --strict-merge-gate);
1 usage/IO/pull error; 2 any arbiter FAIL (or strict merge FAIL/HOLD);
3 readout incomplete (INCONCLUSIVE gating, no FAIL).  FAIL outranks
INCONCLUSIVE at the top level so fixture A / the 49338769618 regression
(were 111 FAIL and other arbiters are INCONCLUSIVE on a partial pull)
exit 2 as the spec's concrete cases require.

Traps encoded (180 SS2.2): a green `orbit join` step proves nothing
(pjoin 0 + if:always(); receipts/presence are arbiters, never step or
run conclusions); `orbit-*.json` never appears in class-summary (INFO,
not a gap); demoted != green anywhere; battery-green != flight-green.
This script never imports orbit-diff (checkout may lack the harness in
some refs -- orbit JSON is parsed as data), never copies verdict-pull's
env-repo/token handling (`gh --repo` only; `local` mode is offline),
and never writes inside --ref-dir.

Step-0 schema pinning (real pulls 49338769618 + 49173357434, see
test-orbit-readout.py header for the full record):
  verdict-summary.json: {shards:{si:{gate:int, join_pages:int,
    reds:[str]}}, coverage, join_census, law, registry_census,
    capture_integrity}; gate.json per shard mirrors shards[si].
  diag-*/join-* rows: {page,col,row,state,ae,shift,verdict,luma_*,
    dyn_spill,dyn_family,self_ae}; top verdict is the page verdict.
  orbit-<tag>.json: {subject:{tag,kind,ns,page,cell,state_exact,
    state_match,gate_class,legit_flat,legit_reason,bbox,dyn},
    angles:[{name,verdict,ae,gate,budget_per_px,shift,global_shift,
    inner_area,...}], receipts:{nochannel,anti_px,quad_count,facet},
    structural_errors, false_receipts, red_angles, ...}.
  resolved rows live in *resolved.tsv (visual-gallery.resolved.tsv in
    seed-pack artifacts); the locator accepts both basenames.
"""
import argparse
import csv
import hashlib
import json
import pathlib
import re
import shutil
import subprocess
import sys

sys.dont_write_bytecode = True

# ------------------------------------------------------------ constants --
DEFAULT_REPO = "PLANETA9091/c-imagine"
DEFAULT_EXPECT_SHA = "0dc7f55fda60dbdbfc9e1e76adfdf25cca27c5f6"
DEFAULT_EXPECT_BRANCH = "integration/workers-81-87-20261214"
DEFAULT_BASELINE_RUN = "49173357434"
DEFAULT_BUDGET_TOL = 0.2

DEFAULT_SUBJECT = {
    "tag": "supp-timber-brace", "kind": "block", "ns": "supplementaries",
    "page": 226, "cell": [1, -48, 9],
    "state_exact": "supplementaries:timber_brace[flipped=true,"
                   "has_block=true,light_level=1,waterlogged=false]",
    "gate_class": "block", "legit_flat": False,
}

REQUESTED_FLIP_ROWS = [
    ("item", "create"), ("item", "mekanism"), ("fluid", "mekanism"),
    ("torch", "create"), ("night", "create"), ("block", "create"),
    ("block", "supplementaries"),
]
GATED_CLASSES = {"block", "item", "fluid", "e", "sound", "particle"}

NPE_PATTERNS = [
    re.compile(r'Cannot invoke "java\.lang\.Float\.floatValue"'),
    re.compile(r"Cannot invoke.*Float\.floatValue"),
]
NPE_GENERIC_RE = re.compile(r"NullPointerException")
NPE_PATH_TOKENS = ("galleryPageItem", "gallerypage-item")
COMPOUND_RE = re.compile(r"[^ \t]@gallery-item-[^ \t]+:c\d+,r\d+")
COMPOUND_PAGE_RE = re.compile(r"@gallery-item-([A-Za-z0-9_.\-]+)-p(\d+):c\d+,r\d+")
NOCHANNEL_RE = re.compile(
    r"gallerypage-item\s+(\S+)\s+p(\d+)\s*->\s*placed=(\d+)\s+"
    r"nochannel=(\d+)\s+cells=(\d+)")

EXPECTED_FLUID_DELTA = 8
TORCH_BASELINE_RED = 3
TORCH_BASELINE_SPILL = 1
# Agent-77 census: the RED3+SPILL1 baseline set is the *window* families
# (bare ids containing "_window"); unfiltered baseline torch RED/SPILL
# rows number in the dozens (Step-0 pinning in the test header).
TORCH_WINDOW_TOKEN = "_window"
TANK_RE = re.compile(r"^mekanism:[a-z0-9_]+_fluid_tank(\[|$)")
BLOOD_RE = re.compile(r"^biomesoplenty:[a-z0-9_]*blood")

BUDGET_BLOCK = 38.2
BUDGET_ENTITY = 26.4
MAX_SHIFT_PX = 24
ORBIT_ANGLES = ["front", "back", "left", "right", "top", "iso"]
S1I_RED_ANGLES = {"back", "left", "right", "top", "iso"}
PX_REF_RE = re.compile(r"(?::gallery/px\d+|/px\d+)")

ORBIT_JOIN_PASS_RE = re.compile(r"pjoin\s+0\b.*orbit-diff\.py\s+join")
ORBIT_JOIN_ANY_RE = re.compile(r"pjoin\s+(\S+).*orbit-diff\.py\s+join")
GATE_KEY_RE = re.compile(r"gate|fail|coverage|shard", re.I)

MAX_EVIDENCE_BYTES = 20 * 1024 * 1024
MAX_EXCERPT_CHARS = 500
MAX_EXCERPTS = 20

RECEIPT_ALIASES = {
    "nochannel": ["nochannel", "no_channel", "nochanel"],
    "anti_px": ["anti_px", "anti-px", "antipx"],
    "quad_count": ["quad_count", "quadcount", "quad-count", "quadcount_receipt"],
    "facet": ["facet", "facets"],
}
FIELD_ALIASES = {
    "pass": ["pass", "passed", "ok"],
    "delta": ["delta"],
    "capture": ["capture", "captured", "capture_count"],
    "zero_area": ["zero_area", "zeroarea", "zero-area", "zero_area_count"],
    "served": ["served", "served_count"],
    "route": ["route"],
    "status": ["status"],
    "waived": ["waived"],
}
MG7_TEXT = ("battery-green \u2260 flight-green; F-S1 demotion \u2260 green; "
            "gallery torch GREEN \u2260 LiveLight done; orbit baseline RED "
            "(non-front) \u2260 harness failure \u2014 but STRUCTURAL/FALSE "
            "anywhere stops the merge (140 \u00a76).")
LIVE_UNKNOWNS = [
    "86_live U1: fbCmd quads \u2014 live movement UNPROVEN (gallery leg only)",
    "86_live U3: Brightness-override liveness A/B (15,15) vs (0,15) + fb census \u2014 UNPROVEN",
    "86_live U6: max vs front-weighted light law \u2014 UNPROVEN",
    "86_live U7: sample-point divergence \u2014 UNPROVEN",
]


class PullError(Exception):
    pass


class UsageError(Exception):
    pass


# -------------------------------------------------------------- helpers --
def clip(text, limit=1000):
    s = str(text)
    return s if len(s) <= limit else s[:limit] + "\u2026"


def sha256_file(path):
    try:
        h = hashlib.sha256()
        with open(path, "rb") as fh:
            for chunk in iter(lambda: fh.read(1 << 20), b""):
                h.update(chunk)
        return h.hexdigest()
    except OSError:
        return None


def evidence_sha(paths):
    out = {}
    for p in paths:
        pp = pathlib.Path(p)
        try:
            if pp.is_file() and pp.stat().st_size <= MAX_EVIDENCE_BYTES:
                hx = sha256_file(pp)
                if hx:
                    out[str(p)] = hx
        except OSError:
            continue
    return out


def mkcheck(cid, arbiter, status, title, expected, actual,
            paths=(), values=None, excerpts=()):
    path_strs = [str(p) for p in paths]
    return {
        "id": cid, "arbiter": arbiter, "status": status, "title": title,
        "expected": clip(expected, 2000), "actual": clip(actual, 2000),
        "evidence": {
            "paths": path_strs, "sha256": evidence_sha(path_strs),
            "values": values or {},
            "excerpts": [clip(e, MAX_EXCERPT_CHARS) for e in excerpts][:MAX_EXCERPTS],
        },
    }


def find_files(root, *patterns):
    """Deterministic sorted rglob over root; first sorted match wins."""
    root = pathlib.Path(root)
    if not root.is_dir():
        return []
    seen = {}
    for pat in patterns:
        for p in root.rglob(pat):
            if p.is_file():
                seen[str(p)] = p
    return [seen[k] for k in sorted(seen)]


def read_text_capped(path, cap=64 * 1024 * 1024):
    try:
        data = pathlib.Path(path).read_bytes()[:cap]
    except OSError:
        return ""
    return data.decode("utf-8", errors="replace")


def load_json(path):
    try:
        with open(path, encoding="utf-8") as fh:
            return json.load(fh), None
    except (OSError, ValueError) as e:
        return None, str(e)


def load_json_stream(path):
    """Parse a file holding one JSON value or concatenated JSON objects
    (gh api --paginate output). Returns (value_or_list, error)."""
    try:
        text = pathlib.Path(path).read_text(encoding="utf-8")
    except OSError as e:
        return None, str(e)
    try:
        return json.loads(text), None
    except ValueError:
        pass
    dec = json.JSONDecoder()
    out, idx, n = [], 0, len(text)
    while idx < n:
        while idx < n and text[idx] in " \t\r\n":
            idx += 1
        if idx >= n:
            break
        try:
            val, idx = dec.raw_decode(text, idx)
        except ValueError as e:
            return None, str(e)
        out.append(val)
    return out, None


def get_ci(d, *names):
    """Exact, then case-insensitive, key lookup in dict d."""
    if not isinstance(d, dict):
        return None
    for name in names:
        if name in d:
            return d[name]
    low = {str(k).lower(): k for k in d}
    for name in names:
        k = low.get(str(name).lower())
        if k is not None:
            return d[k]
    return None


def get_field(d, canonical):
    return get_ci(d, *FIELD_ALIASES.get(canonical, [canonical]))


def rollup(statuses):
    """FAIL > INCONCLUSIVE > PASS; MANUAL only rolls to PASS via
    rollup_subject (111 F1). INFO must be filtered by callers."""
    if "FAIL" in statuses:
        return "FAIL"
    if "INCONCLUSIVE" in statuses:
        return "INCONCLUSIVE"
    if statuses and all(s == "PASS" for s in statuses):
        return "PASS"
    if "MANUAL" in statuses:
        return "MANUAL"
    return "INCONCLUSIVE"


def rollup_subject(statuses):
    if "FAIL" in statuses:
        return "FAIL"
    if "INCONCLUSIVE" in statuses:
        return "INCONCLUSIVE"
    return "PASS"


def sha_equal(actual, expected):
    if actual is None or expected is None:
        return False
    a, e = str(actual).lower(), str(expected).lower()
    if a == e:
        return True
    return len(a) >= 7 and len(e) >= 7 and (a.startswith(e) or e.startswith(a))


def load_flip_summary(root):
    """Locate class-summary.json under root. Returns dict with rows
    (list|None), index, candidates, ambiguous, error."""
    info = {"rows": None, "index": {}, "candidates": [], "ambiguous": False,
            "error": None, "parse_ok": False}
    if root is None:
        info["error"] = "no tree supplied"
        return info
    cands = find_files(root, "class-summary.json")
    info["candidates"] = cands
    if not cands:
        info["error"] = "class-summary.json not located"
        return info
    hashes = {}
    for c in cands:
        hashes.setdefault(sha256_file(c), []).append(c)
    if len(hashes) > 1:
        info["ambiguous"] = True
        info["error"] = "multiple differing class-summary.json copies"
        return info
    data, err = load_json(cands[0])
    if err or not isinstance(data, list):
        info["error"] = f"class-summary parse failed: {err or 'not a list'}"
        return info
    info["rows"] = data
    info["parse_ok"] = True
    for r in data:
        if isinstance(r, dict) and "class" in r and "ns" in r:
            info["index"][(r["class"], r["ns"])] = r
    return info


def flip_row(flipinfo, cls, ns):
    if not flipinfo or not flipinfo.get("parse_ok"):
        return None
    return flipinfo["index"].get((cls, ns))


def load_join_rows(root, patterns):
    """Returns (rows, paths, errors); rows = [(path, row_dict)]."""
    rows, paths, errors = [], [], []
    if root is None:
        return rows, paths, ["no tree supplied"]
    files = find_files(root, *patterns)
    for f in files:
        data, err = load_json(f)
        if err or not isinstance(data, dict):
            errors.append(f"{f}: {err or 'not an object'}")
            paths.append(f)
            continue
        paths.append(f)
        for r in data.get("rows", []) or []:
            if isinstance(r, dict):
                rows.append((f, r))
    return rows, paths, errors


def load_logs(root):
    if root is None:
        return []
    # Ours boot/RCON logs only (spec locator: wall-ours-meta-* + report
    # dirs). Truth-leg boot.logs ride along in pull trees (wall-truth-
    # meta-*) and must not be scanned for the ours-side e58 signatures.
    out = []
    for p in find_files(root, "boot.log", "*rcon*.log"):
        parts = [seg.lower() for seg in p.parts]
        if any(seg.startswith(("wall-truth", "truthmeta", "truth-meta"))
               for seg in parts):
            continue
        out.append(p)
    return out


def bare_id(state):
    return (state or "").split("[", 1)[0].split("#q", 1)[0]


def num(v):
    return v if isinstance(v, (int, float)) and not isinstance(v, bool) else None


# ------------------------------------------------------------------ RUN --
def meta_path(root, name):
    p = pathlib.Path(root) / "meta" / name
    return p if p.is_file() else None


def check_run1(run_view, opts):
    if run_view is None:
        return mkcheck("RUN-1", "run", "INCONCLUSIVE", "run identity",
                       f"headSha={opts['expect_sha']} headBranch={opts['expect_branch']}",
                       "meta/run-view.json absent (local mode without meta)",
                       paths=[pathlib.Path(opts["root"]) / "meta" / "run-view.json"])
    sha = get_ci(run_view, "headSha", "head_sha", "sha")
    branch = get_ci(run_view, "headBranch", "head_branch", "branch")
    url = get_ci(run_view, "url", "html_url")
    repo = opts["repo"]
    problems, subs = [], {}
    if not sha_equal(sha, opts["expect_sha"]):
        problems.append(f"headSha {sha!r} != expect {opts['expect_sha']!r}")
    subs["headSha"] = sha
    if branch != opts["expect_branch"]:
        problems.append(f"headBranch {branch!r} != expect {opts['expect_branch']!r}")
    subs["headBranch"] = branch
    if url is None:
        subs["url"] = None
        problems.append("no url to sanity-check repo")
        status = "INCONCLUSIVE" if sha_equal(sha, opts["expect_sha"]) and \
            branch == opts["expect_branch"] else "FAIL"
        return mkcheck("RUN-1", "run", status, "run identity",
                       f"headSha={opts['expect_sha']} headBranch={opts['expect_branch']} url contains {repo}",
                       "; ".join(problems), paths=[opts["run_view_path"]], values=subs)
    subs["url"] = url
    if repo not in str(url):
        problems.append(f"url {url!r} does not contain repo {repo!r}")
    status = "FAIL" if problems else "PASS"
    return mkcheck("RUN-1", "run", status, "run identity",
                   f"headSha={opts['expect_sha']} headBranch={opts['expect_branch']} url contains {repo}",
                   "; ".join(problems) if problems else
                   f"headSha={sha} headBranch={branch} url={url}",
                   paths=[opts["run_view_path"]], values=subs)


def parse_jobs(jobs_data):
    jobs = []
    if isinstance(jobs_data, dict):
        jobs = jobs_data.get("jobs", []) or []
    elif isinstance(jobs_data, list):
        jobs = jobs_data
    failed = []
    for j in jobs:
        if not isinstance(j, dict) or j.get("conclusion") != "failure":
            continue
        steps = [s.get("name", "") for s in (j.get("steps") or [])
                 if isinstance(s, dict) and s.get("conclusion") == "failure"]
        failed.append({
            "name": j.get("name", ""),
            "database_id": j.get("databaseId", j.get("database_id", 0)),
            "failed_steps": steps,
        })
    failed.sort(key=lambda x: (str(x["name"]), x["database_id"]))
    return failed


def parse_artifacts(data):
    arts = []
    def add(obj):
        if isinstance(obj, dict) and isinstance(obj.get("artifacts"), list):
            arts.extend(a for a in obj["artifacts"] if isinstance(a, dict))
        elif isinstance(obj, list):
            arts.extend(a for a in obj if isinstance(a, dict))
    if isinstance(data, list):
        for item in data:
            add(item)
    else:
        add(data)
    return arts


def required_artifacts(subjects):
    req = {"gallery-verdict"}
    for s in subjects:
        if s.get("page") is not None:
            req.add(f"gallery-report-{int(s['page']) % 16}")
    return sorted(req)


def check_run2(jobs, jobs_path):
    if jobs is None:
        return mkcheck("RUN-2", "run", "INCONCLUSIVE", "failed jobs table",
                       "meta/jobs.json present; failed jobs recorded as evidence",
                       "meta/jobs.json absent",
                       paths=[jobs_path] if jobs_path else [])
    names = [j["name"] for j in jobs]
    return mkcheck("RUN-2", "run", "PASS", "failed jobs table",
                   "failed jobs + failed steps recorded (evidence only, never arbiter)",
                   f"{len(jobs)} failed job(s): {names}",
                   paths=[jobs_path] if jobs_path else [],
                   values={"failed": jobs})


def check_run3(artifacts, artifacts_path, subjects):
    req = required_artifacts(subjects)
    if artifacts is None:
        return mkcheck("RUN-3", "run", "INCONCLUSIVE", "artifact inventory",
                       f"required artifacts present+unexpired: {req}",
                       "meta/artifacts.json absent",
                       paths=[artifacts_path] if artifacts_path else [],
                       values={"required": req})
    by_name = {}
    for a in artifacts:
        nm = a.get("name")
        if nm:
            by_name.setdefault(nm, []).append(bool(a.get("expired")))
    missing, expired = [], []
    for nm in req:
        if nm not in by_name:
            missing.append(nm)
        elif all(by_name[nm]):
            expired.append(nm)
    evidence = {"required": req, "missing": missing, "expired": expired,
                "present": sorted(set(by_name) & set(req))}
    if missing or expired:
        return mkcheck("RUN-3", "run", "FAIL", "artifact inventory",
                       f"required artifacts present+unexpired: {req}",
                       f"missing={missing} expired={expired}",
                       paths=[artifacts_path] if artifacts_path else [],
                       values=evidence)
    return mkcheck("RUN-3", "run", "PASS", "artifact inventory",
                   f"required artifacts present+unexpired: {req}",
                   f"all {len(req)} required artifacts present and unexpired",
                   paths=[artifacts_path] if artifacts_path else [],
                   values=evidence)


def check_flip1(target_flip):
    paths = target_flip.get("candidates", [])
    if not target_flip.get("parse_ok"):
        why = target_flip.get("error") or "class-summary unavailable"
        return mkcheck("FLIP-1", "flip", "INCONCLUSIVE", "class-summary parse",
                       "single parseable class-summary.json; demoted == eff-green-red per requested row; demoted>0 never GATED-GREEN",
                       why, paths=paths,
                       values={"ambiguous": target_flip.get("ambiguous", False)})
    rows = target_flip["rows"]
    idx = target_flip["index"]
    problems, missing, mislabelled = [], [], []
    for cls, ns in REQUESTED_FLIP_ROWS:
        r = idx.get((cls, ns))
        if r is None:
            missing.append(f"{cls}/{ns}")
            continue
        try:
            eff, green, red, dem = r["eff"], r["green"], r["red"], r.get("demoted", 0)
            if dem != eff - green - red:
                problems.append(f"{cls}/{ns}: demoted {dem} != eff-green-red {eff - green - red}")
            if dem and dem > 0 and "GATED-GREEN" in str(r.get("state", "")):
                mislabelled.append(f"{cls}/{ns}")
        except (KeyError, TypeError) as e:
            problems.append(f"{cls}/{ns}: malformed row ({e})")
    values = {"missing_requested": missing, "mislabelled_gated_green": mislabelled,
              "rows_checked": len(REQUESTED_FLIP_ROWS) - len(missing)}
    if problems or mislabelled:
        return mkcheck("FLIP-1", "flip", "INCONCLUSIVE", "class-summary parse",
                       "demoted == eff-green-red per requested row; demoted>0 never GATED-GREEN",
                       "; ".join(problems + [f"{m} state=GATED-GREEN with demoted>0" for m in mislabelled]),
                       paths=paths, values=values)
    if missing:
        return mkcheck("FLIP-1", "flip", "INCONCLUSIVE", "class-summary parse",
                       "all 7 requested flip rows present",
                       f"missing requested rows: {missing}", paths=paths, values=values)
    return mkcheck("FLIP-1", "flip", "PASS", "class-summary parse",
                   "single parseable class-summary.json; demoted == eff-green-red per requested row",
                   f"{len(rows)} rows parsed; cross-check ok on 7 requested rows",
                   paths=paths, values=values)


def check_flip2(target_flip, root):
    orbit_files = [p for p in find_files(root, "orbit-*.json")
                   if p.name != "orbit-readout.json"]
    rows = target_flip.get("rows") or []
    orbit_rows = [r for r in rows if isinstance(r, dict)
                  and str(r.get("class", "")).startswith("orbit")]
    values = {"orbit_class_rows": orbit_rows,
              "orbit_files": [str(p) for p in orbit_files]}
    return mkcheck("FLIP-2", "flip", "INFO", "orbit invisibility in class-summary",
                   "no class-summary row with class starting 'orbit' (orbit-*.json matches no [j]oin-*.json glob)",
                   f"{len(orbit_files)} orbit json file(s) in tree; {len(orbit_rows)} orbit-class row(s) in class-summary (absence expected, not a gap)",
                   paths=[p for p in orbit_files] +
                         list(target_flip.get("candidates", [])),
                   values=values)


# -------------------------------------------------------------- arbiter 81 --
def scan_logs_for_npe(log_paths):
    float_hits, npe_path_hits, other_npe, excerpts = [], [], 0, []
    for lp in log_paths:
        text = read_text_capped(lp)
        lines = text.splitlines()
        for i, line in enumerate(lines):
            for pat in NPE_PATTERNS:
                if pat.search(line):
                    float_hits.append(str(lp))
                    if len(excerpts) < 20:
                        excerpts.append(f"{lp}:{i + 1}: {clip(line.strip(), 300)}")
                    break
            if NPE_GENERIC_RE.search(line):
                window = lines[max(0, i - 3):i + 4]
                if any(tok in w for w in window for tok in NPE_PATH_TOKENS):
                    npe_path_hits.append(str(lp))
                    if len(excerpts) < 20:
                        excerpts.append(f"{lp}:{i + 1}: {clip(line.strip(), 300)}")
                else:
                    other_npe += 1
    return float_hits, npe_path_hits, other_npe, excerpts


def scan_resolved(root):
    files = [p for p in find_files(root, "resolved.tsv", "*.resolved.tsv", "*resolved*.tsv")
             if p.name.endswith("resolved.tsv")]
    total, samples, pages = 0, [], {}
    for f in files:
        for line in read_text_capped(f).splitlines():
            m = COMPOUND_RE.search(line)
            if not m:
                continue
            total += 1
            if len(samples) < 3:
                samples.append(clip(line.split("\t")[0], 200))
            pm = COMPOUND_PAGE_RE.search(line)
            if pm:
                pages.setdefault((pm.group(1), int(pm.group(2))), 0)
                pages[(pm.group(1), int(pm.group(2)))] += 1
    return files, total, samples, pages


def scan_nochannel_markers(log_paths):
    markers = {}
    for lp in log_paths:
        for m in NOCHANNEL_RE.finditer(read_text_capped(lp)):
            ns, page, placed, k, cells = m.groups()
            markers.setdefault((ns, int(page)), []).append(
                {"placed": int(placed), "nochannel": int(k), "cells": int(cells),
                 "path": str(lp)})
    return markers


def arbiter81(root, baseline_root, target_flip, baseline_flip, flip1_status):
    checks = []
    log_paths = load_logs(root)
    # 81-1
    if not log_paths:
        checks.append(mkcheck(
            "81-1", "81_e58", "INCONCLUSIVE", "no NPE regression",
            "zero Float.floatValue / galleryPageItem-path NPE hits in ours boot/RCON logs",
            "no boot.log or *rcon*.log located in tree"))
    else:
        float_hits, path_hits, other_npe, excerpts = scan_logs_for_npe(log_paths)
        values = {"float_hits": len(float_hits), "npe_path_hits": len(path_hits),
                  "other_npe": other_npe, "logs": [str(p) for p in log_paths]}
        if float_hits or path_hits:
            checks.append(mkcheck(
                "81-1", "81_e58", "FAIL", "no NPE regression",
                "zero Float.floatValue / galleryPageItem-path NPE hits in ours boot/RCON logs",
                f"Float.floatValue hits={len(float_hits)} galleryPageItem-path NPE hits={len(path_hits)} (other-path NPEs={other_npe} INFO)",
                paths=log_paths, values=values, excerpts=excerpts))
        else:
            checks.append(mkcheck(
                "81-1", "81_e58", "PASS", "no NPE regression",
                "zero Float.floatValue / galleryPageItem-path NPE hits in ours boot/RCON logs",
                f"0 signature hits across {len(log_paths)} log(s); other-path NPEs={other_npe} (INFO)",
                paths=log_paths, values=values, excerpts=excerpts))
    # 81-2
    res_files, comp_total, samples, comp_pages = scan_resolved(root)
    if comp_total > 0:
        checks.append(mkcheck(
            "81-2", "81_e58", "PASS", "compound rows exist",
            "resolved rows contain @gallery-item-<ns>-p<page>:c<col>,r<row> compound stateIds",
            f"{comp_total} compound match(es) in {len(res_files)} resolved file(s)",
            paths=res_files,
            values={"count": comp_total, "samples": samples,
                    "pages": {f"{ns}-p{pg}": n for (ns, pg), n in sorted(comp_pages.items())}}))
    elif res_files:
        checks.append(mkcheck(
            "81-2", "81_e58", "INCONCLUSIVE", "compound rows exist",
            "resolved rows contain compound item-page stateIds",
            "resolved files present but zero compound matches -- e58 leg inert on this flight, do not book green",
            paths=res_files, values={"count": 0}))
    else:
        checks.append(mkcheck(
            "81-2", "81_e58", "INCONCLUSIVE", "compound rows exist",
            "resolved rows contain compound item-page stateIds",
            "no resolved.tsv in tree -- pull-scope hint: --all-shards / --baseline-meta (seed-pack carries visual-gallery.resolved.tsv)",
            values={"count": 0, "hint": "--all-shards / --baseline-meta"}))
    # 81-3
    markers = scan_nochannel_markers(log_paths)
    base_markers = {}
    if baseline_root is not None:
        base_markers = scan_nochannel_markers(load_logs(baseline_root))
    base_totals = {f"{ns}-p{pg}": sum(m["nochannel"] for m in ms)
                   for (ns, pg), ms in sorted(base_markers.items())}
    values3 = {"markers": {f"{ns}-p{pg}": [m["nochannel"] for m in ms]
                           for (ns, pg), ms in sorted(markers.items())},
               "baseline_nochannel_totals": base_totals}
    if not markers:
        checks.append(mkcheck(
            "81-3", "81_e58", "INCONCLUSIVE", "nochannel=0 on compound cells",
            "gallerypage-item markers with nochannel=0 on every compound-carrying page",
            "no gallerypage-item nochannel markers in located logs",
            paths=log_paths, values=values3))
    elif comp_pages:
        bad = [(ns, pg) for (ns, pg) in comp_pages
               if (ns, pg) in markers and any(m["nochannel"] > 0 for m in markers[(ns, pg)])]
        missing_mk = [(ns, pg) for (ns, pg) in comp_pages if (ns, pg) not in markers]
        if bad:
            checks.append(mkcheck(
                "81-3", "81_e58", "FAIL", "nochannel=0 on compound cells",
                "nochannel=0 on every compound-carrying page",
                f"K>0 on compound page(s): {[(f'{ns}-p{pg}') for ns, pg in bad]}",
                paths=log_paths, values={**values3, "bad_pages": [f"{ns}-p{pg}" for ns, pg in bad]}))
        elif missing_mk:
            checks.append(mkcheck(
                "81-3", "81_e58", "INCONCLUSIVE", "nochannel=0 on compound cells",
                "nochannel=0 marker for every compound-carrying page",
                f"markers present but none for compound page(s): {[f'{ns}-p{pg}' for ns, pg in missing_mk]}",
                paths=log_paths, values={**values3, "missing_marker_pages": [f"{ns}-p{pg}" for ns, pg in missing_mk]}))
        else:
            checks.append(mkcheck(
                "81-3", "81_e58", "PASS", "nochannel=0 on compound cells",
                "nochannel=0 on every compound-carrying page",
                f"all {len(comp_pages)} compound page(s) carry nochannel=0 markers",
                paths=log_paths, values=values3))
    else:
        checks.append(mkcheck(
            "81-3", "81_e58", "INCONCLUSIVE", "nochannel=0 on compound cells",
            "compound-carrying pages known from resolved scan, each nochannel=0",
            "markers seen but compound-carrying set unknown (81-2 inconclusive); baseline K comparison recorded, non-blocking",
            paths=log_paths, values=values3))
    # 81-4
    if flip1_status == "INCONCLUSIVE" or not target_flip.get("parse_ok"):
        checks.append(mkcheck(
            "81-4", "81_e58", "INCONCLUSIVE", "item flip rows do not regress",
            "(item,*) green not down / red not up vs baseline per ns",
            "target class-summary unusable (FLIP-1 INCONCLUSIVE)", 
            paths=target_flip.get("candidates", [])))
    elif baseline_root is None or not baseline_flip.get("parse_ok"):
        checks.append(mkcheck(
            "81-4", "81_e58", "INCONCLUSIVE", "item flip rows do not regress",
            "(item,*) green not down / red not up vs baseline per ns",
            "no baseline class-summary supplied",
            paths=target_flip.get("candidates", [])))
    else:
        bad, inc, det = [], [], {}
        t_idx, b_idx = target_flip["index"], baseline_flip["index"]
        item_ns = sorted({ns for (c, ns) in t_idx if c == "item"} |
                         {ns for (c, ns) in b_idx if c == "item"})
        for ns in item_ns:
            tr, br = t_idx.get(("item", ns)), b_idx.get(("item", ns))
            if tr is None or br is None:
                inc.append(ns)
                continue
            det[ns] = {"target": tr, "baseline": br}
            if tr.get("green", 0) < br.get("green", 0) or tr.get("red", 0) > br.get("red", 0):
                bad.append(ns)
        values4 = {"rows": det, "regressed_ns": bad, "inconclusive_ns": inc}
        if bad:
            checks.append(mkcheck(
                "81-4", "81_e58", "FAIL", "item flip rows do not regress",
                "(item,*) green not down / red not up vs baseline per ns",
                f"regressed ns: {bad}", paths=target_flip.get("candidates", []), values=values4))
        elif inc:
            checks.append(mkcheck(
                "81-4", "81_e58", "INCONCLUSIVE", "item flip rows do not regress",
                "(item,*) rows present both sides",
                f"row missing on one side for ns: {inc}", paths=target_flip.get("candidates", []), values=values4))
        else:
            checks.append(mkcheck(
                "81-4", "81_e58", "PASS", "item flip rows do not regress",
                "(item,*) green not down / red not up vs baseline per ns",
                f"all {len(item_ns)} item ns hold vs baseline (eff moves recorded INFO)",
                paths=target_flip.get("candidates", []), values=values4))
    verdict = rollup([c["status"] for c in checks])
    return {"verdict": verdict, "checks": checks}


# -------------------------------------------------------------- arbiter 82 --
def fluid_state_map(root):
    rows, paths, errors = load_join_rows(root, ["join-fluid-mekanism-*.json"])
    by_state = {}
    for _p, r in rows:
        st = r.get("state")
        if st:
            by_state.setdefault(st, []).append(r.get("verdict"))
    return by_state, paths, errors


def arbiter82(root, baseline_root, target_flip, baseline_flip, flip1_status, ref_dir):
    checks = []
    base_map, base_paths, _ = fluid_state_map(baseline_root) if baseline_root else ({}, [], [])
    tgt_map, tgt_paths, tgt_err = fluid_state_map(root)
    # 82-1
    if baseline_root is None or not base_paths:
        checks.append(mkcheck(
            "82-1", "82_fs1", "INCONCLUSIVE", "the 8 named rows demote",
            "baseline RED set B has |B|=8; same states ANIMATED in target joins",
            "no baseline join-fluid-mekanism files supplied", paths=tgt_paths))
    else:
        b_red = sorted(s for s, vs in base_map.items() if "RED" in vs)
        values = {"baseline_red": b_red, "target_verdicts": {}}
        if len(b_red) != EXPECTED_FLUID_DELTA:
            checks.append(mkcheck(
                "82-1", "82_fs1", "INCONCLUSIVE", "the 8 named rows demote",
                f"baseline RED set |B|={EXPECTED_FLUID_DELTA}",
                f"|B|={len(b_red)} (exact-8 law unprovable; names recorded, not guessed): {b_red[:20]}",
                paths=base_paths + tgt_paths, values=values))
        else:
            still, missing, ok = [], [], []
            for s in b_red:
                tv = tgt_map.get(s)
                values["target_verdicts"][s] = tv
                if tv is None:
                    missing.append(s)
                elif all(v == "ANIMATED" for v in tv):
                    ok.append(s)
                else:
                    still.append((s, tv))
            if still:
                checks.append(mkcheck(
                    "82-1", "82_fs1", "FAIL", "the 8 named rows demote",
                    "all 8 baseline RED states ANIMATED in target",
                    f"not ANIMATED: {still} -- falsifies table-miss-only; remaining RED names F-S3, not a bigger table",
                    paths=base_paths + tgt_paths, values=values))
            elif missing:
                checks.append(mkcheck(
                    "82-1", "82_fs1", "INCONCLUSIVE", "the 8 named rows demote",
                    "all 8 baseline RED states ANIMATED in target",
                    f"states missing from target joins: {missing}",
                    paths=base_paths + tgt_paths, values=values))
            else:
                checks.append(mkcheck(
                    "82-1", "82_fs1", "PASS", "the 8 named rows demote",
                    "all 8 baseline RED states ANIMATED in target",
                    f"8/8 baseline RED states ANIMATED (demoted, not green): {b_red}",
                    paths=base_paths + tgt_paths, values=values))
    # 82-2
    t_row = flip_row(target_flip, "fluid", "mekanism")
    b_row = flip_row(baseline_flip, "fluid", "mekanism") if baseline_root else None
    if flip1_status == "INCONCLUSIVE" or not target_flip.get("parse_ok"):
        checks.append(mkcheck(
            "82-2", "82_fs1", "INCONCLUSIVE", "flip arithmetic exact",
            "fluid/mekanism red-8, demoted+8, green/eff unchanged",
            "target class-summary unusable (FLIP-1 INCONCLUSIVE)",
            paths=target_flip.get("candidates", [])))
    elif t_row is None or b_row is None:
        checks.append(mkcheck(
            "82-2", "82_fs1", "INCONCLUSIVE", "flip arithmetic exact",
            "fluid/mekanism row present both sides",
            f"target row={'present' if t_row else 'MISSING'} baseline row={'present' if b_row else 'MISSING'}",
            paths=list(target_flip.get("candidates", [])) +
                  (list(baseline_flip.get("candidates", [])) if baseline_flip else []),
            values={"target": t_row, "baseline": b_row}))
    else:
        values = {"target": t_row, "baseline": b_row}
        exact = (b_row.get("red", 0) - t_row.get("red", 0) == EXPECTED_FLUID_DELTA and
                 t_row.get("demoted", 0) - b_row.get("demoted", 0) == EXPECTED_FLUID_DELTA and
                 t_row.get("green") == b_row.get("green") and
                 t_row.get("eff") == b_row.get("eff"))
        mislabel = (t_row.get("demoted", 0) > 0 and
                    "GATED-GREEN" in str(t_row.get("state", "")))
        if mislabel:
            checks.append(mkcheck(
                "82-2", "82_fs1", "FAIL", "flip arithmetic exact",
                "red-8/demoted+8 exact; state never GATED-GREEN while demoted>0",
                f"target state={t_row.get('state')!r} with demoted={t_row.get('demoted')} mislabels demotion as green",
                paths=target_flip.get("candidates", []), values=values))
        elif not exact:
            checks.append(mkcheck(
                "82-2", "82_fs1", "FAIL", "flip arithmetic exact",
                "red down exactly 8, demoted up exactly 8, green+eff unchanged",
                f"target red={t_row.get('red')} demoted={t_row.get('demoted')} green={t_row.get('green')} eff={t_row.get('eff')} vs baseline red={b_row.get('red')} demoted={b_row.get('demoted')} green={b_row.get('green')} eff={b_row.get('eff')}",
                paths=target_flip.get("candidates", []), values=values))
        else:
            checks.append(mkcheck(
                "82-2", "82_fs1", "PASS", "flip arithmetic exact",
                "red-8, demoted+8, green/eff unchanged; demotion never rendered green",
                f"exact: red {b_row.get('red')}->{t_row.get('red')}, demoted {b_row.get('demoted')}->{t_row.get('demoted')}, green/eff unchanged; state={t_row.get('state')!r}",
                paths=target_flip.get("candidates", []), values=values))
    # 82-3
    leaks = []
    for _p, r in load_join_rows(root, ["join-fluid-mekanism-*.json"])[0]:
        st = r.get("state") or ""
        if r.get("verdict") == "ANIMATED" and (st.startswith("create:") or BLOOD_RE.match(bare_id(st))):
            leaks.append(st)
    def tank_map(rt):
        rows, paths, _e = load_join_rows(rt, ["join-*.json"])
        out = {}
        for _p, r in rows:
            st = r.get("state") or ""
            if TANK_RE.match(bare_id(st)):
                out.setdefault(st, []).append(r.get("verdict"))
        return out, paths
    b_tanks, b_tank_paths = tank_map(baseline_root) if baseline_root else ({}, [])
    t_tanks, t_tank_paths = tank_map(root)
    tank_changed, tank_missing = [], []
    if b_tanks:
        for s, bvs in sorted(b_tanks.items()):
            tvs = t_tanks.get(s)
            if tvs is None:
                tank_missing.append(s)
            elif sorted(tvs) != sorted(bvs):
                tank_changed.append((s, bvs, tvs))
    values3 = {"leaks": sorted(set(leaks)), "baseline_tanks": b_tanks,
               "target_tanks": t_tanks, "tank_changed": tank_changed,
               "tank_missing": tank_missing, "join_errors": tgt_err}
    tank_paths = (b_tank_paths + t_tank_paths)[:40]
    if leaks or tank_changed:
        checks.append(mkcheck(
            "82-3", "82_fs1", "FAIL", "namespace filter held",
            "no create:/bop-blood demotion via mekanism canvas; tank verdicts unchanged",
            f"leaks={sorted(set(leaks))} tank_changed={tank_changed}",
            paths=tank_paths, values=values3))
    elif not b_tanks or tank_missing:
        checks.append(mkcheck(
            "82-3", "82_fs1", "INCONCLUSIVE", "namespace filter held",
            "tank verdicts unchanged vs baseline join rows",
            "no baseline tank rows located" if not b_tanks else
            f"tank states missing from target: {tank_missing}",
            paths=tank_paths, values=values3))
    else:
        checks.append(mkcheck(
            "82-3", "82_fs1", "PASS", "namespace filter held",
            "no create:/bop-blood demotion via mekanism canvas; tank verdicts unchanged",
            f"no leaks; {len(b_tanks)} tank state(s) unchanged",
            paths=tank_paths, values=values3))
    # 82-0 INFO
    anim_files = find_files(root, "visual-gallery-animation.tsv")
    chem_found, chem_total = None, None
    chem_file = pathlib.Path(ref_dir) / "scripts" / "f2v" / "visual-fluid-colors.tsv"
    chemicals = []
    if chem_file.is_file():
        for line in read_text_capped(chem_file).splitlines():
            tok = line.split("\t")[0].strip() if line.strip() else ""
            if tok.startswith("mekanism:"):
                chemicals.append(tok)
    if anim_files and chemicals:
        text = read_text_capped(anim_files[0])
        aliases = chemicals + ["flowing_" + c.split(":", 1)[1] for c in chemicals]
        chem_found = sum(1 for a in aliases if a in text)
        chem_total = len(aliases)
    checks.append(mkcheck(
        "82-0", "82_fs1", "INFO", "animation table (supporting)",
        "visual-gallery-animation.tsv lists mekanism chemicals (supporting evidence only, never gates)",
        f"animation tsv={'present' if anim_files else 'absent'}; chemicals listed={chem_found}/{chem_total}",
        paths=anim_files, values={"chemicals_listed": chem_found, "chemicals_total": chem_total}))
    verdict = rollup([c["status"] for c in checks if c["status"] != "INFO"])
    return {"verdict": verdict, "checks": checks}


# -------------------------------------------------------------- arbiter 86 --
def diag_rows(rt, pat):
    rows, paths, errors = load_join_rows(rt, [pat])
    out = [(r.get("state"), r.get("verdict"), r.get("page"), r.get("col"), r.get("row"), p)
           for p, r in rows]
    return out, paths, errors


def arbiter86(root, baseline_root, target_flip, baseline_flip, flip1_status, battery):
    checks = []
    t_torch, t_torch_paths, _ = diag_rows(root, "diag-torch-create-*.json")
    b_torch, b_torch_paths, _ = (diag_rows(baseline_root, "diag-torch-create-*.json")
                                 if baseline_root else ([], [], []))
    t_night, t_night_paths, _ = diag_rows(root, "diag-night-create-*.json")
    b_night, b_night_paths, _ = (diag_rows(baseline_root, "diag-night-create-*.json")
                                 if baseline_root else ([], [], []))
    # 86-1
    def window_rs(rows):
        return [r for r in rows if r[1] in ("RED", "SPILL") and TORCH_WINDOW_TOKEN in bare_id(r[0] or "")]
    def all_rs(rows):
        return [r for r in rows if r[1] in ("RED", "SPILL")]
    if baseline_root is None or not b_torch_paths:
        checks.append(mkcheck(
            "86-1", "86_livelight", "INCONCLUSIVE", "torch window clears",
            f"baseline window set RED{TORCH_BASELINE_RED}+SPILL{TORCH_BASELINE_SPILL} cleared in target",
            "no baseline diag-torch-create files supplied",
            paths=t_torch_paths + b_torch_paths))
    else:
        w_rows = window_rs(b_torch)
        w_states = {}
        for st, vd, *_rest in w_rows:
            w_states.setdefault(st, set()).add(vd)
        n_red = sum(1 for st, vds in w_states.items() if vds == {"RED"})
        n_spill = sum(1 for st, vds in w_states.items() if vds == {"SPILL"})
        mixed = {s: sorted(v) for s, v in w_states.items() if s and len(v) > 1}
        unfiltered = all_rs(b_torch)
        values = {
            "window_baseline": {s: sorted(v) for s, v in sorted(w_states.items()) if s},
            "window_red": n_red, "window_spill": n_spill, "mixed": mixed,
            "unfiltered_baseline_red_spill_rows": len(unfiltered),
            "unfiltered_split": {vd: sum(1 for r in unfiltered if r[1] == vd)
                                 for vd in ("RED", "SPILL")},
        }
        t_flip = flip_row(target_flip, "torch", "create")
        b_flip = flip_row(baseline_flip, "torch", "create") if baseline_flip else None
        values["flip_target"] = t_flip
        values["flip_baseline"] = b_flip
        if len(w_states) != TORCH_BASELINE_RED + TORCH_BASELINE_SPILL or \
                n_red != TORCH_BASELINE_RED or n_spill != TORCH_BASELINE_SPILL or mixed:
            checks.append(mkcheck(
                "86-1", "86_livelight", "INCONCLUSIVE", "torch window clears",
                f"baseline window shape RED{TORCH_BASELINE_RED}+SPILL{TORCH_BASELINE_SPILL} (|W|=4, '_window' families per agent-77 census)",
                f"window split RED={n_red} SPILL={n_spill} |W|={len(w_states)} (unfiltered torch RED/SPILL rows={len(unfiltered)}); exact-shape law unprovable",
                paths=b_torch_paths + t_torch_paths, values=values))
        else:
            still, missing, cleared = [], [], []
            by_state_t = {}
            for r in t_torch:
                by_state_t.setdefault(r[0], []).append(r[1])
            values["target_verdicts"] = {}
            for st in sorted(w_states):
                tvs = by_state_t.get(st)
                values["target_verdicts"][st] = tvs
                if tvs is None:
                    missing.append(st)
                elif any(v in ("RED", "SPILL") for v in tvs):
                    still.append((st, tvs))
                else:
                    cleared.append(st)
            flip_ok = (t_flip is not None and b_flip is not None and
                       t_flip.get("green", 0) >= b_flip.get("green", 0) and
                       t_flip.get("red", 0) <= b_flip.get("red", 0))
            if still:
                checks.append(mkcheck(
                    "86-1", "86_livelight", "FAIL", "torch window clears",
                    "every baseline window state verdict not in {RED,SPILL} in target",
                    f"unmoved: {still} -- residual owner Level-2 (QuadDump MODEL + wallChannel/fit, agent-77); arbiter never relaxed",
                    paths=b_torch_paths + t_torch_paths, values=values))
            elif missing:
                checks.append(mkcheck(
                    "86-1", "86_livelight", "INCONCLUSIVE", "torch window clears",
                    "every baseline window state present in target torch joins",
                    f"states missing from target: {missing}",
                    paths=b_torch_paths + t_torch_paths, values=values))
            elif t_flip is None or b_flip is None:
                checks.append(mkcheck(
                    "86-1", "86_livelight", "INCONCLUSIVE", "torch window clears",
                    "FLIP (torch,create) consistent (pages are page-verdict counts)",
                    "flip row missing on one side; window states cleared but flip consistency unverifiable",
                    paths=b_torch_paths + t_torch_paths + target_flip.get("candidates", []),
                    values=values))
            elif not flip_ok:
                checks.append(mkcheck(
                    "86-1", "86_livelight", "FAIL", "torch window clears",
                    "window cleared AND flip (torch,create) not regressed vs baseline",
                    f"window cleared but flip regressed: target green={t_flip.get('green')} red={t_flip.get('red')} vs baseline green={b_flip.get('green')} red={b_flip.get('red')}",
                    paths=b_torch_paths + t_torch_paths + target_flip.get("candidates", []),
                    values=values))
            else:
                checks.append(mkcheck(
                    "86-1", "86_livelight", "PASS", "torch window clears",
                    "every baseline window state verdict not in {RED,SPILL}; flip consistent",
                    f"4/4 window states cleared ({sorted(w_states)}); flip torch/create green {b_flip.get('green')}->{t_flip.get('green')} red {b_flip.get('red')}->{t_flip.get('red')}",
                    paths=b_torch_paths + t_torch_paths + target_flip.get("candidates", []),
                    values=values))
    # 86-2
    if baseline_root is None or not b_night_paths or not t_night_paths:
        checks.append(mkcheck(
            "86-2", "86_livelight", "INCONCLUSIVE", "night byte-stable",
            "canonical (state,verdict) tuples identical target vs baseline; FLIP (night,create) field-identical",
            "night diag files or baseline missing",
            paths=t_night_paths + b_night_paths))
    else:
        from collections import Counter
        t_tuples = Counter((r[0], r[1]) for r in t_night)
        b_tuples = Counter((r[0], r[1]) for r in b_night)
        diff = t_tuples - b_tuples + (b_tuples - t_tuples)
        diff_states = sorted({s for (s, _v) in diff if s and s != "None"})[:50]
        t_flip = flip_row(target_flip, "night", "create")
        b_flip = flip_row(baseline_flip, "night", "create") if baseline_flip else None
        values = {"target_tuples": sum(t_tuples.values()),
                  "baseline_tuples": sum(b_tuples.values()),
                  "diff_states": diff_states, "diff_count": sum(diff.values()),
                  "flip_target": t_flip, "flip_baseline": b_flip}
        if diff:
            checks.append(mkcheck(
                "86-2", "86_livelight", "FAIL", "night byte-stable",
                "canonical (state,verdict) tuple sets identical",
                f"{sum(diff.values())} tuple(s) differ; states: {diff_states[:20]}",
                paths=t_night_paths + b_night_paths, values=values))
        elif t_flip is None or b_flip is None:
            checks.append(mkcheck(
                "86-2", "86_livelight", "INCONCLUSIVE", "night byte-stable",
                "FLIP (night,create) field-identical both sides",
                "tuples identical but flip row missing on one side",
                paths=t_night_paths + b_night_paths +
                      target_flip.get("candidates", []), values=values))
        elif t_flip != b_flip:
            checks.append(mkcheck(
                "86-2", "86_livelight", "FAIL", "night byte-stable",
                "FLIP (night,create) field-identical",
                f"tuples identical but flip rows differ: target={t_flip} baseline={b_flip}",
                paths=t_night_paths + b_night_paths +
                      target_flip.get("candidates", []), values=values))
        else:
            checks.append(mkcheck(
                "86-2", "86_livelight", "PASS", "night byte-stable",
                "canonical tuples identical; FLIP (night,create) field-identical",
                f"{sum(t_tuples.values())} tuples identical; flip row field-identical",
                paths=t_night_paths + b_night_paths +
                      target_flip.get("candidates", []), values=values))
    # 86-3
    if flip1_status == "INCONCLUSIVE" or not target_flip.get("parse_ok"):
        checks.append(mkcheck(
            "86-3", "86_livelight", "INCONCLUSIVE", "day held",
            "FLIP (block,create) eff/green/red identical to baseline",
            "target class-summary unusable (FLIP-1 INCONCLUSIVE)",
            paths=target_flip.get("candidates", [])))
    else:
        t_row = flip_row(target_flip, "block", "create")
        b_row = flip_row(baseline_flip, "block", "create") if baseline_root else None
        values = {"target": t_row, "baseline": b_row}
        fps = target_flip.get("candidates", []) + \
            (baseline_flip.get("candidates", []) if baseline_flip else [])
        if t_row is None or b_row is None:
            checks.append(mkcheck(
                "86-3", "86_livelight", "INCONCLUSIVE", "day held",
                "FLIP (block,create) present both sides",
                f"target={'present' if t_row else 'MISSING'} baseline={'present' if b_row else 'MISSING'}",
                paths=fps, values=values))
        elif t_row.get("green", 0) < b_row.get("green", 0) or \
                t_row.get("red", 0) > b_row.get("red", 0):
            checks.append(mkcheck(
                "86-3", "86_livelight", "FAIL", "day held",
                "block/create green/red held vs baseline (eff/green/red identical for PASS)",
                f"green {b_row.get('green')}->{t_row.get('green')} red {b_row.get('red')}->{t_row.get('red')} eff {b_row.get('eff')}->{t_row.get('eff')}",
                paths=fps, values=values))
        elif (t_row.get("eff"), t_row.get("green"), t_row.get("red")) == \
                (b_row.get("eff"), b_row.get("green"), b_row.get("red")):
            checks.append(mkcheck(
                "86-3", "86_livelight", "PASS", "day held",
                "FLIP (block,create) eff/green/red identical to baseline",
                "identical eff/green/red",
                paths=fps, values=values))
        else:
            checks.append(mkcheck(
                "86-3", "86_livelight", "INCONCLUSIVE", "day held",
                "FLIP (block,create) eff/green/red identical to baseline",
                f"eff/green/red differ without green-down/red-up: target eff={t_row.get('eff')} green={t_row.get('green')} red={t_row.get('red')} vs baseline eff={b_row.get('eff')} green={b_row.get('green')} red={b_row.get('red')}",
                paths=fps, values=values))
    # 86-4 INFO
    ll = None
    if isinstance(battery, dict):
        for cmd in battery.get("commands", []) or []:
            if isinstance(cmd, dict) and "LiveLight" in str(cmd.get("cmd", "")):
                ll = cmd.get("exit")
    checks.append(mkcheck(
        "86-4", "86_livelight", "INFO", "local asserts (supporting)",
        "battery receipt records LiveLight --selftest exit0 (INFO only, never gates)",
        f"LiveLight selftest in battery receipt: exit={ll}" if ll is not None else
        "no LiveLight selftest receipt supplied (absence is never a gallery FAIL)",
        values={"livelight_selftest_exit": ll}))
    verdict = rollup([c["status"] for c in checks if c["status"] != "INFO"])
    return {"verdict": verdict, "checks": checks, "live_status": "UNPROVEN"}


# -------------------------------------------------------------- arbiter 111 --
def get_receipt(receipts, canonical):
    if not isinstance(receipts, dict):
        return None
    for name in RECEIPT_ALIASES.get(canonical, [canonical]):
        v = get_ci(receipts, name)
        if v is not None:
            return v
    norm = {str(k).lower().replace("-", "_"): k for k in receipts}
    for name in RECEIPT_ALIASES.get(canonical, [canonical]):
        k = norm.get(name.lower().replace("-", "_"))
        if k is not None:
            return receipts[k]
    return None


def receipt_pass(rec):
    if not isinstance(rec, dict):
        return None
    v = get_field(rec, "pass")
    return v if isinstance(v, bool) else None


def nochannel_warnings(rec):
    if not isinstance(rec, dict):
        return 0
    for key in ("no_pack_cmd_warnings", "no_pack_cmd_warning_count"):
        v = get_ci(rec, key)
        if isinstance(v, (int, float)):
            return int(v)
    for key in ("no_pack_cmd_warning_lines", "warnings", "warning_lines"):
        v = get_ci(rec, key)
        if isinstance(v, list):
            return len(v)
    return 0


def collect_px_refs(obj, out, depth=0):
    if depth > 6:
        return
    if isinstance(obj, str):
        if PX_REF_RE.search(obj) and obj not in out:
            out.append(obj[:200])
    elif isinstance(obj, list):
        for x in obj:
            collect_px_refs(x, out, depth + 1)
    elif isinstance(obj, dict):
        for x in obj.values():
            collect_px_refs(x, out, depth + 1)


def eval_receipts111(orbit, expected):
    receipts = orbit.get("receipts") if isinstance(orbit, dict) else None
    values = {"names": sorted(receipts.keys()) if isinstance(receipts, dict) else []}
    px_refs = []
    if isinstance(receipts, dict):
        collect_px_refs(receipts, px_refs)
    quad_mismatch = False
    problems = []
    rec_values = {}
    for canon in ("nochannel", "anti_px", "quad_count", "facet"):
        rec = get_receipt(receipts, canon)
        p = receipt_pass(rec)
        rec_values[canon] = {"present": rec is not None, "pass": p}
        if not isinstance(rec, dict):
            problems.append(f"{canon}: receipt missing")
            continue
        # verbatim key census (bounded) for evidence
        rec_values[canon]["fields"] = sorted(str(k) for k in rec.keys())[:20]
        if p is not True:
            problems.append(f"{canon}: pass={p!r}")
            continue
        if canon == "nochannel":
            w = nochannel_warnings(rec)
            rec_values[canon]["warnings"] = w
            picked = get_ci(rec, "picked", "cmds")
            rec_values[canon]["picked_count"] = len(picked) if isinstance(picked, list) else None
            if w > 0:
                problems.append(f"nochannel: pass=true but {w} scoped warning(s)")
        elif canon == "anti_px":
            refs = get_ci(rec, "px_refs", "pxrefs") or []
            comp = get_ci(rec, "compound_pixel_states", "compound") or []
            rec_values[canon]["px_refs"] = refs
            rec_values[canon]["compound"] = comp
            if refs or comp:
                problems.append(f"anti_px: pass=true but px/comp refs present {refs} {comp}")
        elif canon == "quad_count":
            status_q = get_field(rec, "status")
            delta = get_field(rec, "delta")
            cap, zero, served = (get_field(rec, "capture"), get_field(rec, "zero_area"),
                                 get_field(rec, "served"))
            rec_values[canon].update({"status": status_q, "delta": delta,
                                      "capture": cap, "zero_area": zero, "served": served})
            is_na = isinstance(status_q, str) and "n/a" in status_q.lower()
            if is_na:
                route = get_field(rec, "route")
                rec_values[canon]["route"] = route
                if not route:
                    problems.append("quad_count: N/A-named without route recorded")
            else:
                if delta is not None and delta != 0:
                    quad_mismatch = True
                    problems.append(f"quad_count: delta={delta} != 0 (falsifier 3)")
                if all(isinstance(x, (int, float)) for x in (cap, zero, served)):
                    if served != cap - zero:
                        quad_mismatch = True
                        problems.append(f"quad_count: served {served} != capture-zero {cap}-{zero}")
        elif canon == "facet":
            waived = get_field(rec, "waived")
            rec_values[canon]["waived"] = waived
            if waived is True and expected.get("legit_flat") is False:
                problems.append("facet: waived=true but pilot legit_flat=0 (pass must be earned)")
    values["receipts"] = rec_values
    values["px_refs_found"] = px_refs[:20]
    status = "FAIL" if problems else "PASS"
    return status, problems, values, quad_mismatch, px_refs


def subject111(tag_expected, orbit_path, orbit, artifacts_by_name, root, opts):
    exp = tag_expected
    checks = []
    tag = exp["tag"]
    # 111-0
    rc_values = {}
    if orbit_path is not None:
        rec_dir = orbit_path.parent / "pjoin-orbit"
        if rec_dir.is_dir():
            for rc in sorted(rec_dir.glob("*.rc")):
                rc_values[rc.name] = clip(read_text_capped(rc, 4096).strip(), 50)
        checks.append(mkcheck(
            "111-0", "111_orbit", "PASS", "presence gate",
            f"orbit-{tag}.json located in pulled tree",
            "orbit json located; pjoin-orbit rc values recorded as evidence (green step != success)",
            paths=[orbit_path], values={"pjoin_rc": rc_values}))
    else:
        si = int(exp["page"]) % 16 if exp.get("page") is not None else None
        art_name = f"gallery-report-{si}" if si is not None else None
        rc_files = find_files(root, "pjoin-orbit/*.rc")
        in_inv = artifacts_by_name is not None and art_name in artifacts_by_name
        expired = bool(in_inv and all(artifacts_by_name.get(art_name, [])))
        values = {"artifact": art_name, "in_inventory": in_inv,
                  "expired": expired, "pjoin_rc_files": [str(p) for p in rc_files]}
        if in_inv and not expired:
            status, actual = "FAIL", f"artifact {art_name} present in inventory but orbit-{tag}.json absent"
        elif rc_files:
            status, actual = "FAIL", "pjoin-orbit receipts present (report artifact pulled) but orbit json absent"
        else:
            status, actual = "INCONCLUSIVE", f"orbit-{tag}.json absent and artifact {art_name} missing/not pulled or no inventory"
        checks.append(mkcheck(
            "111-0", "111_orbit", status, "presence gate",
            f"orbit-{tag}.json located in pulled tree",
            actual, paths=rc_files, values=values))
        for cid, title in (("111-1", "subject conformance"),
                           ("111-2", "no STRUCTURAL / FALSE"),
                           ("111-3", "four receipts pass"),
                           ("111-4", "falsifiers 110 11.1-11.5"),
                           ("111-5", "angle reading")):
            checks.append(mkcheck(
                cid, "111_orbit", "INCONCLUSIVE", title,
                "evaluated from orbit json", "not evaluated: orbit json absent"))
        return {"tag": tag, "verdict": checks[0]["status"], "checks": checks,
                "f1_manual": False}
    # parse already done by caller; orbit is dict
    # 111-1 conformance
    sobj = orbit.get("subject") if isinstance(orbit.get("subject"), dict) else {}
    angles = orbit.get("angles") if isinstance(orbit.get("angles"), list) else []
    by_name = {}
    dup_names = []
    for a in angles:
        if isinstance(a, dict) and a.get("name"):
            if a["name"] in by_name:
                dup_names.append(a["name"])
            by_name[a["name"]] = a
    mismatches = []
    def chk_field(label, actual_v, expected_v):
        if expected_v is None:
            return
        if actual_v != expected_v:
            mismatches.append(f"{label}: actual={actual_v!r} expected={expected_v!r}")
    chk_field("tag", sobj.get("tag", orbit.get("tag")), tag)
    if exp.get("page") is not None:
        act_page = sobj.get("page")
        if not (isinstance(act_page, (int, float)) and int(act_page) == int(exp["page"])):
            mismatches.append(f"page: actual={act_page!r} expected={exp['page']!r}")
    if exp.get("cell") is not None:
        act_cell = sobj.get("cell")
        ok = isinstance(act_cell, list) and len(act_cell) == 3 and \
            all(isinstance(a, (int, float)) and float(a) == float(e)
                for a, e in zip(act_cell, exp["cell"]))
        if not ok:
            mismatches.append(f"cell: actual={act_cell!r} expected={exp['cell']!r}")
    if exp.get("state_exact"):
        act_state = sobj.get("state_exact") or sobj.get("state")
        act_match = sobj.get("state_match")
        if act_state != exp["state_exact"] and act_match != exp["state_exact"]:
            mismatches.append(f"state_exact: actual={act_state!r} expected={exp['state_exact']!r}")
    act_gate = sobj.get("gate_class")
    exp_gate = exp.get("gate_class") or act_gate
    if exp.get("gate_class") and act_gate != exp["gate_class"]:
        mismatches.append(f"gate_class: actual={act_gate!r} expected={exp['gate_class']!r}")
    act_legit_raw = sobj.get("legit_flat")
    act_legit = act_legit_raw is True or act_legit_raw == 1
    if exp.get("legit_flat") is False and act_legit:
        mismatches.append("legit_flat: actual=True expected=False (pilot)")
    if exp.get("legit_flat") is True and not act_legit:
        mismatches.append("legit_flat: actual=False expected=True")
    if act_legit and not sobj.get("legit_reason"):
        mismatches.append("legit_flat=1 with empty legit_reason")
    missing_angles = [n for n in ORBIT_ANGLES if n not in by_name]
    if missing_angles:
        mismatches.append(f"missing angles: {missing_angles}")
    if dup_names:
        mismatches.append(f"duplicate angles: {sorted(set(dup_names))}")
    budget_exp = BUDGET_ENTITY if exp_gate == "entity" else BUDGET_BLOCK
    budget_bad = []
    for nm, a in by_name.items():
        b = a.get("budget_per_px")
        if not isinstance(b, (int, float)):
            budget_bad.append((nm, b))
        elif abs(float(b) - budget_exp) > opts["budget_tol"]:
            budget_bad.append((nm, b))
    if budget_bad:
        mismatches.append(f"budget_per_px outside tol of {budget_exp}: {budget_bad}")
    values1 = {"subject": sobj, "angles": sorted(by_name.keys()),
               "budget_expected": budget_exp, "budget_bad": budget_bad,
               "expected_fields_known": sorted(k for k, v in exp.items() if v is not None)}
    checks.append(mkcheck(
        "111-1", "111_orbit", "FAIL" if mismatches else "PASS", "subject conformance",
        f"tag={tag} page/cell/state/gate_class/legit_flat equal expected row; six angles; budget within {opts['budget_tol']} of {budget_exp}",
        "; ".join(mismatches) if mismatches else
        f"subject conforms (tag={tag} gate_class={act_gate} legit_flat={act_legit_raw}); budgets within tol of {budget_exp}",
        paths=[orbit_path], values=values1))
    # 111-2 structural/false
    top_v = orbit.get("verdict")
    struct_errs = orbit.get("structural_errors") or []
    false_recs = orbit.get("false_receipts") or []
    bad_angles = []
    for nm, a in by_name.items():
        v = str(a.get("verdict", ""))
        if "STRUCTURAL" in v.upper() or "FALSE" in v.upper():
            bad_angles.append((nm, a.get("verdict")))
    structural = ("STRUCTURAL" in str(top_v).upper() or bool(struct_errs) or
                  bool(bad_angles))
    false_any = ("FALSE" in str(top_v).upper() or bool(false_recs))
    values2 = {"verdict": top_v, "structural_errors": [clip(e, 300) for e in struct_errs][:20],
               "false_receipts": false_recs, "bad_angles": bad_angles}
    checks.append(mkcheck(
        "111-2", "111_orbit", "FAIL" if (structural or false_any) else "PASS",
        "no STRUCTURAL / FALSE",
        "zero ORBIT-STRUCTURAL / ORBIT-FALSE (top + angles); structural_errors and false_receipts empty",
        f"verdict={top_v} structural={structural} false={false_any} bad_angles={bad_angles} structural_errors={len(struct_errs)} false_receipts={false_recs}",
        paths=[orbit_path], values=values2))
    # 111-3 receipts
    r_status, r_problems, r_values, quad_mismatch, px_refs = eval_receipts111(orbit, exp)
    checks.append(mkcheck(
        "111-3", "111_orbit", r_status, "four receipts pass",
        "receipts.{nochannel,anti_px,quad_count,facet}.pass == true; quad served == capture-zero_area (delta=0) or N/A-named with route",
        "; ".join(r_problems) if r_problems else "all four receipts pass",
        paths=[orbit_path], values=r_values))
    # 111-4 falsifiers
    def angle_ae(nm):
        a = by_name.get(nm) or {}
        return num(a.get("ae"))
    def angle_verdict(nm):
        return str((by_name.get(nm) or {}).get("verdict", ""))
    def shift_vals(v):
        if isinstance(v, (int, float)):
            return [float(v)]
        if isinstance(v, list):
            return [float(x) for x in v if isinstance(x, (int, float))]
        if isinstance(v, dict):
            return [float(x) for x in v.values() if isinstance(x, (int, float))]
        return []
    f1 = False
    fae, iae = angle_ae("front"), angle_ae("iso")
    front_red_f = angle_verdict("front") == "RED" or \
        (fae is not None and num((by_name.get("front") or {}).get("gate")) is not None and
         fae > num((by_name.get("front") or {}).get("gate")))
    if front_red_f and fae is not None and iae is not None and fae > iae:
        f1 = True
    f1_ratio = (fae / iae) if (fae is not None and iae) else None
    f2_hits = []
    for nm, a in by_name.items():
        for key in ("shift", "global_shift"):
            for comp in shift_vals(a.get(key)):
                if abs(comp) > MAX_SHIFT_PX:
                    f2_hits.append((nm, key, comp))
    f3 = quad_mismatch
    noch_rec = get_receipt(orbit.get("receipts") or {}, "nochannel") or {}
    picked = get_ci(noch_rec, "picked", "cmds") if isinstance(noch_rec, dict) else None
    f4 = False
    f4_why = []
    # F4 is the PAGE-LANE *path taken* for the pilot base -- the path
    # field / verdict, never prose (orbit-diff's nochannel note mentions
    # "placed/delta/page-lane" on every receipt; Step-0 real pull proved
    # a whole-receipt substring scan false-fires on path="placed>=1").
    path_val = str(get_ci(noch_rec, "path") or "") if isinstance(noch_rec, dict) else ""
    if "page-lane" in path_val.lower() and exp.get("page") is not None:
        f4 = True
        f4_why.append(f"nochannel path={path_val!r} is PAGE-LANE for pilot scope")
    if "PAGE-LANE" in str(orbit.get("verdict", "")).upper():
        f4 = True
        f4_why.append("verdict names PAGE-LANE")
    if isinstance(picked, list) and len(picked) == 0 and \
            get_ci(noch_rec, "picked") is not None:
        f4 = True
        f4_why.append("empty picked cmd set")
    any_green = any(angle_verdict(nm) == "GREEN" for nm in by_name)
    anti_rec = get_receipt(orbit.get("receipts") or {}, "anti_px") or {}
    f5 = bool(any_green and (px_refs or nochannel_warnings(noch_rec) > 0 or
                             receipt_pass(anti_rec) is False))
    values4 = {"F1": {"front_ae": fae, "iso_ae": iae, "ratio": f1_ratio,
                      "triggered": f1,
                      "note": "no numeric threshold in 110/111/140; MANUAL, never invented"},
               "F2_hits": f2_hits, "F3_quad_mismatch": f3,
               "F4": f4_why, "F5_px_refs": px_refs[:20],
               "warnings": nochannel_warnings(noch_rec)}
    if f2_hits or f3 or f4 or f5:
        why = []
        if f2_hits: why.append(f"F2 shift>24: {f2_hits}")
        if f3: why.append("F3 quad mismatch beyond zero-area")
        if f4: why.append("F4 " + "; ".join(f4_why))
        if f5: why.append("F5 GREEN angle coexists with px ref / nochannel warning / anti_px pass=false (receipt parser is the bug)")
        checks.append(mkcheck(
            "111-4", "111_orbit", "FAIL", "falsifiers 110 11.1-11.5",
            "falsifiers 1-5 clear (F1 front>>iso is MANUAL without a threshold)",
            "; ".join(why) + (f"; F1 also triggered (front ae {fae} > iso ae {iae})" if f1 else ""),
            paths=[orbit_path], values=values4))
    elif f1:
        checks.append(mkcheck(
            "111-4", "111_orbit", "MANUAL", "falsifiers 110 11.1-11.5",
            "F1: front not >> iso-front; F2-F5 clear",
            f"F1 front RED and front.ae {fae} > iso.ae {iae} (ratio {f1_ratio}) -- neighbour-clear mutation or camera derivation; human disposition required (no threshold invented)",
            paths=[orbit_path], values=values4))
    else:
        checks.append(mkcheck(
            "111-4", "111_orbit", "PASS", "falsifiers 110 11.1-11.5",
            "falsifiers 1-5 clear",
            "no falsifier triggered",
            paths=[orbit_path], values=values4))
    # 111-5 angle reading
    fa = by_name.get("front")
    values5 = {"angles": {nm: {"verdict": a.get("verdict"), "ae": a.get("ae"),
                               "gate": a.get("gate"), "shift": a.get("shift"),
                               "global_shift": a.get("global_shift"),
                               "self_ae": a.get("self_ae")}
                          for nm, a in sorted(by_name.items())},
               "red_angles_declared": orbit.get("red_angles"),
               "animated_angles_declared": orbit.get("animated_angles"),
               "structural_angles_declared": orbit.get("structural_angles")}
    if fa is None:
        checks.append(mkcheck(
            "111-5", "111_orbit", "INCONCLUSIVE", "angle reading",
            "front angle judged ae<=gate GREEN / ae>gate RED",
            "front angle missing", paths=[orbit_path], values=values5))
        subj_verdict = rollup_subject([c["status"] for c in checks])
        return {"tag": tag, "verdict": subj_verdict, "checks": checks, "f1_manual": f1}
    fv = str(fa.get("verdict", ""))
    fae2, fgate = num(fa.get("ae")), num(fa.get("gate"))
    computed_red = computed_green = None
    if fae2 is not None and fgate is not None:
        computed_green = fae2 <= fgate
        computed_red = fae2 > fgate
    inconsistent = (computed_red and fv == "GREEN") or (computed_green and fv == "RED")
    front_red = computed_red if computed_red is not None else fv == "RED"
    front_green = computed_green if computed_green is not None else fv == "GREEN"
    reds = set(orbit.get("red_angles") or [])
    for nm, a in by_name.items():
        ae2, g2 = num(a.get("ae")), num(a.get("gate"))
        if str(a.get("verdict", "")) == "RED" or (ae2 is not None and g2 is not None and ae2 > g2):
            reds.add(nm)
    values5["red_angles_computed"] = sorted(reds)
    values5["front"] = {"verdict": fv, "ae": fae2, "gate": fgate,
                        "front_green": front_green, "front_red": front_red}
    if "ANIMATED" in fv.upper():
        checks.append(mkcheck(
            "111-5", "111_orbit", "INCONCLUSIVE", "angle reading",
            "front judged (GREEN or RED)",
            "front ANIMATED -- front unjudged",
            paths=[orbit_path], values=values5))
    elif "STRUCTURAL" in fv.upper() or "FALSE" in fv.upper():
        checks.append(mkcheck(
            "111-5", "111_orbit", "FAIL", "angle reading",
            "front judged GREEN/RED",
            f"front verdict {fv} is structural/false (see 111-2)",
            paths=[orbit_path], values=values5))
    elif inconsistent:
        checks.append(mkcheck(
            "111-5", "111_orbit", "FAIL", "angle reading",
            "front ae<=gate GREEN / ae>gate RED consistently",
            f"front verdict {fv} inconsistent with ae={fae2} gate={fgate}",
            paths=[orbit_path], values=values5))
    elif front_red:
        checks.append(mkcheck(
            "111-5", "111_orbit", "FAIL", "angle reading",
            "front not red (harness PASS requires front judged green)",
            f"front RED ae={fae2} gate={fgate}" +
            (" (F1 MANUAL disposition applies)" if f1 else ""),
            paths=[orbit_path], values=values5))
    elif front_green:
        if "front" in reds:
            checks.append(mkcheck(
                "111-5", "111_orbit", "FAIL", "angle reading",
                "front green; red_angles subset of non-front",
                f"front verdict GREEN but red_angles includes front: {sorted(reds)}",
                paths=[orbit_path], values=values5))
        elif reds:
            checks.append(mkcheck(
                "111-5", "111_orbit", "PASS", "angle reading",
                "front green; non-front REDs are the named S1(i) baseline",
                f"front GREEN ae={fae2} gate={fgate}; red_angles={sorted(reds)} subset of S1(i) {{back,left,right,top,iso}} -- harness PASS for flight 1 even if top verdict ORBIT-RED",
                paths=[orbit_path], values=values5))
        else:
            anim = sorted(nm for nm in by_name
                          if str(by_name[nm].get("verdict", "")) == "ANIMATED")
            checks.append(mkcheck(
                "111-5", "111_orbit", "PASS", "angle reading",
                "front green",
                f"front GREEN ae={fae2} gate={fgate}; no red angles" +
                (f"; non-front ANIMATED (INFO): {anim}" if anim else ""),
                paths=[orbit_path], values=values5))
    else:
        checks.append(mkcheck(
            "111-5", "111_orbit", "INCONCLUSIVE", "angle reading",
            "front judged GREEN/RED",
            f"front verdict {fv!r} with ae={fae2} gate={fgate} cannot be judged",
            paths=[orbit_path], values=values5))
    subj_verdict = rollup_subject([c["status"] for c in checks])
    return {"tag": tag, "verdict": subj_verdict, "checks": checks, "f1_manual": f1}


def arbiter111(root, subjects, artifacts_by_name, opts):
    subjects_out = []
    for exp in subjects:
        cands = find_files(root, f"orbit-{exp['tag']}.json")
        orbit_path = cands[0] if cands else None
        orbit = None
        parse_err = None
        if orbit_path is not None:
            # ambiguity: differing copies -> treat as unparseable for subject
            hashes = {sha256_file(c) for c in cands}
            if len(hashes) > 1:
                parse_err = "multiple differing orbit json copies"
                orbit_path = None
                subjects_out.append({
                    "tag": exp["tag"], "verdict": "INCONCLUSIVE",
                    "checks": [mkcheck(
                        "111-0", "111_orbit", "INCONCLUSIVE", "presence gate",
                        f"single orbit-{exp['tag']}.json", parse_err,
                        paths=cands)] + [
                        mkcheck(cid, "111_orbit", "INCONCLUSIVE", t,
                                "evaluated from orbit json",
                                "not evaluated: ambiguous orbit json copies")
                        for cid, t in (("111-1", "subject conformance"),
                                       ("111-2", "no STRUCTURAL / FALSE"),
                                       ("111-3", "four receipts pass"),
                                       ("111-4", "falsifiers 110 11.1-11.5"),
                                       ("111-5", "angle reading"))],
                    "f1_manual": False})
                continue
            orbit, parse_err = load_json(orbit_path)
            if parse_err or not isinstance(orbit, dict):
                subjects_out.append({
                    "tag": exp["tag"], "verdict": "INCONCLUSIVE",
                    "checks": [mkcheck(
                        "111-0", "111_orbit", "INCONCLUSIVE", "presence gate",
                        f"parseable orbit-{exp['tag']}.json",
                        f"corrupt/unparseable orbit json: {parse_err}",
                        paths=[orbit_path])] + [
                        mkcheck(cid, "111_orbit", "INCONCLUSIVE", t,
                                "evaluated from orbit json",
                                "not evaluated: corrupt orbit json")
                        for cid, t in (("111-1", "subject conformance"),
                                       ("111-2", "no STRUCTURAL / FALSE"),
                                       ("111-3", "four receipts pass"),
                                       ("111-4", "falsifiers 110 11.1-11.5"),
                                       ("111-5", "angle reading"))],
                    "f1_manual": False})
                continue
        subjects_out.append(subject111(exp, orbit_path, orbit,
                                       artifacts_by_name, root, opts))
    verdict = rollup_subject([s["verdict"] for s in subjects_out]) \
        if subjects_out else "INCONCLUSIVE"
    # rollup_subject returns PASS for empty; guard above
    if any(s["verdict"] == "FAIL" for s in subjects_out):
        verdict = "FAIL"
    elif any(s["verdict"] == "INCONCLUSIVE" for s in subjects_out):
        verdict = "INCONCLUSIVE"
    elif subjects_out:
        verdict = "PASS"
    return {"verdict": verdict, "subjects": subjects_out}


# -------------------------------------------------------------- merge gate --
def run_git(ref_dir, args):
    try:
        r = subprocess.run(["git", "-C", str(ref_dir)] + args,
                           capture_output=True, text=True, timeout=60)
        return r.returncode, r.stdout.strip(), r.stderr.strip()
    except (OSError, subprocess.TimeoutExpired) as e:
        return None, "", str(e)


def load_battery(path):
    if not path:
        return None, "no --battery-json supplied"
    data, err = load_json(path)
    if err or not isinstance(data, dict):
        return None, f"battery receipt unreadable: {err or 'not an object'}"
    return data, None


def check_mg3e(verdict_summary, vs_path, failed_jobs):
    if verdict_summary is None:
        return mkcheck("MG-3e", "merge_gate", "INCONCLUSIVE", "verdict job explained",
                       "parseable verdict-summary gate reasons; every failed gate explained by RUN-2 job evidence",
                       "verdict-summary.json absent/unparseable",
                       paths=[vs_path] if vs_path else [])
    if not verdict_summary:
        return mkcheck("MG-3e", "merge_gate", "INCONCLUSIVE", "verdict job explained",
                       "parseable verdict-summary gate reasons",
                       "verdict-summary.json empty -- never PASS by guessing",
                       paths=[vs_path] if vs_path else [])
    shards = verdict_summary.get("shards") if isinstance(verdict_summary, dict) else None
    values = {"keys": sorted(str(k) for k in verdict_summary.keys())[:20]}
    if isinstance(shards, dict) and shards:
        failed_shards = sorted(str(si) for si, v in shards.items()
                               if isinstance(v, dict) and v.get("gate") not in (0, None, "0", False))
        values["failed_shards"] = failed_shards
        values["shard_gates"] = {str(si): (v.get("gate") if isinstance(v, dict) else None)
                                 for si, v in sorted(shards.items())}
        unexplained, explained = [], []
        for si in failed_shards:
            pat = re.compile(r"(?<![0-9])s" + re.escape(si) + r"(?![0-9])")
            hit = [j["name"] for j in failed_jobs
                   if pat.search(j["name"]) or f"shard {si}" in j["name"].lower()]
            (explained if hit else unexplained).append((si, hit))
        values["explained"] = explained
        values["unexplained"] = [si for si, _h in unexplained]
        excerpts = [f"shard {si}: gate={shards[si].get('gate')} join_pages={shards[si].get('join_pages')} reds={len(shards[si].get('reds', []))}"
                    for si in failed_shards[:5]]
        if unexplained and not failed_jobs:
            return mkcheck("MG-3e", "merge_gate", "INCONCLUSIVE", "verdict job explained",
                           "every failed shard gate explained by RUN-2 failed-job evidence",
                           f"failed shard gate(s) {failed_shards} but no RUN-2 failed jobs recorded to explain them",
                           paths=[vs_path], values=values, excerpts=excerpts)
        if unexplained:
            return mkcheck("MG-3e", "merge_gate", "FAIL", "verdict job explained",
                           "every failed shard gate explained by RUN-2 failed-job evidence",
                           f"unexplained failed shard gate(s): {[si for si, _h in unexplained]} (explained: {explained})",
                           paths=[vs_path], values=values, excerpts=excerpts)
        return mkcheck("MG-3e", "merge_gate", "PASS", "verdict job explained",
                       "parseable gate reasons exist; failed gates explained by RUN-2 evidence",
                       f"failed shard gate(s) {failed_shards} explained by failed jobs {explained}" if failed_shards else
                       "no failed shard gates in verdict-summary",
                       paths=[vs_path], values=values, excerpts=excerpts)
    gate_keys = [k for k in verdict_summary.keys() if GATE_KEY_RE.search(str(k))]
    if not gate_keys:
        return mkcheck("MG-3e", "merge_gate", "INCONCLUSIVE", "verdict job explained",
                       "verdict-summary gate/coverage/shard keys parseable",
                       "no gate|fail|coverage|shard keys in verdict-summary (schema unpinned here)",
                       paths=[vs_path], values=values)
    failish = []
    for k in gate_keys:
        v = verdict_summary.get(k)
        if v in (1, "1", "fail", "failure", "failed", True) or \
                (isinstance(v, str) and "fail" in v.lower()):
            failish.append((k, v))
    values["failish_keys"] = [(str(k), clip(v, 200)) for k, v in failish]
    excerpts = [f"{k}={clip(verdict_summary.get(k), 400)}" for k in gate_keys[:5]]
    if failish and not failed_jobs:
        return mkcheck("MG-3e", "merge_gate", "INCONCLUSIVE", "verdict job explained",
                       "failed gate values explained by RUN-2 evidence",
                       f"failish gate keys {failish} with no failed-job evidence",
                       paths=[vs_path], values=values, excerpts=excerpts)
    if failish:
        return mkcheck("MG-3e", "merge_gate", "FAIL", "verdict job explained",
                       "every failed gate explained by RUN-2 evidence",
                       f"unexplained failish gate keys: {failish}",
                       paths=[vs_path], values=values, excerpts=excerpts)
    return mkcheck("MG-3e", "merge_gate", "PASS", "verdict job explained",
                   "parseable gate reasons exist and none unexplained",
                   f"gate keys {gate_keys} parseable; no failed gates unexplained",
                   paths=[vs_path], values=values, excerpts=excerpts)


def merge_gate(opts, run_checks, flip_checks, arb, failed_jobs,
               target_flip, baseline_flip, flip1_status, battery, battery_err):
    items = []
    items.extend(run_checks)
    items.extend(flip_checks)
    by_id = {c["id"]: c for c in run_checks + flip_checks}
    arb_by_id = {k: v["verdict"] for k, v in arb.items()}
    # MG-1
    run1 = by_id.get("RUN-1")
    subs = {"run1": run1["status"] if run1 else None}
    mg1_status = None
    if run1 and run1["status"] == "FAIL":
        mg1_status = "FAIL"
    elif not run1 or run1["status"] == "INCONCLUSIVE":
        mg1_status = "INCONCLUSIVE"
    remote_status, remote_actual = None, None
    if opts.get("check_remote"):
        rc, out, err = run_git(opts["ref_dir"],
                               ["ls-remote", "origin",
                                f"refs/heads/{opts['expect_branch']}"])
        if rc == 0 and out:
            remote_sha = out.split()[0]
            subs["remote_sha"] = remote_sha
            remote_status = "PASS" if sha_equal(remote_sha, opts["expect_sha"]) else "FAIL"
            remote_actual = f"ls-remote origin {opts['expect_branch']} = {remote_sha}"
        else:
            remote_status = "INCONCLUSIVE"
            remote_actual = f"ls-remote failed rc={rc} {clip(err, 300)}"
    else:
        remote_status = "INCONCLUSIVE"
        remote_actual = "remote half unchecked (no --check-remote)"
    subs["remote"] = remote_status
    main_status, main_actual = None, None
    if opts.get("main_sha"):
        rc, _o, err = run_git(opts["ref_dir"],
                              ["merge-base", "--is-ancestor",
                               opts["main_sha"], opts["expect_sha"]])
        if rc == 0:
            main_status = "PASS"
            main_actual = f"{opts['main_sha']} is ancestor of {opts['expect_sha']}"
        else:
            main_status = "MANUAL"
            main_actual = f"merge-base --is-ancestor rc={rc} ({clip(err, 200)}) -- re-fetch, do not reuse a stale main tip"
    else:
        main_status = "MANUAL"
        main_actual = "no --main-sha supplied -- re-fetch main, do not reuse 140's stale tip (MANUAL)"
    subs["merge_base"] = main_status
    if mg1_status is None:
        if remote_status == "FAIL":
            mg1_status = "FAIL"
        elif remote_status == "INCONCLUSIVE":
            mg1_status = "INCONCLUSIVE"
        elif main_status == "MANUAL":
            mg1_status = "MANUAL"
        else:
            mg1_status = "PASS"
    mg1_actual = f"RUN-1={subs['run1']}; remote[{remote_status}]: {remote_actual}; merge-base[{main_status}]: {main_actual}"
    if mg1_status == "MANUAL":
        # MG-1 in gate list carries MANUAL (rollup treats MANUAL as HOLD)
        items.append(mkcheck("MG-1", "merge_gate", "MANUAL", "tip identity",
                             "RUN-1 PASS and remote tip == expect-sha; merge-base with main verified",
                             mg1_actual, paths=[opts.get("run_view_path")] if opts.get("run_view_path") else [],
                             values=subs))
    else:
        items.append(mkcheck("MG-1", "merge_gate", mg1_status, "tip identity",
                             "RUN-1 PASS and remote tip == expect-sha; merge-base with main verified",
                             mg1_actual, paths=[opts.get("run_view_path")] if opts.get("run_view_path") else [],
                             values=subs))
    # MG-2
    if battery is None:
        items.append(mkcheck("MG-2", "merge_gate", "INCONCLUSIVE", "batteries on the tip",
                             "battery receipt tip==expect-sha, all exits 0, ci_run_id present (mod-matrix is not ci)",
                             battery_err or "no battery receipt", 
                             paths=[opts["battery_json"]] if opts.get("battery_json") else []))
    else:
        tip = battery.get("tip")
        ci = battery.get("ci_run_id", "__absent__")
        cmds = battery.get("commands")
        values = {"tip": tip, "ci_run_id": None if ci == "__absent__" else ci,
                  "commands": [{"cmd": clip(c.get("cmd", ""), 200), "exit": c.get("exit")}
                               for c in (cmds or []) if isinstance(c, dict)]}
        bpaths = [opts["battery_json"]] if opts.get("battery_json") else []
        if tip is None or cmds is None or ci == "__absent__":
            items.append(mkcheck("MG-2", "merge_gate", "INCONCLUSIVE", "batteries on the tip",
                                 "receipt schema {tip, ci_run_id, commands[{cmd,exit}]}",
                                 "receipt missing tip/commands/ci_run_id key(s)",
                                 paths=bpaths, values=values))
        elif not sha_equal(tip, opts["expect_sha"]):
            items.append(mkcheck("MG-2", "merge_gate", "FAIL", "batteries on the tip",
                                 f"receipt tip == expect-sha {opts['expect_sha']}",
                                 f"receipt tip={tip!r} != expect-sha (battery-green on another tip proves nothing)",
                                 paths=bpaths, values=values))
        elif not ci:
            items.append(mkcheck("MG-2", "merge_gate", "FAIL", "batteries on the tip",
                                 "ci_run_id present (a mod-matrix success is not ci)",
                                 "ci_run_id null/empty in receipt",
                                 paths=bpaths, values=values))
        elif not isinstance(cmds, list) or not cmds:
            items.append(mkcheck("MG-2", "merge_gate", "FAIL", "batteries on the tip",
                                 "non-empty commands list, every exit==0",
                                 "commands empty/missing in receipt",
                                 paths=bpaths, values=values))
        elif any(not isinstance(c, dict) or c.get("exit") != 0 for c in cmds):
            bad = [c.get("cmd") for c in cmds if isinstance(c, dict) and c.get("exit") != 0]
            items.append(mkcheck("MG-2", "merge_gate", "FAIL", "batteries on the tip",
                                 "every command exit==0",
                                 f"nonzero/missing exits: {bad}",
                                 paths=bpaths, values=values))
        else:
            items.append(mkcheck("MG-2", "merge_gate", "PASS", "batteries on the tip",
                                 "receipt tip==expect-sha, all exits 0, ci_run_id present",
                                 f"tip matches; {len(cmds)} command(s) exit0; ci_run_id={ci}",
                                 paths=bpaths, values=values))
    # MG-3a..3d
    f1_manual = any(s.get("f1_manual") for s in arb["111_orbit"].get("subjects", []))
    v111 = arb_by_id.get("111_orbit")
    if v111 == "PASS" and f1_manual:
        st3a, act3a = "MANUAL", "111 PASS but F1 MANUAL (front>>iso) forces human disposition -- HOLD-causing"
    elif v111 == "PASS":
        st3a, act3a = "PASS", "111_orbit PASS"
    elif v111 == "FAIL":
        st3a, act3a = "FAIL", "111_orbit FAIL"
    else:
        st3a, act3a = "INCONCLUSIVE", "111_orbit INCONCLUSIVE"
    items.append(mkcheck("MG-3a", "merge_gate", st3a, "orbit dispositioned",
                         "111 PASS (F1 MANUAL -> MANUAL)",
                         act3a, values={"111_verdict": v111, "f1_manual": f1_manual}))
    for mgid, title, key in (("MG-3b", "e58 dispositioned", "81_e58"),
                             ("MG-3c", "F-S1 dispositioned", "82_fs1")):
        v = arb_by_id.get(key)
        items.append(mkcheck(mgid, "merge_gate", v or "INCONCLUSIVE", title,
                             f"{key} verdict mirrored", f"{key}={v}",
                             values={"arbiter_verdict": v}))
    v86 = arb_by_id.get("86_livelight")
    items.append(mkcheck("MG-3d", "merge_gate", v86 or "INCONCLUSIVE",
                         "LiveLight dispositioned (gallery leg)",
                         "86_livelight gallery-leg verdict mirrored; live unknowns are INFO follow-ups, not blockers",
                         f"86_livelight={v86} (live_status=UNPROVEN regardless)",
                         values={"arbiter_verdict": v86, "live_status": "UNPROVEN"}))
    for uid in ("U1", "U3", "U6", "U7"):
        txt = next(s for s in LIVE_UNKNOWNS if f" {uid}:" in s)
        items.append(mkcheck(f"MG-3d-{uid}", "merge_gate", "INFO",
                             f"LiveLight live unknown {uid}",
                             "named follow-up recorded, not a merge blocker for the gallery leg",
                             txt))
    # MG-3e
    items.append(check_mg3e(opts.get("verdict_summary"), opts.get("verdict_summary_path"),
                            failed_jobs))
    # MG-4
    if flip1_status == "INCONCLUSIVE" or not target_flip.get("parse_ok") or \
            not baseline_flip.get("parse_ok"):
        items.append(mkcheck("MG-4", "merge_gate", "INCONCLUSIVE", "no gated flip regressions",
                             "gated rows green>=baseline/red<=baseline (82 demotion explained)",
                             "flip summary missing/unusable on a side",
                             paths=list(target_flip.get("candidates", [])) +
                                   list(baseline_flip.get("candidates", []))))
    else:
        regressions, explained_notes, compared = [], [], []
        t_idx, b_idx = target_flip["index"], baseline_flip["index"]
        for cls in sorted(GATED_CLASSES):
            nss = sorted({ns for (c, ns) in t_idx if c == cls} &
                         {ns for (c, ns) in b_idx if c == cls})
            for ns in nss:
                tr, br = t_idx[(cls, ns)], b_idx[(cls, ns)]
                compared.append(f"{cls}/{ns}")
                if cls == "fluid" and ns == "mekanism" and arb_by_id.get("82_fs1") == "PASS":
                    explained_notes.append(f"fluid/mekanism demotion explained by 82 PASS (red {br.get('red')}->{tr.get('red')}, demoted {br.get('demoted')}->{tr.get('demoted')})")
                    continue
                if tr.get("green", 0) < br.get("green", 0) or tr.get("red", 0) > br.get("red", 0):
                    regressions.append({"row": f"{cls}/{ns}", "target": tr, "baseline": br})
        values4 = {"compared": compared, "regressions": regressions,
                   "explained": explained_notes}
        if regressions:
            items.append(mkcheck("MG-4", "merge_gate", "FAIL", "no gated flip regressions",
                                 "every gated (class,ns) in both summaries: green>=baseline, red<=baseline (82 demotion only exception)",
                                 f"unexplained regressions: {[r['row'] for r in regressions]}",
                                 paths=list(target_flip.get("candidates", [])) +
                                       list(baseline_flip.get("candidates", [])),
                                 values=values4))
        else:
            items.append(mkcheck("MG-4", "merge_gate", "PASS", "no gated flip regressions",
                                 "every gated (class,ns) in both summaries: green>=baseline, red<=baseline (82 demotion only exception)",
                                 f"{len(compared)} gated row(s) compared, no unexplained regression; orbit absent from class-summary per FLIP-2",
                                 paths=list(target_flip.get("candidates", [])) +
                                       list(baseline_flip.get("candidates", [])),
                                 values=values4))
    # MG-5
    gpath = opts.get("gallery_yml_path")
    gtext = read_text_capped(gpath) if gpath and pathlib.Path(gpath).is_file() else None
    if gtext is None:
        items.append(mkcheck("MG-5", "merge_gate", "INCONCLUSIVE", "no mode flips smuggled",
                             "orbit join invocation is `pjoin 0 ... orbit-diff.py join`",
                             f"gallery.yml not located at {gpath} (or no orbit join step) -- INCONCLUSIVE, not FAIL",
                             values={"gallery_yml": str(gpath) if gpath else None}))
    else:
        hit_line, bad_line = None, None
        for line in gtext.splitlines():
            if hit_line is None and ORBIT_JOIN_PASS_RE.search(line):
                hit_line = clip(line.strip(), 400)
            if bad_line is None:
                m = ORBIT_JOIN_ANY_RE.search(line)
                if m and m.group(1) != "0":
                    bad_line = clip(line.strip(), 400)
        if bad_line:
            items.append(mkcheck("MG-5", "merge_gate", "FAIL", "no mode flips smuggled",
                                 "orbit join stays pjoin 0 (pjoin 0->2 is a separate lane)",
                                 f"non-zero pjoin on orbit join: {bad_line}",
                                 paths=[gpath], values={"gallery_yml": str(gpath)}))
        elif hit_line:
            items.append(mkcheck("MG-5", "merge_gate", "PASS", "no mode flips smuggled",
                                 "orbit join invocation matches `pjoin 0 ... orbit-diff.py join`",
                                 hit_line, paths=[gpath],
                                 values={"gallery_yml": str(gpath)}))
        else:
            items.append(mkcheck("MG-5", "merge_gate", "INCONCLUSIVE", "no mode flips smuggled",
                                 "orbit join invocation matches `pjoin 0 ... orbit-diff.py join`",
                                 "no orbit join step found in gallery.yml (e.g. ref without orbit harness) -- INCONCLUSIVE",
                                 paths=[gpath], values={"gallery_yml": str(gpath)}))
    # MG-6
    if opts.get("attest_postmerge"):
        items.append(mkcheck("MG-6", "merge_gate", "PASS", "post-merge triggers understood",
                             "operator attests ci.yml + gallery.yml push-to-main triggers and menus-from-main (140 SS6)",
                             "attested by operator flag --attest-postmerge"))
    else:
        items.append(mkcheck("MG-6", "merge_gate", "MANUAL", "post-merge triggers understood",
                             "operator attests ci.yml + gallery.yml push-to-main triggers and menus-from-main (140 SS6)",
                             "unattested -- script cannot attest this itself (MANUAL)"))
    # MG-7
    items.append(mkcheck("MG-7", "merge_gate", "INFO", "explicit non-gates recorded",
                         "non-gates verbatim (140 SS6)",
                         MG7_TEXT))
    mg_statuses = [c["status"] for c in items
                   if c["id"].startswith("MG-") and c["status"] != "INFO"]
    if "FAIL" in mg_statuses or "FAIL" in arb_by_id.values():
        verdict = "FAIL"
    elif any(s in ("INCONCLUSIVE", "MANUAL") for s in mg_statuses) or \
            any(v == "INCONCLUSIVE" for v in arb_by_id.values()):
        verdict = "HOLD"
    else:
        verdict = "PASS"
    return {"verdict": verdict, "items": items}


# ---------------------------------------------------------------- analyze --
def analyze(opts):
    root = pathlib.Path(opts["root"])
    baseline_root = pathlib.Path(opts["baseline_dir"]) if opts.get("baseline_dir") else None
    battery, battery_err = load_battery(opts.get("battery_json"))
    opts["battery_obj"] = battery
    # run view / jobs / artifacts
    rv_path = meta_path(root, "run-view.json")
    run_view, rv_err = load_json(rv_path) if rv_path else (None, "absent")
    if rv_path and (rv_err or not isinstance(run_view, dict)):
        run_view = None
    opts["run_view_path"] = rv_path
    jobs_path = meta_path(root, "jobs.json")
    jobs_data, _je = load_json(jobs_path) if jobs_path else (None, "absent")
    failed_jobs = parse_jobs(jobs_data) if jobs_data is not None else None
    art_path = meta_path(root, "artifacts.json")
    artifacts = None
    if art_path:
        adata, _ae = load_json_stream(art_path)
        if adata is not None:
            artifacts = parse_artifacts(adata)
    artifacts_by_name = None
    if artifacts is not None:
        artifacts_by_name = {}
        for a in artifacts:
            if a.get("name"):
                artifacts_by_name.setdefault(a["name"], []).append(bool(a.get("expired")))
    run1 = check_run1(run_view, opts)
    run2 = check_run2(failed_jobs, jobs_path)
    run3 = check_run3(artifacts, art_path, opts["subjects"])
    run_checks = [run1, run2, run3]
    # flips
    target_flip = load_flip_summary(root)
    baseline_flip = load_flip_summary(baseline_root) if baseline_root else \
        {"rows": None, "index": {}, "candidates": [], "ambiguous": False,
         "error": "no baseline tree", "parse_ok": False}
    flip1 = check_flip1(target_flip)
    flip2 = check_flip2(target_flip, root)
    flip_checks = [flip1, flip2]
    # arbiters (each guarded: an internal blowup becomes INCONCLUSIVE, not a crash)
    def guard(name, fn, fallback_checks):
        try:
            return fn()
        except Exception as e:  # keep readout alive; evidence names the blowup
            chk = mkcheck(name, name, "INCONCLUSIVE", "internal checker error",
                          "check evaluated from artifacts",
                          f"checker raised: {clip(e, 400)}")
            if name == "111_orbit":
                return {"verdict": "INCONCLUSIVE",
                        "subjects": [{"tag": s.get("tag", "?"),
                                      "verdict": "INCONCLUSIVE",
                                      "checks": [chk]} for s in opts["subjects"]]}
            return {"verdict": "INCONCLUSIVE", "checks": fallback_checks + [chk]}
    arb81 = guard("81_e58", lambda: arbiter81(root, baseline_root, target_flip,
                                              baseline_flip, flip1["status"]), [])
    arb82 = guard("82_fs1", lambda: arbiter82(root, baseline_root, target_flip,
                                              baseline_flip, flip1["status"],
                                              opts["ref_dir"]), [])
    arb86 = guard("86_livelight", lambda: arbiter86(root, baseline_root, target_flip,
                                                    baseline_flip, flip1["status"],
                                                    battery), [])
    arb111 = guard("111_orbit", lambda: arbiter111(root, opts["subjects"],
                                                   artifacts_by_name, opts), [])
    arb = {"81_e58": arb81, "82_fs1": arb82, "86_livelight": arb86,
           "111_orbit": arb111}
    # verdict summary for MG-3e
    vs_cands = find_files(root, "verdict-summary.json")
    vs_path = vs_cands[0] if vs_cands else None
    vs_data = None
    if vs_path:
        vs_data, _ve = load_json(vs_path)
        if not isinstance(vs_data, dict):
            vs_data = None
    opts["verdict_summary"] = vs_data
    opts["verdict_summary_path"] = vs_path
    mg = merge_gate(opts, run_checks, flip_checks, arb, failed_jobs or [],
                    target_flip, baseline_flip, flip1["status"], battery, battery_err)
    # unknowns
    unknowns = list(LIVE_UNKNOWNS)
    if baseline_root is None:
        unknowns.append("no baseline supplied (--baseline-dir in local mode): baseline-dependent checks are INCONCLUSIVE, never PASS")
    if not find_files(root, "resolved.tsv", "*.resolved.tsv", "*resolved*.tsv"):
        unknowns.append("81 compound-row existence: no resolved.tsv in tree (inert leg cannot be proven from this pull)")
    # run identity for output
    def rv_get(*names):
        v = get_ci(run_view, *names) if isinstance(run_view, dict) else None
        return v if v is not None else ""
    run_out = {
        "id": str(opts.get("run_id_label") or rv_get("databaseId", "id") or "local"),
        "repo": opts["repo"], "head_sha": rv_get("headSha", "head_sha", "sha"),
        "head_branch": rv_get("headBranch", "head_branch", "branch"),
        "event": rv_get("event"), "status": rv_get("status"),
        "conclusion": rv_get("conclusion"), "url": rv_get("url", "html_url"),
    }
    baseline_out = {"id": "", "head_sha": ""}
    if baseline_root is not None:
        baseline_out["id"] = baseline_root.name
        brv = meta_path(baseline_root, "run-view.json")
        if brv:
            bd, _e = load_json(brv)
            if isinstance(bd, dict):
                baseline_out["head_sha"] = get_ci(bd, "headSha", "head_sha", "sha") or ""
                baseline_out["id"] = str(get_ci(bd, "databaseId", "id") or baseline_root.name)
    flip_requested = []
    for cls, ns in REQUESTED_FLIP_ROWS:
        r = target_flip["index"].get((cls, ns)) if target_flip.get("parse_ok") else None
        if r is not None:
            flip_requested.append(r)
    report = {
        "schema": 1,
        "run": run_out,
        "baseline_run": baseline_out,
        "expectations": {"sha": opts["expect_sha"], "branch": opts["expect_branch"],
                         "budget_tol": opts["budget_tol"]},
        "jobs": {"failed": failed_jobs or []},
        "flip_rows": {"requested": flip_requested,
                      "all_count": len(target_flip["rows"]) if target_flip.get("parse_ok") else 0},
        "arbiters": {
            "81_e58": {"verdict": arb81["verdict"], "checks": arb81["checks"]},
            "82_fs1": {"verdict": arb82["verdict"], "checks": arb82["checks"]},
            "86_livelight": {"verdict": arb86["verdict"], "checks": arb86["checks"],
                             "live_status": "UNPROVEN"},
            "111_orbit": {"verdict": arb111["verdict"], "subjects": arb111["subjects"]},
        },
        "merge_gate": mg,
        "unknowns": unknowns,
        "exit_code": 0,
    }
    # exit code (see module docstring for precedence)
    arb_verdicts = [arb81["verdict"], arb82["verdict"], arb86["verdict"], arb111["verdict"]]
    mg_items = {c["id"]: c["status"] for c in mg["items"]}
    if "FAIL" in arb_verdicts:
        code = 2
    elif opts.get("strict_merge_gate") and mg["verdict"] == "FAIL":
        code = 2
    elif opts.get("strict_merge_gate") and mg["verdict"] == "HOLD":
        if any(s == "MANUAL" for s in mg_items.values()):
            code = 2
        else:
            code = 3
    elif "INCONCLUSIVE" in arb_verdicts:
        code = 3
    else:
        code = 0
    report["exit_code"] = code
    if opts.get("stamp"):
        import datetime
        report["generated_at"] = datetime.datetime.now(
            datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    return report


# --------------------------------------------------------------------- MD --
def md_escape(s):
    return str(s).replace("|", "\\|").replace("\n", " ")


def render_md(report):
    lines = []
    run = report["run"]
    lines.append(f"# Orbit readout \u2014 run {run.get('id')} "
                 f"({run.get('head_branch')} @ {run.get('head_sha')})")
    lines.append("")
    lines.append("## Run identity")
    lines.append("")
    lines.append("| field | value |")
    lines.append("|---|---|")
    for k in ("id", "repo", "head_sha", "head_branch", "event", "status",
              "conclusion", "url"):
        lines.append(f"| {k} | {md_escape(run.get(k, ''))} |")
    lines.append(f"| baseline_run.id | {md_escape(report['baseline_run'].get('id', ''))} |")
    lines.append(f"| baseline_run.head_sha | {md_escape(report['baseline_run'].get('head_sha', ''))} |")
    lines.append("")
    for c in report["merge_gate"]["items"]:
        if c["id"] in ("RUN-1", "RUN-2", "RUN-3"):
            lines.append(f"- {c['id']} [{c['status']}] {md_escape(c['actual'])}")
    lines.append("")
    lines.append("### Failed jobs (evidence only \u2014 step conclusions are never arbiters)")
    lines.append("")
    lines.append("| job | database_id | failed_steps |")
    lines.append("|---|---|---|")
    failed = report["jobs"]["failed"]
    if failed:
        for j in failed:
            lines.append(f"| {md_escape(j.get('name',''))} | {j.get('database_id')} | "
                         f"{md_escape(', '.join(j.get('failed_steps') or []))} |")
    else:
        lines.append("| (none) | | |")
    lines.append("")
    lines.append("## Flip rows requested (verbatim from class-summary.json)")
    lines.append("")
    for c in report["merge_gate"]["items"]:
        if c["id"] in ("FLIP-1", "FLIP-2"):
            lines.append(f"- {c['id']} [{c['status']}] {md_escape(c['actual'])}")
    lines.append("")
    lines.append("| class | ns | pages | eff | green | red | demoted | skipped | state |")
    lines.append("|---|---|---|---|---|---|---|---|---|")
    for r in report["flip_rows"]["requested"]:
        state = str(r.get("state", ""))
        if (r.get("demoted") or 0) > 0 and "GATED-GREEN" in state:
            state = state + " [NOT GREEN: demoted>0 report-only]"
        lines.append(
            f"| {md_escape(r.get('class',''))} | {md_escape(r.get('ns',''))} | "
            f"{r.get('pages')} | {r.get('eff')} | {r.get('green')} | {r.get('red')} | "
            f"{r.get('demoted')} | {r.get('skipped')} | {md_escape(state)} |")
    lines.append("")
    for key, title in (("81_e58", "81 e58 \u2014 compound-first item pick"),
                       ("82_fs1", "82 F-S1 \u2014 fluid ANIMATED receipts"),
                       ("86_livelight", "86 LiveLight \u2014 block=max (gallery leg)")):
        arb = report["arbiters"][key]
        lines.append(f"## {title}: `{arb['verdict']}`")
        if key == "86_livelight":
            lines.append("")
            lines.append(f"live_status: `{arb.get('live_status')}` (gallery PASS never proves live movement)")
        lines.append("")
        lines.append("| id | status | expected | actual |")
        lines.append("|---|---|---|---|")
        for c in arb["checks"]:
            lines.append(f"| {c['id']} | {c['status']} | {md_escape(c['expected'])} | "
                         f"{md_escape(clip(c['actual'], 400))} |")
        lines.append("")
    orb = report["arbiters"]["111_orbit"]
    lines.append(f"## 111 orbit harness: `{orb['verdict']}`")
    lines.append("")
    for subj in orb["subjects"]:
        lines.append(f"### subject `{subj['tag']}`: `{subj['verdict']}`")
        lines.append("")
        lines.append("| id | status | expected | actual |")
        lines.append("|---|---|---|---|")
        for c in subj["checks"]:
            lines.append(f"| {c['id']} | {c['status']} | {md_escape(c['expected'])} | "
                         f"{md_escape(clip(c['actual'], 400))} |")
        lines.append("")
        # angle table from 111-5 values when present
        c5 = next((c for c in subj["checks"] if c["id"] == "111-5"), None)
        angles = (c5 or {}).get("evidence", {}).get("values", {}).get("angles") or {}
        if angles:
            lines.append("Per-angle reading:")
            lines.append("")
            lines.append("| angle | verdict | ae | gate | shift | global_shift | self_ae |")
            lines.append("|---|---|---|---|---|---|---|")
            for nm in ORBIT_ANGLES:
                if nm not in angles:
                    continue
                a = angles[nm]
                lines.append(f"| {nm} | {md_escape(a.get('verdict',''))} | {a.get('ae')} | "
                             f"{a.get('gate')} | {md_escape(a.get('shift'))} | "
                             f"{md_escape(a.get('global_shift'))} | {md_escape(a.get('self_ae'))} |")
            lines.append("")
        c3 = next((c for c in subj["checks"] if c["id"] == "111-3"), None)
        recs = (c3 or {}).get("evidence", {}).get("values", {}).get("receipts") or {}
        if recs:
            lines.append("Receipts:")
            lines.append("")
            for nm in ("nochannel", "anti_px", "quad_count", "facet"):
                if nm in recs:
                    rv = recs[nm]
                    extra = {k: rv[k] for k in ("delta", "capture", "zero_area", "served",
                                                "status", "route", "waived", "warnings")
                             if k in rv}
                    lines.append(f"- `{nm}` pass={rv.get('pass')} {md_escape(extra)}")
            lines.append("")
    lines.append(f"## Merge gate: `{report['merge_gate']['verdict']}`")
    lines.append("")
    for c in report["merge_gate"]["items"]:
        if not c["id"].startswith("MG-"):
            continue
        box = "x" if c["status"] == "PASS" else " "
        lines.append(f"- [{box}] {c['id']} [{c['status']}] {md_escape(c['title'])} \u2014 "
                     f"{md_escape(clip(c['actual'], 400))}")
    lines.append("")
    lines.append("## Unknowns")
    lines.append("")
    for u in report["unknowns"]:
        lines.append(f"- {md_escape(u)}")
    lines.append("")
    lines.append(f"exit_code: {report['exit_code']}")
    lines.append("")
    return "\n".join(lines)


def write_reports(report, opts):
    jpath = pathlib.Path(opts["report_json"])
    mpath = pathlib.Path(opts["report_md"])
    jpath.parent.mkdir(parents=True, exist_ok=True)
    mpath.parent.mkdir(parents=True, exist_ok=True)
    jpath.write_text(json.dumps(report, indent=1, sort_keys=True) + "\n",
                     encoding="utf-8")
    mpath.write_text(render_md(report), encoding="utf-8")
    return jpath, mpath


# -------------------------------------------------------------------- pull --
def run_cmd(args, timeout=1200):
    try:
        r = subprocess.run(args, capture_output=True, text=True, timeout=timeout)
    except (OSError, subprocess.TimeoutExpired) as e:
        raise PullError(f"command failed to run: {args}: {e}")
    if r.returncode != 0:
        raise PullError(f"command failed rc={r.returncode}: {' '.join(args)}\n"
                        f"{clip(r.stderr.strip(), 2000)}")
    return r.stdout


def gh_download(run_id, repo, name, dest_dir):
    dest_dir = pathlib.Path(dest_dir)
    # gh's extractor refuses pre-existing files, so a re-pull into the
    # same scratch tree must replace the managed artifact dir first
    # (Step-0 pulltest on 49338769618 hit exactly this).
    if dest_dir.is_dir():
        shutil.rmtree(dest_dir)
    dest_dir.mkdir(parents=True, exist_ok=True)
    run_cmd(["gh", "run", "download", str(run_id), "--repo", repo,
             "--name", name, "--dir", str(dest_dir)])


def pull_tree(run_id, repo, out_dir, names, fetch_logs=False):
    """Pull meta + named artifacts into out_dir. names missing from the
    inventory are findings (recorded), not crashes; a download error for
    a present artifact is a pull failure (exit 1 upstream)."""
    out_dir = pathlib.Path(out_dir)
    meta = out_dir / "meta"
    meta.mkdir(parents=True, exist_ok=True)
    view = run_cmd(["gh", "run", "view", str(run_id), "--repo", repo, "--json",
                    "status,conclusion,headSha,headBranch,event,createdAt,updatedAt,url"])
    (meta / "run-view.json").write_text(view, encoding="utf-8")
    jobs = run_cmd(["gh", "run", "view", str(run_id), "--repo", repo,
                    "--json", "jobs"])
    (meta / "jobs.json").write_text(jobs, encoding="utf-8")
    inv_raw = run_cmd(["gh", "api", f"repos/{repo}/actions/runs/{run_id}/artifacts",
                       "--paginate"])
    (meta / "artifacts.json").write_text(inv_raw, encoding="utf-8")
    try:
        inv_data = json.loads(inv_raw)
    except ValueError:
        inv_data, _e = load_json_stream(meta / "artifacts.json")
    present = {a.get("name") for a in parse_artifacts(inv_data)}
    conclusion = ""
    try:
        conclusion = json.loads(view).get("conclusion", "")
    except ValueError:
        pass
    for name in names:
        if name not in present:
            print(f"pull: artifact {name} not in inventory for run {run_id} (finding, recorded)",
                  file=sys.stderr)
            continue
        gh_download(run_id, repo, name, out_dir / name)
    if fetch_logs and conclusion == "failure":
        logs = out_dir / "logs"
        logs.mkdir(parents=True, exist_ok=True)
        out = run_cmd(["gh", "run", "view", str(run_id), "--repo", repo,
                       "--log-failed"])
        (logs / "failed.log").write_text(out, encoding="utf-8")
    return view


def download_names_for_subjects(subjects, all_shards, include_shots):
    names = ["gallery-verdict"]
    sis = set()
    unknown_page = False
    for s in subjects:
        if s.get("page") is None:
            unknown_page = True
        else:
            sis.add(int(s["page"]) % 16)
    for si in sorted(sis):
        names += [f"gallery-report-{si}", f"wall-ours-meta-{si}",
                  f"wall-truth-meta-{si}"]
        if include_shots:
            names += [f"wall-ours-shots-{si}", f"wall-truth-shots-{si}"]
    if all_shards or unknown_page:
        # --all-shards adds gallery-report-0..15 only (180 SS3.2.4);
        # meta/shots stay scoped to the subject shards.
        names += [f"gallery-report-{i}" for i in range(16)]
    # dedupe preserving order
    out, seen = [], set()
    for n in names:
        if n not in seen:
            out.append(n)
            seen.add(n)
    return out


# ---------------------------------------------------------------- subjects --
def load_subjects_tsv(path):
    try:
        text = pathlib.Path(path).read_text(encoding="utf-8")
    except OSError as e:
        raise UsageError(f"cannot read subjects {path}: {e}")
    lines = [ln for ln in text.splitlines() if ln.strip() and not ln.lstrip().startswith("#")]
    if not lines:
        raise UsageError(f"subjects {path}: empty")
    header = [c.strip() for c in lines[0].split("\t")]
    if "tag" not in header:
        raise UsageError(f"subjects {path}: header missing tag column: {header}")
    subjects = []
    for line in lines[1:]:
        row = dict(zip(header, (c.strip() for c in line.split("\t"))))
        def get(k):
            return (row.get(k) or "").strip()
        tag = get("tag")
        if not tag:
            continue
        page = None
        if get("page"):
            try:
                page = int(float(get("page")))
            except ValueError:
                raise UsageError(f"subjects {path}: bad page {get('page')!r} for {tag}")
        cell = None
        if get("x") and get("y") and get("z"):
            try:
                cell = [float(get("x")), float(get("y")), float(get("z"))]
                cell = [int(v) if float(v).is_integer() else v for v in cell]
            except ValueError:
                raise UsageError(f"subjects {path}: bad cell for {tag}")
        legit_raw = get("legit_flat") or "0"
        subjects.append({
            "tag": tag, "kind": get("kind") or None, "ns": get("ns") or None,
            "page": page, "cell": cell,
            "state_exact": get("state_match") or None,
            "gate_class": get("gate_class") or None,
            "legit_flat": legit_raw == "1",
        })
    if not subjects:
        raise UsageError(f"subjects {path}: no rows")
    return subjects


# ---------------------------------------------------------------- selftest --
def _selftest():
    import tempfile
    fails = []

    def check(name, cond):
        print(f"  {'OK' if cond else 'FAIL'}: {name}")
        if not cond:
            fails.append(name)

    check("constants: BUDGET_BLOCK 38.2 / MAX_SHIFT 24 / fluid delta 8",
          BUDGET_BLOCK == 38.2 and MAX_SHIFT_PX == 24 and EXPECTED_FLUID_DELTA == 8)
    check("nochannel regex parses a marker",
          bool(NOCHANNEL_RE.search("gallerypage-item create p3 -> placed=10 nochannel=0 cells=10")))
    check("compound regex",
          bool(COMPOUND_RE.search("create:x@gallery-item-create-p3:c1,r2")))

    def write_json(p, obj):
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(json.dumps(obj))
    with tempfile.TemporaryDirectory() as td:
        root = pathlib.Path(td)
        tgt, base = root / "tgt", root / "base"
        sha = "a" * 40
        fluid8 = [f"mekanism:chem{i}" for i in range(8)]
        def flip_rows(fluid_red, fluid_dem, torch_g, torch_r):
            return [
                {"class": "item", "ns": "create", "pages": 1, "eff": 10, "green": 9, "red": 1, "green_pct": 90.0, "skipped": 0, "demoted": 0, "state": "NEAR"},
                {"class": "item", "ns": "mekanism", "pages": 1, "eff": 5, "green": 5, "red": 0, "green_pct": 100.0, "skipped": 0, "demoted": 0, "state": "GATED-GREEN (0 red)"},
                {"class": "fluid", "ns": "mekanism", "pages": 2, "eff": 36, "green": 0, "red": fluid_red, "green_pct": 0.0, "skipped": 0, "demoted": fluid_dem, "state": "MEASURED" if fluid_red else "GATED (0 red, 36 demoted report-only)"},
                {"class": "torch", "ns": "create", "pages": 16, "eff": 16, "green": torch_g, "red": torch_r, "green_pct": 0.0, "skipped": 0, "demoted": 0, "state": "MEASURED"},
                {"class": "night", "ns": "create", "pages": 16, "eff": 16, "green": 8, "red": 8, "green_pct": 50.0, "skipped": 0, "demoted": 0, "state": "MEASURED"},
                {"class": "block", "ns": "create", "pages": 10, "eff": 100, "green": 90, "red": 5, "green_pct": 90.0, "skipped": 0, "demoted": 5, "state": "NEAR"},
                {"class": "block", "ns": "supplementaries", "pages": 10, "eff": 100, "green": 90, "red": 5, "green_pct": 90.0, "skipped": 0, "demoted": 5, "state": "NEAR"},
            ]
        def row(state, verdict):
            return {"page": "gallery-x-p0", "col": 0, "row": 0, "state": state,
                    "ae": 1, "shift": [0, 0], "verdict": verdict}
        win4 = ["create:acacia_window", "create:acacia_window_pane[a=1]",
                "create:bamboo_window_pane[a=1]", "create:acacia_window_pane[b=2]"]
        # baseline
        write_json(base / "c" / "class-summary.json", flip_rows(8, 28, 5, 11))
        write_json(base / "r" / "join-fluid-mekanism-p0.json",
                   {"rows": [row(s, "RED") for s in fluid8] +
                    [row("mekanism:brine", "ANIMATED"),
                     row("mekanism:basic_fluid_tank", "GREEN")]})
        write_json(base / "r" / "diag-torch-create-p0.json",
                   {"rows": [row(win4[0], "RED"), row(win4[1], "RED"),
                             row(win4[2], "RED"), row(win4[3], "SPILL")]})
        write_json(base / "r" / "diag-night-create-p0.json",
                   {"rows": [row("create:x", "GREEN"), row("create:y", "RED")]})
        # target
        write_json(tgt / "meta" / "run-view.json",
                   {"headSha": sha, "headBranch": "test-branch", "event": "workflow_dispatch",
                    "status": "completed", "conclusion": "success",
                    "url": f"https://github.com/{DEFAULT_REPO}/actions/runs/1"})
        write_json(tgt / "meta" / "jobs.json", {"jobs": []})
        write_json(tgt / "meta" / "artifacts.json",
                   {"artifacts": [{"name": n, "expired": False} for n in
                                  ("gallery-verdict", "gallery-report-2")]})
        write_json(tgt / "v" / "class-summary.json", flip_rows(0, 36, 16, 0))
        write_json(tgt / "v" / "verdict-summary.json",
                   {"shards": {"0": {"gate": 0, "join_pages": 5, "reds": []}}, "coverage": "ok"})
        write_json(tgt / "r" / "join-fluid-mekanism-p0.json",
                   {"rows": [row(s, "ANIMATED") for s in fluid8] +
                    [row("mekanism:brine", "ANIMATED"),
                     row("mekanism:basic_fluid_tank", "GREEN")]})
        write_json(tgt / "r" / "diag-torch-create-p0.json",
                   {"rows": [row(s, "GREEN") for s in win4]})
        write_json(tgt / "r" / "diag-night-create-p0.json",
                   {"rows": [row("create:x", "GREEN"), row("create:y", "RED")]})
        (tgt / "m").mkdir(parents=True, exist_ok=True)
        (tgt / "m" / "resolved.tsv").write_text(
            "create:x@gallery-item-create-p3:c1,r2\t1\tm\t0\t0\tfalse\n")
        (tgt / "m" / "boot.log").write_text(
            "gallerypage-item create p3 -> placed=10 nochannel=0 cells=10\n")
        def orbit_obj(verdict):
            angs = [{"name": n, "verdict": "GREEN", "ae": 1, "gate": 100,
                     "budget_per_px": 38.17, "shift": [0, 0], "global_shift": [0, 0],
                     "self_ae": [0, 0]} for n in ORBIT_ANGLES]
            return {"subject": {"tag": "supp-timber-brace", "page": 226,
                                "cell": [1, -48, 9], "gate_class": "block",
                                "legit_flat": False, "legit_reason": "",
                                "state_exact": DEFAULT_SUBJECT["state_exact"]},
                    "angles": angs,
                    "receipts": {
                        "nochannel": {"pass": True, "picked": [{"cmd": "1"}],
                                      "no_pack_cmd_warnings": 0},
                        "anti_px": {"pass": True, "refs": [], "px_refs": []},
                        "quad_count": {"pass": True, "status": "pass", "capture": 4,
                                       "zero_area": 1, "served": 3, "delta": 0},
                        "facet": {"pass": True, "waived": False}},
                    "structural_errors": [], "false_receipts": [],
                    "red_angles": [], "animated_angles": [], "structural_angles": [],
                    "verdict": verdict}
        write_json(tgt / "r" / "orbit-supp-timber-brace.json", orbit_obj("ORBIT-GREEN"))
        gyml = root / "gallery.yml"
        gyml.write_text("- run: pjoin 0 python3 scripts/cimscene/orbit-diff.py join --x\n")
        battery = root / "battery.json"
        write_json(battery, {"tip": sha, "ci_run_id": "7",
                             "commands": [{"cmd": "x --selftest", "exit": 0}]})
        opts = {"root": str(tgt), "baseline_dir": str(base), "repo": DEFAULT_REPO,
                "expect_sha": sha, "expect_branch": "test-branch",
                "budget_tol": 0.2, "subjects": [dict(DEFAULT_SUBJECT)],
                "ref_dir": str(root), "gallery_yml": str(gyml),
                "gallery_yml_path": str(gyml), "battery_json": str(battery),
                "main_sha": None, "check_remote": False, "attest_postmerge": True,
                "strict_merge_gate": True, "run_id_label": "1", "stamp": False}
        rep = analyze(opts)
        check("mini-tree arbiters PASS",
              rep["arbiters"]["81_e58"]["verdict"] == "PASS" and
              rep["arbiters"]["82_fs1"]["verdict"] == "PASS" and
              rep["arbiters"]["86_livelight"]["verdict"] == "PASS" and
              rep["arbiters"]["111_orbit"]["verdict"] == "PASS")
        check("mini-tree live_status UNPROVEN",
              rep["arbiters"]["86_livelight"]["live_status"] == "UNPROVEN")
        check("mini-tree MG-1 INCONCLUSIVE without --check-remote (merge HOLD, exit 3 strict)",
              rep["merge_gate"]["verdict"] == "HOLD" and rep["exit_code"] == 3)
        # structural variant flips 111 to FAIL
        sobj = orbit_obj("ORBIT-STRUCTURAL")
        sobj["angles"][0]["verdict"] = "STRUCTURAL"
        sobj["structural_errors"] = ["missing shot"]
        sobj["structural_angles"] = ["front"]
        write_json(tgt / "r" / "orbit-supp-timber-brace.json", sobj)
        rep2 = analyze(opts)
        check("structural variant: 111 FAIL + exit 2",
              rep2["arbiters"]["111_orbit"]["verdict"] == "FAIL" and
              rep2["exit_code"] == 2)
    print(f"orbit-readout selftest: {'ALL OK' if not fails else str(len(fails)) + ' FAIL'}")
    return 1 if fails else 0


# --------------------------------------------------------------------- CLI --
class Parser(argparse.ArgumentParser):
    def error(self, message):
        self.print_usage(sys.stderr)
        print(f"{self.prog}: error: {message}", file=sys.stderr)
        raise SystemExit(1)


def main(argv=None):
    ap = Parser(prog="orbit-readout.py", description=__doc__)
    ap.add_argument("run_id", nargs="?",
                    help="numeric run id (pull) or literal 'local' (offline tree at --out)")
    ap.add_argument("--selftest", action="store_true", help="run embedded smoke checks and exit")
    ap.add_argument("--repo", default=DEFAULT_REPO)
    ap.add_argument("--out", default=None)
    ap.add_argument("--baseline-run", default=None)
    ap.add_argument("--baseline-dir", default=None)
    ap.add_argument("--expect-sha", default=DEFAULT_EXPECT_SHA)
    ap.add_argument("--expect-branch", default=DEFAULT_EXPECT_BRANCH)
    ap.add_argument("--subjects-tsv", default=None)
    ap.add_argument("--subject", action="append", default=None, metavar="TAG")
    ap.add_argument("--all-shards", action="store_true")
    ap.add_argument("--include-shots", action="store_true")
    ap.add_argument("--fetch-logs", action="store_true")
    ap.add_argument("--baseline-meta", action="store_true")
    ap.add_argument("--check-remote", action="store_true")
    ap.add_argument("--ref-dir", default=".")
    ap.add_argument("--gallery-yml", default=None)
    ap.add_argument("--battery-json", default=None)
    ap.add_argument("--main-sha", default=None)
    ap.add_argument("--attest-postmerge", action="store_true")
    ap.add_argument("--strict-merge-gate", action="store_true")
    ap.add_argument("--budget-tol", type=float, default=DEFAULT_BUDGET_TOL)
    ap.add_argument("--stamp", action="store_true")
    ap.add_argument("--report-json", default=None)
    ap.add_argument("--report-md", default=None)
    args = ap.parse_args(argv)
    if args.selftest:
        if args.run_id:
            ap.error("--selftest takes no run_id")
        return _selftest()
    if not args.run_id:
        ap.error("run_id (or 'local') is required")
    if args.subjects_tsv and args.subject:
        ap.error("--subjects-tsv and --subject are mutually exclusive")
    if args.baseline_run and args.baseline_dir:
        ap.error("--baseline-run and --baseline-dir are mutually exclusive")
    local = args.run_id == "local"
    if not local and not args.run_id.isdigit():
        ap.error(f"run_id must be numeric or 'local', got {args.run_id!r}")
    if local and args.baseline_run:
        ap.error("--baseline-run is pull-mode only; local mode takes --baseline-dir")
    # subjects
    try:
        if args.subjects_tsv:
            subjects = load_subjects_tsv(args.subjects_tsv)
        elif args.subject:
            subjects = [{"tag": t, "kind": None, "ns": None, "page": None,
                         "cell": None, "state_exact": None, "gate_class": None,
                         "legit_flat": None} for t in args.subject]
        else:
            subjects = [dict(DEFAULT_SUBJECT)]
    except UsageError as e:
        print(str(e), file=sys.stderr)
        return 1
    ref_dir = pathlib.Path(args.ref_dir)
    out = pathlib.Path(args.out) if args.out else (
        pathlib.Path("/tmp/opencode/orbit-readout-local") if local
        else pathlib.Path(f"/tmp/opencode/run{args.run_id}"))
    baseline_dir = args.baseline_dir
    try:
        if not local:
            base_run = args.baseline_run or DEFAULT_BASELINE_RUN
            if baseline_dir is None:
                baseline_dir = str(out.parent / f"run{base_run}")
                base_names = ["gallery-verdict"] + [f"gallery-report-{i}" for i in range(16)]
                if args.baseline_meta:
                    base_names += [f"wall-ours-meta-{i}" for i in range(16)]
                pull_tree(base_run, args.repo, baseline_dir, base_names)
            names = download_names_for_subjects(subjects, args.all_shards,
                                                 args.include_shots)
            pull_tree(args.run_id, args.repo, out, names,
                      fetch_logs=args.fetch_logs)
        else:
            if not out.is_dir():
                print(f"local tree not found: {out}", file=sys.stderr)
                return 1
            if baseline_dir and not pathlib.Path(baseline_dir).is_dir():
                print(f"baseline dir not found: {baseline_dir}", file=sys.stderr)
                return 1
    except PullError as e:
        print(str(e), file=sys.stderr)
        return 1
    report_json = args.report_json or str(out / "orbit-readout.json")
    report_md = args.report_md or str(out / "orbit-readout.md")
    gallery_yml = args.gallery_yml or str(ref_dir / ".github" / "workflows" / "gallery.yml")
    opts = {
        "root": str(out), "baseline_dir": baseline_dir,
        "run_id_label": None if local else args.run_id,
        "repo": args.repo, "expect_sha": args.expect_sha,
        "expect_branch": args.expect_branch, "budget_tol": args.budget_tol,
        "subjects": subjects, "ref_dir": str(ref_dir),
        "gallery_yml_path": gallery_yml, "battery_json": args.battery_json,
        "main_sha": args.main_sha, "check_remote": args.check_remote,
        "attest_postmerge": args.attest_postmerge,
        "strict_merge_gate": args.strict_merge_gate, "stamp": args.stamp,
        "report_json": report_json, "report_md": report_md,
    }
    try:
        report = analyze(opts)
        jpath, mpath = write_reports(report, opts)
    except OSError as e:
        print(f"IO error: {e}", file=sys.stderr)
        return 1
    for key in ("81_e58", "82_fs1", "86_livelight", "111_orbit"):
        print(f"{key} {report['arbiters'][key]['verdict']}")
    print(f"merge_gate {report['merge_gate']['verdict']}")
    print(str(jpath))
    print(str(mpath))
    return report["exit_code"]


if __name__ == "__main__":
    sys.exit(main())
