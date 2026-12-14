#!/usr/bin/env python3
"""Agent-110 orbit harness contracts: geometry, gates, subjects validation,
receipt parsers, synthetic CLI joins (exit codes 0/2/3), and the gallery.yml
workflow wiring (pjoin mode, tshard cache key, tp-from-cameras law, and the
orbit-*.json flip-report invisibility)."""
import fnmatch
import importlib.util
import json
import pathlib
import subprocess
import sys
import tempfile
import unittest
import zipfile

import numpy as np
from PIL import Image

sys.dont_write_bytecode = True
HERE = pathlib.Path(__file__).parent
_spec = importlib.util.spec_from_file_location("orbit_diff", HERE / "orbit-diff.py")
od = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(od)
gd = od.gd

HEADER = ("tag\tkind\tns\tpage\tx\ty\tz\tstate_match\tbbox_dx\tbbox_dy\tbbox_dz\t"
          "gate_class\tlegit_flat\tlegit_reason\tnote")
EXACT = "testns:brace[flipped=true]"


def write_subjects(root, row=None):
    subj = root / "subjects.tsv"
    subj.write_text(HEADER + "\n" + (row or
        f"selftest\tblock\ttestns\t226\t1\t-48\t9\t{EXACT}\t1\t1\t1\tblock\t0\t\tnote\n"))
    return subj


def quad_row(pts):
    cols = ["testns:sprite", "0", "0"]
    for (x, y, z) in pts:
        cols += [f"{x:.4f}", f"{y:.4f}", f"{z:.4f}", "0.0000", "0.0000"]
    cols += ["0.000"] * 12
    return "\t".join(cols)


CORNER = [quad_row([(0, 0, 0), (16, 0, 0), (16, 16, 0), (0, 16, 0)]),
          quad_row([(16, 0, 0), (16, 0, 16), (16, 16, 16), (16, 16, 0)]),
          quad_row([(0, 16, 0), (16, 16, 0), (16, 16, 16), (0, 16, 16)]),
          quad_row([(8, 8, 8)] * 4)]


