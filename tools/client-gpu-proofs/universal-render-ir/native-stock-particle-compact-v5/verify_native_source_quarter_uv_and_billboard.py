#!/usr/bin/env python3
"""Independent actual original live source native UV corner and raw lifetime center check; f32 local candidate uses no final source values as inputs. Unknown physical clipping explicit."""
import argparse,pathlib,json,struct,math,collections
import numpy as np
p=argparse.ArgumentParser();p.add_argument('capture',type=pathlib.Path);p.add_argument('page_receipt',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();R=a.capture;receipt=json.loads(a.page_receipt.read_text());origin=np.array(receipt['worldOrigin'],dtype=np.float64);ids={i for page in receipt['pages']for i in page['sourceLifeIds']};f=lambda q:np.float32(struct.unpack('<f',struct.pack('<I',q))[0]);D=lambda q:struct.unpack('<d',struct.pack('<Q',int(q)))[0];F=lambda q:f(q['f32']);FD=lambda q:D(q['f64']);bits=lambda q:struct.unpack('<I',struct.pack('<f',q))[0];fields=lambda x:{k.split(':')[0].split('.')[-1]:v for k,v in x.items()};first={};corner_count=0;uv_count=0;center_ok=0;center_unknown=0;maxerr=0.;source_size=0;unknown_life=0;light_changed=0;max_uv=0.;light={}
for file in sorted(R.glob('frame-*.json')):
 v=json.loads(file.read_text());live={x['sourceParticleLifetimeLocal']:fields(x['rawTypedSourceFields']) for x in v['nativeParticleRows']}
 for t in v['actualNativeSourceTicks']:
  ident=t['actualNativeParticleLifetimeId'];
  if ident in ids and ident not in first:first[ident]=fields(t['actualSourcePreTickRawFields'])
 for draw in v['actualNativeSourceDraws']:
  ident=draw['actualNativeParticleLifetimeId']; raw=draw['actualSourceRawVertexInputs']
  if ident not in ids or not raw:continue
  s=first[ident]; source=s['sprite'];uv=source['sourceUvRawBits'];u0,v0,u1,v1=map(f,uv);uo,vo=F(s['uo']),F(s['vo']);
  for vertex in raw:
   x,y=f(vertex[7]),f(vertex[8]);U=np.float32((uo+np.float32(1)-np.float32((x+np.float32(1))*.5))*.25);V=np.float32((vo+np.float32((np.float32(1)-y)*.5))*.25);au=np.float32(u0+np.float32(np.float32(u1-u0)*U));av=np.float32(v0+np.float32(np.float32(v1-v0)*V));assert bits(au)==vertex[10] and bits(av)==vertex[11],(ident,vertex[10:12],bits(au),bits(av));corner_count+=1;uv_count+=2;assert bits(F(s['quadSize']))==vertex[9];source_size+=1
   if ident not in light:light[ident]=vertex[12]
   elif light[ident]!=vertex[12]:light_changed+=1
  if ident not in live:unknown_life+=1;continue
  n=live[ident]['age'];t=f(draw['partialF32']);p0=np.array([FD(s[k])-origin[j]for j,k in enumerate('xyz')],dtype=np.float32);prev=np.array([FD(s[k+'o'])-origin[j]for j,k in enumerate('xyz')],dtype=np.float32);vel=np.array([FD(s[k+'d'])for k in 'xyz'],dtype=np.float32);bb=np.array([D(x)-origin[j%3]for j,x in enumerate(s['bb']['aabbf64'])],dtype=np.float32);lo=bb[:3].copy();hi=bb[3:].copy();
  for i in range(n):prev=p0.copy();vel[1]-=np.float32(.04)*F(s['gravity']);lo+=vel;hi+=vel;p0=np.array([(lo[0]+hi[0])*.5,lo[1],(lo[2]+hi[2])*.5],dtype=np.float32);vel*=F(s['friction'])
  pos=prev+(p0-prev)*t;cam=np.array([D(x) for x in draw['actualNativeCameraPos64']]);candidate=pos.astype(np.float64)+origin-cam;actual=np.array([f(x) for x in raw[0][4:7]],dtype=np.float64);error=float(np.max(np.abs(candidate-actual)))
  if error<1e-4:center_ok+=1;maxerr=max(maxerr,error)
  else:center_unknown+=1
result={'scope':'Actual original live source native UV corner bits and billboard size proven from raw first-age source state and original atlas bounds; actual native rendered-center replay from raw lifetime initial state and actual source native clock/partial, no final source positions fed to prediction. Physical source world-dependent mismatch remains unknown. No stock target parity claim.','actualOriginalQuarterSpriteCornerUvsBitExact':corner_count,'actualOriginalUVScalarBitsExact':uv_count,'actualOriginalNativeSizeBitsExact':source_size,'actualOriginalDrawCentersMatchingRawLifetimeLocalF32Replay':center_ok,'actualSourcePhysicalWorldOrCenterUnknown':center_unknown,'actualLiveLifeStateUnavailable':unknown_life,'maximumObservedMatchingOriginalCenterErrorWorldUnits':maxerr,'actualSourceLightChangedVertexOccurrences':light_changed};a.out.write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))
