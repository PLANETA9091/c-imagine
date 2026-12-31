import sys,unittest
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from compile_native_raw_scene_cohort import compile_revisions,halo
from compile_raw_cohort_fact_operands import compile_operands
class RawCohortOperands(unittest.TestCase):
 def test_material_only_edit_and_unknown(self):
  roots=[(0,0,0),(1,0,0)];a={p:(0,None)for p in set().union(*(halo(p) for p in roots))};a[roots[1]]=(5,'base');b=dict(a);b[roots[1]]=(5,'stone');c=dict(a);c[roots[1]]=(0,None)
  r=compile_operands(compile_revisions([('a',a),('b',b),('c',c),('restore',a)],roots),{'base':7,'stone':8});self.assertEqual(r['rootCount'],2)
  for root in r['roots']:
   x,y,z,t=root['phaseOperands'];self.assertEqual(x['rawHaloSymbols'],y['rawHaloSymbols']);self.assertNotEqual(x['rawMaterialSymbols'],y['rawMaterialSymbols']);self.assertEqual(z['rawMaterialSourceStatePlusOne'],[None]);self.assertEqual(x['rawOperandSHA256'],t['rawOperandSHA256'])
 def test_incomplete(self):
  with self.assertRaises(ValueError):compile_operands(compile_revisions([('partial',{(0,0,0):(0,None)})],[(0,0,0)]),{})
if __name__=='__main__':unittest.main()
