#!/usr/bin/env python3
"""Independent numeric source moving local flat + actual original lightmap
recipe and world directional shader oracle. Source LOD0 texture diagnostic;
actual original source framebuffer may include original mip/BER/occlusion.
Never generate or submit a fake game screenshot; output arrays numeric QA only.
"""
import argparse,json,pathlib,math,hashlib,struct,sys
import numpy as np
from PIL import Image
P=pathlib.Path
F=lambda x:struct.unpack('<f',struct.pack('<I',int(x)&0xffffffff))[0]
I=lambda x:struct.unpack('<i',struct.pack('<I',int(x)&0xffffffff))[0]
def need(x,m):
 if not x:raise ValueError(m)
def sha(b):return hashlib.sha256(b).hexdigest()
def main():
 a=argparse.ArgumentParser(description=__doc__)
 for name in ('gkl','map','palette','bank_module','gkl_module','ao_module','recipe_module','source_fixture','flat_receipt','out'):a.add_argument(name,type=P)
 a.add_argument('--target-window',type=P)
 a=a.parse_args();a.out.mkdir(parents=True,exist_ok=True)
 sys.path.insert(0,str(a.gkl_module.parent));import compile_gkl_context as g
 banks=g.module(a.bank_module);ao=g.module(a.ao_module);recipe=g.module(a.recipe_module)
 r=json.loads((a.gkl/'receipt.json').read_bytes());w0=r['gklHeader'];palette=json.loads(a.palette.read_bytes())['packetBytes'];inv={b:i for i,b in enumerate(palette)}
 raw=bytes(inv[x]for x in a.map.read_bytes());h,vertices,indices,materials,sprites=banks.decode_bank(raw)
 w=[g.rd(raw,15600+5*i)for i in range(40)];start=w0[8]-80
 hdr=[g.rd(raw,start+5*i)for i in range(16)]
 need(hdr[14]==7 and hdr[6]==47 and hdr[15]==g.fnv(hdr[:15]),'actual source original moving GKL header')
 dc=hdr[7];dictionary=[(g.rd(raw,hdr[8]+12*i,4),g.rd(raw,hdr[8]+12*i+4,3),g.rd(raw,hdr[8]+12*i+7,5))for i in range(dc)]
 cells=[dictionary[g.rd(raw,hdr[9]+i,1)]for i in range(125)]
 ctx={(i-2,j-2,k-2):g.opt(cells[(j*5+k)*5+i],ao)for j in range(5)for k in range(5)for i in range(5)}
 meta=[g.rd(raw,hdr[10]+5*i)for i in range(3*47)]
 shades=[F(g.rd(raw,hdr[11]+5*i))for i in range(7)];env=[g.rd(raw,hdr[12]+5*i)for i in range(19)]
 e=recipe.LightmapInput(*[bool(n)if i in g.ENVBOOL else int(n)if i==1 else F(n)for i,n in enumerate(env[:16])])
 lm=np.frombuffer(recipe.native_lightmap(e),dtype=np.uint8).reshape(16,16,4)
 frames=[json.loads(l)for l in (a.source_fixture/'native-visual-source.jsonl').open()]
 fr=next(x for x in frames if x.get('visualEvent')=='actual-source-rendered-frame'and x['frameIndex']==104)
 lr=json.loads((a.source_fixture/fr['actualLightmapRecipeFile']).read_bytes())
 originalLM=(a.source_fixture/lr['sourcePaletteRawRGBAFile']).read_bytes()
 need(lm.tobytes()==originalLM and sha(originalLM)==lr['actualGPUReadbackRGBAHash'],'actual original source same-frame native LightTexture recipe exact')
 flat=json.loads(a.flat_receipt.read_bytes());need(flat['sourceFlatCenterEmissionPositionInvariant']and flat['sourceActualNativeFlatPackedLightAndBrightnessExact']==188,'actual source flat authority')
 draw=next(x for x in fr['nativeSourceDrawReceipts']if x['actualNativeRenderLayer']=='cutout_mipped')
 actualM=np.array(list(map(F,draw['actualUploadedModelViewF32Bits']))).reshape(4,4).T[:3,:3]
 directM=np.array(list(map(F,w[17:26]))).reshape(3,3).T
 skyScale=F(env[18]);enable=F(env[17]);need(enable==1 and skyScale==1,'actual source moving uniform outside proof')
 sourceOpt=ctx[0,0,0];srcColors=[];srcExact=[];lights=[];maxNormal=0;maxDir=0
 actualSourceQ=[x for x in frames if x.get('visualEvent')=='native-source-vertex-bulk-submission'and x.get('contextId')==flat['sourceActualNativeContextId']]
 need(len(actualSourceQ)==47,'actual original neutral q oracle complete')
 def sample(uv):
  p=np.clip(np.array([uv&65535,uv>>16],dtype=np.float64)/256,1/32,31/32)*16-.5
  lo=np.floor(p).astype(int);hi=np.minimum(lo+1,15);f=p-lo
  aa,bb,cc,dd=map(lambda z:lm[z[1],z[0]].astype(float),[lo,[hi[0],lo[1]],[lo[0],hi[1]],hi])
  return np.floor((aa*(1-f[0])+bb*f[0])*(1-f[1])+(cc*(1-f[0])+dd*f[0])*f[1]+.5)/255.
 def normword(w):return np.clip(np.array([((w>>(8*i))&255)-256*int((w>>(8*i))&255>=128)for i in range(3)],dtype=float)/127,-1,1)
 def factor(n):
  v=np.maximum([ -n[1],n[1],-n[2],n[2],-n[0],n[0]],0);v=np.minimum(v,1)
  return float(np.sum(np.power(v,[3,3,2,2,2,2])*shades[:6]))
 for q in range(47):
  face,bits,tint=meta[3*q:3*q+3];need(bits&256 and bits&8 and tint==0xffffff and (bits>>4)&7==6,'original source flat model metadata')
  verts=vertices[q*4:q*4+4];oracle=actualSourceQ[q]
  sourceRaw=np.asarray([int(x)&0xffffffff for x in oracle['actualBakedQuad']['rawVertexWords']],dtype='<u4')
  need(np.array_equal(verts[:,[0,1,2,3,4,5,7,8]].reshape(-1),sourceRaw),'actual original q order/raw words differ')
  pos=np.asarray(verts[:,:3].copy().view('<f4'),dtype=float)
  _,offset,_=ao.quad_shape(pos.tolist(),g.NAMES[face],sourceOpt.fullCollision)
  sf=ctx[g.DIRS[face]if offset else (0,0,0)]
  flatUV2=(sf.sky<<20)|(max(sf.block,sourceOpt.emission)<<4)
  need(oracle['actualPackedLight']==[flatUV2]*4 and oracle['actualBrightnessF32Bits']==[1065353216]*4,'actual source local flat light mismatch')
  for row in verts:
   baked=int(row[7]);uv2=ao.baked_merge(flatUV2,baked);uv2=(uv2&65535)|(int((uv2>>16)*skyScale)<<16);lights.append(uv2)
   col=np.array([(int(row[3])>>(8*i))&255 for i in range(4)],dtype=float)/255.;need(col[3]==1,'source alpha proof')
   n=normword(int(row[8]))if bits&1 else np.array([0,1,0],dtype=float)
   N=directM@n;A=actualM@n;maxNormal=max(maxNormal,float(np.max(np.abs(N-A))))
   x=factor(N);y=factor(A);maxDir=max(maxDir,abs(x-y))
   col=col*sample(uv2);orig=col.copy();orig[:3]*=y;col[:3]*=x;srcColors.append(col);srcExact.append(orig)
 colors=np.array(srcColors);origColors=np.array(srcExact)
 def project(width,height,colors):
  proj=np.array(list(map(F,fr['actualProjectionF32Bits']))).reshape(4,4).T
  b=np.array([I(x)for x in w[11:14]])+list(map(F,w[14:17]))+list(map(F,w[26:29]))-np.array(fr['actualCameraXYZ'])
  pos=np.asarray(vertices[:,:3].copy().view('<f4'),dtype='f8')@directM.T+b
  need(float(np.max(np.linalg.norm(pos,axis=1)))<=F(env[16]),'actual original geometry outside near fog')
  p=np.c_[pos,np.ones(len(pos))]@proj.T
  need((p[:,3]>0).all(),'actual source behind camera')
  screen=(p[:,:2]/p[:,3:4])*[width/2,-height/2]+[width/2,height/2]
  atlas=np.asarray(vertices[:,4:6].copy().view('<f4'),dtype='f8')
  depth=np.full((height,width),np.inf);owner=np.full((height,width),-1,dtype='i2');rgb=np.zeros((height,width,3),dtype='u1')
  for ti,tri in enumerate(indices):
   x0,y0=np.maximum(np.floor(np.min(screen[tri],axis=0)).astype(int),[0,0]);x1,y1=np.minimum(np.ceil(np.max(screen[tri],axis=0)).astype(int)+1,[width,height])
   if x1<=x0 or y1<=y0:continue
   p0,p1,p2=screen[tri];det=np.cross(p1-p0,p2-p0)
   if det>=-1.e-12:continue
   yy,xx=np.mgrid[y0:y1,x0:x1];xy=np.stack([xx+.5,yy+.5],-1)
   t1=np.cross(xy-p0,p2-p0)/det;t2=np.cross(p1-p0,xy-p0)/det;t0=1-t1-t2;weights=np.stack([t0,t1,t2],axis=-1)
   mask=(weights>=0).all(-1);z=1/(weights/p[tri,3]).sum(-1);pers=weights/p[tri,3]*z[...,None]
   uv=pers@atlas[tri];mr,pixels=sprites[materials[ti]];uv0=np.array(list(map(F,mr[3:5])));uv1=np.array(list(map(F,mr[5:7])))
   wh=np.array(mr[:2]);cu=np.minimum(np.maximum(np.floor((uv-uv0)/(uv1-uv0)*wh).astype(int),0),wh-1)
   px=np.frombuffer(pixels,dtype='u1').reshape(mr[1],mr[0],4)[cu[...,1],cu[...,0]]
   mask&=px[...,3]>=F(w[30])*255;zd=depth[y0:y1,x0:x1];mask &=z<=zd
   zd[mask]=z[mask];owner[y0:y1,x0:x1][mask]=ti;v=pers@colors[tri]
   rgb[y0:y1,x0:x1][mask]=np.rint(np.clip(px[...,:3]*v[...,:3],0,255)).astype('u1')[mask]
  return owner,rgb,depth
 targetMask,targetRGB,targetDepth=project(720,405,colors)
 sourceMask,sourceRGB,sourceDepth=project(fr['actualWidth'],fr['actualHeight'],origColors)
 actualSourceFile=a.source_fixture/fr['actualFramebufferFile'];need(sha(actualSourceFile.read_bytes())==fr['actualFramebufferSha256'],'actual source framebuffer changed')
 actualSource=np.array(Image.open(actualSourceFile).convert('RGB')).astype(np.int16)
 def compare(mask,rgb,actual):
  a=mask>=0;err=np.abs(actual-rgb.astype(np.int16));return {'numericSourceProjectionMaskPixels':int(a.sum()),'exactRGBPixels':int((a&(err.max(axis=2)==0)).sum()),'MAE':float(err[a].mean()),'maxChannelError':int(err[a].max())}
 report={'scope':__doc__,'actualSourceFrame':104,'nativeSourceFlatCorners':len(lights),'originalSameFrameLightmapRecipePixelsExact':256,'sourceRawPoseVersusActualUploadedNormalMaxAbsError':maxNormal,'sourceDirectionalFactorMaxAbsError':maxDir,'actualSourceOriginalFramebufferVersusLOD0NumericOracle':compare(sourceMask,sourceRGB,actualSource),'targetNumericOracleMaskPixels':int((targetMask>=0).sum()),'targetActualNativeLightingCompared':False}
 np.save(a.out/'target-original-source-lit-mask.npy',targetMask);np.save(a.out/'target-original-source-lit-reference-rgb.npy',targetRGB)
 np.save(a.out/'native-original-source-projected-mask.npy',sourceMask);np.save(a.out/'native-original-source-projected-reference-rgb.npy',sourceRGB);np.save(a.out/'native-original-source-projected-device-distance.npy',sourceDepth)
 if a.target_window:
  actual=np.array(Image.open(a.target_window).convert('RGB')).astype(np.int16);need(actual.shape==targetRGB.shape,'actual native target image size')
  report['actualNativeTargetWindowVersusSourceLOD0LitOracle']=compare(targetMask,targetRGB,actual);report['targetActualNativeLightingCompared']=True
 (a.out/'receipt.json').write_text(json.dumps(report,indent=2)+'\n');print(report)
if __name__=='__main__':main()
