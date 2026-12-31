#!/usr/bin/env python3
"""Lossless actual original source binary64 pose endpoint wire binding to
private authenticated GKL raw moving lighting source. No source matrix or
posed vertex data. Only frame104 has matching prior actual raw GKL lighting;
all other true source pose rows remain independent data-only controls.
"""
import argparse,json,pathlib,struct,hashlib,math,sys
P=pathlib.Path
sha=lambda b:hashlib.sha256(b).hexdigest()
F=lambda n:struct.unpack('<f',struct.pack('<I',int(n)&0xffffffff))[0]
def need(x,m):
 if not x:raise ValueError(m)
def js(p):return json.loads(p.read_bytes())
def main():
 a=argparse.ArgumentParser(description=__doc__)
 for name in ('source_inputs','pose_proof','active_gkl','source_context','source_fixture','gkl_module','palette','candidate','out'):a.add_argument(name,type=P)
 a.add_argument('--native-driver-proof',type=P)
 a=a.parse_args();a.out.mkdir(parents=True,exist_ok=True)
 sys.path.insert(0,str(a.gkl_module.parent));import compile_gkl_context as g
 r=js(a.active_gkl/'receipt.json');orig=js(a.source_inputs/'receipt.json');poses=js(a.pose_proof);side=js(a.source_context)
 need(r['runtimePrivateMode2Admitted'] and r['originalSourceDataOnlyReceiptSHA256']==sha((a.source_inputs/'receipt.json').read_bytes()) and r['sourceActualSourceSceneUUID']==orig['sourceActualFixtureLifetime'],'previous exact authenticated source GKL mode2 witness required')
 need(poses['sourceNativeVisualCaptureSHA256']==sha((a.source_fixture/'native-visual-source.jsonl').read_bytes()) and poses['sourceNativeLogicalCaptureSHA256']==sha((a.source_fixture/'native-source.jsonl').read_bytes()),'actual original source native pose receipt changed')
 row=next(x for x in poses['sourceActualFrameEndpointRows']if x['sourceFrame']==104)
 need(row['sourceSceneUUID']==r['sourceActualSourceSceneUUID'] and row['sourceActualNativeGeometryRevision']==side['sourceRawVisibilityWitness']['originalNativeModelRevisionSHA256'],'actual source raw pose and immutable mesh revision mismatch')
 env=side['sourceRawLightEnvironment'];need(row['sourceLogicalTick1']==env['sourceEpoch']and row['sourceNativePartialTickF32Bits']==env['sourcePartialTickBits']&0xffffffff and env['sourceActualDrawFrameIndex']==row['sourceFrame'],'actual source raw pose/light clock epoch mismatch')
 palette=js(a.palette)['packetBytes'];inv={b:i for i,b in enumerate(palette)};need(len(inv)==192,'actual stock raw native palette')
 old=(a.active_gkl/r['rawPagePath']).read_bytes();need(sha(old)==r['sourceActualNativeMapSHA256'],'source authenticated GKL active map changed');raw=bytearray(inv[x]for x in old)
 fw=[g.rd(raw,15600+5*i)for i in range(40)];need(fw[1]==2 and fw[33]==2 and fw[39]==g.fnv(fw[:39]),'source previous GKL ABI')
 start=fw[38];h=[g.rd(raw,start+5*i)for i in range(16)];need(h[14]==7 and h[15]==g.fnv(h[:15]),'source previous moving light GKL ABI')
 poseAt=h[13];need(g.rd(raw,h[12]+95)==0 and poseAt==h[12]+100 and poseAt+385<=15600 and not any(raw[poseAt:poseAt+385]),'source GKP raw pose extension capacity')
 p0=side['sourceOriginalRawPoseAuthority'];plot=list(map(int,p0['sourcePlotOrigin']));cell=list(map(int,p0['sourceNativeLocalCell']))
 need(len(plot)==len(cell)==3 and plot==p0['sourcePlotOrigin']and cell==p0['sourceNativeLocalCell'],'actual source native plot/local cell integer authority')
 packSHA=hashlib.sha1(a.candidate.read_bytes()).hexdigest();clockHash=int(sha(json.dumps(env,sort_keys=True,separators=(',',':')).encode())[:8],16)
 w=[0x43494750,1,fw[2],fw[6],fw[37],fw[4],*fw[7:11],row['sourceLogicalTick0']&0xffffffff,row['sourceLogicalTick0']>>32,row['sourceLogicalTick1']&0xffffffff,row['sourceLogicalTick1']>>32,
    row['sourceNativePartialTickF32Bits'],1,1,clockHash,*map(g.U,plot),*map(g.U,cell)]
 endpoints=b''.join(bytes.fromhex(q)for q in row['sourceExactRawBinary64EndpointWordsHex']);need(len(w)==24 and len(endpoints)==208,'exact two raw source 13×binary64 endpoints')
 w.extend(struct.unpack('<52I',endpoints));w.append(g.fnv(w));need(len(w)==77,'GKP wire size')
 body=g.words(w);raw[poseAt:poseAt+len(body)]=body;h[13]+=len(body);h[14]=15;h[15]=g.fnv(h[:15]);raw[start:start+80]=g.words(h)
 # No server/source-derived affine/pivot matrix output survives.
 fw[11:29]=[0]*18;fw[33]=0
 if a.native_driver_proof:
  proof=js(a.native_driver_proof)
  need(proof['actualNativeNvidiaDriverVerified']and proof['actualDriverCompileLinkPassed']and proof['exactPackSHA1']==packSHA,'exact actual native driver shader gate required')
  fw[33]=2
 fw[39]=g.fnv(fw[:39]);raw[15600:15800]=g.words(fw)
 actual=[g.rd(raw,poseAt+5*i)for i in range(77)];need(actual==w and struct.pack('<52I',*actual[24:76])==endpoints and all(x==0 for x in fw[11:29]),'lossless original source native binary64 raw pose roundtrip')
 packet=bytes(palette[x]for x in raw);need(bytes(inv[x]for x in packet)==bytes(raw),'exact stock packet native palette roundtrip')
 geomEnd=g.rd(raw,22*5);need(packet[:geomEnd]==old[:geomEnd],'source original immutable mesh changed')
 oldsyms=bytes(inv[x]for x in old);# authoritative raw optical, source material and source environment facts unchanged
 need(raw[h[8]:poseAt]==oldsyms[h[8]:poseAt],'actual source raw GKL light/optics changed')
 name='burner-raw-binary64-source-pose-' + ('mode2-private'if fw[33]==2 else 'data-only')+'.map'
 (a.out/name).write_bytes(packet)
 result={'schema':'cim.gkp.raw-source-binary64-pose-page.v1','scope':__doc__,'candidatePackSHA1':packSHA,'sourceOriginalPoseProofSHA256':sha(a.pose_proof.read_bytes()),
  'sourceActualSourceSceneUUID':row['sourceSceneUUID'],'sourceActualOriginalSourceFrame':row['sourceFrame'],'sourceActualLogicalTick0':row['sourceLogicalTick0'],'sourceActualLogicalTick1':row['sourceLogicalTick1'],
  'sourceActualRawPartialTickBits':row['sourceNativePartialTickF32Bits'],'sourceExactRawEndpointBytes':len(endpoints),'sourceExactRawEndpointSHA256':sha(endpoints),'rawSourceGKPAt':poseAt,'sourceGKPWords':77,
  'sourceSourceRawMode2LightOpticalPayloadUnchanged':True,'sourceGIKAffineWordsExplicitlyAbsent':True,'sourceOriginalImmutableGeometryBytesUnchanged':geomEnd,
  'sourceGKPPageSHA256':sha(packet),'sourceGKPPageFile':name,'actualSourceRenderClockQAOnly':True,'targetLiveClockAdmitted':False,'runtimePrivateMode2Admitted':fw[33]==2,'actualNativeTargetRenderYet':False,'actualNativeDriverProofSHA256':sha(a.native_driver_proof.read_bytes())if a.native_driver_proof else None}
 (a.out/'receipt.json').write_text(json.dumps(result,indent=2)+'\n');print(result)
if __name__=='__main__':main()