def build_synthetic(root, ref="c-imagine:gallery/g42"):
    (root / "truth").mkdir(exist_ok=True); (root / "ours").mkdir(exist_ok=True)
    (root / "quads").mkdir(exist_ok=True)
    subj = write_subjects(root)
    (root / "quads" / "deadbeef.tsv").write_text("\n".join(CORNER) + "\n")
    (root / "resolved.tsv").write_text(
        f"# resolved\n{EXACT}#qdeadbeef\t12345.0\t{ref}\t0\t0\tfalse\n")
    with zipfile.ZipFile(root / "pack.zip", "w") as z:
        for entry in ("assets/c-imagine/models/gallery/g42.json",
                      "assets/c-imagine/models/gallery/px7.json"):
            z.writestr(entry, json.dumps({"elements": [{"faces": {
                "north": {"texture": "#0"}, "south": {"texture": "#0"},
                "east": {"texture": "#0"}}}]}))
    (root / "boot.log").write_text(
        f"[INFO] f2v gallery: page 226 cell 1,-48,9 state={EXACT} cmd=12345.0 uuid=x\n")
    (root / "ours-rcon.log").write_text(
        "> cim galleryisopage testns 226\n"
        "galleryisopage testns p226 -> placed=1\n")
    (root / "receipt.txt").write_text(
        f"tag=selftest\nns=testns\npage=226\nx=1\ny=-48\nz=9\nstate_exact={EXACT}\ndyn=0\n")
    subj_d = {"cell": [1, -48, 9], "bbox": [1.0, 1.0, 1.0]}
    for a in od.ANGLES:
        cam = od.camera_for(subj_d, a)
        box = od.crop_box(subj_d, cam)
        arr = np.full((gd.H, gd.W, 3), 120, dtype=np.int64)
        x0, y0, x1, y1 = box
        arr[y0 + (y1 - y0) // 4:y1 - (y1 - y0) // 4,
            x0 + (x1 - x0) // 4:x1 - (x1 - x0) // 4] = 200
        for d in (root / "truth", root / "ours"):
            for suf in ("", "-t1"):
                Image.fromarray(arr.astype(np.uint8)).save(
                    d / f"orbit-selftest-{a['name']}{suf}.png")
    return subj


def run_cli(root, out):
    return subprocess.run(
        [sys.executable, str(HERE / "orbit-diff.py"), "join",
         "--subjects", str(root / "subjects.tsv"), "--tag", "selftest",
         "--truth-dir", str(root / "truth"), "--ours-dir", str(root / "ours"),
         "--resolved", str(root / "resolved.tsv"), "--quads-dir", str(root / "quads"),
         "--pack-zip", str(root / "pack.zip"), "--ours-rcon", str(root / "ours-rcon.log"),
         "--boot-log", str(root / "boot.log"), "--subject-receipt", str(root / "receipt.txt"),
         "--out", str(out)], capture_output=True, text=True, timeout=600)


class CameraGeometryTest(unittest.TestCase):
    def setUp(self):
        self.subj = {"cell": [0, -60, 9], "bbox": [1.0, 1.0, 1.0]}
        self.cams = {a["name"]: od.camera_for(self.subj, a) for a in od.ANGLES}

    def test_look_dir_table(self):
        for yaw, pitch, want in ((0, 0, (0, 0, 1)), (180, 0, (0, 0, -1)),
                                 (90, 0, (-1, 0, 0)), (270, 0, (1, 0, 0))):
            got = od.look_dir(yaw, pitch)
            for g, w in zip(got, want):
                self.assertAlmostEqual(g, w, places=9)

    def test_six_vectors(self):
        want = {"front": (0, 0), "back": (180, 0), "left": (90, 0),
                "right": (270, 0), "top": (45, 65), "iso": (45, 30)}
        for name, (yaw, pitch) in want.items():
            self.assertAlmostEqual(self.cams[name]["yaw"], yaw, places=6, msg=name)
            self.assertAlmostEqual(self.cams[name]["pitch"], pitch, places=6, msg=name)
        # tp pitch is +elevation (looking down), never agent-80's -65 label
        self.assertGreater(self.cams["top"]["pitch"], 0)

    def test_target_centre_and_sign_law(self):
        for cam in self.cams.values():
            sx, sy, zc = od.project_point(cam["eye"], cam["yaw"], cam["pitch"], cam["target"])
            self.assertAlmostEqual(sx, gd.W / 2, places=6)
            self.assertAlmostEqual(sy, gd.H / 2, places=6)
            self.assertGreater(zc, 0)
        pt = (1.5, -59.5, 9.5)
        sx0, _, _ = od.project_point(self.cams["front"]["eye"], 0, 0, pt)
        sx180, _, _ = od.project_point(self.cams["back"]["eye"], 180, 0, pt)
        self.assertLess(sx0, gd.W / 2)
        self.assertGreater(sx180, gd.W / 2)


class CropGateTest(unittest.TestCase):
    def test_budgets_and_pinned_gates(self):
        self.assertEqual(round(od.BUDGET_BLOCK, 1), 38.2)
        self.assertEqual(round(od.BUDGET_ENTITY, 1), 26.4)
        self.assertEqual(round(od.REF_BLOCK_AREA), 1572)
        self.assertEqual(round(od.REF_ENTITY_AREA), 9081)
        self.assertEqual(od.gate_for(2500, "block")[0], 95425)
        self.assertEqual(od.gate_for(2500, "entity")[0], 66071)

    def test_inner_area(self):
        self.assertEqual(od.inner_area([100, 100, 200, 200]), 84 * 84)

    def test_huge_bbox_crop_is_structural_not_clamped(self):
        # the normal subject's front camera (R=8.5) aimed at a 100-wide bbox:
        # the projected box runs off the frame -> STRUCTURAL, never clamped
        normal = {"cell": [0, -60, 9], "bbox": [1.0, 1.0, 1.0]}
        cam = od.camera_for(normal, od.ANGLES[0])
        huge = {"cell": [0, -60, 9], "bbox": [100.0, 1.0, 1.0]}
        with self.assertRaises(od.StructuralError):
            od.crop_box(huge, cam)

    def test_behind_camera_is_structural(self):
        subj = {"cell": [0, -60, 9], "bbox": [1.0, 1.0, 1.0]}
        cam = od.camera_for(subj, od.ANGLES[0])
        flipped = dict(cam); flipped["yaw"] = 180.0
        with self.assertRaises(od.StructuralError):
            od.crop_box(subj, flipped)


class SubjectsValidationTest(unittest.TestCase):
    def _load(self, text):
        with tempfile.TemporaryDirectory() as td:
            p = pathlib.Path(td) / "s.tsv"; p.write_text(text)
            return od.load_subjects(str(p))

    def test_bad_lattice_rejected(self):
        with self.assertRaises(od.SubjectError):
            self._load(HEADER + f"\nbad\tblock\ttestns\t1\t2\t-48\t9\t{EXACT}\t1\t1\t1\tblock\t0\t\t\n")

    def test_duplicate_tag_rejected(self):
        row = f"dup\tblock\ttestns\t226\t1\t-48\t9\t{EXACT}\t1\t1\t1\tblock\t0\t\t\n"
        with self.assertRaises(od.SubjectError):
            self._load(HEADER + "\n" + row + row)

    def test_legit_flat_without_reason_rejected(self):
        with self.assertRaises(od.SubjectError):
            self._load(HEADER + f"\nflat\tblock\ttestns\t226\t1\t-48\t9\t{EXACT}\t1\t1\t1\tblock\t1\t\t\n")

    def test_legit_flat_with_reason_loads(self):
        got = self._load(HEADER + f"\nflat\tblock\ttestns\t226\t1\t-48\t9\t{EXACT}\t1\t1\t1\tblock\t1\tthin plaque\n")
        self.assertEqual(got[0]["legit_reason"], "thin plaque")

    def test_pilot_subjects_file_loads(self):
        got = od.load_subjects(str(HERE / "orbit-subjects.tsv"))
        self.assertEqual([s["tag"] for s in got],
                         ["supp-timber-brace", "bop-high-grass",
                          "bop-cattail-lower", "create-oak-window-pane"])
        s = got[0]
        self.assertEqual((s["ns"], s["page"], s["cell"]),
                         ("supplementaries", 226, [1, -48, 9]))
        self.assertEqual(s["gate_class"], "block")


class QuadHelperTest(unittest.TestCase):
    def test_newell_zero_and_nonzero(self):
        plane = [(0, 0, 0), (16, 0, 0), (16, 16, 0), (0, 16, 0)]
        point = [(8, 8, 8)] * 4
        self.assertFalse(od.is_zero_area(plane))
        self.assertTrue(od.is_zero_area(point))

    def test_quad_points_columns(self):
        pts = od.quad_points(quad_row([(0, 0, 0), (16, 0, 0), (16, 16, 0), (0, 16, 0)]))
        self.assertEqual(pts[1], (16.0, 0.0, 0.0))
        self.assertEqual(pts[2], (16.0, 16.0, 0.0))


class ReceiptParserTest(unittest.TestCase):
    BOOT = (
        f"[INFO] f2v gallery: page 226 cell 1,-48,9 state={EXACT} cmd=12345.0 uuid=a\n"
        f"[INFO] f2v gallery: page 226 cell 1,-48,9 state={EXACT} fullbright cmd=12346.0 uuid=b\n"
        f"[INFO] f2v gallery: page 226 cell 1,-48,9 state={EXACT} extra-mesh cmd=12347.0 uuid=c\n"
        "[INFO] f2v gallery: page 226 cell 3,-48,9 state=testns:other cmd=999.0 uuid=d\n"
        f"[WARN] f2v gallery: no pack CMD for {EXACT} — cell 1,-48,9 skipped\n"
        "[WARN] f2v gallery: no pack CMD for testns:other — cell 3,-48,9 skipped\n"
    )

    def test_cmd_census_scoped_to_subject_cell(self):
        cmds = od.parse_picked_cmds(self.BOOT, [1, -48, 9], [EXACT])
        self.assertEqual([(c["kind"], c["cmd"]) for c in cmds],
                         [("main", "12345.0"), ("fullbright", "12346.0"),
                          ("extra-mesh", "12347.0")])

    def test_no_pack_warnings_scoped(self):
        warns = od.parse_no_pack_warnings(self.BOOT, [1, -48, 9], [EXACT])
        self.assertEqual(len(warns), 1)
        self.assertIn(EXACT, warns[0])

    def test_resolved_cmd_key_float_int_equivalence(self):
        self.assertEqual(od.cmd_key("12345.0"), od.cmd_key("12345"))
        with tempfile.TemporaryDirectory() as td:
            p = pathlib.Path(td) / "r.tsv"
            p.write_text(f"# resolved\n{EXACT}#qabc\t12345.0\tc-imagine:gallery/g1\t0\t0\tfalse\n")
            got = od.parse_resolved(str(p))
        self.assertEqual(got["12345"][0]["modelRef"], "c-imagine:gallery/g1")


class CliJoinTest(unittest.TestCase):
    def test_green_px_false_and_missing_structural(self):
        with tempfile.TemporaryDirectory() as td:
            root = pathlib.Path(td)
            build_synthetic(root)
            out = root / "orbit-selftest.json"
            r = run_cli(root, out)
            self.assertEqual(r.returncode, 0, r.stderr + r.stdout)
            rep = json.loads(out.read_text())
            self.assertEqual(rep["verdict"], "ORBIT-GREEN")
            self.assertEqual(rep["red_angles"], [])
            self.assertEqual(len(rep["angles"]), 6)
            self.assertTrue({"subject", "target", "radius", "angles", "receipts",
                             "verdict", "red_angles"} <= set(rep))
            self.assertTrue(all(a["verdict"] == "GREEN" for a in rep["angles"]))
            self.assertTrue(all(v["pass"] for v in rep["receipts"].values()))
            # px ref -> ORBIT-FALSE rc2 (measured data, never green at ae 0)
            build_synthetic(root, ref="c-imagine:gallery/px7")
            r = run_cli(root, out)
            self.assertEqual(r.returncode, 2, r.stderr + r.stdout)
            rep = json.loads(out.read_text())
            self.assertEqual(rep["verdict"], "ORBIT-FALSE")
            self.assertIn("anti_px", rep["false_receipts"])
            # missing shot -> ORBIT-STRUCTURAL rc3 naming the angle
            build_synthetic(root)
            (root / "truth" / "orbit-selftest-front.png").unlink()
            r = run_cli(root, out)
            self.assertEqual(r.returncode, 3, r.stderr + r.stdout)
            rep = json.loads(out.read_text())
            self.assertEqual(rep["verdict"], "ORBIT-STRUCTURAL")
            self.assertIn("front", rep["structural_angles"])


class WorkflowContractsTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.text = (HERE.parents[1] / ".github/workflows/gallery.yml").read_text()
        cls.logical = cls.text.replace("\\\n", " ").splitlines()

    def _segment(self, start, end):
        return self.text[self.text.index(start):self.text.index(end)]

    def test_tshard_key_hashes_orbit_files(self):
        lines = [ln for ln in self.logical if "gallery-truth-shard-v1-" in ln]
        self.assertTrue(any("orbit-diff.py" in ln and "orbit-subjects.tsv" in ln
                            for ln in lines), "tshard key must hash both orbit files")

    def test_truth_orbit_step_contract(self):
        seg = self._segment("- name: orbit truth", "- name: entity walk")
        self.assertIn("steps.tshard.outputs.cache-hit != 'true'", seg)
        self.assertIn("orbit-diff.py cameras", seg)
        self.assertIn("cimscene gallery isopage $S_NS $S_PAGE", seg)
        self.assertIn("minecraft:air", seg)
        self.assertIn("tp cimviewer $TPX $TPY $TPZ $YAW $PITCH", seg)

    def test_ours_orbit_step_contract(self):
        seg = self._segment("- name: orbit replay", "- name: night + torch")
        self.assertIn("galleryisopage $S_NS $S_PAGE", seg)
        self.assertIn("one-cell", seg)
        self.assertIn("PAGE-LANE", seg)
        self.assertIn("tp cimviewer $TPX $TPY $TPZ $YAW $PITCH", seg)

    def test_no_hardcoded_tp_in_orbit_steps(self):
        for seg in (self._segment("- name: orbit truth", "- name: entity walk"),
                    self._segment("- name: orbit replay", "- name: night + torch")):
            self.assertNotIn("tp cimviewer 0.5", seg)
            self.assertIsNone(__import__("re").search(r"tp cimviewer [-\d]", seg))

    def test_join_calls_are_pjoin_0_or_2_never_1(self):
        calls = [ln.strip() for ln in self.logical if "orbit-diff.py join" in ln]
        self.assertGreaterEqual(len(calls), 1)
        for call in calls:
            self.assertTrue(call.startswith(("pjoin 0 ", "pjoin 2 ")), call)
            self.assertIn("gallery-report/orbit-", call)
            self.assertNotIn("gallery-report/join-", call)
        seg = self._segment("- name: orbit join", "- name: shard gate JSON")
        self.assertIn("pjoin_wait", seg)

    def test_orbit_json_invisible_to_flip_report(self):
        self.assertFalse(fnmatch.fnmatch("orbit-supp-timber-brace.json", "[j]oin-*.json"))
        with tempfile.TemporaryDirectory() as td:
            root = pathlib.Path(td)
            (root / "orbit-supp-timber-brace.json").write_text(
                json.dumps({"verdict": "ORBIT-RED", "angles": [], "receipts": {}}))
            out = root / "table.json"
            subprocess.run([sys.executable, str(HERE / "flip-report.py"),
                            "--json", str(out), str(root)],
                           check=True, capture_output=True, text=True)
            self.assertEqual(json.loads(out.read_text()), [])


if __name__ == "__main__":
    unittest.main()
