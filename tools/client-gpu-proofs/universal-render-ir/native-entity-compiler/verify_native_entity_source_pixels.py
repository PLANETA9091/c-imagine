#!/usr/bin/env python3
"""Independent actual original source native entity framebuffer oracle.
Native original vertex stream is verification only (not transport). Source raw
LightTexture recipe, exact original source texture, native raster attributes.
Unsupported native entities conservatively mask all projected triangles.
"""
import argparse,pathlib,json,sys,struct,hashlib,collections
import numpy as np
from PIL import Image
p=argparse.ArgumentParser();p.add_argument('source',type=pathlib.Path);p.add_argument('compiled',type=pathlib.Path);p.add_argument('source_light_recipe_dir',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
sys.path.insert(0,str(a.source_light_recipe_dir));from source_lightmap_recipe import LightmapInput,native_lightmap_texel
J=lambda p:json.loads(p.read_text());F=lambda x:struct.unpack('<f',struct.pack('<I',x&0xffffffff))[0];sha=lambda b:hashlib.sha256(b).hexdigest()
raw=J(a.source/'actual-source-entity-frames.json');frames=J(a.source/'actual-source-presented-frame-receipts.json');admitted={(x['sourceUUID'],x['sourceFrame'])for x in J(a.compiled)['items']if x['sourceGeometryProgramAdmitted'] and x.get('sourceLightEnvironmentAdmitted') and x.get('sourceRawPoseFieldsComplete')};fields=('skyDarken','skyFlashTicks','dimensionAmbient','forceBrightMap','blockFlicker','darknessOption','darknessGammaRaw','darknessPulseBeforeOption','hasNightVision','nightVisionScale','waterVision','conduitPower','worldDarken','gamma','nativeJomlFma','nativeDimensionHookNoop');booleans={'forceBrightMap','hasNightVision','conduitPower','nativeJomlFma','nativeDimensionHookNoop'}
W,H=720,405;report=[];ordinal=0
def mesh(row,m):
 b=(a.source/m['sourceActualRendererOracleMeshFile']).read_bytes();assert sha(b)==m['sourceActualRendererOracleMeshSha256'];stride=m['sourceRawVertexStride'];n=m['sourceRawVertexCount'];assert len(b)==stride*n
 offsets=m['sourceVertexFormatOffsets'];posOff=next(v for k,v in offsets.items()if ('Position' in k or k=='Position'));xyz=np.array([struct.unpack_from('<3f',b,i+posOff)for i in range(0,len(b),stride)])
 M=np.array([F(v)for v in row['actualNativeSourceModelViewBits']]).reshape(4,4).T;P=np.array([F(v)for v in row['actualNativeSourceProjectionBits']]).reshape(4,4).T;clip=(P@M@np.c_[xyz,np.ones(len(xyz))].T).T;d=clip[:,3];ndc=clip[:,:2]/d[:,None];xy=np.stack((W/2*(1+ndc[:,0]),H/2*(1-ndc[:,1])),1)
 return b,stride,xyz,xy,d
def triangles(xy,d,n):
 for i in range(0,n,4):
  if i+3>=n:continue
  for ids in ((i,i+1,i+2),(i+2,i+3,i)):
   q=xy[list(ids)];dd=d[list(ids)]
   if np.any(dd<=0):continue
   x0=max(0,int(np.floor(q[:,0].min())));x1=min(W-1,int(np.ceil(q[:,0].max())));y0=max(0,int(np.floor(q[:,1].min())));y1=min(H-1,int(np.ceil(q[:,1].max())))
   if x0>x1 or y0>y1:continue
   ba=q[1]-q[0];ca=q[2]-q[0];det=ba[0]*ca[1]-ba[1]*ca[0]
   if abs(det)<1e-8:continue
   yy,xx=np.mgrid[y0:y1+1,x0:x1+1];x=xx+.5-q[0,0];y=yy+.5-q[0,1];w1=(x*ca[1]-y*ca[0])/det;w2=(ba[0]*y-ba[1]*x)/det;w0=1-w1-w2;inside=(w0>=0)&(w1>=0)&(w2>=0);weights=np.stack([w0,w1,w2],-1)/dd;ss=weights.sum(-1);weights/=ss[...,None];z=1/ss
   yield ids,(slice(y0,y1+1),slice(x0,x1+1)),inside,weights,z
for f0 in frames:
 frame=f0['sourceFrame'];recipe=f0['actualSourceSameFrameLightRecipe'];pal=Image.open(a.source/recipe['sourcePaletteFile']).convert('RGBA');assert sha((a.source/recipe['sourcePaletteFile']).read_bytes())==recipe['sourcePaletteSha256'];L=LightmapInput(**{k:recipe[k]if k in booleans or k=='skyFlashTicks'else F(recipe[k])for k in fields})
 source=np.asarray(Image.open(a.source/f0['sourceFramebufferFile']).convert('RGB')).astype('int16');assert source.shape==(H,W,3)
 depth=np.full((H,W),np.inf);unsupported=np.zeros((H,W),bool);owner=np.zeros((H,W),np.uint8);primitive=np.zeros((H,W),np.int32);color=np.zeros((H,W,3),np.uint8);alias=0;names={}
 for row in [x for x in raw if x['sourceFrame']==frame]:
  known=(row['sourceUUID'],frame)in admitted
  if known:alias+=1;names[alias]=row['sourceTypeId']
  for m in row['actualNativeSourceRendererOracles']:
   b,stride,xyz,xy,d=mesh(row,m);n=len(xy)
   if m['sourcePrimitiveMode']!='QUADS':raise ValueError('unsupported source occlusion primitive '+m['sourcePrimitiveMode'])
   if not known:
    for _,q,inside,_,_ in triangles(xy,d,n):unsupported[q]|=inside
    continue
   assert stride==36;tx=row['sourceRendererTextureLocationQuery'];fp=a.source/'textures'/(tx['sourceTextureSha256']+'.bin');assert sha(fp.read_bytes())==tx['sourceTextureSha256'];tex=np.asarray(Image.open(fp).convert('RGBA'));th,tw=tex.shape[:2];attrs=np.frombuffer(b,dtype=np.uint8).reshape((-1,stride));uv=np.array([struct.unpack_from('<2f',b,i+16)for i in range(0,len(b),stride)])
   rawColor=attrs[:,12:16].astype(np.float32)/255.;normal=np.maximum(attrs[:,32:35].copy().view(np.int8).astype(np.float32)/127.,-1.);dirs=np.asarray([[F(v)for v in q]for q in row['actualSourceShaderLightDirectionBits']],dtype=np.float32);lit=np.minimum(1.,np.sum(np.maximum(0.,normal@dirs.T),axis=1)*np.float32(.6)+np.float32(.4));baked=rawColor[:,:3]*lit[:,None]
   blockSky=[struct.unpack_from('<2H',b,i+28)for i in range(0,len(b),stride)];light=np.asarray([list(native_lightmap_texel(x//16,y//16,L)[:3])for x,y in blockSky],dtype=np.float32)/255.;assert all(tuple(native_lightmap_texel(x//16,y//16,L))==pal.getpixel((x//16,y//16))for x,y in blockSky)
   assert all(struct.unpack_from('<I',b,i+24)[0]==655360 for i in range(0,len(b),stride));fog=row['actualNativeSourceFog'];dist=np.maximum(np.linalg.norm(xyz[:,[0,2]],axis=1),abs(xyz[:,1]))if fog['shape']=='CYLINDER'else np.linalg.norm(xyz,axis=1);assert np.max(dist)<=F(fog['startBits'])
   for ids,q,inside,weights,z in triangles(xy,d,n):
    ordinal+=1;inds=list(ids);tc=weights@uv[inds];ti=np.clip(np.floor(tc*np.array([tw,th])).astype(int),0,np.array([tw-1,th-1]));alpha=tex[ti[:,:,1],ti[:,:,0],3];hit=inside&(alpha>=26)&(z<=depth[q]);depth[q][hit]=z[hit];owner[q][hit]=alias;primitive[q][hit]=ordinal;rgb=np.clip(np.rint(tex[ti[:,:,1],ti[:,:,0],:3].astype(np.float32)*(weights@baked[inds])*(weights@light[inds])),0,255).astype(np.uint8);color[q][hit]=rgb[hit]
 mask=(owner>0)&~unsupported;interior=mask.copy();interior[0]=False;interior[-1]=False;interior[:,0]=False;interior[:,-1]=False
 for dy,dx in ((1,0),(-1,0),(0,1),(0,-1)):
  interior&=np.roll(mask,(dy,dx),(0,1))&(primitive==np.roll(primitive,(dy,dx),(0,1)))
 def stats(q):
  e=np.max(abs(color[q].astype('int16')-source[q]),axis=1);return {'pixels':len(e),'exact':int((e==0).sum()),'within1':int((e<=1).sum()),'maxChannel':int(e.max())if len(e)else None,'MAE':float(abs(color[q].astype('int16')-source[q]).mean())if len(e)else None}
 np.save(a.out/f'frame-{frame:02}-known-mask.npy',mask);np.save(a.out/f'frame-{frame:02}-known-interior.npy',interior);np.save(a.out/f'frame-{frame:02}-original-source-model-owner.npy',owner);np.save(a.out/f'frame-{frame:02}-unsupported-occlusion.npy',unsupported);np.save(a.out/f'frame-{frame:02}-source-predicted-rgb.npy',color);np.save(a.out/f'frame-{frame:02}-source-primitive.npy',primitive)
 entry={'sourceFrame':frame,'sourceKnownProjection':stats(mask),'sourceConservativePrimitiveInterior':stats(interior),'models':{names[k]:stats(interior&(owner==k))for k in names}};report.append(entry);print(entry)
proof={'scope':'Actual original native source renderer vertex oracle projected against actual same-frame original source framebuffer with exact original texture, raw source full LightTexture recipe and source native diffuse directions. Conservative unsupported overlap exclusion; no stock target visual claim.','frames':report,'totalSourceInterior':sum(x['sourceConservativePrimitiveInterior']['pixels']for x in report),'exactSourceInterior':sum(x['sourceConservativePrimitiveInterior']['exact']for x in report),'within1SourceInterior':sum(x['sourceConservativePrimitiveInterior']['within1']for x in report)}
(a.out/'source-entity-framebuffer-proof.json').write_text(json.dumps(proof,indent=2));print({k:v for k,v in proof.items()if k!='frames'})
