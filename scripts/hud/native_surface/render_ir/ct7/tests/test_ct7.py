import pathlib,sys,unittest,tempfile,subprocess
ROOT=pathlib.Path(__file__).resolve().parents[1];sys.path.insert(0,str(ROOT))
from compile_wrapper_profile import digits4,profile
from compile_native_ct_resident_tail import digits,words,fnv
import compose_generic_native_ct7_v2 as compose
import upgrade_generic_native_ct7_v3 as upgrade
def dec(b):
 out=0
 for x in b:out=out*192+x
 return out
def leaf(i,layer):
 return {'sourceChildId':i,'sourceNeutralLeafComplete':True,'sourceRenderLayerPolicy':'fixedOriginalSourceResource','sourceRepresentativeNativeLayers':[{'nativeChunkLayerOrdinal':layer}]}
def graph(nodes,root,masks=None):
 return {'sourceObjectNodes':nodes,'sourceNativeStateRoots':{'17':{'sourceRootResourceId':root,'sourceStaticNativeSelectorCacheMasks':masks or {}}}}
class CT7Pure(unittest.TestCase):
 def test_base192(self):
  for x in (0,1,191,192,65535,0xffffff):self.assertEqual(dec(digits4(x)),x)
  for x in (0,191,0xffffffff):self.assertEqual(dec(digits(x,5)),x)
  self.assertRaises(AssertionError,digits,192**4,4)
  self.assertEqual(fnv([]),0x811c9dc5)
  self.assertEqual(fnv([1]),0x040c5b8c)
 def test_immutable_direct_leaf(self):
  g=graph({'3':{'operator':'childUnbound'}},3);b,p=profile(g,[leaf(3,0)],17)
  self.assertEqual(dec(b[:4]),0x575450); self.assertEqual(p['actualLocalLeafIdentityOrder'],[3]); self.assertEqual(p['sourceLeafPolicyMasks'],[1])
 def test_native_multipart_order_and_mask(self):
  g=graph({'3':{'operator':'childUnbound'},'5':{'operator':'childUnbound'},'8':{'operator':'ordered_selector_children_reseed','orderedChildren':[{'sourceChildId':5},{'sourceChildId':3}]}},8,{'8':[2]})
  b,p=profile(g,[leaf(3,2),leaf(5,0)],17);self.assertEqual(p['actualLocalLeafIdentityOrder'],[5,3]);self.assertEqual(p['sourceLeafPolicyMasks'],[1,4]);w=[dec(b[i:i+4])for i in range(0,p['profileWords']*4,4)]
  state=w[6];self.assertEqual(w[state],17);self.assertEqual(w[w[state+2]],2)
 def test_weighted_candidates_not_selected(self):
  g=graph({'3':{'operator':'childUnbound'},'5':{'operator':'childUnbound'},'8':{'operator':'ordered_weighted_child','orderedChildren':[{'sourceChildId':5,'weight':3},{'sourceChildId':3,'weight':1}],'totalWeight':4}},8)
  b,p=profile(g,[leaf(3,0),leaf(5,0)],17);self.assertEqual(p['actualLocalLeafIdentityOrder'],[5,3]);self.assertEqual(p['sourceRootOperator'],'ordered_weighted_child')
 def test_named_composite_order(self):
  g=graph({'3':{'operator':'childUnbound'},'5':{'operator':'childUnbound'},'8':{'operator':'ordered_named_children_shared_rng','orderedChildren':[{'sourceChildId':5,'sourceChildName':'shaft'},{'sourceChildId':3,'sourceChildName':'casing'}]}},8)
  b,p=profile(g,[leaf(3,2),leaf(5,0)],17);self.assertEqual(p['sourceNeutralRootNamedChildNames'],['shaft','casing'])
 def test_strict_stage_refusal(self):
  self.assertRaises(AssertionError,compose.once,'abc','x','z')
  self.assertRaises(AssertionError,compose.once,'aa','a','z')
  self.assertEqual(compose.once('abc','b','z'),'azc')
  self.assertRaises(AssertionError,compose.v,'#version 330\n')
 def test_strict_v3_upgrade_and_unchanged_sections(self):
  m=(ROOT/"native-original-ctmodel-neutral-v2/native_ct_context_profile_v2.glsl").read_text();s="before\n"+m+"\n"+upgrade.END+"\nafter"
  n=upgrade.upgrade(s);self.assertTrue(n.startswith("before\n"));self.assertTrue(n.endswith(upgrade.END+"\nafter"));self.assertIn("uint roofHeight;",n);self.assertRaises(AssertionError,upgrade.upgrade,n)
 def test_no_inplace_stage(self):
  with tempfile.TemporaryDirectory()as d:
   r=subprocess.run([sys.executable,str(ROOT/'compose_generic_native_ct7_v2.py'),'--parent',d,'--out',d],capture_output=True);self.assertNotEqual(r.returncode,0)
if __name__=='__main__':unittest.main()
