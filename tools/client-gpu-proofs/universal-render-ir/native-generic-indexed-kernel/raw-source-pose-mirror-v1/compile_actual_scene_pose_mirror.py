#!/usr/bin/env python3
"""Lossless-to-GPU compact endpoint transport mirror from actual original
binary64 source pose receipt. No source/interpolated matrix; raw source
render clock stays explicitly witnessed captured phase. Upstream exact
binary64 raw endpoint receipt retained; GPU input words verified equal to
prior original raw-f64 decoder using independent exact IEEE controls.
"""
import argparse,json,pathlib,hashlib,struct,sys,math
import numpy as np
P=pathlib.Path
sha=lambda b:hashlib.sha256(b).hexdigest()
F=lambda n:struct.unpack('<f',struct.pack('<I',int(n)&0xffffffff))[0]
B=lambda n:struct.unpack('<I',struct.pack('<f',n))[0]
def need(x,m):
 if not x:raise ValueError(m)
def js(p):return json.loads(p.read_bytes())
def main():
 a=argparse.ArgumentParser(description=__doc__)
 for name in ('raw_pose_wire','original_source_endpoints','raw_f64_proof','raw_f64_module','source_fixture','gkl_module','palette','candidate','out'):a.add_argument(name,type=P)
 a.add_argument('--native-driver-proof',type=P)
 a=a.parse_args();a.out.mkdir(parents=True,exist_ok=True)
 sys.path.insert(0,str(a.gkl_module.parent));import compile_gkl_context as g
 sys.path.insert(0,str(a.raw_f64_module.parent));import verify_raw_scene_pose_f32_lowering as raw
 from prove_actual_source_render_pose import slerp as native_slerp
 proof=js(a.raw_f64_proof);need(proof['exactIEEE754Float32Conversions']>=100000 and proof['exactSourceIntegerFractionSplits']>=80000,'independent exact source f64 GPU input proof missing')
 receipt=js(a.raw_pose_wire/'receipt.json');source=js(a.original_source_endpoints)
 need(receipt['sourceOriginalPoseProofSHA256']==sha(a.original_source_endpoints.read_bytes())and receipt['sourceGIKAffineWordsExplicitlyAbsent']and source['actualSourceFrameEndpointsExact']==4,'exact actual source binary64 upstream authority')
 palette=js(a.palette)['packetBytes'];inv={b:i for i,b in enumerate(palette)};need(len(inv)==192,'actual stock raw palette')
 data=(a.raw_pose_wire/receipt['sourceGKPPageFile']).read_bytes();need(sha(data)==receipt['sourceGKPPageSHA256'],'original raw source B64 pose page changed')
 sym=bytearray(inv[x]for x in data);fw=[g.rd(sym,15600+5*i)for i in range(40)];need(fw[1]==2 and fw[33]==0 and all(x==0 for x in fw[11:29]),'prior source data-only B64 pose page expected')
 gkl=[g.rd(sym,fw[38]+5*i)for i in range(16)];at=receipt['rawSourceGKPAt'];w=[g.rd(sym,at+5*i)for i in range(77)]
 need(w[:2]==[0x43494750,1] and w[76]==g.fnv(w[:76]) and gkl[13]==at+385 and gkl[14]==15,'source original raw pose wire ABI')
 plot=tuple(struct.unpack('<i',struct.pack('<I',x))[0]for x in w[18:21]);cell=tuple(struct.unpack('<i',struct.pack('<I',x))[0]for x in w[21:24])
 events=[json.loads(l)for l in (a.source_fixture/'native-visual-source.jsonl').open()]
 def mirror(words):
  pos=[raw.split(x)for x in words[:3]];rot=[raw.conv(x)for x in words[3:7]];scale=[raw.conv(x)for x in words[7:10]]
  pv=[raw.split(x)for x in words[10:13]]
  need(all(x is not None for x in pos+rot+scale+pv)and all(F(x)==1 for x in scale),'source actual native endpoint input outside known source scale/coordinate domain')
  # EXACT lowered mirror of prior raw B64 shader decode:
  # raw integer plot difference then source correctly rounded fraction F32.
  pivot=[B(np.float32(np.float32(a-plot[i])+np.float32(F(b))))for i,(a,b)in enumerate(pv)]
  return [*(a&0xffffffff for a,b in pos),*(b for a,b in pos),*rot,*scale,*pivot]
 proofRows=[];payload=bytearray();selected=None
 for row in source['sourceActualFrameEndpointRows']:
  bs=b''.join(bytes.fromhex(x)for x in row['sourceExactRawBinary64EndpointWordsHex']);need(len(bs)==208,'exact original source raw binary64 upstream endpoint length')
  ws=struct.unpack('<26Q',bs);m0,m1=mirror(ws[:13]),mirror(ws[13:]);payload.extend(struct.pack('<32I',*(m0+m1)))
  fr=next(x for x in events if x.get('visualEvent')=='actual-source-rendered-frame'and x['frameIndex']==row['sourceFrame'])
  pos=np.array(fr['actualCameraXYZ']);cam=np.floor(pos).astype(int);camFrac=raw.v3(pos-cam)
  def decode(m):
   anchor=np.array([struct.unpack('<i',struct.pack('<I',u))[0]for u in m[:3]])
   trans=(raw.v3(anchor-cam)+raw.v3([F(u)for u in m[3:6]])-camFrac).astype(np.float32)
   return trans,raw.v3([F(u)for u in m[6:10]]),raw.v3([F(u)for u in m[13:16]])
  old0=raw.endpoint(struct.unpack('<13d',bs[:104]),plot,cam,camFrac)
  old1=raw.endpoint(struct.unpack('<13d',bs[104:]),plot,cam,camFrac)
  got0,got1=decode(m0),decode(m1)
  need(all(np.array_equal(a.view(np.uint32),b.view(np.uint32))for a,b in zip(old0+old1,got0+got1)),'source exact GPU input mirror differs from independently verified binary64 decode')
  t=raw.f(F(row['sourceNativePartialTickF32Bits']))
  def transform(a,b):
   q=raw.slerp(a[1],b[1],t);translation=raw.vlerp(a[0],b[0],t);pivot=raw.vlerp(a[2],b[2],t)
   M=np.column_stack([raw.basis(q,raw.v3([int(i==j)for i in range(3)]))for j in range(3)]).astype(np.float32)
   return (translation+M@(raw.v3(cell)-pivot)).astype(np.float32),M
  oldOrigin,oldM=transform(old0,old1);newOrigin,newM=transform(got0,got1)
  need(np.array_equal(oldOrigin.view(np.uint32),newOrigin.view(np.uint32))and np.array_equal(oldM.view(np.uint32),newM.view(np.uint32)),'source exact client render pose math changed')
  proofRows.append({'sourceActualFrame':row['sourceFrame'],'sourceOriginalRawBinary64SHA256':sha(bs),'sourceExactGPUMirrorSHA256':sha(struct.pack('<32I',*(m0+m1))),
   'exactOriginalGPUMirrorEndpointWords':32,'exactIndependentGPUInputFloatWords':20,'exactOriginalGPUInterpolatedOriginMatrixWords':12,
   'sourceNativeLogicalTick0':row['sourceLogicalTick0'],'sourceNativeLogicalTick1':row['sourceLogicalTick1'],'sourceNativeRawRenderPartialBits':row['sourceNativePartialTickF32Bits']})
  if row['sourceFrame']==104:
   need(bs==struct.pack('<52I',*w[24:76]),'actual source original binary64 source wire differs from upstream receipt');selected=m0+m1
 need(selected is not None and len(selected)==32,'actual source frame104 exact GPU input mirror missing')
 q=w[:24];q[1]=2;q.extend(selected);q.append(g.fnv(q));need(len(q)==57,'GKP2 wire size')
 body=g.words(q);newEnd=at+len(body);sym[at:at+385]=body+bytes(385-len(body));gkl[13]=newEnd;gkl[15]=g.fnv(gkl[:15]);sym[fw[38]:fw[38]+80]=g.words(gkl)
 packSHA=hashlib.sha1(a.candidate.read_bytes()).hexdigest()
 if a.native_driver_proof:
  p=js(a.native_driver_proof);need(p['actualDriverCompileLinkPassed']and p['actualNativeNvidiaDriverVerified']and p['exactPackSHA1']==packSHA,'exact candidate actual native driver link proof required')
  fw[33]=2
 fw[39]=g.fnv(fw[:39]);sym[15600:15800]=g.words(fw)
 need([g.rd(sym,at+5*i)for i in range(57)]==q,'exact compact GPU input mirror map roundtrip')
 packet=bytes(palette[x]for x in sym);need(bytes(inv[x]for x in packet)==bytes(sym),'actual native map byte roundtrip')
 original=bytes(inv[x]for x in data);end=g.rd(sym,22*5)
 need(original[:end]==sym[:end]and original[gkl[8]:at]==sym[gkl[8]:at]and all(x==0 for x in fw[11:29]),'source original geometry/light/context or CPU affine changed')
 # Clock mode only original actual frame witnessed: target live mode and
 # malformed phase/clock receipt are explicitly unadmitted.
 def clock_valid(r):
  return r[15]==1 and r[16]==1 and r[17]!=0 and r[12]==(r[10]+1)&0xffffffff and r[13]==(r[11]+int(r[12]==0))&0xffffffff and 0<=F(r[14])<=1
 need(clock_valid(q),'actual source raw captured phase mismatch')
 refusals=0
 for ix,v in ((15,2),(15,0),(16,2),(17,0),(12,q[12]+1),(13,q[13]+1),(14,0xffffffff),(14,B(-.1)),(14,B(1.1))):
  z=list(q);z[ix]=v;z[56]=g.fnv(z[:56]);need(not clock_valid(z),'unqualified source live/invalid clock admitted');refusals+=1
 name='burner-compact-original-endpoint-mirror-'+('mode2-private'if fw[33]==2 else 'data-only')+'.map'
 (a.out/name).write_bytes(packet);(a.out/'all-actual-source-endpoint-gpu-mirrors.u32le').write_bytes(payload)
 result={'scope':__doc__,'candidatePackSHA1':packSHA,'sourceOriginalRawBinary64PoseReceiptSHA256':sha(a.original_source_endpoints.read_bytes()),'sourceOriginalRawF64IndependentProofSHA256':sha(a.raw_f64_proof.read_bytes()),
  'actualSourceFrameEndpointMirrorRows':proofRows,'actualSourceFramesOriginalGPUInputEquivalent':len(proofRows),'exactOriginalGPUInputWords':sum(x['exactOriginalGPUMirrorEndpointWords']for x in proofRows),
  'exactOriginalClientInterpolatedOriginMatrixWords':sum(x['exactOriginalGPUInterpolatedOriginMatrixWords']for x in proofRows),'sourceClockGuardRefusals':refusals,'sourceWireOriginalBinary64UpstreamRetained':True,
  'sourceGpuMirrorExactRawWordsPerEndpoint':16,'nativeGKPOriginalF64InputSymbols':385,'nativeGKPMirrorInputSymbols':285,'sourceOriginalImmutableGeometryAndRawLightUnchanged':True,
  'sourceServerAffineOrPoseInterpolation':False,'targetLiveClockAdmitted':False,'runtimePrivateMode2Admitted':fw[33]==2,'actualNativeTargetRenderYet':False,'sourceGPUMirrorMapPath':name,'sourceGPUMirrorMapSHA256':sha(packet)}
 (a.out/'receipt.json').write_text(json.dumps(result,indent=2)+'\n');print({k:v for k,v in result.items()if k!='actualSourceFrameEndpointMirrorRows'})
if __name__=='__main__':main()
