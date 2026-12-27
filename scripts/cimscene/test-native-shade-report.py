#!/usr/bin/env python3
"""Synthetic instrument negative checks; no native parity credit."""
import csv
import importlib.util
import math
from pathlib import Path
import tempfile
import unittest


def load(n):
    spec=importlib.util.spec_from_file_location(n,Path(__file__).with_name(n+".py"))
    mod=importlib.util.module_from_spec(spec);spec.loader.exec_module(mod);return mod


r=load("native-shade-report")
v=load("vanilla-shaft-motion-capture")


class Tests(unittest.TestCase):
    def fixture(self):
        rows=[]
        for sample,rpm in ((1,0),(2,16),(3,0)):
            for idx in range(24):
                row={"sample":sample,"rpm":rpm,"renderTime":10,"angleRadians":math.radians(22.5+3*rpm),
                     "count":24,"index":idx,"diffuse":"true","realNormal":"true","nx":1,"ny":0,"nz":0}
                for k,light in enumerate(((1,0,0),(-1,0,0))):
                    for ch,x in zip("xyz",light): row[f"l{k}{ch}"]=x
                for c in "RGB":row["pre"+c]=.5;row["post"+c]=.5
                rows.append(row)
        return rows

    def examine(self,rows):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"synthetic.csv"
            with p.open("w") as f:
                w=csv.DictWriter(f,fieldnames=rows[0]);w.writeheader();w.writerows(rows)
            return r.fallback_receipt(p)

    def test_valid_diffuse_fixture(self):
        report,_=self.examine(self.fixture())
        self.assertEqual(report["vertices"],72)
        self.assertEqual(report["max_diffuse_error"],0)

    def test_duplicate_vertex_fails(self):
        rows=self.fixture();rows[1]["index"]=0
        with self.assertRaises(ValueError):self.examine(rows)

    def test_missing_shading_fails(self):
        rows=self.fixture();rows[1]["postR"]=.25
        with self.assertRaises(ValueError):self.examine(rows)

    def test_wrong_native_phase_fails(self):
        rows=self.fixture();rows[25]["angleRadians"]=0
        with self.assertRaises(ValueError):self.examine(rows)

    def test_model_receipt_must_be_observed(self):
        a=v.DEFAULT_MODEL
        self.assertEqual(v.spawned_model("spawned native shaft cmd=100001.0 model="+a,a),(a,100001.0))
        with self.assertRaises(RuntimeError):v.spawned_model("spawned native shaft cmd=100001.0",a)
        with self.assertRaises(RuntimeError):v.spawned_model("spawned native shaft cmd=100001.0 model="+a,a.replace("f8d0","e8d0"))

if __name__=="__main__":unittest.main()
