import sys,unittest
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from compile_native_crop_program_bank import compile_bank,descriptor,uv,D
class NativeCropProgramBank(unittest.TestCase):
 def test_material_independent_crop(self):
  source={'sourceProceduralGeometry':[{'state':'source:arbitrary','wireId':7,'outlineCollisionVisualOcclusionExact':True,'rawCropSourceBoxes':[[[0,0,0],[1,1,1],[0,0,0],[]]],'sourceExteriorQuadsBeforeWorldOcclusion':6}]}
  oracle={'actualOriginalSourceContexts':[{'state':'source:arbitrary','faces':[{'normal':'north','cropPiece':0,'sourcePosition':[[1,1,0],[1,0,0],[0,0,0],[0,1,0]],'sourcePreCropUV':[[0,0],[0,1],[1,1],[1,0]]}]}]}
  b,r=compile_bank(source,oracle);self.assertEqual(b[:4],b'CRP1');self.assertEqual(r['originalNativeGeometryUvCorners'],4);self.assertTrue(r['runtimeMaterialSelectionRequired'])
  oracle['actualOriginalSourceContexts'][0]['faces'][0]['sourcePreCropUV'][0]=[1,1]
  with self.assertRaises(ValueError):compile_bank(source,oracle)
 def test_unsupported_crop_not_rounded(self):
  with self.assertRaises(ValueError):descriptor([[0,0,0],[1,1,.1],[0,0,0],[]])
if __name__=='__main__':unittest.main()
