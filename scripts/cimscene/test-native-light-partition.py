#!/usr/bin/env python3
import importlib.util
from pathlib import Path
import unittest

spec=importlib.util.spec_from_file_location("partition",Path(__file__).with_name("native-light-partition.py"))
m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)

def row(pairs=None, material=None):
    cols=["0"]*39
    if material:
        cols.append(material)
    if pairs:
        cols.extend(str(x) for pair in pairs for x in pair)
    return "\t".join(cols)

class TestPartition(unittest.TestCase):
    def test_exact_disjoint_rows(self):
        r=m.partition([row([(0,14)]),row([(0,15)],"solid"),row([(0,14)]*4,"cutout"),row([(0,14),(0,15),(0,14),(0,15)]),row()])
        self.assertEqual(r["groups"],{"0/14":[0,2],"0/15":[1]})
        self.assertEqual(r["gradients"],[3])
        self.assertEqual(r["unknown"],[4])
    def test_tail_bounds_and_material(self):
        for r in (row([(16,0)]),row([(0,0)],"bogus"),row([(0,0),(0,1)])):
            with self.assertRaises(ValueError): m.partition([r])
    def test_explicit_empty_mesh(self):
        self.assertTrue(m.partition(["# cimscene native empty mesh v1"])["empty"])
        with self.assertRaises(ValueError): m.partition([])
    def test_canonical_state(self):
        self.assertEqual(m.state_key("create:x[z=START,a=false]"),"create:x[a=false,z=start]")

if __name__=="__main__":
    unittest.main()
