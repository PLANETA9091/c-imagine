#!/usr/bin/env python3
"""Independent original source crop geometry/material comparison for actual
same-revision raw source scene. Generic source resource capability operands
(panel/step filter modes, source state/material IDs) select no output on server.
"""
import argparse,json,struct,itertools
from pathlib import Path
from compile_native_crop_program_bank import descriptor,uv,D,N,q16
from compile_gik_ct_source_banks import sha,need
P=Path;F=lambda x:struct.unpack('<f',struct.pack('<I',x&0xffffffff))[0]
add=lambda a,b:tuple(x+y for x,y in zip(a,b));sub=lambda a,b:tuple(x-y for x,y in zip(a,b));mul=lambda a,t:tuple(x*t for x in a);axis=lambda d:next(i for i,v in enumerate(d)if v)
def basis(n):
 x,y,z=n
 return ((z,0,0),(0,1,0))if z else ((0,0,-x),(0,1,0))if x else ((1,0,0),(0,0,-y))
def opposite(n):return mul(n,-1)
def same_shape(a,b):return a[1:]==b[1:]
def occluded(a,b,d):
 mode,af,ah=a;_,bf,bh=b;n=D[af];o=D[bf]
 if mode==1:
  if ah!=bh:return axis(d)==1 and (d==D[1])==(ah==0)
  if axis(d)==1:return False
 return (n==opposite(o) and d==n)or(n==o and axis(d)!=axis(n))
def filter_allow(center,a,pos,b,block_same):
 mode,af,ah=a;f=D[af];delta=sub(center,pos);dist=delta[axis(f)]
 if mode==2:
  if pos==add(center,f):return False
  if not block_same:return dist!=-f[axis(f)]
  return occluded(a,b,f)or(same_shape(a,b)and dist==0)
 if mode==1:
  if center==add(pos,f) or not block_same:return False
  if delta[1]!=0:return occluded(b,a,D[1]if delta[1]>0 else D[0])
  return occluded(a,b,f)or(same_shape(a,b)and dist==0)
 raise ValueError('unknown source root filter capability')
def ignored(a,b,block_same,delta,face):
 mode,af,ah=a;_,bf,bh=b;f=D[af];dist=delta[axis(f)]
 if mode==2:
  if not block_same:return f!=opposite(face)
  return af==(bf^1)and dist!=f[axis(f)]
 if mode==1:
  if not block_same:return True
  if ah!=bh:return delta[1]==0
  return af==(bf^1)and dist in (0,f[axis(f)])
 raise ValueError('unknown source appearance capability')

def material_tiles(root,scene,props,outline,air,blocks,material,table):
 center,raw=root;meta=props[raw]
 def filtered(p):
  s=scene[p][0];return s if filter_allow(center,meta,p,props.get(s,(0,0,0)),blocks[s]==blocks[raw])else air
 def appearance(p,query,face):
  s=filtered(p);t=filtered(query)
  if s in props and not ignored(props[s],props.get(t,(0,0,0)),blocks[s]==blocks[t],sub(p,query),face):return scene[p][1]
  return s
 def conn(p,n):
  front=add(p,n);s=filtered(front);blocked=bool(outline[s]&(1<<D.index(opposite(n)))) and p[axis(n)]==center[axis(n)] and appearance(front,add(center,n),opposite(n))==material
  return not blocked and appearance(p,center,n)==material
 tiles=[]
 for n in D:
  right,up=basis(n);mask=0
  for i,(x,y) in enumerate(((0,1),(0,-1),(-1,0),(1,0),(-1,1),(1,1),(-1,-1),(1,-1))):
   if i>=4 and mask&(5,9,6,10)[i-4]!=(5,9,6,10)[i-4]:continue
   if conn(add(center,add(mul(right,x),mul(up,y))),n):mask|=1<<i
  tiles.append(table[mask])
 return tiles

