#!/usr/bin/env python3
"""Actual original source regular LivingEntityRenderer input branch proof, no output pose."""
import argparse,pathlib,json,hashlib,struct,math
p=argparse.ArgumentParser();p.add_argument('source',type=pathlib.Path);p.add_argument('scalar_proof',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
J=lambda p:json.loads(p.read_text());F=lambda x:struct.unpack('<f',struct.pack('<I',x&0xffffffff))[0];B=lambda x:struct.unpack('<I',struct.pack('<f',x))[0];f=lambda x:F(B(x));sha=lambda b:hashlib.sha256(b).hexdigest()
original=J(a.source/'actual-source-entity-frames.json');bob=J(a.scalar_proof);lookup={(r['sourceUUID'],r['sourceFrame']):r for r in bob['witnesses']if r['admitted']}
def wrap(x):
 q=f(math.fmod(x,360.));q=f(q-360.)if q>=180. else q;q=f(q+360.)if q< -180. else q;return q
def lerp(t,a,b):return f(a+f(t*f(b-a)))
def rotlerp(t,a,b):return f(a+f(t*wrap(f(b-a))))
report=[];refused=[]
for row in original:
 key=(row['sourceUUID'],row['sourceFrame'])
 if key not in lookup:continue
 owner=next((x for x in row['sourceOriginalRendererClassResources']if x['sourceClass']=='net.minecraft.client.renderer.entity.LivingEntityRenderer'),None)
 assert owner is not None and owner['sourceClassResourceSha256']=='23e2dc41e5a055a636c2f45d36e143b7daf9875000070e45169986ae24dffbb7' and sha((a.source/'classes'/(owner['sourceClassResourceSha256']+'.class')).read_bytes())==owner['sourceClassResourceSha256']
 e=next(x for x in row['actualOriginalSourceModelAnimationCalls']if x['originalNativeMethod']=='setupAnim');s=row['sourceLivingInputs'];t=F(row['sourcePartialBits']);body,bodyO,head,headO=map(F,s['sourceBodyHeadAnglesF32Bits']);yaw,pitch,yawO,pitchO=map(F,row['sourceYawPitchF32Bits']);bodyYaw=rotlerp(t,bodyO,body);rel=wrap(f(rotlerp(t,headO,head)-bodyYaw));pitch=lerp(t,pitchO,pitch)
 # Actual earlier fixture captured native walkAnimation partial getters, not the
 # object's speedOld primitive. Only the other three args are full raw-field
 # proof; current source structured input hook will capture speedOld directly.
 posRaw,pos,speedRaw,speed=map(F,s['sourceWalkPositionSpeedF32Bits']);pos=f(pos*3)if s['sourceBaby']else pos;speed=min(speed,1.)
 if not (row['sourcePose']=='STANDING' and s['sourceDeathTime']==0 and not e['actualSourcePreMethodNativeModelState']['sourceActualModelPrimitiveState']['net.minecraft.client.model.EntityModel.riding']):
  refused.append({'sourceFrame':row['sourceFrame'],'sourceUUID':row['sourceUUID'],'reason':'native source actual riding or non-standing/dead renderer branch'});continue
 words=[B(pos),B(speed),lookup[key]['actualCalculatedBits'],B(rel),B(pitch)];expected=[v&0xffffffff for v in e['actualSourceMethodArgumentF32Bits']]
 report.append({'sourceFrame':row['sourceFrame'],'sourceUUID':row['sourceUUID'],'actualRawPrimitiveDerivedArgsExact':sum(words[i]==expected[i]for i in (2,3,4)),'actualNativeWalkGetterDerivedArgsExact':sum(words[i]==expected[i]for i in (0,1)),'sourceModelInputsMatch':words==expected})
proof={'scope':'Actual original native LivingEntityRenderer normal non-riding standing source branch. Three setup arguments derived from actual original raw source primitive angle/bob fields; two actual source walk getter outputs still source inputs; GLSL raw full walk object fields prepared, not native verified.','observations':report,'refused':refused,'rawPrimitiveArgsExact':sum(r['actualRawPrimitiveDerivedArgsExact']for r in report),'sourceWalkGetterArgsExact':sum(r['actualNativeWalkGetterDerivedArgsExact']for r in report),'completeObservedMethodArgumentVectorsExact':sum(r['sourceModelInputsMatch']for r in report)}
a.out.write_text(json.dumps(proof,indent=2));print({k:v for k,v in proof.items()if k!='observations'})
