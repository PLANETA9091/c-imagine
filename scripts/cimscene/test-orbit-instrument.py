#!/usr/bin/env python3
"""15-e58 leg (b) — the orbit instrument's own contract.

Pins the orbit acceptance instrument's geometry and law:
  - the anchor projection reproduces gallery-diff.crop_cell byte-exactly
    (the standing join keeps reading the anchor shot identically);
  - the orbit construction's exact laws: every angle's camera sits at
    depth DIST from the wall pivot and projects the pivot to the frame
    center (the orbit rotates the SAME geometry, never re-invents it);
  - the per-angle read end to end on synthetic frames: an honest 3D model
    (drawn at every angle's own crop) joins orbit-green; a flat fake that
    is green at the anchor but absent at yaw+35 is CAUGHT (the fixed-camera
    green is not sufficient — the owner directive's own law);
  - the honest exclusions: a grazing-angle cell projects off-frame at the
    wide yaw and is named excluded with coverage_complete False, never
    silently dropped.
15-e63 leg (a) readiness — THE JUDGE PER FAMILY:
  - the family law: the state's ns:block prefix, the property list
    stripped — the measured spelling only, never a contains() guess;
  - the per-family verdict: a family whose every measured cell is
    orbit-green with complete coverage rides "named-win" (the scope
    extends), a family with some green rides "partial", a family with
    none rides "red" — a broken cell isolates to ITS family only;
  - the backward-compat law: a manifest without the state column rides
    no family grouping and leaves the unified acceptance unchanged.
"""
import importlib.util
import json
import math
import pathlib
import sys
import tempfile
import unittest

import numpy as np
from PIL import Image

sys.dont_write_bytecode = True
HERE = pathlib.Path(__file__).parent
_spec = importlib.util.spec_from_file_location("gallery_diff", HERE / "gallery-diff.py")
gd = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(gd)
_spec2 = importlib.util.spec_from_file_location("orbit_join", HERE / "orbit-join.py")
oj = importlib.util.module_from_spec(_spec2)
_spec2.loader.exec_module(oj)
_spec3 = importlib.util.spec_from_file_location("orbit_walk", HERE / "orbit-walk.py")
ow = importlib.util.module_from_spec(_spec3)
_spec3.loader.exec_module(ow)

W, H = gd.W, gd.H


def write_frame(path, arr):
    Image.fromarray(arr.astype(np.uint8)).save(path)


def paint_cell(arr, box, value=200):
    """A distinctive rectangle in the crop's middle half (the honest model's pixels)."""
    x0, y0, x1, y1 = box
    mx0, my0 = x0 + (x1 - x0) // 4, y0 + (y1 - y0) // 4
    mx1, my1 = x1 - (x1 - x0) // 4, y1 - (y1 - y0) // 4
    if mx1 <= mx0 or my1 <= my0:
        return
    arr[my0:my1, mx0:mx1] = value


