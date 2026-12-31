import sys,unittest
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from compile_raw_cohort_map_patches import build_bundle
class CohortMapPatches(unittest.TestCase):
 def setUp(self):
  self.p=(0,0,0);self.q=(1,0,0);self.a=bytes(16384);self.b=bytearray(self.a);self.b[101]=23;self.b[103]=17;self.b=bytes(self.b)
  self.old={self.p:(1,self.a),self.q:(2,self.a)};self.new={self.p:(1,self.b),self.q:(2,self.b)};self.phase={'bundleEligible':True,'cohortComplete':True,'stableRootPositions':[self.p,self.q],'affectedRoots':[self.p,self.q],'revision':1,'rawFactDigest':'original'};self.mutable={self.p:[(100,104)],self.q:[(100,104)]}
 def test_two_pages_one_bundle(self):
  b=build_bundle(self.old,self.new,self.phase,self.mutable);self.assertEqual(len(b['packets']),2);self.assertTrue(b['nativeMapIdsStable']);self.assertFalse(b['nativeAtomicPresentationProven']);self.assertEqual(b['packets'][0]['payload'],bytes([23,0,17]));self.assertEqual(b['packets'][1]['mapId'],2)
 def test_old_map_reused(self):
  self.new[self.q]=(3,self.b)
  with self.assertRaises(ValueError):build_bundle(self.old,self.new,self.phase,self.mutable)
 def test_unaffected_root_mutation(self):
  self.phase['affectedRoots']=[self.p]
  with self.assertRaises(ValueError):build_bundle(self.old,self.new,self.phase,self.mutable)
 def test_immutable_context_tail(self):
  self.mutable[self.p]=[(102,104)]
  with self.assertRaises(ValueError):build_bundle(self.old,self.new,self.phase,self.mutable)
if __name__=='__main__':unittest.main()
