#!/usr/bin/env python3
"""Actual installed source census and append-only/fail-closed controls."""
import unittest,pathlib,json,sys,tempfile,subprocess
from compile_resource_ir import *
SOURCE=pathlib.Path(sys.argv.pop(1))
class IRTest(unittest.TestCase):
 def setUp(self):
  self.models=load(SOURCE/'model-texture-relations.json');self.textures=load(SOURCE/'texture-manifest.json')
 def test_actual_census(self):
  tx={k:texture_descriptor(k,v) for k,v in self.textures.items()}
  md={k:resource_descriptor(k,v,tx) for k,v in self.models.items()}
  self.assertEqual(len(md),9332);self.assertEqual(len(tx),6451)
  self.assertTrue(all(v['program_gate']=='pending_native_render_lowering' and v['visual_parity']=='unverified' for v in md.values()))
  self.assertEqual(md['create:block/andesite_casing']['resource_gate'],'resource_dependency_resolved')
  self.assertEqual(md['ae2:block/cable_bus']['resource_gate'],'runtime_capture_required')
  self.assertEqual(md['minecraft:item/diamond_sword']['resource_gate'],'runtime_special_lowering_required')
  self.assertTrue(tx['minecraft:block/water_still']['animated'])
  self.assertTrue(all(set(m['texture_content']).isdisjoint(m['unresolved_textures']) for m in md.values()))
 def test_append_lock(self):
  a=slot_lock(['b','d','c'],{});self.assertEqual(a,{'b':0,'c':1,'d':2})
  b=slot_lock(['a','d','e'],a);self.assertEqual(b,{'b':0,'c':1,'d':2,'a':3,'e':4})
  self.assertEqual(slot_lock(['e','a','d'],b),b)
  for bad in ({'a':0,'b':0},{'a':1},{'a':-1},{'a':True}):
   with self.assertRaises(AssertionError):slot_lock([],bad)
 def test_content_not_merely_png(self):
  original=self.textures['minecraft:block/water_still'];x=texture_descriptor('x',original);y=texture_descriptor('y',original)
  self.assertEqual(x['content'],y['content'])
  modified=dict(original);modified['metadata']={'animation':{'frametime':99}}
  self.assertNotEqual(x['content'],texture_descriptor('x',modified)['content'])
 def test_missing_never_ready(self):
  x=resource_descriptor('fake',{'surface_faces':['missing:tex'],'particle':None}, {})
  self.assertEqual(x['resource_gate'],'unresolved_dependency');self.assertEqual(x['visual_parity'],'unverified')
 def test_deterministic_recompile(self):
  with tempfile.TemporaryDirectory() as d:
   p=pathlib.Path(d);out=p/'one';again=p/'two';src=p/'src';src.mkdir()
   # Canonically equivalent input file reordering does not change model slots;
   # generation retains precise input-byte provenance on purpose.
   for n in ('model-texture-relations.json','texture-manifest.json','atlas-directives.json'):(src/n).write_bytes((SOURCE/n).read_bytes())
   for dest in (out,again):
    subprocess.run([sys.executable,str(pathlib.Path(__file__).with_name('compile_resource_ir.py')),str(src),str(dest)],check=True,stdout=subprocess.DEVNULL)
   for n in ('resource-ir.json','slot-lock.json','summary.json'):self.assertEqual((out/n).read_bytes(),(again/n).read_bytes())
if __name__=='__main__':unittest.main()
