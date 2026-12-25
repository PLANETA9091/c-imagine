#!/usr/bin/env python3
"""Verdict classes and CLI gating, including a deterministic image comparison."""
import importlib.util
import contextlib
import io
import json
import pathlib
import sys
import tempfile
import unittest
from unittest.mock import patch

import numpy as np
from PIL import Image

sys.dont_write_bytecode = True
_spec = importlib.util.spec_from_file_location(
    "gallery_diff", pathlib.Path(__file__).with_name("gallery-diff.py"))
gd = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(gd)


def verdict(over=True, dyn=False, gated=False, air=False, animated=False, spill=False):
    return gd.classify(over, dyn, gated, air, animated, spill)


class Classify(unittest.TestCase):
    def test_under_the_gate_is_green_whatever_the_flags(self):
        self.assertEqual(verdict(over=False, dyn=True, spill=True), "GREEN")

    def test_ungated_dyn_is_excused(self):
        self.assertEqual(verdict(dyn=True), "DYNAMIC")

    def test_gated_dyn_is_red(self):
        self.assertEqual(verdict(dyn=True, gated=True), "RED")

    def test_a_dyn_neighbour_cannot_excuse_a_gated_dyn_cell(self):
        self.assertEqual(verdict(dyn=True, gated=True, spill=True), "RED")

    def test_a_static_cell_keeps_its_spill_excuse(self):
        self.assertEqual(verdict(spill=True), "SPILL")

    def test_static_red_stays_red(self):
        self.assertEqual(verdict(), "RED")

    def test_air_and_animation_keep_their_classes(self):
        self.assertEqual(verdict(air=True), "AIR")
        self.assertEqual(verdict(dyn=True, gated=True, animated=True), "ANIMATED")


class AnimFloor(unittest.TestCase):
    """14-dw: the sub-gate animation floor (the lit-candle particle class,
    run 43299753683's measured separation: static 44, particle 2887..42939)."""

    GATE = 60000
    FLOOR = 1000

    def test_the_measured_particle_rows_demote(self):
        # the truth's flame+smoke cloud varies; ours is static (sa_o=0)
        self.assertTrue(gd.animated_class(34489, 0, self.GATE, self.FLOOR))
        self.assertTrue(gd.animated_class(42939, 0, self.GATE, self.FLOOR))
        self.assertTrue(gd.animated_class(2887, 0, self.GATE, self.FLOOR))

    def test_the_static_light_rows_stay_red(self):
        # the 14-dv2 light-calibration class: the truth's own frames agree
        self.assertFalse(gd.animated_class(44, 0, self.GATE, self.FLOOR))
        self.assertFalse(gd.animated_class(12, 3, self.GATE, self.FLOOR))

    def test_the_floor_boundary_is_exact(self):
        self.assertFalse(gd.animated_class(self.FLOOR, 0, self.GATE, self.FLOOR))
        self.assertTrue(gd.animated_class(self.FLOOR + 1, 0, self.GATE, self.FLOOR))
        # ours at the floor disqualifies: ours carries its own animation channel
        self.assertFalse(gd.animated_class(self.FLOOR + 1, self.FLOOR + 1,
                                           self.GATE, self.FLOOR))

    def test_both_legs_varying_sub_gate_stays_red(self):
        self.assertFalse(gd.animated_class(5000, 4000, self.GATE, self.FLOOR))

    def test_the_gate_laws_unchanged(self):
        # the 14-aj gate-shaped rules still hold verbatim
        self.assertTrue(gd.animated_class(self.GATE + 1, 0, self.GATE, self.FLOOR))
        self.assertTrue(gd.animated_class(0, self.GATE + 1, self.GATE, self.FLOOR))
        self.assertFalse(gd.animated_class(None, None, self.GATE, self.FLOOR))
        # no ours self frame: the truth's variance above the floor decides
        self.assertTrue(gd.animated_class(5000, None, self.GATE, self.FLOOR))
        self.assertFalse(gd.animated_class(500, None, self.GATE, self.FLOOR))


