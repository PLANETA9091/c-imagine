#!/usr/bin/env python3
"""Actual original source native logical binary64 tick endpoints and actual
render partial-tick raw clock; independent original native JOML SLERP/lerp
oracle. No source matrix or posed vertices enter the wire.
"""
import argparse,json,pathlib,math,struct,hashlib
P=pathlib.Path
sha=lambda b:hashlib.sha256(b).hexdigest()
F=lambda n:struct.unpack('<f',struct.pack('<I',int(n)&0xffffffff))[0]
def need(x,m):
 if not x:raise ValueError(m)
def vals(p):return [*p['position'],*p['quaternionXYZW'],*p['scale'],*p['rotationPoint']]
def slerp(a,b,t):
 # Actual installed original JOML uses nested unfused fma dot, raw
 # endpoint quaternion, sign-aware slerp with native 1e-6 threshold.
 d=a[0]*b[0]+(a[1]*b[1]+(a[2]*b[2]+a[3]*b[3]));ad=abs(d)
 if 1-ad>1e-6:
  sinSq=1-ad*ad;inv=1/math.sqrt(sinSq);angle=math.atan2(sinSq*inv,ad)
  wa=math.sin((1-t)*angle)*inv;wb=math.sin(t*angle)*inv
 else:wa=1-t;wb=t
 if d<0:wb=-wb
 return [wa*x+wb*y for x,y in zip(a,b)]
def lerp(a,b,t):return [x+(y-x)*t for x,y in zip(a,b)]
def native_render(a,b,t):
 return {'position':lerp(a['position'],b['position'],t),'quaternionXYZW':slerp(a['quaternionXYZW'],b['quaternionXYZW'],t),
  'scale':lerp(a['scale'],b['scale'],t),'rotationPoint':lerp(a['rotationPoint'],b['rotationPoint'],t)}
def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('source',type=P);a.add_argument('out',type=P);a=a.parse_args()
 visual=(a.source/'native-visual-source.jsonl').read_bytes();logical=(a.source/'native-source.jsonl').read_bytes()
 rows=[json.loads(l)for l in logical.splitlines()];frames=[json.loads(l)for l in visual.splitlines()]
 endpoints={(x['sceneUUID'],x['clientGameTick']):x for x in rows if x['event']=='native-client-finalized-tick'and x['finalized']}
 result=[];gaps=[]
 for fr in frames:
  if fr.get('visualEvent')!='actual-source-rendered-frame'or not fr.get('actualLightmapRecipeFile')or fr.get('sourceRemoved'):continue
  # The source native actual LightTexture update's sourceEpoch is the native
  # logical client world clock; same actual draw and raw render fraction
  # are captured in this receipt, not inferred from a closest pose.
  e=json.loads((a.source/fr['actualLightmapRecipeFile']).read_bytes())
  need(e['sourceSameActualFramePaletteCapturedAfterDraw']and e['sourceActualDrawFrameIndex']==fr['frameIndex']and e['sourcePlayerTick']==fr['actualRenderTick'],'actual source raw same-frame clock receipt mismatch')
  t=F(e['sourcePartialTickBits']);need(abs(t-fr['actualPartialTick'])<1e-7 and 0<=t<=1,'actual source raw partial mismatch')
  tick=e['sourceEpoch'];scene=fr['sceneUUID'];key=(scene,tick)
  if key not in endpoints or (scene,tick-1)not in endpoints:gaps.append({'frame':fr['frameIndex'],'why':'Actual original consecutive finalized source tick endpoints missing','sourceTick':tick});continue
  x=endpoints[scene,tick-1];y=endpoints[key]
  need(x['clientGameTick']+1==y['clientGameTick'] and x['sceneUUID']==y['sceneUUID']==scene,'source actual logical history discontinuity')
  a0,a1=x['pose'],y['pose'];out=native_render(a0,a1,t)
  draws=fr['nativeSourceDrawReceipts'];actual=draws[0]['actualNativeCachedRenderPose']
  need(all(d['actualNativeCachedRenderPose']==actual for d in draws),'source native draw cohort render pose differs')
  errors={k:max(abs(v-w)for v,w in zip(out[k],actual[k]))for k in out}
  if max(errors.values())>1e-8:
   gaps.append({'frame':fr['frameIndex'],'why':'actual original raw endpoints do not reproduce native cached draw under same source clock','sourceTick':tick,'errors':errors});continue
  row={'sourceFrame':fr['frameIndex'],'sourceSceneUUID':scene,'sourceLogicalTick0':tick-1,'sourceLogicalTick1':tick,
    'sourceNativePartialTickF32Bits':int(e['sourcePartialTickBits'])&0xffffffff,'sourceLogicalEndpointSequence0':x['sequence'],'sourceLogicalEndpointSequence1':y['sequence'],
    'sourceExactRawBinary64EndpointWordsHex':[struct.pack('<13d',*vals(p)).hex()for p in (a0,a1)],
    'sourceOriginalRawEndpointState0':a0,'sourceOriginalRawEndpointState1':a1,
    'sourceActualNativeRenderPoseOracleErrors':errors,'sourceActualNativeGeometryRevision':fr['actualSourceClientGeometrySha256'],
    'sourceRawOriginalLogicalEndpointGeometryRevisions':[x['geometrySha256'],y['geometrySha256']],
    'sourceClockAuthority':'actual source native same-frame LightTexture source epoch + original render partial; source finalized consecutive logical tick records',
    'sourceNativeCachedRenderPoseUsedAsOracleOnly':True}
  result.append(row)
 need(result and result[0]['sourceFrame']==104,'required actual source original frame104 endpoint receipt missing')
 r={'schema':'cim.native-source-render-pose-binary64-endpoints.v1','scope':__doc__,'sourceNativeVisualCaptureSHA256':sha(visual),'sourceNativeLogicalCaptureSHA256':sha(logical),
  'actualSourceFrameEndpointsExact':len(result),'sourceActualFrameEndpointRows':result,'explicitSourceClockGaps':gaps,
  'sourceServerPacketAdaptivePointerLiveClockAdmitted':False,'targetLiveClockAdmitted':False,'sourceOutputMatrixTransported':False}
 a.out.write_text(json.dumps(r,indent=2)+'\n');print({k:v for k,v in r.items()if k!='sourceActualFrameEndpointRows'})
if __name__=='__main__':main()
