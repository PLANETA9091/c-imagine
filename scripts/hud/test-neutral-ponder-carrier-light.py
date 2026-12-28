#!/usr/bin/env python3
"""Independent randomized certificates and actual pack geometry proof."""
import importlib.util
from pathlib import Path
import unittest
import numpy as np

spec=importlib.util.spec_from_file_location('neutral',Path(__file__).with_name('neutralize-ponder-carrier-light.py'))
neutral=importlib.util.module_from_spec(spec);spec.loader.exec_module(neutral)


class NeutralCarrierTests(unittest.TestCase):
    def test_many_realizable_planes(self):
        rng=np.random.default_rng(108)
        max_corner=max_normal=0
        for _ in range(1200):
            p=rng.uniform(-12,16,3);q=p+rng.uniform(.02,12,3)
            e={"from":p.tolist(),"to":q.tolist(),"rotation":{"origin":rng.uniform(-8,24,3).tolist(),
                     **dict(zip("xyz",rng.uniform(-180,180,3).tolist()))},
               "faces":{"south":{"texture":"#q","uv":[0,0,16,16]}}}
            n=neutral.unit(rng.normal(size=3))
            child,m,err,ne,_,_=neutral.reparameterize(e,n)
            self.assertEqual(e["faces"],child["faces"])
            self.assertGreaterEqual(min(child["from"]),-16)
            self.assertLessEqual(max(child["to"]),32)
            max_corner=max(max_corner,err);max_normal=max(max_normal,ne)
            # Include float32 serialization and severe camera compression.
            v=neutral.unit(rng.normal(size=3)); a=np.cross(n,v)
            if np.linalg.norm(a)<1e-8:continue
            u=neutral.unit(a); w=np.cross(u,n)
            world=np.vstack([u,n,w]); world[2]*=6e-5
            normal=np.linalg.solve((world.astype(np.float32)@m[:3,:3].astype(np.float32)).T,np.array([0,0,1.],dtype=np.float32))
            normal=neutral.unit(normal)
            self.assertGreater(normal[1],.9999)
        self.assertLess(max_corner,1e-8);self.assertLess(max_normal,1e-8)

    def test_unsupported_face(self):
        with self.assertRaises(ValueError):
            neutral.reparameterize({"faces":{"north":{}}},np.array([0,1,0]))


if __name__=="__main__":unittest.main()
