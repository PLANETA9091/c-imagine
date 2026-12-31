import sys, unittest
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from compile_native_raw_scene_cohort import compile_revisions,halo,merge
class NativeRawSceneCohortTest(unittest.TestCase):
 def test_overlap_material_update_and_restore(self):
  roots=[(0,0,0),(1,0,0),(3,0,0)]; u=set().union(*(halo(p) for p in roots)); a={p:(0,None) for p in u}; a[(0,0,0)]=(2,'base');b=dict(a);b[(0,0,0)]=(2,'solid');r=compile_revisions([('baseline',a),('fill',b),('restore',a)],roots)
  self.assertTrue(all(x['bundleEligible'] for x in r));self.assertEqual(r[1]['affectedRoots'],roots[:2]);self.assertEqual(r[0]['rawFactDigest'],r[-1]['rawFactDigest']);self.assertLess(len(u),125*len(roots))
 def test_unknown_not_air(self):
  r=compile_revisions([('sparse',{(0,0,0):(0,None)})],[(0,0,0)])[0];self.assertFalse(r['bundleEligible']);self.assertEqual(r['unionKnown'],1);self.assertEqual(len(r['rootCoverage'][0]['missing']),124)
 def test_conflicting_same_source_revision(self):
  with self.assertRaises(ValueError): merge([dict(pos=[0,0,0],id='air',wireNativeId=0),dict(pos=[0,0,0],id='stone',wireNativeId=1)],{0:'air',1:'stone'})
 def test_missing_coverage_revision_refused(self):
  a={p:(0,None) for p in halo((0,0,0))};b=dict(a);del b[(2,2,2)];r=compile_revisions([('a',a),('b',b)],[(0,0,0)]);self.assertFalse(r[1]['bundleEligible']);self.assertEqual(r[1]['affectedRoots'],[(0,0,0)])
if __name__=='__main__':unittest.main()
