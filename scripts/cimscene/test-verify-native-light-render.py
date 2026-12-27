#!/usr/bin/env python3
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest
import zipfile

spec=importlib.util.spec_from_file_location("verify",Path(__file__).with_name("verify-native-light-render.py"))
m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)

class TestReceipt(unittest.TestCase):
    def fixture(self, root, changed=False, dropped=False):
        plan={"plans":[{"state":"test:x","native_hash":"abc","coordinate":[0,1,2],"groups":{"0/14":[0],"0/15":[1]},"empty":False,"gradients":[],"unknown":[]}]}
        resolved=root/"resolved.tsv"
        resolved.write_text("test:x#qabc\t1\ttest:full\t0\t0\ttrue\t0\t14\n"
                            "test:x#qabc#lightpart:0:14\t2\ttest:a\t0\t0\ttrue\t0\t14\n"
                            "test:x#qabc#lightpart:0:15\t3\ttest:b\t0\t0\ttrue\t0\t15\n")
        pack=root/"pack.zip"
        a={"from":[0,0,0],"to":[1,1,1]}; b={"from":[1,1,1],"to":[2,2,2]}
        with zipfile.ZipFile(pack,"w") as z:
            for name,elements in (("full",[a,b]),("a",[a]),("b",[a if changed else b])):
                z.writestr(f"assets/test/models/{name}.json",json.dumps({"elements":elements}))
        log=root/"log"
        log.write_text("page 0 cell 0,1,2,test:x native-light-part state=test:x#qabc#lightpart:0:14 cmd=2.0 pin=0/14\n"+
                       ("" if dropped else "page 0 cell 0,1,2,test:x native-light-part state=test:x#qabc#lightpart:0:15 cmd=3.0 pin=0/15\n"))
        return plan,resolved,pack,log
    def test_receipt(self):
        with tempfile.TemporaryDirectory() as td:
            r=m.verify(*self.fixture(Path(td))); self.assertEqual(r["native_spawns"],2)
            self.assertEqual(r["unchanged_polygon_geometry"],2)
    def test_missing_native_group_rejected(self):
        with tempfile.TemporaryDirectory() as td:
            with self.assertRaisesRegex(ValueError,"runtime group"):
                m.verify(*self.fixture(Path(td),dropped=True))
    def test_changed_geometry_rejected(self):
        with tempfile.TemporaryDirectory() as td:
            with self.assertRaisesRegex(ValueError,"geometry changed"):
                m.verify(*self.fixture(Path(td),changed=True))
if __name__=="__main__":
    unittest.main()