class GeometryTest(unittest.TestCase):
    MANIFEST_ROW = {"wall": "1", "col": "2", "row": "3",
                    "x": str(gd.GALLERY_X0 + 2), "y": str(gd.GALLERY_Y0 + 3), "z": "5"}
    CENTER = (gd.GALLERY_X0 + 2 + 0.5, gd.GALLERY_Y0 + 3 + 0.5, 5.5)

    def test_anchor_reproduces_crop_cell(self):
        cam = oj.anchor_camera_for([self.MANIFEST_ROW])
        im = np.arange(H * W * 3, dtype=np.int64).reshape(H, W, 3) % 251
        mine = oj.crop_at(im, cam, 0.0, 0.0, self.CENTER)
        standing, box = gd.crop_cell(im, 2, 3)
        np.testing.assert_array_equal(mine, standing)

    def test_orbit_depth_and_pivot_laws(self):
        center = (0.5, -58.38, 5.5)
        for name, yaw, pitch in ow.ORBIT_SET:
            cam = ow.camera_position(center, yaw, pitch)
            f, r, u = oj.camera_basis(yaw, pitch)
            px, py, pz = center[0] - cam[0], center[1] - cam[1], center[2] - cam[2]
            depth = px * f[0] + py * f[1] + pz * f[2]
            self.assertAlmostEqual(depth, gd.DIST, places=6, msg=name)
            sx = W / 2.0 - gd.F * (px * r[0] + py * r[1] + pz * r[2]) / depth
            sy = H / 2.0 - gd.F * (px * u[0] + py * u[1] + pz * u[2]) / depth
            self.assertAlmostEqual(sx, W / 2.0, places=6, msg=name)
            self.assertAlmostEqual(sy, H / 2.0, places=6, msg=name)
        # the anchor's teleported position is the standing join camera
        cam0 = ow.camera_position(center, 0.0, 0.0)
        self.assertAlmostEqual(cam0[0], gd.CAM_X, places=6)
        self.assertAlmostEqual(cam0[1], gd.EYE_Y, places=6)
        self.assertAlmostEqual(cam0[2], 5.5 - gd.DIST, places=6)

    def test_basis_axes(self):
        f, r, u = oj.camera_basis(0.0, 0.0)
        self.assertAlmostEqual(f[2], 1.0, places=9)   # south
        self.assertAlmostEqual(r[0], 1.0, places=9)   # east on right-basis (14-t: sx sign flips it)
        self.assertAlmostEqual(u[1], 1.0, places=9)   # up


