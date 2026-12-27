#!/usr/bin/env python3
import importlib.util
from pathlib import Path
import tempfile
import unittest
import zipfile

spec=importlib.util.spec_from_file_location("experiment",Path(__file__).with_name("legacy-terrain-sampling-experiment.py"))
m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)

class TestTerrain(unittest.TestCase):
    def setup_fixture(self, root, mip="0", existing=False, valid=True):
        source,client,legacy=root/"source.zip",root/"client.jar",root/"legacy.jar"
        truth,ours=root/"truth.txt",root/"ours.txt"
        truth.write_text("mipmapLevels:0\n")
        ours.write_text(f"mipmapLevels:{mip}\n")
        with zipfile.ZipFile(source,"w") as z:
            z.writestr("asset.png",b"same")
            if existing:z.writestr(m.TERRAIN,b"existing shader")
        with zipfile.ZipFile(client,"w") as z:z.writestr(m.TERRAIN,m.MODERN if valid else "unknown")
        with zipfile.ZipFile(legacy,"w") as z:z.writestr(m.LEGACY_TERRAIN,"texture(Sampler0, texCoord0)")
        return source,client,legacy,truth,ours,root/"out"

    def test_only_terrain_shader_added(self):
        with tempfile.TemporaryDirectory() as d:
            args=self.setup_fixture(Path(d)); m.build(*args)
            with zipfile.ZipFile(args[0]) as a, zipfile.ZipFile(args[-1]/"pack.zip") as b:
                self.assertEqual(set(b.namelist())-set(a.namelist()),{m.TERRAIN})
                self.assertEqual(a.read("asset.png"),b.read("asset.png"))
                self.assertEqual(b.read(m.TERRAIN),m.NEAREST0.encode())
    def test_refuse_nonzero_mipmap(self):
        with tempfile.TemporaryDirectory() as d:
            with self.assertRaisesRegex(ValueError,"mipmapLevels"):m.build(*self.setup_fixture(Path(d),mip="4"))
    def test_refuse_existing_override(self):
        with tempfile.TemporaryDirectory() as d:
            with self.assertRaisesRegex(ValueError,"existing terrain"):m.build(*self.setup_fixture(Path(d),existing=True))
    def test_refuse_unknown_shader(self):
        with tempfile.TemporaryDirectory() as d:
            with self.assertRaisesRegex(ValueError,"unexpected"):m.build(*self.setup_fixture(Path(d),valid=False))
if __name__=="__main__":unittest.main()