def main():
 p=argparse.ArgumentParser(description=__doc__)
 for x in ('run','crop-proof','copycat-props','appearance','ct-lut','atlas','root-profiles','static-materials','registry','out'):p.add_argument('--'+x,type=P,required=True)
 a=p.parse_args();shapes={r['wireId']:list(map(descriptor,r['rawCropSourceBoxes']))for r in json.loads(a.crop_proof.read_bytes())['sourceProceduralGeometry']};props={r:(m,f,h)for r,m,f,h in struct.iter_unpack('<IBBBx',a.copycat_props.read_bytes())};rawfacts=a.appearance.read_bytes();blocks={i+1:struct.unpack_from('<HBB',rawfacts,i*4)[0]for i in range(len(rawfacts)//4)};table=json.loads(a.ct_lut.read_bytes());byname={n:int(i)+1 for i,n in json.loads(a.registry.read_bytes())['byNativeId'].items()};air=min(byname.values());atlas={x['id']:x for l in (a.atlas/'atlas.jsonl').open()if(x:=json.loads(l)).get('type')=='sprite'};rootdirs={r['raw']:r for r in json.loads((a.root_profiles/'source-root-program-directory.json').read_bytes())};links={(r['sourceLeafIdentity'],r['sourceShiftRecipeIndex']):r for l in (a.static_materials/'source-neutral-leaf-material-programs.jsonl').open()if(r:=json.loads(l))};result=[]
 for phase in ('baseline','first-material','second-material','neighbor-remove','diagonal-remove','restore'):
  ctx=json.loads((a.run/(phase+'-native-context.json')).read_bytes());bindings=json.loads((a.run/(phase+'-raw-bindings.json')).read_bytes())['actualSourceRawStateMethodBindings'];outline={r['nativeStateId']+1:r['actualSourceOutline']['facesFullMask']for r in bindings};scene={tuple(r['pos']):(r['wireNativeId']+1,byname[r['material']]if 'material'in r else None)for r in ctx['cells']}
  for s in ctx['samples']:
   raw=s['sourceNativeId']+1
   if raw not in shapes:continue
   center=tuple(s['sourcePosition']);material=scene[center][1];need(material is not None,'missing authoritative material');crop=shapes[raw];isct=material in rootdirs;tiles=None;target=None;grid=1
   if isct:
    r=rootdirs[material];l=links[(r['leafIDs'][0],r['recipe'])];shift=[x for x in l['sourceNativeMaterialRows']if x.get('sourceNativeCTSheetSize')];need(len(shift)==1,'unsupported crop material sheet set');target=atlas[shift[0]['sprite']]['bounds'];grid=shift[0]['sourceNativeCTSheetSize'];tiles=material_tiles((center,raw),scene,props,outline,air,blocks,material,table)
   optical={tuple(a['offset']):a['facts']for a in s['sourceOpticalContext']};expected_faces=set();mode,facing,half=props[raw];f=D[facing];face_controls=0
   for d,n in enumerate(D):
    neighbor=scene[add(center,n)][0];need(neighbor not in props,'source same-kind or external material neighbor requires additional face-hide qualification');always=(n==f)if mode==2 else ((n==D[1])!=(half==0) if axis(n)==1 else n==opposite(f));visible=not(bool(optical[n]['flags']&16) and bool(outline[neighbor]&(1<<(d^1))));native_face=s['sourceActualFaceVisibility'][d];need(native_face['sourceDirection']==d and native_face['visible']==visible,'source raw crop outer face oracle mismatch');face_controls+=1
    if always or visible:expected_faces.update((ix,d)for ix,c in enumerate(crop)if not c[-1]&(1<<d))
   counts=0;corners=0;maxerror=0.;used=set();faces=[]
   for layer in s['sourceLayers']:
    for q in layer['sourceBakedQuads']:
     d=N.index(q['face']);n=D[d];ax=axis(n);xyz=[tuple(F(v)for v in q['rawPackedVertices'][k*8:k*8+3])for k in range(4)];coords=[tuple(map(q16,x))for x in xyz];lo=tuple(min(x[i]for x in coords)for i in range(3));hi=tuple(max(x[i]for x in coords)for i in range(3));matches=[]
     for ix,c in enumerate(crop):
      if c[-1]&(1<<d):continue
      clo=list(add(c[:3],c[6:9]));chi=list(add(c[3:6],c[6:9]));clo[ax]=chi[ax]=chi[ax]if n[ax]>0 else clo[ax]
      if tuple(clo)==lo and tuple(chi)==hi:matches.append((ix,c))
     need(len(matches)==1,'actual native crop geometry bounds differ');ix,c=matches[0];need((ix,d)not in used,'duplicate native crop face');used.add((ix,d));pre=[uv(n,tuple((x[i]-c[6+i])/16 for i in range(3)))for x in coords];mn=[min(x[i]for x in pre)for i in range(2)];bounds=target if isct else list(map(F,q['atlasBoundsBits']));tile=tiles[d]if isct else 0
     for k in range(4):
      for j in range(2):
       measured=(F(q['rawPackedVertices'][8*k+4+j])-bounds[j])/(bounds[j+2]-bounds[j])*grid;expected=pre[k][j]+(.0009765625 if pre[k][j]==mn[j] else -.0009765625)+(tile%grid if j==0 else tile//grid);error=abs(measured-expected);need(error<1e-6,f'actual source crop material UV mismatch {phase} {center} {q["face"]} {measured} {expected}');maxerror=max(maxerror,error)
      corners+=1
     counts+=1;faces.append({'piece':ix,'direction':d,'nativeBucket':q['bucket']})
   need(used==expected_faces,'source independently predicted visible crop faces differ');result.append({'sourceOriginalOuterFaceControls':face_controls,'phase':phase,'root':center,'rawRootNativeStatePlusOne':raw,'rawMaterialNativeStatePlusOne':material,'sourceComputedSixMaterialTiles':tiles,'originalVisibleCropQuads':counts,'originalVisibleCropCorners':corners,'maxNativeUVError':maxerror,'sourceOriginalVisibleCropOracleOnly':faces})
 r={'schema':'cim.actual-native-source-crop-material-cohort-proof.v1','sourceActualRootPhases':len(result),'sourceOriginalOuterFaceControls':sum(x['sourceOriginalOuterFaceControls']for x in result),'sourceOriginalVisibleCropQuads':sum(x['originalVisibleCropQuads']for x in result),'sourceOriginalVisibleCropCorners':sum(x['originalVisibleCropCorners']for x in result),'sourceMaxNativeUVResidual':max(x['maxNativeUVError']for x in result),'sourceCurrentWorldSelectedOutputTransported':False,'targetExecuted':False,'roots':result};a.out.write_text(json.dumps(r,indent=2));print(json.dumps({k:v for k,v in r.items()if k!='roots'},indent=2))
if __name__=='__main__':main()
