#!/usr/bin/env python3
"""Falsify the fixture extractor with small synthetic resource packs."""
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest
import zipfile

spec = importlib.util.spec_from_file_location("slice_pack", Path(__file__).with_name("slice-gallery-pack.py"))
sp = importlib.util.module_from_spec(spec)
spec.loader.exec_module(sp)


class SliceTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.root = Path(self.temp.name)
        self.seed = self.root/"seed"
        self.f = self.seed/"f2v"
        self.f.mkdir(parents=True)
        self.scenes = self.seed/"scenes"
        self.scenes.mkdir()
        self.page = self.root/"gallery-test-p0.tsv"
        self.manifest = "cell\tx\ty\tz\tstate\tdyn\tlight\ncell\t0\t1\t2\ttest:block\t0\t0\n"
        self.page.write_text(self.manifest)
        (self.scenes/self.page.name).write_text(self.manifest)
        self.ctx = self.scenes/"gallery-test-p0.ctx.tsv"
        self.ctx.write_text("0\t1\t2\tqabc\n")
        self.resolved = self.f/"visual-gallery.resolved.tsv"
        self.resolved.write_text("test:block\t100\ttest:block/a\ntest:block#qabc\t101\ttest:block/q\n"
                                 "test:unrelated\t102\ttest:block/missing\n")
        self.nodes = [{"threshold": n, "model": {"type":"minecraft:model","model":m}}
                      for n,m in [(100,"test:block/a"),(101,"test:block/q"),(102,"test:block/missing")]]
        self.model = b'{"textures":{"a":"test:block/skin"},"elements":[]}'
        with zipfile.ZipFile(self.f/"pack.zip","w") as z:
            z.writestr("pack.mcmeta", "{}")
            z.writestr(sp.PAPER,json.dumps({"model":{"type":"minecraft:range_dispatch","entries":self.nodes,
                                                     "fallback":{"type":"minecraft:empty"}}}))
            z.writestr("assets/test/models/block/a.json",self.model)
            z.writestr("assets/test/models/block/q.json",self.model)
            z.writestr("assets/test/textures/block/skin.png",b"reference texture bytes")
        (self.f/"pack.sha1").write_text(sp.filehash(self.f/"pack.zip", "sha1"))

    def tearDown(self):
        self.temp.cleanup()

    def test_exact_nodes_models_and_texture(self):
        out = self.root/"out"
        sp.build(self.seed,self.page,out)
        with zipfile.ZipFile(out/"pack.zip") as z:
            self.assertEqual(json.loads(z.read(sp.PAPER))["model"]["entries"],self.nodes[:2])
            self.assertEqual(z.read("assets/test/models/block/q.json"),self.model)
            self.assertEqual(z.read("assets/test/textures/block/skin.png"),b"reference texture bytes")
        self.assertEqual((out/self.ctx.name).read_bytes(),self.ctx.read_bytes())
        self.assertEqual(json.loads((out/"slice-receipt.json").read_text())["captured_states"],1)

    def test_manifest_state_mismatch(self):
        self.page.write_text(self.manifest.replace("test:block","test:other"))
        with self.assertRaisesRegex(ValueError,"identity differ"):
            sp.build(self.seed,self.page,self.root/"out")

    def test_missing_context(self):
        self.ctx.write_text("0\t1\t2\tqmissing\n")
        with self.assertRaisesRegex(ValueError,"unresolved position-specific"):
            sp.build(self.seed,self.page,self.root/"out")

    def test_source_pack_digest(self):
        (self.f/"pack.sha1").write_text("not-the-pack-hash")
        with self.assertRaisesRegex(ValueError,"SHA1"):
            sp.build(self.seed,self.page,self.root/"out")

    def test_screen_tile_rejected(self):
        self.resolved.write_text(self.resolved.read_text().replace("test:block/q","c-imagine:gallery/px0"))
        with self.assertRaisesRegex(ValueError,"screenshot tile"):
            sp.build(self.seed,self.page,self.root/"out")

if __name__ == "__main__":
    unittest.main()
