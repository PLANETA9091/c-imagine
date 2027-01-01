#!/usr/bin/env python3
"""Synthetic byte-level contract controls only; no fabricated native receipt claim."""
import tempfile,unittest,struct,json,copy,pathlib,uuid
from compile_terminal_mesh_ir import *
class Test(unittest.TestCase):
 def setUp(self):self.tmp=tempfile.TemporaryDirectory();self.p=pathlib.Path(self.tmp.name)
 def tearDown(self):self.tmp.cleanup()
 def source(self,explicit=False,unknown=False):
  p=self.p/'capture';p.mkdir();fmt=[]
  for i,(use,idx,typ,n,off,size)in enumerate([('POSITION',0,'FLOAT',3,0,12),('COLOR',0,'UBYTE',4,12,4),('UV',0,'FLOAT',2,16,8),('UV',1,'SHORT',2,24,4),('UV',2,'SHORT',2,28,4),('NORMAL',0,'BYTE',3,32,3)]+([('GENERIC',0,'FLOAT',1,36,4)]if unknown else[])):fmt.append(dict(semantic=use+str(idx),nativeElementId=i,nativeElementIndex=idx,type=typ,usage=use,count=n,byteOffset=off,byteExtent=size))
  raw=b''.join(struct.pack('<fffBBBBffHHHHbbbB',i+.5,i*.25,-i,1,2,3,255,.125,.875,7,9,240,96,-12,0,127,99)+(struct.pack('<f',.3)if unknown else b'')for i in range(4));(p/'v.bin').write_bytes(raw)
  scope={'1':dict(sourceLifetime=str(uuid.uuid4()),sourceRegistrySHA256='1'*64,resourceGenerationSHA256='2'*64,sourceEpoch=42,sourceKind='FIXTURE_ONLY',sourceKey='synthetic-receipt-control')};r=dict(sourceScope=1,originalFirstVertex=0,originalVertexCount=4,nativeVertexBinaryFile='v.bin',nativeVertexSHA256=sha(raw));m=dict(nativeVertexCount=4,nativeVertexStrideBytes=40 if unknown else 36,nativeByteOrder='LITTLE_ENDIAN',nativeVertexFormat=fmt,nativePrimitiveMode='QUADS',nativePrimitiveLength=4,nativePrimitiveStride=4,nativeConnectedPrimitives=False,nativeIndexType='SHORT',nativeIndexCount=6,nativeIndexByteOrder='LITTLE_ENDIAN'if explicit else'NATIVE_SEQUENTIAL',nativeIndexAuthority='ORIGINAL_NATIVE_EXPLICIT_BUFFER'if explicit else'ORIGINAL_NATIVE_SEQUENTIAL_MODE',sourceOwnsEntireNativeVertexBuffer=True,sourceSingleScope=True,independentPrimitiveRangesStructurallyQualified=True,nativeRenderType={'known':True},sourceComputedVisibility=False,actualOriginalSequentialIndexProgram={'known':True,'sourceMode':'QUADS','nativeGeneratorVertexStride':4,'nativeGeneratorIndexStride':6,'actualRelativeIndexTemplate':[0,1,2,2,3,0],'actualOwnedGroupsVerified':1,'originalSourceEngineClassResourceSHA256':'3'*64,'nativeGlStorageReadOrModified':False})
  identity=[0]*16;state=dict(nativeShaderAuthority=False,nativeModelViewF32Bits=identity,nativeProjectionF32Bits=identity,nativeTextureMatrixF32Bits=identity,actualGlobalGlStateComplete=False);draw=dict(kind='actualOriginalTerminalNativeDrawReturn',nativeUploadSequence=1,nativeDrawSequence=1,originalVertexInputMetadata=m,actualNativeDrawState=state,sourceScopeIdentities=scope,sourceComputedVisibility=False,targetVisualAdmitted=False,originalOwnedVertexRanges=[r],sourceResourceFileEvidenceGenerationBound=True,actualSourceTextureResourceEvidence=[])
  if explicit:
   idx=struct.pack('<6H',2,3,0,0,1,2);(p/'ix.bin').write_bytes(idx);draw.update(nativeExplicitIndexBinaryFile='ix.bin',nativeExplicitIndexSHA256=sha(idx))
  (p/'draws.jsonl').write_text(json.dumps(draw)+'\n');return p,draw
 def test_exact_v9_and_sequential(self):
  p,d=self.source();out=self.p/'o';r=compile_ir(p,out,sha((p/'draws.jsonl').read_bytes()));self.assertEqual(r['exactCIJ1GeometryInputPrograms'],1);program=r['sourceDraws'][0]['commonCIJ1GeometryInputPrograms'][0];v=struct.unpack('<36I',(out/program['nativeV9File']).read_bytes());self.assertEqual(v[3],0xff030201);self.assertEqual(v[6],(9<<16)|7);self.assertEqual(v[7],(96<<16)|240);self.assertEqual(v[8],0x007f00f4);self.assertEqual(struct.unpack('<6I',(out/program['nativeTriangleFile']).read_bytes()),(0,1,2,2,3,0));self.assertEqual(program['attrs'],511);self.assertFalse(r['targetVisualAdmitted'])
 def test_explicit_canonical_order(self):
  p,d=self.source(True);out=self.p/'o';r=compile_ir(p,out);g=r['sourceDraws'][0]['commonCIJ1GeometryInputPrograms'][0];self.assertEqual(struct.unpack('<6I',(out/g['nativeTriangleFile']).read_bytes()),(2,3,0,0,1,2))
 def test_raw_hash_corruption(self):
  p,d=self.source();(p/'v.bin').write_bytes(b'corrupt');self.assertRaises(ValueError,compile_ir,p,self.p/'o')
 def test_explicit_index_out_of_range(self):
  p,d=self.source(True);raw=struct.pack('<6H',2,3,4,0,1,2);(p/'ix.bin').write_bytes(raw);d['nativeExplicitIndexSHA256']=sha(raw);(p/'draws.jsonl').write_text(json.dumps(d)+'\n');self.assertRaises(ValueError,compile_ir,p,self.p/'o')
 def test_extra_attribute_retains_typed_no_v9(self):
  p,d=self.source(unknown=True);r=compile_ir(p,self.p/'o');self.assertEqual(r['sourceNativeDrawsVerified'],1);self.assertEqual(r['exactCIJ1GeometryInputPrograms'],0);self.assertEqual(r['sourceDrawsWithUnresolvedGeometry'],1)
 def test_unknown_sequential_program(self):
  p,d=self.source();m=d['originalVertexInputMetadata'];m['actualOriginalSequentialIndexProgram']={'known':False};m['independentPrimitiveRangesStructurallyQualified']=False;(p/'draws.jsonl').write_text(json.dumps(d)+'\n');r=compile_ir(p,self.p/'o');self.assertEqual(r['exactCIJ1GeometryInputPrograms'],0)
 def test_foreign_capture_hash(self):
  p,d=self.source();self.assertRaises(ValueError,compile_ir,p,self.p/'o','0'*64)
if __name__=='__main__':unittest.main()
