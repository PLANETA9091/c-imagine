import unittest
from emit_packed_native_state_table import packed_word,unpack_word,find_variant,MASK
from compile_native_state_binding import BASE,WORLD_CONTEXT_UNPROVEN,SEED_VARIANT
from emit_compact_ir import UNBOUND
class Packed(unittest.TestCase):
 def test_sentinel_and_boundaries(self):
  for g in (0,1,30000,MASK-2):
   for f in (BASE|WORLD_CONTEXT_UNPROVEN,BASE|WORLD_CONTEXT_UNPROVEN|SEED_VARIANT,127):
    self.assertEqual(unpack_word(packed_word(g,f,MASK-1)),(g,f))
  self.assertEqual(unpack_word(packed_word(UNBOUND,WORLD_CONTEXT_UNPROVEN,MASK-1)),(UNBOUND,WORLD_CONTEXT_UNPROVEN))
 def test_refuse_bad_inputs(self):
  for g,f in ((0,0),(0,128),(UNBOUND,65),(0,64),(MASK,65),(-1,65)):
   with self.assertRaises(AssertionError):packed_word(g,f,30001)
 def test_sparse_missing_and_bounds(self):
  a=[(1,11),(4,14),(7,17),(100,110)]
  for s in range(120):
   self.assertEqual(find_variant(a,s)[0],dict(a).get(s))
  self.assertEqual(find_variant([],0),(None,0))
if __name__=='__main__':unittest.main()
