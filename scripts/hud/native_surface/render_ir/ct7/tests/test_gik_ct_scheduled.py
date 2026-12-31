import pathlib,sys,unittest
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]))
from compile_gik_ct_fact_bank import compile_facts
from compile_gik_ct_source_banks import enc,dec
from compile_gik_native_palette_texture import transcode
from compile_gik_ct_static_relation_catalog import signature

class ScheduledSource(unittest.TestCase):
 def test_original_packed_fact_bits(self):
  r=[123,17,3,63,0,0,33,0x510,0x100000,8,1]
  facts=[0x434354,4,1,0,0,10,21,21,21,0]+r
  lut=b''.join(enc(x,4)for x in [0x434c54,1,123,5,1,1,48,49,122,200,63,6])+bytes([0])
  q=compile_facts(facts,lut);self.assertEqual(len(q),52)
  x=dec(q[40:45]);y=dec(q[45:50]);z=dec(q[50:52])
  self.assertEqual((x&131071,x>>17&3,x>>19&63,x>>25&63,y&65535,y>>16,z>>8),(123,3,63,33,17,0x510,8))
 def test_exact_optical_rank_transcode(self):
  old={'packetBytes':list(range(192))}
  new={'packetBytes':list(reversed(range(192))),'displacementPacketBytes':[17]*64,'keyTablePacketBytes':[23]*256}
  q=bytes([i%192 for i in range(15800)])+bytes(584)
  p=transcode(q,old,new);self.assertEqual(p[:15800],bytes(191-z for z in q[:15800]));self.assertEqual(p[15800:15864],bytes([17]*64));self.assertEqual(p[15864:16120],bytes([23]*256))
  with self.assertRaises(AssertionError):transcode(q[:15800]+bytes([1])+bytes(583),old,new)
 def test_immutable_mode_signature(self):
  a=[10,1,3,63,2,63,0,0,123,8,1];b=[11,2,3,63,0,0,0,0,456,8,1]
  self.assertEqual(signature(1,a,b),(0,))
  self.assertEqual(signature(8,a,b),(456,8))
  self.assertEqual(signature(13,a,b),())
if __name__=='__main__':unittest.main()
