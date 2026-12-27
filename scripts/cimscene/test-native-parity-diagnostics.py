#!/usr/bin/env python3
"""Instrument unit checks (never counted as native model parity)."""
import importlib.util
from pathlib import Path
import unittest
import numpy as np

def load(name):
    spec=importlib.util.spec_from_file_location(name,Path(__file__).with_name(name+".py"))
    mod=importlib.util.module_from_spec(spec);spec.loader.exec_module(mod);return mod

g=load("grass-variant-report")
m=load("native-model-mask-report")
k=load("shaft-motion-report")

class Tests(unittest.TestCase):
    def test_native_variant_laws(self):
        # Source/modern actual bytecode rules have different random draws.
        self.assertEqual(g.variants(7,-61,17),(0,1))
        self.assertEqual(g.variants(5,-61,10),(3,1))
        self.assertEqual(g.variants(-12,-61,4),(0,0))
    def test_crop_mask_triangle_alpha_and_depth(self):
        depth=np.full((10,10),np.inf);owner=np.zeros((10,10),bool)
        # Camera-space screen triangle from pixel (1,1) to (8,1) and (1,8).
        x0,y0=100,100
        def tri(z):
            return np.array([[(x+x0-m.oj.W/2)*z/m.oj.F,(y+y0-m.oj.H/2)*z/m.oj.F,z,u,v]
                            for x,y,u,v in [(1,1,0,0),(8,1,1,0),(1,8,0,1)]])
        m.triangle(tri(1),np.full((2,2),255),"cutout",depth,owner,True,(x0,y0))
        n=owner.sum();self.assertGreater(n,0)
        m.triangle(tri(.5),np.zeros((2,2)),"cutout",depth,owner,False,(x0,y0))
        self.assertEqual(owner.sum(),n)
        m.triangle(tri(.5),np.full((2,2),255),"cutout",depth,owner,False,(x0,y0))
        self.assertEqual(owner.sum(),0)
    def test_liveness_instrument(self):
        f=np.zeros((20,8,8,3),np.uint8)
        self.assertEqual(k.measure(f)["consecutive_rgb_mae"],0)
        f[1::2,2:6,2:6]=128
        self.assertGreater(k.measure(f)["consecutive_rgb_mae"],0)
        self.assertEqual(k.measure(f)["changing_frame_fraction"],1)

if __name__=="__main__":unittest.main()