class JoinEndToEndTest(unittest.TestCase):
    COLS, ROWS = 4, 2
    WALL_Z = 5

    def _manifest(self, root):
        lines = ["wall\tcol\trow\tx\ty\tz"]
        for c in range(self.COLS):
            for r in range(self.ROWS):
                lines.append(f"1\t{c}\t{r}\t{gd.GALLERY_X0 + c}\t{gd.GALLERY_Y0 + r}\t{self.WALL_Z}")
        p = root / "gallery.tsv"
        p.write_text("\n".join(lines) + "\n", encoding="utf-8")
        return p

    def _frames(self, root, stack, broken_at_wide_yaw=False):
        """Truth or ours frames: every cell painted at EVERY angle's own crop."""
        angles = ow.ORBIT_SET
        center = (gd.CAM_X, gd.EYE_Y, self.WALL_Z + 0.5)
        orbit_lines = ["wall\tangle\tyaw\tpitch\tdist\tx\ty\tz\tfile"]
        for name, yaw, pitch in angles:
            cam = ow.camera_position(center, yaw, pitch)
            fname = f"wall_1{'__' + name if name != 'a0' else ''}.png"
            for side, droot in stack.items():
                arr = np.zeros((H, W, 3), dtype=np.int64)
                for c in range(self.COLS):
                    for r in range(self.ROWS):
                        cell = (gd.GALLERY_X0 + c + 0.5, gd.GALLERY_Y0 + r + 0.5,
                                self.WALL_Z + 0.5)
                        crop = oj.crop_at(arr, cam, yaw, pitch, cell)
                        if crop is None:
                            continue
                        if side == "ours" and broken_at_wide_yaw and name == "yaw+35":
                            continue  # the flat fake: absent at the wide angle
                        x0, y0, x1, y1 = None, None, None, None
                        sx, sy, depth = oj.project(cam, yaw, pitch, cell)
                        half = (gd.F / depth) * oj.SPILL_HALF
                        x0, y0, x1, y1 = int(sx - half), int(sy - half), int(sx + half), int(sy + half)
                        paint_cell(arr, (x0, y0, x1, y1),
                                   value=200 if side == "truth" else 200)
                write_frame(droot / fname, arr)
            orbit_lines.append(
                f"1\t{name}\t{yaw:.1f}\t{pitch:.1f}\t{gd.DIST:.2f}"
                f"\t{cam[0]:.3f}\t{cam[1]:.3f}\t{cam[2]:.3f}\t{fname}")
        (stack["truth"].parent if False else root / "orbit.tsv").write_text(
            "\n".join(orbit_lines) + "\n", encoding="utf-8")

    def test_honest_model_green_and_flat_fake_caught(self):
        import shutil
        with tempfile.TemporaryDirectory() as td:
            root = pathlib.Path(td)
            manifest = self._manifest(root)
            truth_d = root / "truth"
            ours_d = root / "ours"
            truth_d.mkdir()
            ours_d.mkdir()
            self._frames(root, {"truth": truth_d, "ours": ours_d})
            # (a) the honest model: identical frames -> orbit-green everywhere
            shutil.copyfile(root / "orbit.tsv", truth_d / "orbit.tsv")
            shutil.copyfile(root / "orbit.tsv", ours_d / "orbit.tsv")
            rep = oj.join(str(truth_d), str(ours_d), str(manifest), 60000)
            acc = rep["orbit_acceptance"]
            self.assertEqual(acc["cells"], self.COLS * self.ROWS)
            self.assertEqual(acc["orbit_green_cells"], self.COLS * self.ROWS)
            for wall in rep["walls"]:
                for rec in wall["cells"].values():
                    self.assertTrue(rec["orbit_green"])
                    self.assertTrue(rec["coverage_complete"])
            # (b) the flat fake: green at the anchor, absent at yaw+35
            ours2 = root / "ours_fake"
            ours2.mkdir()
            self._frames(root, {"truth": truth_d, "ours": ours2},
                         broken_at_wide_yaw=True)
            shutil.copyfile(root / "orbit.tsv", ours2 / "orbit.tsv")
            rep2 = oj.join(str(truth_d), str(ours2), str(manifest), 60000)
            acc2 = rep2["orbit_acceptance"]
            self.assertLess(acc2["orbit_green_cells"], acc2["cells"])
            caught = 0
            for wall in rep2["walls"]:
                for rec in wall["cells"].values():
                    anchor = rec["angles"]["a0"]
                    if "excluded" not in anchor and anchor["v"] <= 60000 \
                            and not rec["orbit_green"]:
                        caught += 1
            self.assertGreater(caught, 0,
                               "the fixed-camera-green flat fake must be caught")

    def test_grazing_cell_excluded_honestly(self):
        # a tall wall (2 cols x 10 rows): the top rows graze at pitch+20
        # (the camera raised, looking down) and are named excluded with
        # coverage_complete False — never dropped
        with tempfile.TemporaryDirectory() as td:
            root = pathlib.Path(td)
            lines = ["wall\tcol\trow\tx\ty\tz"]
            for c in range(2):
                for r in range(10):
                    lines.append(f"1\t{c}\t{r}\t{gd.GALLERY_X0 + c}\t{gd.GALLERY_Y0 + r}\t{self.WALL_Z}")
            manifest = root / "gallery.tsv"
            manifest.write_text("\n".join(lines) + "\n", encoding="utf-8")
            center = (gd.CAM_X, gd.EYE_Y, self.WALL_Z + 0.5)
            truth_d = root / "truth"
            ours_d = root / "ours"
            truth_d.mkdir()
            ours_d.mkdir()
            # ONE angle only (pitch+20): both stacks identical black frames
            yaw, pitch = 0.0, 20.0
            cam = ow.camera_position(center, yaw, pitch)
            for d in (truth_d, ours_d):
                write_frame(d / "wall_1__pitch+20.png", np.zeros((H, W, 3)))
                with open(d / "orbit.tsv", "w", encoding="utf-8") as f:
                    f.write("wall\tangle\tyaw\tpitch\tdist\tx\ty\tz\tfile\n")
                    f.write(f"1\tpitch+20\t{yaw:.1f}\t{pitch:.1f}\t{gd.DIST:.2f}"
                            f"\t{cam[0]:.3f}\t{cam[1]:.3f}\t{cam[2]:.3f}"
                            f"\twall_1__pitch+20.png\n")
            rep = oj.join(str(truth_d), str(ours_d), str(manifest), 60000)
            excluded = 0
            for wall in rep["walls"]:
                for rec in wall["cells"].values():
                    has_exc = any("excluded" in v for v in rec["angles"].values())
                    if has_exc:
                        excluded += 1
                        self.assertFalse(rec["coverage_complete"])
            self.assertGreater(excluded, 0,
                               "the grazing top rows must be named excluded")

    def test_page_schema_end_to_end(self):
        """15-e92 THE PAGE-MANIFEST SCHEMA: the shard manifests the wall walk
        writes today (cell/x/y/z/state/dyn/light, one page = one wall, the
        wall id derived from the gallery-<ns>-p<page>.tsv stem). The same
        honest-model green + flat-fake-caught laws, and the family grouping
        riding the state column — the wiring the orbit leg lands rides THIS
        schema."""
        with tempfile.TemporaryDirectory() as td:
            root = pathlib.Path(td)
            manifest = root / "gallery-supplementaries-p14.tsv"
            lines = ["cell\tx\ty\tz\tstate\tdyn\tlight"]
            for c in range(self.COLS):
                for r in range(self.ROWS):
                    state = "supplementaries:bellows[facing=north]" \
                        if (c, r) == (0, 0) else "minecraft:stone"
                    lines.append(f"cell\t{gd.GALLERY_X0 + c}\t{gd.GALLERY_Y0 + r}"
                                 f"\t{self.WALL_Z}\t{state}\t0\t0")
            manifest.write_text("\n".join(lines) + "\n", encoding="utf-8")
            W_ID = "supplementaries-p14"
            truth_d = root / "truth"
            center = (gd.CAM_X, gd.EYE_Y, self.WALL_Z + 0.5)

            def page_frames(ours_d, broken_at_wide_yaw=False):
                orbit_lines = ["wall\tangle\tyaw\tpitch\tdist\tx\ty\tz\tfile"]
                for name, yaw, pitch in ow.ORBIT_SET:
                    cam = ow.camera_position(center, yaw, pitch)
                    fname = f"wall_{W_ID}.png" if name == "a0" else f"wall_{W_ID}__{name}.png"
                    for side, droot in {"truth": truth_d, "ours": ours_d}.items():
                        arr = np.zeros((H, W, 3), dtype=np.int64)
                        for c in range(self.COLS):
                            for r in range(self.ROWS):
                                cell = (gd.GALLERY_X0 + c + 0.5, gd.GALLERY_Y0 + r + 0.5,
                                        self.WALL_Z + 0.5)
                                if oj.crop_at(arr, cam, yaw, pitch, cell) is None:
                                    continue
                                if side == "ours" and broken_at_wide_yaw and name == "yaw+35":
                                    continue  # the flat fake: absent at the wide angle
                                sx, sy, depth = oj.project(cam, yaw, pitch, cell)
                                half = (gd.F / depth) * oj.SPILL_HALF
                                paint_cell(arr, (int(sx - half), int(sy - half),
                                                 int(sx + half), int(sy + half)), value=200)
                        write_frame(droot / fname, arr)
                    orbit_lines.append(
                        f"{W_ID}\t{name}\t{yaw:.1f}\t{pitch:.1f}\t{gd.DIST:.2f}"
                        f"\t{cam[0]:.3f}\t{cam[1]:.3f}\t{cam[2]:.3f}\t{fname}")
                for d in (truth_d, ours_d):
                    (d / "orbit.tsv").write_text("\n".join(orbit_lines) + "\n", encoding="utf-8")

            truth_d.mkdir()
            ours_d = root / "ours"
            ours_d.mkdir()
            # (a) the honest model: identical frames -> orbit-green everywhere
            page_frames(ours_d)
            rep = oj.join(str(truth_d), str(ours_d), str(manifest), 60000)
            acc = rep["orbit_acceptance"]
            self.assertEqual(acc["cells"], self.COLS * self.ROWS)
            self.assertEqual(acc["orbit_green_cells"], self.COLS * self.ROWS)
            # the wall id rides the stem, not an int
            self.assertEqual(rep["walls"][0]["wall"], W_ID)
            # the state column's family grouping rides the same join
            fams = rep["per_family"]["families"]
            self.assertIn("supplementaries:bellows", fams)
            self.assertIn("minecraft:stone", fams)
            # (b) the flat fake: green at the anchor, absent at yaw+35
            ours2 = root / "ours_fake"
            ours2.mkdir()
            page_frames(ours2, broken_at_wide_yaw=True)
            rep2 = oj.join(str(truth_d), str(ours2), str(manifest), 60000)
            acc2 = rep2["orbit_acceptance"]
            self.assertLess(acc2["orbit_green_cells"], acc2["cells"])
            caught = 0
            for wall in rep2["walls"]:
                for rec in wall["cells"].values():
                    anchor = rec["angles"]["a0"]
                    if "excluded" not in anchor and anchor["v"] <= 60000 \
                            and not rec["orbit_green"]:
                        caught += 1
            self.assertGreater(caught, 0,
                               "the fixed-camera-green flat fake must be caught")


