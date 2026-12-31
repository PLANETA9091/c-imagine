#!/usr/bin/env python3
"""Independent complete actual original source body/equipment framebuffer oracle.
Native original vertex stream is verification only (not transport). Source raw
LightTexture recipe, exact original source texture, native raster attributes.
Unsupported native entities conservatively mask all projected triangles.
"""
import argparse,pathlib,json,sys,struct,hashlib,collections
import numpy as np
from PIL import Image
p=argparse.ArgumentParser();p.add_argument('source',type=pathlib.Path);p.add_argument('source_light_recipe_dir',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
sys.path.insert(0,str(a.source_light_recipe_dir));from source_lightmap_recipe import LightmapInput,native_lightmap_texel
J=lambda p:json.loads(p.read_text());F=lambda x:struct.unpack('<f',struct.pack('<I',x&0xffffffff))[0];sha=lambda b:hashlib.sha256(b).hexdigest()
raw=J(a.source/'actual-source-entity-frames.json');frames=J(a.source/'actual-source-presented-frame-receipts.json');fields=('skyDarken','skyFlashTicks','dimensionAmbient','forceBrightMap','blockFlicker','darknessOption','darknessGammaRaw','darknessPulseBeforeOption','hasNightVision','nightVisionScale','waterVision','conduitPower','worldDarken','gamma','nativeJomlFma','nativeDimensionHookNoop');booleans={'forceBrightMap','hasNightVision','conduitPower','nativeJomlFma','nativeDimensionHookNoop'}
W,H=720,405;report=[];ordinal=0
def mesh(row,m):
 b=(a.source/m['sourceActualRendererOracleMeshFile']).read_bytes();assert sha(b)==m['sourceActualRendererOracleMeshSha256'];stride=m['sourceRawVertexStride'];n=m['sourceRawVertexCount'];assert len(b)==stride*n
 offsets=m['sourceVertexFormatOffsets'];posOff=next(v for k,v in offsets.items()if ('Position' in k or k=='Position'));xyz=np.array([struct.unpack_from('<3f',b,i+posOff)for i in range(0,len(b),stride)])
 M=np.array([F(v)for v in row['actualNativeSourceModelViewBits']]).reshape(4,4).T;P=np.array([F(v)for v in row['actualNativeSourceProjectionBits']]).reshape(4,4).T;clip=(P@M@np.c_[xyz,np.ones(len(xyz))].T).T;d=clip[:,3];ndc=clip[:,:2]/d[:,None];xy=np.stack((W/2*(1+ndc[:,0]),H/2*(1-ndc[:,1])),1)
 return b,stride,xyz,xy,d
def triangles(xy,d,n,cull=False):
 for i in range(0,n,4):
  if i+3>=n:continue
  for ids in ((i,i+1,i+2),(i+2,i+3,i)):
   q=xy[list(ids)];dd=d[list(ids)]
   if np.any(dd<=0):continue
   x0=max(0,int(np.floor(q[:,0].min())));x1=min(W-1,int(np.ceil(q[:,0].max())));y0=max(0,int(np.floor(q[:,1].min())));y1=min(H-1,int(np.ceil(q[:,1].max())))
   if x0>x1 or y0>y1:continue
   ba=q[1]-q[0];ca=q[2]-q[0];det=ba[0]*ca[1]-ba[1]*ca[0]
   if abs(det)<1e-8 or (cull and det>=0):continue
   yy,xx=np.mgrid[y0:y1+1,x0:x1+1];x=xx+.5-q[0,0];y=yy+.5-q[0,1];w1=(x*ca[1]-y*ca[0])/det;w2=(ba[0]*y-ba[1]*x)/det;w0=1-w1-w2;inside=(w0>=0)&(w1>=0)&(w2>=0);weights=np.stack([w0,w1,w2],-1)/dd;ss=weights.sum(-1);weights/=ss[...,None];z=1/ss
   yield ids,(slice(y0,y1+1),slice(x0,x1+1)),inside,weights,z
for f0 in frames:
 frame=f0['sourceFrame'];recipe=f0['actualSourceSameFrameLightRecipe'];pal=Image.open(a.source/recipe['sourcePaletteFile']).convert('RGBA');assert sha((a.source/recipe['sourcePaletteFile']).read_bytes())==recipe['sourcePaletteSha256'];L=LightmapInput(**{k:recipe[k]if k in booleans or k=='skyFlashTicks'else F(recipe[k])for k in fields});source=np.asarray(Image.open(a.source/f0['sourceFramebufferFile']).convert('RGB')).astype('int16');assert source.shape==(H,W,3)
 depth=np.full((H,W),np.inf);owner=np.zeros((H,W),np.uint8);primitive=np.zeros((H,W),np.int32);color=np.zeros((H,W,3),np.uint8);alias=0;names={};water=[];materialType=np.zeros((H,W),np.uint8);count=0
 for row in [x for x in raw if x['sourceFrame']==frame]:
  alias+=1;names[alias]=row['sourceTypeId'];items={}
  for eq in row['actualOriginalSourceEquipmentCalls']:
   for ps in eq['actualSourceItemPasses']:
    q=[q for b in ps['actualNativeDirectionalBuckets']for q in b['sourceRawOriginalQuads']];start=ps['sourceOracleVertexStart'];assert start%4==0 and ps['sourceOracleVertexEnd']-start==4*len(q)
    for i,quad in enumerate(q):items[(ps['sourceOracleBufferOrdinal'],start//4+i)]=(eq['sourceItemId'],quad['sourceActualNativeSprite'])
  for m in row['actualNativeSourceRendererOracles']:
   b,stride,xyz,xy,d=mesh(row,m);n=len(xy);assert m['sourcePrimitiveMode']=='QUADS';states=m['actualNativeRenderStateShards'];cull='cull[true]'in states;ord=m['sourceOracleBufferOrdinal']
   if 'write_mask_state[writeColor=false, writeDepth=true]' in states:
    assert stride==12;dep=np.full((H,W),np.inf)
    for _,q,inside,_,z in triangles(xy,d,n,cull):take=inside&(z<dep[q]);dep[q][take]=z[take]
    water.append((alias,dep));continue
   assert stride==36 and 'write_mask_state[writeColor=true, writeDepth=true]'in states;attrs=np.frombuffer(b,dtype=np.uint8).reshape((-1,stride));uv=np.array([struct.unpack_from('<2f',b,i+16)for i in range(0,len(b),stride)]);rawColor=attrs[:,12:16].astype(np.float32)/255.;normal=np.maximum(attrs[:,32:35].copy().view(np.int8).astype(np.float32)/127.,-1.);dirs=np.asarray([[F(v)for v in q]for q in row['actualSourceShaderLightDirectionBits']],dtype=np.float32);lit=np.minimum(1.,np.sum(np.maximum(0.,normal@dirs.T),axis=1)*np.float32(.6)+np.float32(.4));baked=rawColor[:,:3]*lit[:,None]
   blockSky=[struct.unpack_from('<2H',b,i+28)for i in range(0,len(b),stride)];light=np.asarray([list(native_lightmap_texel(x//16,y//16,L)[:3])for x,y in blockSky],dtype=np.float32)/255.;assert all(tuple(native_lightmap_texel(x//16,y//16,L))==pal.getpixel((x//16,y//16))for x,y in blockSky);assert all(struct.unpack_from('<I',b,i+24)[0]==655360 for i in range(0,len(b),stride));fog=row['actualNativeSourceFog'];dist=np.maximum(np.linalg.norm(xyz[:,[0,2]],axis=1),abs(xyz[:,1]))if fog['shape']=='CYLINDER'else np.linalg.norm(xyz,axis=1);assert np.max(dist)<=F(fog['startBits'])
   cache={};body=ord==0
   if body:
    tx=m['sourceNativeTextureResource'];fp=a.source/'textures'/(tx['sourceTextureSha256']+'.bin');assert sha(fp.read_bytes())==tx['sourceTextureSha256'];tex=np.asarray(Image.open(fp).convert('RGBA'));th,tw=tex.shape[:2]
   for ids,q,inside,weights,z in triangles(xy,d,n,cull):
    ordinal+=1;inds=list(ids);tc=weights@uv[inds];mt=1
    if not body:
     item,sp=items[(ord,ids[0]//4)];key=sp['sourceNativeOriginalImageSHA256'];img=cache.get(key)
     if img is None:
      fp=a.source/sp['sourceNativeOriginalImage'];assert sha(fp.read_bytes())==key and not sp['sourceAnimationRequiresSeparateAuthority'];img=np.asarray(Image.open(fp).convert('RGBA'));cache[key]=img
     tex=img;th,tw=tex.shape[:2];bounds=np.array(list(map(F,sp['sourceAtlasBoundsBits'])));tc=(tc-bounds[:2])/(bounds[2:]-bounds[:2]);mt={'minecraft:torch':2,'minecraft:bread':3,'minecraft:carved_pumpkin':4}[item]
    ti=np.clip(np.floor(tc*np.array([tw,th])).astype(int),0,np.array([tw-1,th-1]));alpha=tex[ti[:,:,1],ti[:,:,0],3];hit=inside&(alpha>=26)&(z<=depth[q]);depth[q][hit]=z[hit];owner[q][hit]=alias;primitive[q][hit]=ordinal;materialType[q][hit]=mt;rgb=np.clip(np.rint(tex[ti[:,:,1],ti[:,:,0],:3].astype(np.float32)*(weights@baked[inds])*(weights@light[inds])),0,255).astype(np.uint8);color[q][hit]=rgb[hit]
 assert alias==5;mask=owner>0;interior=mask.copy();interior[0]=False;interior[-1]=False;interior[:,0]=False;interior[:,-1]=False
 for dy,dx in ((1,0),(-1,0),(0,1),(0,-1)):interior&=np.roll(mask,(dy,dx),(0,1))&(primitive==np.roll(primitive,(dy,dx),(0,1)))
 def stats(q):
  e=np.max(abs(color[q].astype('int16')-source[q]),axis=1);return {'pixels':len(e),'exact':int((e==0).sum()),'within1':int((e<=1).sum()),'MAE':float(abs(color[q].astype('int16')-source[q]).mean())if len(e)else None}
 waterOverlap=[]
 for ow,dep in water:waterOverlap.append({'sourceBoatOwner':ow,'projectedDepthMaskPixels':int(np.isfinite(dep).sum()),'otherActorMaskOcclusionPixels':int((np.isfinite(dep)&(owner!=0)&(owner!=ow)&(dep<depth)).sum())})
 # Dry source fixture has no water surface; native depth-only patches never
 # occlude another visible actor. Actual shadow pass separate from body masks.
 # Preserve actual overlap as explicit depth-only source limitation.
 np.save(a.out/f'frame-{frame:02}-known-mask.npy',mask);np.save(a.out/f'frame-{frame:02}-known-interior.npy',interior);np.save(a.out/f'frame-{frame:02}-original-source-model-owner.npy',owner);np.save(a.out/f'frame-{frame:02}-equipment-owner.npy',materialType);np.save(a.out/f'frame-{frame:02}-source-predicted-rgb.npy',color);np.save(a.out/f'frame-{frame:02}-unsupported-occlusion.npy',np.zeros(mask.shape,bool));np.save(a.out/f'frame-{frame:02}-source-primitive.npy',primitive)
 entry={'sourceFrame':frame,'sourceKnownProjection':stats(mask),'sourceConservativePrimitiveInterior':stats(interior),'models':{names[k]:stats(interior&(owner==k))for k in names},'equipment':{str(k):stats(interior&(materialType==k))for k in (2,3,4)},'nativeSourceDryWaterDepthMaskOtherActorOcclusions':waterOverlap};report.append(entry);print(entry)
proof={'scope':'Actual original native renderer source mesh and direct original source framebuffer oracle for all5 actor bodies and3 original equipped items, no source output transported. Source typed cull/source native alpha/atlas/lighting source oracle; dry depth-only mask overlap reported separately. Original shadows separate. No target visual claim.','frames':report,'totalSourceInterior':sum(x['sourceConservativePrimitiveInterior']['pixels']for x in report),'exactSourceInterior':sum(x['sourceConservativePrimitiveInterior']['exact']for x in report),'within1SourceInterior':sum(x['sourceConservativePrimitiveInterior']['within1']for x in report)};(a.out/'source-entity-framebuffer-proof.json').write_text(json.dumps(proof,indent=2));print({k:v for k,v in proof.items()if k!='frames'})
