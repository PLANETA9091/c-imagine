#!/usr/bin/env python3
import importlib.util
from pathlib import Path
import tempfile
import unittest
import zipfile

spec=importlib.util.spec_from_file_location("experiment",Path(__file__).with_name("kinetic-block-shader-experiment.py"))
m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)

class TestShader(unittest.TestCase):
    def inputs(self,p,bad=False):
        a,b,c=p/"pack.zip",p/"client.jar",p/"legacy.jar"
        with zipfile.ZipFile(a,"w") as z:z.writestr("asset.png",b"native")
        with zipfile.ZipFile(b,"w") as z:z.writestr(m.SHADER,"wrong" if bad else m.OLD)
        with zipfile.ZipFile(c,"w") as z:z.writestr(m.SOURCE,"vertexColor = Color * minecraft_sample_lightmap")
        return a,b,c,p/"out"
    def test_isolated_shader_only(self):
        with tempfile.TemporaryDirectory() as d:
            args=self.inputs(Path(d));m.build(*args)
            with zipfile.ZipFile(args[-1]/"pack.zip") as z:
                self.assertEqual(set(z.namelist()),{"asset.png",m.SHADER})
                self.assertEqual(z.read("asset.png"),b"native")
                self.assertEqual(z.read(m.SHADER),m.CANDIDATE.encode())
    def test_refuse_unknown_client(self):
        with tempfile.TemporaryDirectory() as d:
            with self.assertRaises(ValueError):m.build(*self.inputs(Path(d),True))

if __name__=="__main__":unittest.main()
