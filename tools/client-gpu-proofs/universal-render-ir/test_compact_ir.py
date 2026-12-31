import json,pathlib,sys,unittest
from PIL import Image
from emit_compact_ir import *
P=pathlib.Path(sys.argv.pop(1));D=pathlib.Path(sys.argv.pop(1))
class CompactTest(unittest.TestCase):
 def setUp(self):
  self.ir=load(P/'resource-ir.json');self.lock=load(P/'slot-lock.json');self.rs=load(D/'resource-slots.json')['texture_resources']
  self.raw=(D/'dictionary.u24').read_bytes();self.words=decode(self.raw);self.h=self.words[:12]
 def test_exact_native_resource_references(self):
  h=self.h;magic,abi,nr,nm,nd,rs,ms,ds,end,*strides=h
  self.assertEqual((magic,abi,nr,nm,nd), (MAGIC,ABI,6451,9332,13971));self.assertEqual(strides,[4,6,2])
  self.assertEqual(end,len(self.words))
  for rid,t in self.ir['textures'].items():
   i=rs+self.rs[rid]*4
   self.assertEqual(self.words[i:i+4],[self.lock['textures'][t['content']],int(t['animated']),t['source']['width'],t['source']['height']])
  for rid,m in self.ir['models'].items():
   i=ms+self.lock['models'][rid]*6
   start,count,gate,flags,program,missing=self.words[i:i+6]
   self.assertEqual(program,UNBOUND)
   self.assertEqual((gate,flags,missing),(GATES[m['resource_gate']],int(m['time_dependent_texture']),len(m['unresolved_textures'])))
   expected={}
   for role,refs in m['roles'].items():
    for ref in refs:
     if ref in self.rs:expected[self.rs[ref]]=expected.get(self.rs[ref],0)|ROLES[role]
   self.assertEqual(count,len(expected))
   got={self.words[ds+2*j]:self.words[ds+2*j+1]for j in range(start,start+count)}
   self.assertEqual(got,expected)
 def test_png_no_color_or_alpha_data_loss(self):
  im=Image.open(D/'dictionary.png');self.assertEqual(im.mode,'RGB')
  raw=im.tobytes();self.assertEqual(raw[:len(self.raw)],self.raw);self.assertEqual(set(raw[len(self.raw):]),{0})
 def test_u24_bounds(self):
  self.assertEqual(decode(encode([0,1,255,256,65535,65536,0xffffff])),[0,1,255,256,65535,65536,0xffffff])
  for bad in (-1,0x1000000,False,1.3):
   with self.assertRaises(AssertionError):encode([bad])
  with self.assertRaises(AssertionError):decode(b'ab')
if __name__=='__main__':unittest.main()