class CommandLine(unittest.TestCase):
    def test_gate_hard_workflow_calls_opt_into_dynamic_gating(self):
        workflow = pathlib.Path(__file__).resolve().parents[2] / ".github/workflows/gallery.yml"
        logical_lines = workflow.read_text().replace("\\\n", " ").splitlines()
        # An audited pixel channel is one whose verdict the shard cannot miss:
        # a legacy hard-gate call (`|| GATE=1` / `pjoin 1 ...`) or, since the
        # 15-e32 green walk law, a MEASURE-mode pool call (`pjoin 2 ...`) —
        # rc=2 receipts and counts the measured red mass as data, a dead diff
        # (rc=1/3) still reds the shard. `pjoin 0` stays diagnostic.
        calls = [line for line in logical_lines
                 if "python3 scripts/cimscene/gallery-diff.py" in line
                 and ("|| GATE=1" in line
                      or line.lstrip().startswith(("pjoin 1 ", "pjoin 2 ")))]
        self.assertGreaterEqual(len(calls), 6, "all hard pixel channels must be audited")
        for call in calls:
            with self.subTest(command=call.strip()):
                self.assertIn("--gate-dyn", call,
                              "audited channel must not silently defer modded dynamic rows")

    def test_dynamic_flag_controls_real_manifest_comparison(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = pathlib.Path(temporary)
            random = np.random.default_rng(19)
            truth = random.integers(0, 256, (gd.H, gd.W, 3), dtype=np.uint8)
            ours = truth.copy()
            _, (x0, y0, x1, y1) = gd.crop_cell(truth, 0, 0)
            ours[y0:y1, x0:x1] = random.integers(
                0, 256, (y1 - y0, x1 - x0, 3), dtype=np.uint8)
            Image.fromarray(truth).save(root / "truth.png")
            Image.fromarray(ours).save(root / "ours.png")
            for namespace, flags, expected, status in (
                ("create", [], "DYNAMIC", 0),
                ("create", ["--gate-dyn"], "RED", 2),
                ("minecraft", [], "RED", 2),
                ("minecraft", ["--gate-dyn"], "RED", 2),
            ):
                with self.subTest(namespace=namespace, flags=flags):
                    manifest = root / "gallery-test-p0.tsv"
                    manifest.write_text("cell\tx\ty\tz\tstate\tdyn\tnote\n"
                                        f"cell\t-5\t-60\t9\t{namespace}:test\t1\tok\n")
                    arguments = ["gallery-diff.py", "--truth", str(root / "truth.png"),
                                 "--ours", str(root / "ours.png"), "--manifest", str(manifest),
                                 "--out", str(root / "report.json"), *flags]
                    with patch.object(sys, "argv", arguments), contextlib.redirect_stdout(io.StringIO()):
                        result = gd.main()
                    report = json.loads((root / "report.json").read_text())
                    self.assertEqual(report["rows"][0]["verdict"], expected)
                    self.assertEqual(result, status)


class DissolvedRace(unittest.TestCase):
    """14-dr: a truth CELL the replay's own input names dissolved is the walk's
    self-removal race — RED demotes to DISSOLVED-RACE, never gates."""

    @staticmethod
    def _pair(root):
        random = np.random.default_rng(23)
        truth = random.integers(0, 256, (gd.H, gd.W, 3), dtype=np.uint8)
        ours = truth.copy()
        _, (x0, y0, x1, y1) = gd.crop_cell(truth, 0, 0)
        ours[y0:y1, x0:x1] = random.integers(0, 256, (y1 - y0, x1 - x0, 3), dtype=np.uint8)
        Image.fromarray(truth).save(root / "truth.png")
        Image.fromarray(ours).save(root / "ours.png")

    def test_a_dissolved_replay_position_demotes_and_never_gates(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = pathlib.Path(temporary)
            self._pair(root)
            manifest = root / "gallery-test-p0.tsv"
            manifest.write_text("cell\tx\ty\tz\tstate\tdyn\tlight\n"
                                "cell\t-5\t-60\t9\tfarmersdelight:rope\t0\t0\n")
            replay = root / "scenes"
            replay.mkdir()
            (replay / "gallery-test-p0.tsv").write_text(
                "cell\tx\ty\tz\tstate\tdyn\tlight\n"
                "skip\t-5\t-60\t9\tfarmersdelight:rope_tomatoes\t0\tdissolved\n")
            arguments = ["gallery-diff.py", "--truth", str(root / "truth.png"),
                         "--ours", str(root / "ours.png"), "--manifest", str(manifest),
                         "--replay-manifests", str(replay), "--gate", "100",
                         "--out", str(root / "report.json")]
            with patch.object(sys, "argv", arguments), contextlib.redirect_stdout(io.StringIO()):
                result = gd.main()
            report = json.loads((root / "report.json").read_text())
            self.assertEqual(report["rows"][0]["verdict"], "DISSOLVED-RACE")
            self.assertEqual(report["verdict"], "GREEN")
            self.assertEqual(report["dissolved_race"], 1)
            self.assertEqual(result, 0)

    def test_a_non_dissolved_position_stays_red(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = pathlib.Path(temporary)
            self._pair(root)
            manifest = root / "gallery-test-p0.tsv"
            manifest.write_text("cell\tx\ty\tz\tstate\tdyn\tlight\n"
                                "cell\t-5\t-60\t9\tfarmersdelight:rope\t0\t0\n")
            replay = root / "scenes"
            replay.mkdir()
            # the dissolved position is a DIFFERENT cell: this rope cell was
            # really replayed, its RED is fidelity and must gate
            (replay / "gallery-test-p0.tsv").write_text(
                "cell\tx\ty\tz\tstate\tdyn\tlight\n"
                "skip\t-4\t-60\t9\tsupplementaries:rope_tomatoes\t0\tdissolved\n")
            arguments = ["gallery-diff.py", "--truth", str(root / "truth.png"),
                         "--ours", str(root / "ours.png"), "--manifest", str(manifest),
                         "--replay-manifests", str(replay), "--gate", "100",
                         "--out", str(root / "report.json")]
            with patch.object(sys, "argv", arguments), contextlib.redirect_stdout(io.StringIO()):
                result = gd.main()
            report = json.loads((root / "report.json").read_text())
            self.assertEqual(report["rows"][0]["verdict"], "RED")
            self.assertEqual(report["verdict"], "RED")
            self.assertEqual(report["dissolved_race"], 0)
            self.assertEqual(result, 2)

    def test_without_the_replay_input_nothing_demotes(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = pathlib.Path(temporary)
            self._pair(root)
            manifest = root / "gallery-test-p0.tsv"
            manifest.write_text("cell\tx\ty\tz\tstate\tdyn\tlight\n"
                                "cell\t-5\t-60\t9\tfarmersdelight:rope\t0\t0\n")
            arguments = ["gallery-diff.py", "--truth", str(root / "truth.png"),
                         "--ours", str(root / "ours.png"), "--manifest", str(manifest),
                         "--gate", "100", "--out", str(root / "report.json")]
            with patch.object(sys, "argv", arguments), contextlib.redirect_stdout(io.StringIO()):
                result = gd.main()
            report = json.loads((root / "report.json").read_text())
            self.assertEqual(report["rows"][0]["verdict"], "RED")
            self.assertEqual(result, 2)


class AnimatedStates(unittest.TestCase):
    """14-dx-f: a RED row whose captured mesh samples an animated atlas sprite
    (the pack build's visual-gallery-animation.tsv) demotes to ANIMATED — the
    free-running animation-clock class. A green row stays green; a state the
    manifest does not list stays RED; a missing file is the empty law."""

    @staticmethod
    def _pair(root):
        random = np.random.default_rng(31)
        truth = random.integers(0, 256, (gd.H, gd.W, 3), dtype=np.uint8)
        ours = truth.copy()
        _, (x0, y0, x1, y1) = gd.crop_cell(truth, 0, 0)
        ours[y0:y1, x0:x1] = random.integers(0, 256, (y1 - y0, x1 - x0, 3), dtype=np.uint8)
        Image.fromarray(truth).save(root / "truth.png")
        Image.fromarray(ours).save(root / "ours.png")

    @staticmethod
    def _run(root, manifest, extra=()):
        # the real joins run --gate-dyn (the fluid/block join calls) — the
        # dyn=1 modded rows gate, so the animated-sprite law is reachable
        arguments = ["gallery-diff.py", "--truth", str(root / "truth.png"),
                     "--ours", str(root / "ours.png"), "--manifest", str(manifest),
                     "--gate-dyn", "--gate", "100", "--out", str(root / "report.json"),
                     *extra]
        with patch.object(sys, "argv", arguments), contextlib.redirect_stdout(io.StringIO()):
            gd.main()
        return json.loads((root / "report.json").read_text())

    def test_the_listed_state_demotes_and_counts_loud(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = pathlib.Path(temporary)
            self._pair(root)
            manifest = root / "gallery-test-p0.tsv"
            manifest.write_text("cell\tx\ty\tz\tstate\tdyn\tlight\n"
                                "cell\t-5\t-60\t9\tbiomesoplenty:liquid_null[level=0]\t1\t0\n")
            anim = root / "visual-gallery-animation.tsv"
            anim.write_text("state\tframes\n"
                            "biomesoplenty:liquid_null[level=0]#q7c3cb98e72f85f9d\t9\n")
            report = self._run(root, manifest, ["--animated-states", str(anim)])
            self.assertEqual(report["rows"][0]["verdict"], "ANIMATED")
            self.assertEqual(report["verdict"], "GREEN")
            self.assertEqual(report["animated"], 1)

    def test_a_state_outside_the_list_stays_red(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = pathlib.Path(temporary)
            self._pair(root)
            manifest = root / "gallery-test-p0.tsv"
            manifest.write_text("cell\tx\ty\tz\tstate\tdyn\tlight\n"
                                "cell\t-5\t-60\t9\tbiomesoplenty:liquid_null[level=0]\t1\t0\n")
            anim = root / "visual-gallery-animation.tsv"
            # a DIFFERENT state, and a single-frame row (frames=1 never demotes)
            anim.write_text("state\tframes\n"
                            "biomesoplenty:blood[level=0]\t20\n"
                            "biomesoplenty:liquid_null[level=0]#qstatic\t1\n")
            report = self._run(root, manifest, ["--animated-states", str(anim)])
            self.assertEqual(report["rows"][0]["verdict"], "RED")
            self.assertEqual(report["verdict"], "RED")

    def test_a_green_row_never_flips(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = pathlib.Path(temporary)
            random = np.random.default_rng(37)
            truth = random.integers(0, 256, (gd.H, gd.W, 3), dtype=np.uint8)
            Image.fromarray(truth).save(root / "truth.png")
            Image.fromarray(truth).save(root / "ours.png")
            manifest = root / "gallery-test-p0.tsv"
            manifest.write_text("cell\tx\ty\tz\tstate\tdyn\tlight\n"
                                "cell\t-5\t-60\t9\tbiomesoplenty:liquid_null[level=0]\t1\t0\n")
            anim = root / "visual-gallery-animation.tsv"
            anim.write_text("state\tframes\n"
                            "biomesoplenty:liquid_null[level=0]\t9\n")
            report = self._run(root, manifest, ["--animated-states", str(anim)])
            self.assertEqual(report["rows"][0]["verdict"], "GREEN")
            self.assertEqual(report["animated"], 0)

    def test_a_missing_file_is_the_empty_law(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = pathlib.Path(temporary)
            self._pair(root)
            manifest = root / "gallery-test-p0.tsv"
            manifest.write_text("cell\tx\ty\tz\tstate\tdyn\tlight\n"
                                "cell\t-5\t-60\t9\tbiomesoplenty:liquid_null[level=0]\t1\t0\n")
            report = self._run(root, manifest,
                               ["--animated-states", str(root / "absent.tsv")])
            self.assertEqual(report["rows"][0]["verdict"], "RED")


class BeAnimStates(unittest.TestCase):
    """15-e90: a RED row whose truth render is a BlockEntityRenderer animation
    (the dig's visual-gallery-beanim.tsv, the jar's own tick/BER law as the
    evidence) demotes to BE-ANIM — the free-running per-BE animation-phase
    class, the 14-dx-f law's BER analog. The evidence string rides the demoted
    row; a green row stays green; an unmatched state stays RED; a missing file
    is the empty law. MOTION PARITY STAYS THE NAMED GAP — the class names the
    mechanism, it never claims model parity."""

    @staticmethod
    def _pair(root):
        random = np.random.default_rng(90)
        truth = random.integers(0, 256, (gd.H, gd.W, 3), dtype=np.uint8)
        ours = truth.copy()
        _, (x0, y0, x1, y1) = gd.crop_cell(truth, 0, 0)
        ours[y0:y1, x0:x1] = random.integers(0, 256, (y1 - y0, x1 - x0, 3), dtype=np.uint8)
        Image.fromarray(truth).save(root / "truth.png")
        Image.fromarray(ours).save(root / "ours.png")

    @staticmethod
    def _run(root, manifest, extra=()):
        arguments = ["gallery-diff.py", "--truth", str(root / "truth.png"),
                     "--ours", str(root / "ours.png"), "--manifest", str(manifest),
                     "--gate-dyn", "--gate", "100", "--out", str(root / "report.json"),
                     *extra]
        with patch.object(sys, "argv", arguments), contextlib.redirect_stdout(io.StringIO()):
            gd.main()
        return json.loads((root / "report.json").read_text())

    def test_the_listed_state_demotes_with_evidence(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = pathlib.Path(temporary)
            self._pair(root)
            manifest = root / "gallery-test-p0.tsv"
            manifest.write_text("cell\tx\ty\tz\tstate\tdyn\tlight\n"
                                "cell\t-5\t-60\t9\tsupplementaries:bellows[facing=down,power=7]\t1\t0\n")
            tab = root / "visual-gallery-beanim.tsv"
            tab.write_text("# 15-e90 THE BE-ANIM EVIDENCE TABLE\n"
                           "state\tevidence\n"
                           "supplementaries:bellows\tBellowsBlockTile.tick: power!=0 -> height=0.0625*cos(2PI*((t-t0)/period mod 1))-0.0625\n")
            report = self._run(root, manifest, ["--beanim-states", str(tab)])
            self.assertEqual(report["rows"][0]["verdict"], "BE-ANIM")
            self.assertIn("be_evidence", report["rows"][0])
            self.assertIn("BellowsBlockTile.tick", report["rows"][0]["be_evidence"])
            self.assertEqual(report["verdict"], "GREEN")
            self.assertEqual(report["be_anim"], 1)
            self.assertEqual(report["red"], 0)

    def test_an_unmatched_state_stays_red(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = pathlib.Path(temporary)
            self._pair(root)
            manifest = root / "gallery-test-p0.tsv"
            manifest.write_text("cell\tx\ty\tz\tstate\tdyn\tlight\n"
                                "cell\t-5\t-60\t9\tsupplementaries:cage[north=false]\t1\t0\n")
            tab = root / "visual-gallery-beanim.tsv"
            tab.write_text("state\tevidence\n"
                           "supplementaries:bellows\tBellowsBlockTile.tick\n")
            report = self._run(root, manifest, ["--beanim-states", str(tab)])
            self.assertEqual(report["rows"][0]["verdict"], "RED")
            self.assertEqual(report["verdict"], "RED")
            self.assertEqual(report["be_anim"], 0)

    def test_a_green_row_never_flips(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = pathlib.Path(temporary)
            random = np.random.default_rng(91)
            truth = random.integers(0, 256, (gd.H, gd.W, 3), dtype=np.uint8)
            Image.fromarray(truth).save(root / "truth.png")
            Image.fromarray(truth).save(root / "ours.png")
            manifest = root / "gallery-test-p0.tsv"
            manifest.write_text("cell\tx\ty\tz\tstate\tdyn\tlight\n"
                                "cell\t-5\t-60\t9\tsupplementaries:bellows[facing=up,power=12]\t1\t0\n")
            tab = root / "visual-gallery-beanim.tsv"
            tab.write_text("state\tevidence\n"
                           "supplementaries:bellows\tBellowsBlockTile.tick\n")
            report = self._run(root, manifest, ["--beanim-states", str(tab)])
            self.assertEqual(report["rows"][0]["verdict"], "GREEN")
            self.assertNotIn("be_evidence", report["rows"][0])
            self.assertEqual(report["be_anim"], 0)

    def test_a_missing_file_is_the_empty_law(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = pathlib.Path(temporary)
            self._pair(root)
            manifest = root / "gallery-test-p0.tsv"
            manifest.write_text("cell\tx\ty\tz\tstate\tdyn\tlight\n"
                                "cell\t-5\t-60\t9\tsupplementaries:bellows[facing=south,power=3]\t1\t0\n")
            report = self._run(root, manifest,
                               ["--beanim-states", str(root / "absent.tsv")])
            self.assertEqual(report["rows"][0]["verdict"], "RED")


class DemoteFamilyHourGlass(unittest.TestCase):
    """14-e14: the state-synced BE-dust layer (supplementaries:hourglass — the
    light_level property is the glowstone dust's light; the real mod's tile
    auto-syncs the dust and the BE renderer draws the flowing column the
    static composite structurally cannot carry). The family demotes to
    DYNAMIC — reported, never gated, the demotion counts loud."""

    @staticmethod
    def _pair(root):
        random = np.random.default_rng(77)
        truth = random.integers(0, 256, (gd.H, gd.W, 3), dtype=np.uint8)
        ours = truth.copy()
        _, (x0, y0, x1, y1) = gd.crop_cell(truth, 0, 0)
        ours[y0:y1, x0:x1] = random.integers(0, 256, (y1 - y0, x1 - x0, 3), dtype=np.uint8)
        Image.fromarray(truth).save(root / "truth.png")
        Image.fromarray(ours).save(root / "ours.png")

    @staticmethod
    def _manifest(root):
        manifest = root / "gallery-test-p0.tsv"
        manifest.write_text("cell\tx\ty\tz\tstate\tdyn\tnote\n"
                            "cell\t-5\t-60\t9\tsupplementaries:hourglass[facing=down,light_level=10,waterlogged=false]\t0\tok\n")
        return manifest

    def _run(self, root, extra):
        arguments = ["gallery-diff.py", "--truth", str(root / "truth.png"),
                     "--ours", str(root / "ours.png"), "--manifest", str(self._manifest(root)),
                     "--out", str(root / "report.json"), *extra]
        with patch.object(sys, "argv", arguments), contextlib.redirect_stdout(io.StringIO()):
            status = gd.main()
        return json.loads((root / "report.json").read_text()), status

    def test_the_dust_family_demotes_and_never_gates(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = pathlib.Path(temporary)
            self._pair(root)
            report, status = self._run(
                root, ["--demote-family", r"^supplementaries:hourglass(?:\[|$)"])
            self.assertEqual(report["rows"][0]["verdict"], "DYNAMIC")
            self.assertEqual(report["rows"][0]["dyn_family"], True)
            self.assertEqual(report["family_demoted"], 1)
            self.assertEqual(status, 0)

    def test_without_the_flag_the_row_gates_red(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = pathlib.Path(temporary)
            self._pair(root)
            report, status = self._run(root, [])
            self.assertEqual(report["rows"][0]["verdict"], "RED")
            self.assertEqual(report["rows"][0]["dyn_family"], False)
            self.assertEqual(status, 2)

    def test_a_similar_family_stays_gated(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = pathlib.Path(temporary)
            self._pair(root)
            manifest = root / "gallery-test-p0.tsv"
            manifest.write_text("cell\tx\ty\tz\tstate\tdyn\tnote\n"
                                "cell\t-5\t-60\t9\tsupplementaries:hourglass_redstone[facing=down,light_level=10]\t0\tok\n")
            arguments = ["gallery-diff.py", "--truth", str(root / "truth.png"),
                         "--ours", str(root / "ours.png"), "--manifest", str(manifest),
                         "--out", str(root / "report.json"),
                         "--demote-family", r"^supplementaries:hourglass(?:\[|$)"]
            with patch.object(sys, "argv", arguments), contextlib.redirect_stdout(io.StringIO()):
                status = gd.main()
            report = json.loads((root / "report.json").read_text())
            # the (?:\[|$) anchor refuses the _redstone suffix family: the
            # redstone dust rides the same tile but the demotion is NAMED —
            # it opens only with the family's own receipt
            self.assertEqual(report["rows"][0]["verdict"], "RED")
            self.assertEqual(status, 2)


class AnimatedBareIdChemicals(unittest.TestCase):
    """14-e16: the block-lane manifest carries the bare chemical id
    ("mekanism:sulfur_dioxide") while the animation table carries the baked
    per-state variant ("mekanism:sulfur_dioxide[level=0]#q<hash>", 32 frames)
    — the exact-string check missed the whole mekanism chemical family. The
    bare id (before "[" / "#q") matches; the _bucket forms are distinct bare
    ids and never match."""

    @staticmethod
    def _pair(root):
        random = np.random.default_rng(99)
        truth = random.integers(0, 256, (gd.H, gd.W, 3), dtype=np.uint8)
        ours = truth.copy()
        _, (x0, y0, x1, y1) = gd.crop_cell(truth, 0, 0)
        ours[y0:y1, x0:x1] = random.integers(0, 256, (y1 - y0, x1 - x0, 3), dtype=np.uint8)
        Image.fromarray(truth).save(root / "truth.png")
        Image.fromarray(ours).save(root / "ours.png")

    def _run(self, root, state):
        manifest = root / "gallery-test-p0.tsv"
        manifest.write_text("cell\tx\ty\tz\tstate\tdyn\tnote\n"
                            f"cell\t-5\t-60\t9\t{state}\t0\tok\n")
        anim = root / "anim.tsv"
        anim.write_text("state\tframes\n"
                        "mekanism:sulfur_dioxide[level=0]#q03a22811d539aa20\t32\n")
        arguments = ["gallery-diff.py", "--truth", str(root / "truth.png"),
                     "--ours", str(root / "ours.png"), "--manifest", str(manifest),
                     "--out", str(root / "report.json"),
                     "--animated-states", str(anim)]
        with patch.object(sys, "argv", arguments), contextlib.redirect_stdout(io.StringIO()):
            status = gd.main()
        return json.loads((root / "report.json").read_text()), status

    def test_the_bare_chemical_id_demotes_to_animated(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = pathlib.Path(temporary)
            self._pair(root)
            report, status = self._run(root, "mekanism:sulfur_dioxide")
            self.assertEqual(report["rows"][0]["verdict"], "ANIMATED")
            self.assertEqual(report["animated"], 1)
            self.assertEqual(status, 0)

    def test_the_bucket_form_stays_gated(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = pathlib.Path(temporary)
            self._pair(root)
            report, status = self._run(root, "mekanism:sulfur_dioxide_bucket")
            self.assertEqual(report["rows"][0]["verdict"], "RED")
            self.assertEqual(status, 2)


class DemoteFamilyGunpowderFlame(unittest.TestCase):
    """14-e18: the burning gunpowder trail renders the LIVE flame (the fire
    overlay the GunpowderBlockColor-tinted trail carries at runtime) — the
    static composite bakes the trail only, the crop measured the flame's
    pixels as the whole diff (the pin-run c0r0 receipt: diffpx=239 = the
    flame region). The burning>=1 states demote to DYNAMIC; burning=0 (the
    unlit trail) stays gated."""

    @staticmethod
    def _pair(root):
        random = np.random.default_rng(101)
        truth = random.integers(0, 256, (gd.H, gd.W, 3), dtype=np.uint8)
        ours = truth.copy()
        _, (x0, y0, x1, y1) = gd.crop_cell(truth, 0, 0)
        ours[y0:y1, x0:x1] = random.integers(0, 256, (y1 - y0, x1 - x0, 3), dtype=np.uint8)
        Image.fromarray(truth).save(root / "truth.png")
        Image.fromarray(ours).save(root / "ours.png")

    def _run(self, root, state):
        manifest = root / "gallery-test-p0.tsv"
        manifest.write_text("cell\tx\ty\tz\tstate\tdyn\tnote\n"
                            f"cell\t-5\t-60\t9\t{state}\t0\tok\n")
        arguments = ["gallery-diff.py", "--truth", str(root / "truth.png"),
                     "--ours", str(root / "ours.png"), "--manifest", str(manifest),
                     "--out", str(root / "report.json"),
                     "--demote-family", r"^supplementaries:gunpowder\[burning=[1-9]"]
        with patch.object(sys, "argv", arguments), contextlib.redirect_stdout(io.StringIO()):
            status = gd.main()
        return json.loads((root / "report.json").read_text()), status

    def test_burning_states_demote_and_never_gate(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = pathlib.Path(temporary)
            self._pair(root)
            report, status = self._run(
                root, "supplementaries:gunpowder[burning=6,east=side,north=none,south=none,west=side]")
            self.assertEqual(report["rows"][0]["verdict"], "DYNAMIC")
            self.assertEqual(report["family_demoted"], 1)
            self.assertEqual(status, 0)

    def test_unlit_trail_stays_gated(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = pathlib.Path(temporary)
            self._pair(root)
            report, status = self._run(
                root, "supplementaries:gunpowder[burning=0,east=side,north=none,south=none,west=side]")
            self.assertEqual(report["rows"][0]["verdict"], "RED")
            self.assertEqual(status, 2)


class ModeCandidateLaw(unittest.TestCase):
    """15-e24: the cluster-mode normalisation joins the hypothesis set.

    The e22 flight (run 48016108546) named the norm-fragility class: on
    sparse-content cells the median-based scale rotates under a handful of
    moved pixels (the measured 0.91 -> 0.841 flip on a page whose cells are
    byte-stable across flights and whose truth leg is byte-identical), the
    norm candidate loses, and the ae rides raw — a gate-crossing
    manufactured by the measurement, never the render. The mode candidate
    joins the min() set with the same laws: it can only LOWER the ae, its
    scale rides the same [0.6, 1.6] clamp and the same joint mask, and the
    row names which candidate won."""

    def _sparse_pair(self, seed, n=150, scale=0.91):
        rng = np.random.default_rng(seed)
        truth = np.full((56, 56, 3), 230, dtype=np.uint8)
        pos = rng.choice(56 * 56, size=n, replace=False)
        ys, xs = np.unravel_index(pos, (56, 56))
        dark = rng.random(n) < 0.72
        v = np.where(dark, rng.integers(96, 106, n), rng.integers(116, 126, n))
        truth[ys, xs] = np.stack([v, v, v], axis=1).astype(np.uint8)
        f = truth.mean(axis=2) * scale + 3
        ours = np.stack([f, f, f], axis=2).clip(0, 255).astype(np.uint8)
        return truth, ours, (ys, xs)

    def test_the_mode_candidate_only_lowers_the_ae(self):
        # the min() law over 200 random sparse pairs: the chain's ae with the
        # mode candidate is never above the chain without it
        for s in range(200):
            rng = np.random.default_rng(s)
            a = np.full((40, 40, 3), 235, dtype=np.uint8)
            n = int(rng.integers(60, 400))
            pos = rng.choice(40 * 40, size=n, replace=False)
            ys, xs = np.unravel_index(pos, (40, 40))
            v = rng.integers(40, 190, n)
            a[ys, xs] = np.stack([v, v, v], axis=1).astype(np.uint8)
            f = a.mean(axis=2) * rng.uniform(0.7, 1.3) + rng.uniform(-10, 10)
            b = np.stack([f, f, f], axis=2).clip(0, 255).astype(np.uint8)
            r = gd.best_ae(a, b)
            v_raw, _, _ = gd.aligned_ae(a, b)
            cn, _ = gd.normalize_luma(a, b)
            v_norm, _, _ = gd.aligned_ae(a, cn)
            vf, _, _ = gd.fit_ae(a, b)
            without = min(v_raw, v_norm, vf if vf is not None else v_raw)
            self.assertLessEqual(r["v"], without, f"the mode raised the ae at seed {s}")

    def test_the_mode_scale_laws(self):
        # the same mask law, the same clamp, the degenerate fallback
        rng = np.random.default_rng(9)
        truth = np.full((56, 56, 3), 230, dtype=np.uint8)
        pos = rng.choice(56 * 56, size=150, replace=False)
        ys, xs = np.unravel_index(pos, (56, 56))
        v = rng.integers(96, 106, 150)
        truth[ys, xs] = np.stack([v, v, v], axis=1).astype(np.uint8)
        f = truth.mean(axis=2) * 0.91 + 3
        ours = np.stack([f, f, f], axis=2).clip(0, 255).astype(np.uint8)
        scaled, scale = gd.normalize_luma_mode(truth, ours)
        self.assertTrue(0.6 <= scale <= 1.6)
        self.assertEqual(scaled.shape, ours.shape)
        # the degenerate mask (under 50 joint px) rides the raw pair
        tiny_t = np.full((20, 20, 3), 230, dtype=np.uint8)
        tiny_t[2, 2] = 100
        tiny_o = tiny_t.copy()
        scaled, scale = gd.normalize_luma_mode(tiny_t, tiny_o)
        self.assertEqual(scale, 1.0)
        self.assertTrue(np.array_equal(scaled, tiny_o))

    def test_the_mode_scale_survives_the_jitter(self):
        # the e22 flight's measured shape: the pages byte-stable across
        # flights except a handful of scattered pixels (the measured 196-px
        # page drift), and on the sparse cells the median-based scale
        # rotated 0.91 -> 0.841 — the measurement manufactured the
        # gate-crossing. The peak-dwell statistic must hold its scale under
        # exactly that jitter (the real-flight rotation rides the worklog:
        # the mode's variance lives at the histogram's peak, the median's
        # at whatever density the middle of the sample lands on — on the
        # real bimodal masks that middle sits in the valley).
        truth, ours, (ys, xs) = self._sparse_pair(5)
        ours2 = ours.copy()
        for k in range(8):
            y, x = ys[k * 7], xs[k * 7]
            ours2[y, x] = np.array([111, 111, 111], dtype=np.uint8)
        mode = [gd.normalize_luma_mode(truth, x)[1] for x in (ours, ours2)]
        self.assertLess(abs(mode[0] - mode[1]), 0.02,
                        f"the mode scale slid under the jitter: {mode}")

    def test_the_row_names_the_winning_candidate(self):
        # the report's row carries luma_mode; the winner's scale rides
        truth, ours, _ = self._sparse_pair(13)
        r = gd.best_ae(truth, ours)
        self.assertTrue({"luma_norm", "luma_mode", "luma_fit", "luma_scale"} <= set(r))
        self.assertTrue(r["luma_norm"] or r["luma_mode"] or r["luma_fit"]
                        or r["luma_scale"] == 1.0)


if __name__ == "__main__":
    unittest.main()
