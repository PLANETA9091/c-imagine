#!/usr/bin/env python3
"""15-e58 leg (a) — the quad-capture fidelity inventory's own contract.

Builds a synthetic quad dump (the mesh row shapes the pack reader parses —
39/40/41/42 columns + the 15-e61 gradient shapes 47/48), a per-page ctx.tsv,
the walk manifest lattice and a pixelroute ledger stub, then asserts the
inventory's named outputs:
  - the per-mesh fidelity vector (quads, ao_gradient, alpha, provenance,
    materials, the light census, the dominant pin vs the minority pins,
    the 15-e61 light-gradient census);
  - the schema law's constants (light_samples_per_quad: 1 on the flat
    meshes, 4 when the gradient tail rides — the per-vertex smooth light
    the 15-e61 tail carries, named never hidden);
  - the cell-level join through ctx.tsv + the manifest lattice;
  - the reference list join by state spelling with the rebuild axes named,
    and the unmatched ledger rows named honestly (never dropped).
"""
import importlib.util
import json
import pathlib
import sys
import tempfile
import unittest

sys.dont_write_bytecode = True
_spec = importlib.util.spec_from_file_location(
    "quad_fidelity_inventory", (pathlib.Path(__file__).parent.parent
                                / "f2v" / "quad-fidelity-inventory-e58.py").resolve())
qfi = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(qfi)


def row39(sprite, rgbs, alpha=1.0):
    """A 39-column block-capture row: sprite, shade, tint, 4x(pos+uv), 4x rgb, 4x alpha."""
    pos = [0.0, 0.0, 0.0, 0.0, 1.0,
           1.0, 0.0, 0.0, 1.0, 1.0,
           1.0, 1.0, 0.0, 1.0, 0.0,
           0.0, 1.0, 0.0, 0.0, 0.0]
    cols = [sprite, "1", "-1"] + ["%.4f" % v for v in pos]
    for rgb in rgbs:
        cols += ["%.3f" % v for v in rgb]
    cols += ["%.6f" % alpha] * 4
    return cols


class MeshVectorTest(unittest.TestCase):
    def test_uniform_quad_dominant_pin(self):
        # a flat-lit quad: one (block, sky) pin, native sprite, no gradient
        rgb = [1.0, 1.0, 1.0] * 4
        rows = [row39("minecraft:block/oak_planks", [rgb]) + ["0", "15"]]
        v = qfi.mesh_vector(rows)
        self.assertEqual(v["quads"], 1)
        self.assertEqual(v["ao_gradient_quads"], 0)
        self.assertEqual(v["max_ao_spread"], 0.0)
        self.assertEqual(v["dominant_light"], "0/15")
        self.assertEqual(v["minority_light_quads"], 0)
        self.assertEqual(v["fullbright_quads"], 0)
        self.assertEqual(v["provenance"], {"native": 1})
        self.assertEqual(v["materials"], {"cutout": 1})
        self.assertEqual(v["light_samples_per_quad"], 1)

    def test_ao_gradient_fullbright_captured(self):
        # the renderer's per-vertex AO x shade x tint baked per-vertex:
        # vertex 0 at full brightness, the rest shaded x0.8; the quad rides
        # the fullbright pin (a mod light override) and a captured texture
        rgb0 = [1.0, 1.0, 1.0]
        rgb_shaded = [0.8, 0.8, 0.8]
        cols = row39("~deadbeef", [rgb0] + [rgb_shaded] * 3, alpha=0.5)
        cols = cols[:39] + ["translucent"] + ["15", "15"]
        v = qfi.mesh_vector([cols])
        self.assertEqual(v["quads"], 1)
        self.assertEqual(v["ao_gradient_quads"], 1)
        self.assertAlmostEqual(v["max_ao_spread"], 0.2, places=3)
        self.assertEqual(v["alpha_quads"], 1)
        self.assertEqual(v["fullbright_quads"], 1)
        self.assertEqual(v["dominant_light"], "15/15")
        self.assertEqual(v["provenance"], {"captured": 1})
        self.assertEqual(v["materials"], {"translucent": 1})

    def test_minority_pin_lost_by_dominant_replay(self):
        # the mesh's dominant pin is (0,15) but one interior quad rides
        # (0,14): the pack's dominant-pin replay loses it (the named axis)
        rgb = [1.0, 1.0, 1.0] * 4
        rows = [row39("a", [rgb]) + ["0", "15"],
                row39("a", [rgb]) + ["0", "15"],
                row39("b", [rgb]) + ["0", "14"]]
        v = qfi.mesh_vector(rows)
        self.assertEqual(v["dominant_light"], "0/15")
        self.assertEqual(v["minority_light_quads"], 1)
        self.assertIn("0/14", v["light_pairs"])

    def test_row_shapes_40_and_41(self):
        # 40 = material only; 41 = light only (block@39, sky@40)
        rgb = [1.0, 1.0, 1.0] * 4
        base = row39("s", [rgb])
        self.assertEqual(qfi.quad_material(base + ["cutout"]), "cutout")
        self.assertEqual(qfi.quad_light(base + ["2", "9"]), (2, 9))
        m40 = qfi.mesh_vector([base + ["translucent"]])
        self.assertIsNone(m40["dominant_light"])
        self.assertEqual(m40["materials"], {"translucent": 1})
        m41 = qfi.mesh_vector([base + ["3", "7"]])
        self.assertEqual(m41["dominant_light"], "3/7")
        self.assertEqual(m41["materials"], {"cutout": 1})

    def test_light_gradient_tail_47(self):
        # 15-e61: the 47-col shape = the block capture + light + vertices
        # 1..3's pairs. The census reads VERTEX 0's pair at its own columns
        # (the legacy last-two read would silently name vertex 3), the
        # gradient census counts the quad, the samples jump to 4.
        rgb = [1.0, 1.0, 1.0] * 4
        cols = row39("minecraft:block/oak_planks", [rgb]) + ["0", "15",
                "0", "15", "0", "14", "0", "13"]
        self.assertEqual(len(cols), 47)
        self.assertEqual(qfi.quad_light(cols), (0, 15))
        self.assertEqual(qfi.quad_light_gradient(cols),
                         [(0, 15), (0, 15), (0, 14), (0, 13)])
        v = qfi.mesh_vector([cols])
        self.assertEqual(v["quads"], 1)
        self.assertEqual(v["dominant_light"], "0/15")
        self.assertEqual(v["light_gradient_quads"], 1)
        self.assertEqual(v["light_samples_per_quad"], 4)
        self.assertEqual(v["light_tailed_quads"], 1)

    def test_light_gradient_tail_48_flat_bytes(self):
        # 15-e61: the 48-col shape (material + light + the gradient tail);
        # a UNIFORM tail (all four pairs equal) is NOT a gradient — the
        # writer only emits the extra columns when the vertices differ, and
        # the census counts zero gradient quads on it
        rgb = [1.0, 1.0, 1.0] * 4
        cols = row39("~cafe", [rgb])[:39] + ["cutout", "5", "11",
                "5", "11", "5", "11", "5", "11"]
        self.assertEqual(len(cols), 48)
        self.assertEqual(qfi.quad_material(cols), "cutout")
        self.assertEqual(qfi.quad_light(cols), (5, 11))
        self.assertEqual(qfi.quad_light_gradient(cols),
                         [(5, 11), (5, 11), (5, 11), (5, 11)])
        v = qfi.mesh_vector([cols])
        self.assertEqual(v["dominant_light"], "5/11")
        self.assertEqual(v["light_gradient_quads"], 0)
        self.assertEqual(v["light_samples_per_quad"], 4)
        self.assertEqual(v["materials"], {"cutout": 1})
        self.assertEqual(v["provenance"], {"captured": 1})


