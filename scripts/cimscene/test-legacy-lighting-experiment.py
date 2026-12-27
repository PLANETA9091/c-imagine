#!/usr/bin/env python3
"""Unit-test experiment scoping; native captures decide acceptance."""
import importlib.util
import pathlib
import tempfile
import unittest
import zipfile

spec=importlib.util.spec_from_file_location("experiment",pathlib.Path(__file__).with_name("legacy-lighting-experiment.py"))
m=importlib.util.module_from_spec(spec); spec.loader.exec_module(m)

class TestExperiment(unittest.TestCase):
    def test_only_shader_resources_change(self):
        with tempfile.TemporaryDirectory() as td:
            root=pathlib.Path(td)
            source,client=root/"source.zip",root/"client.jar"
            with zipfile.ZipFile(source,"w") as z:
                z.writestr("pack.mcmeta",b"fixture")
                z.writestr("assets/test/textures/block/model.png",b"unchanged")
            with zipfile.ZipFile(client,"w") as z:
                z.writestr(m.SAMPLE,"vec2 v = "+m.CURRENT+";")
            r=m.build(source,client,root/"out","combined")
            with zipfile.ZipFile(source) as a,zipfile.ZipFile(root/"out/pack.zip") as b:
                self.assertEqual(set(b.namelist())-set(a.namelist()),{m.SAMPLE,m.LIGHT})
                for n in a.namelist(): self.assertEqual(a.read(n),b.read(n))
                self.assertIn(m.LEGACY,b.read(m.SAMPLE).decode())
            self.assertEqual(set(r["added_shaders"]),{m.SAMPLE,m.LIGHT})

    def test_unknown_client_rejected(self):
        with tempfile.TemporaryDirectory() as td:
            root=pathlib.Path(td)
            source,client=root/"source.zip",root/"client.jar"
            with zipfile.ZipFile(source,"w") as z:z.writestr("pack.mcmeta","fixture")
            with zipfile.ZipFile(client,"w") as z:z.writestr(m.SAMPLE,"different")
            with self.assertRaisesRegex(ValueError,"unexpected client"):
                m.build(source,client,root/"out","uv")

if __name__=="__main__":
    unittest.main()