class JudgePerFamilyTest(unittest.TestCase):
    """15-e63 leg (a) readiness — the judge per family's own contract."""

    COLS, ROWS = 2, 2
    WALL_Z = 5

    def test_family_of_law(self):
        # the measured-spelling law: the compound state strips to ns:block
        self.assertEqual(oj.family_of(
            "create:train_door[facing=north,half=upper,hinge=left,open=true,powered=false,visible=true]"),
            "create:train_door")
        self.assertEqual(oj.family_of("mekanism:digital_miner"),
                         "mekanism:digital_miner")
        # the bare item spelling joins its own family
        self.assertEqual(oj.family_of("create:train_door"), "create:train_door")
        # never a contains() guess: a namesake block rides ITS OWN family
        self.assertEqual(oj.family_of("supplementaries:barnacles[down=true]"),
                         "supplementaries:barnacles")
        # the missing/empty/degenerate spellings ride no family
        self.assertIsNone(oj.family_of(""))
        self.assertIsNone(oj.family_of(None))
        self.assertIsNone(oj.family_of("no-namespace"))
        self.assertIsNone(oj.family_of("ns:"))

    def _manifest_with_states(self, root):
        lines = ["wall\tcol\trow\tx\ty\tz\tns\tid\tstate\tcarrier"]
        for c in range(self.COLS):
            for r in range(self.ROWS):
                state = "test:leader_block[open=true]" if r == 0 else "test:other_block"
                lines.append(f"1\t{c}\t{r}\t{gd.GALLERY_X0 + c}"
                             f"\t{gd.GALLERY_Y0 + r}\t{self.WALL_Z}"
                             f"\ttest\tblock\t{state}\t-")
        p = root / "gallery.tsv"
        p.write_text("\n".join(lines) + "\n", encoding="utf-8")
        return p

    def _manifest_without_states(self, root):
        lines = ["wall\tcol\trow\tx\ty\tz"]
        for c in range(self.COLS):
            for r in range(self.ROWS):
                lines.append(f"1\t{c}\t{r}\t{gd.GALLERY_X0 + c}"
                             f"\t{gd.GALLERY_Y0 + r}\t{self.WALL_Z}")
        p = root / "gallery.tsv"
        p.write_text("\n".join(lines) + "\n", encoding="utf-8")
        return p

    def _frames(self, root, stack, broken_cell=None):
        """Frames: every cell painted at EVERY angle's own crop; the flat
        fake skips ONE named (col,row) at the wide yaw only."""
        angles = ow.ORBIT_SET
        center = (gd.CAM_X, gd.EYE_Y, self.WALL_Z + 0.5)
        orbit_lines = ["wall\tangle\tyaw\tpitch\tdist\tx\ty\tz\tfile"]
        for name, yaw, pitch in angles:
            cam = ow.camera_position(center, yaw, pitch)
            fname = f"wall_1{'__' + name if name != 'a0' else ''}.png"
            for side, droot in stack.items():
                arr = np.zeros((H, W, 3), dtype=np.int64)
                for c in range(self.COLS):
                    for r in range(self.ROWS):
                        if (side == "ours" and name == "yaw+35"
                                and broken_cell == (c, r)):
                            continue
                        cell = (gd.GALLERY_X0 + c + 0.5,
                                gd.GALLERY_Y0 + r + 0.5, self.WALL_Z + 0.5)
                        sx, sy, depth = oj.project(cam, yaw, pitch, cell)
                        half = (gd.F / depth) * oj.SPILL_HALF
                        paint_cell(arr, (int(sx - half), int(sy - half),
                                         int(sx + half), int(sy + half)))
                write_frame(droot / fname, arr)
            orbit_lines.append(
                f"1\t{name}\t{yaw:.1f}\t{pitch:.1f}\t{gd.DIST:.2f}"
                f"\t{cam[0]:.3f}\t{cam[1]:.3f}\t{cam[2]:.3f}\t{fname}")
        (root / "orbit.tsv").write_text(
            "\n".join(orbit_lines) + "\n", encoding="utf-8")

    def test_named_win_isolates_to_its_family(self):
        import shutil
        with tempfile.TemporaryDirectory() as td:
            root = pathlib.Path(td)
            manifest = self._manifest_with_states(root)
            truth_d = root / "truth"
            ours_d = root / "ours"
            truth_d.mkdir()
            ours_d.mkdir()
            self._frames(root, {"truth": truth_d, "ours": ours_d})
            # (a) the honest model: BOTH families ride named-win
            shutil.copyfile(root / "orbit.tsv", truth_d / "orbit.tsv")
            shutil.copyfile(root / "orbit.tsv", ours_d / "orbit.tsv")
            rep = oj.join(str(truth_d), str(ours_d), str(manifest), 60000)
            fams = rep["per_family"]["families"]
            self.assertEqual(set(fams), {"test:leader_block", "test:other_block"})
            for fam, pf in fams.items():
                self.assertEqual(pf["verdict"], "named-win", fam)
                self.assertEqual(pf["cells"], 2, fam)
                self.assertEqual(pf["coverage_complete"], 2, fam)
                self.assertEqual(pf["excluded_angles"], 0, fam)
            # (b) the flat fake broken on ONE leader_block cell: the
            # named-win isolates to the OTHER family only
            ours2 = root / "ours_fake"
            ours2.mkdir()
            self._frames(root, {"truth": truth_d, "ours": ours2},
                         broken_cell=(0, 0))
            shutil.copyfile(root / "orbit.tsv", ours2 / "orbit.tsv")
            rep2 = oj.join(str(truth_d), str(ours2), str(manifest), 60000)
            fams2 = rep2["per_family"]["families"]
            self.assertEqual(fams2["test:leader_block"]["verdict"], "partial")
            self.assertEqual(fams2["test:leader_block"]["orbit_green"], 1)
            self.assertEqual(fams2["test:leader_block"]["cells"], 2)
            self.assertEqual(fams2["test:other_block"]["verdict"], "named-win")
            # the unified acceptance still catches the fake (the e58 law)
            self.assertLess(rep2["orbit_acceptance"]["orbit_green_cells"],
                            rep2["orbit_acceptance"]["cells"])

    def test_manifest_without_states_rides_no_family(self):
        import shutil
        with tempfile.TemporaryDirectory() as td:
            root = pathlib.Path(td)
            manifest = self._manifest_without_states(root)
            truth_d = root / "truth"
            ours_d = root / "ours"
            truth_d.mkdir()
            ours_d.mkdir()
            self._frames(root, {"truth": truth_d, "ours": ours_d})
            shutil.copyfile(root / "orbit.tsv", truth_d / "orbit.tsv")
            shutil.copyfile(root / "orbit.tsv", ours_d / "orbit.tsv")
            rep = oj.join(str(truth_d), str(ours_d), str(manifest), 60000)
            # no family grouping, the unified acceptance unchanged
            self.assertEqual(rep["per_family"]["families"], {})
            acc = rep["orbit_acceptance"]
            self.assertEqual(acc["cells"], self.COLS * self.ROWS)
            self.assertEqual(acc["orbit_green_cells"], self.COLS * self.ROWS)
            for wall in rep["walls"]:
                for rec in wall["cells"].values():
                    self.assertIsNone(rec["family"])
                    self.assertTrue(rec["orbit_green"])


if __name__ == "__main__":
    unittest.main(verbosity=2)