class InventoryJoinTest(unittest.TestCase):
    def _dump(self, root):
        quads = root / "quads"
        scenes = root / "scenes"
        quads.mkdir()
        scenes.mkdir()
        # mesh A: the flat state; mesh B: the gradient state (the ledger's target)
        rgb = [1.0, 1.0, 1.0] * 4
        mesh_a = "\t".join(row39("minecraft:block/stone", [rgb]) + ["0", "15"]) + "\n"
        g0 = [1.0, 1.0, 1.0]
        gs = [0.8, 0.8, 0.8]
        mesh_b = "\t".join(row39("~cafe", [g0, gs, gs, gs]) + ["15", "15"]) + "\n"
        (quads / ("a" * 64 + ".tsv")).write_text(mesh_a, encoding="utf-8")
        (quads / ("b" * 64 + ".tsv")).write_text(mesh_b, encoding="utf-8")
        state_flat = "create:cogwheel[facing=north,axis=y]"
        state_door = "create:train_door[facing=east,half=upper,hinge=left,open=false,powered=false,visible=true]"
        (quads / "rows.tsv").write_text(
            "%s#q%s\n%s#q%s\n" % (state_flat, "a" * 64, state_door, "b" * 64),
            encoding="utf-8")
        (quads / "items.tsv").write_text("create:brass_ingot\t" + "a" * 64 + "\n",
                                         encoding="utf-8")
        # the ctx: two cells on the page — the door cell at c3,r5's world spot
        (scenes / "gallery-create-p389.ctx.tsv").write_text(
            "10\t-55\t0\tq%s\n11\t-55\t0\tq%s\n" % ("a" * 64, "b" * 64),
            encoding="utf-8")
        # the walk manifest lattice: page 389, c3/r5 -> (11, -55, 0)
        (root / "gallery.tsv").write_text(
            "wall\tcol\trow\tx\ty\tz\n389\t3\t5\t11\t-55\t0\n", encoding="utf-8")
        # the ledger: the door cell (matches mesh B by state) + one churn row
        ledger = root / "rows.tsv"
        ledger.write_text(
            "# comment\n%s\tgallery-create-p389:c3,r5\tpng.png\t0\t0\t16\t16\n"
            "biomesoplenty:webbing[down=true]\tgallery-biomesoplenty-p104:c3,r1\tx.png\t0\t0\t16\t16\n"
            % state_door, encoding="utf-8")
        return quads, scenes, ledger, state_door

    def test_full_inventory_join(self):
        with tempfile.TemporaryDirectory() as td:
            root = pathlib.Path(td)
            quads, scenes, ledger, state_door = self._dump(root)
            inv = qfi.inventory(str(quads), str(scenes), str(ledger),
                                str(root / "gallery.tsv"))
            # totals
            self.assertEqual(inv["totals"]["meshes"], 2)
            self.assertEqual(inv["totals"]["distinct_states"], 2)
            self.assertEqual(inv["totals"]["quads"], 2)
            self.assertEqual(inv["totals"]["ao_gradient_quads"], 1)
            self.assertEqual(inv["totals"]["fullbright_meshes"], 1)
            self.assertEqual(inv["totals"]["captured_sprites"], 1)
            # schema law rides every inventory
            self.assertEqual(inv["schema_law"]["light"]["capture_carries"],
                             qfi.SCHEMA_LAW["light"]["capture_carries"])
            # cell-level join: page + coords + state + vector + motion props
            cells = inv["cells"]
            self.assertEqual(len(cells), 2)
            door_cell = [c for c in cells if c["mesh"] == "b" * 64][0]
            self.assertEqual(door_cell["page"], "gallery-create-p389")
            self.assertEqual(door_cell["x"], 11)
            self.assertEqual(door_cell["state"], state_door)
            self.assertIn("half", door_cell["motion_properties"])
            self.assertEqual(door_cell["fidelity"]["ao_gradient_quads"], 1)
            # reference join: the door row matches by state spelling, the
            # churn row is named unmatched (never dropped)
            self.assertEqual(len(inv["reference"]), 2)
            ref_door = inv["reference"][0]
            self.assertEqual(ref_door["mesh"], "b" * 64)
            self.assertEqual(ref_door["cellKey"], "gallery-create-p389:c3,r5")
            self.assertIn("state_motion", ref_door["rebuild_axes"])
            self.assertIn("ao_gradient", ref_door["rebuild_axes"])
            self.assertIn("fullbright_split", ref_door["rebuild_axes"])
            self.assertIn("captured_textures", ref_door["rebuild_axes"])
            self.assertEqual((ref_door["x"], ref_door["y"], ref_door["z"]),
                             (11, -55, 0))
            self.assertEqual(inv["unmatched_ledger"],
                             ["gallery-biomesoplenty-p104:c3,r1"])

    def test_item_channel_join(self):
        # the item-gate law's own cell: a ledger row whose state rides the
        # ITEM channel (the bare item spelling) joins through items.tsv,
        # not rows.tsv — named with channel=item, never unmatched
        with tempfile.TemporaryDirectory() as td:
            root = pathlib.Path(td)
            quads, scenes, ledger, state_door = self._dump(root)
            with open(ledger, "a", encoding="utf-8") as f:
                f.write("create:brass_ingot\tgallery-item-create-p8:c2,r1\t"
                        "i.png\t0\t0\t16\t16\n")
            inv = qfi.inventory(str(quads), str(scenes), str(ledger))
            # the stub's churn row stays honestly unmatched; the ITEM row
            # must join its item-channel mesh (never unmatched)
            self.assertNotIn("gallery-item-create-p8:c2,r1", inv["unmatched_ledger"])
            item_refs = [r for r in inv["reference"] if r.get("channel") == "item"]
            self.assertEqual(len(item_refs), 1)
            self.assertEqual(item_refs[0]["mesh"], "a" * 64)
            self.assertEqual(item_refs[0]["cellKey"], "gallery-item-create-p8:c2,r1")
            self.assertIn("fidelity", item_refs[0])

    def test_cli_json(self):
        with tempfile.TemporaryDirectory() as td:
            root = pathlib.Path(td)
            quads, scenes, ledger, _ = self._dump(root)
            out = root / "inv.json"
            code = sys.executable
            import subprocess
            proc = subprocess.run(
                [code, str(pathlib.Path(qfi.__file__)), "--quads", str(quads),
                 "--scenes", str(scenes), "--pixelroute", str(ledger),
                 "--out", str(out)], capture_output=True, text=True)
            self.assertEqual(proc.returncode, 0, proc.stderr)
            inv = json.loads(out.read_text(encoding="utf-8"))
            self.assertEqual(inv["totals"]["meshes"], 2)
            self.assertEqual(len(inv["cells"]), 2)
            self.assertEqual(len(inv["reference"]), 2)


class MotionPropertiesTest(unittest.TestCase):
    def test_motion_props(self):
        self.assertEqual(
            qfi.motion_properties("create:train_door[facing=east,half=upper,"
                                  "hinge=left,open=false,powered=false]"),
            ["facing", "half", "hinge", "open", "powered"])
        self.assertEqual(
            qfi.motion_properties("minecraft:stone[]"), [])

    def test_cell_key_parse(self):
        k = qfi.cell_key_parse("gallery-blockiso-create-p9:c2,r1")
        self.assertEqual(k, {"ns": "create", "page": 9, "col": 2, "row": 1})
        self.assertIsNone(qfi.cell_key_parse("not-a-key"))


if __name__ == "__main__":
    unittest.main(verbosity=2)
