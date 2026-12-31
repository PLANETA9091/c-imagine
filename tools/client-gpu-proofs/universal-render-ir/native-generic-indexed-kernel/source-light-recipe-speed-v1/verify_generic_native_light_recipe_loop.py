#!/usr/bin/env python3
"""Exhaustive all source UV2 in admitted 0..240 domain using actual original
same-frame native LightTexture palettes, plus exact source triangle corner
dedup and synthetic float32 interpolation controls. No GPU/FPS claim.
"""
import argparse,json,pathlib,struct,hashlib,random
import numpy as np
from PIL import Image
P=pathlib.Path
def need(x,m):
 if not x:raise ValueError(m)
def mix(a,b,x):return (a*(np.float32(1)-x)+b*x).astype(np.float32)
def sha(b):return hashlib.sha256(b).hexdigest()
def main():
 a=argparse.ArgumentParser(description=__doc__)
 for name in ('wrapper','moving','out'):a.add_argument(name,type=P)
 a=a.parse_args()
 palettes=[];triangles=[];sourceGroups=[]
 for f in sorted(a.wrapper.glob('*-native-context.json')):
  r=json.loads(f.read_bytes());e=r['sourceLightmapRecipeInput'];p=np.array(Image.open(a.wrapper/e['sourcePaletteFile']).convert('RGBA'))
  need(sha(p.tobytes())==e['sourceNativeFramePaletteRGBAHash'],'native source actual palette changed')
  palettes.append((f.name,p))
  for s in r['samples']:
   for l in s['sourceLayers']:
    mesh=(a.wrapper/l['meshFile']).read_bytes();need(sha(mesh)==l['meshSha256'],'actual source native mesh changed')
    for q in range(l['vertexCount']//4):
     uv=[struct.unpack_from('<I',mesh,(q*4+i)*32+24)[0]for i in range(4)]
     triangles.extend([(f.name,[uv[i]for i in (0,1,2)]),(f.name,[uv[i]for i in (2,3,0)])])
 ev=[json.loads(l)for l in (a.moving/'native-visual-source.jsonl').open()]
 fr=next(x for x in ev if x.get('visualEvent')=='actual-source-rendered-frame'and x['frameIndex']==104)
 e=json.loads((a.moving/fr['actualLightmapRecipeFile']).read_bytes());p=(a.moving/e['sourcePaletteRawRGBAFile']).read_bytes()
 need(sha(p)==e['actualGPUReadbackRGBAHash'],'actual moving native palette changed')
 palettes.append(('moving104',np.frombuffer(p,dtype=np.uint8).reshape(16,16,4)))
 for x in ev:
  if x.get('visualEvent')=='native-source-vertex-bulk-submission'and x.get('contextId')==3:
   uv=x['actualPackedLight'];triangles.extend([('moving104',[uv[i]for i in (0,1,2)]),('moving104',[uv[i]for i in (2,3,0)])])
 yy,xx=np.mgrid[0:241,0:241];uv=np.stack([xx,yy],-1).astype(np.float32)
 xy=np.clip(uv/256,np.float32(1/32),np.float32(31/32))*16-np.float32(.5)
 lo=np.floor(xy).astype(int);hi=np.minimum(lo+1,15);f=xy-lo.astype(np.float32)
 nx=np.where((f[...,0]>0)&(hi[...,0]!=lo[...,0]),2,1);ny=np.where((f[...,1]>0)&(hi[...,1]!=lo[...,1]),2,1)
 counts=nx*ny;proof=[];tables={}
 for name,p in palettes:
  q=p.astype(np.float32);aa=q[lo[...,1],lo[...,0]]
  bb=np.where((nx==2)[...,None],q[lo[...,1],hi[...,0]],aa)
  cc=np.where((ny==2)[...,None],q[hi[...,1],lo[...,0]],aa)
  dd=np.where((ny==2)[...,None],np.where((nx==2)[...,None],q[hi[...,1],hi[...,0]],cc),bb)
  old=np.floor(mix(mix(aa,bb,f[...,0:1]),mix(cc,dd,f[...,0:1]),f[...,1:2])+np.float32(.5)).astype(np.uint8)
  # Actual implementation uses flat dynamic loop count nx*ny and coordinates
  # reconstructed from quotient/remainder. Compare all raw tap values/order.
  samples=np.zeros((241,241,4,4),dtype=np.float32)
  for i in range(4):
   x=i%nx;y=i//nx;ix=np.where(x==0,lo[...,0],hi[...,0]);iy=np.where(y==0,lo[...,1],hi[...,1])
   z=q[iy,ix];samples[...,i,:]=np.where((i<counts)[...,None],z,0)
  gather=lambda i:np.take_along_axis(samples,np.broadcast_to(i[...,None,None],(241,241,1,4)),axis=2)[...,0,:]
  an=samples[...,0,:];bn=gather(nx-1);cn=gather((ny-1)*nx);dn=gather(counts-1)
  need(np.array_equal(aa,an)and np.array_equal(bb,bn)and np.array_equal(cc,cn)and np.array_equal(dd,dn),'native recipe loop tap mismatch')
  new=np.floor(mix(mix(an,bn,f[...,0:1]),mix(cn,dn,f[...,0:1]),f[...,1:2])+np.float32(.5)).astype(np.uint8)
  need(np.array_equal(old,new),'source lightmap sampled RGB mismatch')
  tables[name]=old
  proof.append({'sourceActualSameFramePalette':name,'sourceActualPaletteRGBAHash':sha(p.tobytes()),'exactSourceUV2Pairs':241*241,'exactSourceTapValues':int(np.sum(counts)*4),'actualSourceGLLinearRecipeMathPreserved':True})
 rng=random.Random(1064);before=after=0;groups={}
 for name,ids in triangles:
  need(all((x&65535)<=240 and (x>>16)<=240 for x in ids),'actual native UV2 outside known contract')
  keys=list(dict.fromkeys(ids));before+=len(ids);after+=len(keys)
  g=groups.setdefault(name,[0,0]);g[0]+=len(ids);g[1]+=len(keys)
  table=tables[name]
  one=lambda w:table[w>>16,w&65535].astype(np.float32)/np.float32(255)
  old=[one(w)for w in ids];cached=[one(w)for w in keys];new=[cached[keys.index(w)]for w in ids]
  need(np.array_equal(old,new),'actual source local UV2 dedup differs')
  color=np.array([[rng.random()for k in range(4)]for i in range(3)],dtype=np.float32)
  direction=np.array([rng.random()for i in range(3)],dtype=np.float32);bary=np.array([.25,.25,.5],dtype=np.float32)
  def product(samples):
   z=np.zeros(4,dtype=np.float32)
   for i in range(3):
    v=(color[i]*samples[i]).astype(np.float32);v[:3]*=direction[i];z+=v*bary[i]
   return z
  need(np.array_equal(product(old).view(np.uint32),product(new).view(np.uint32)),'source corner arithmetic changed')
 result={'scope':__doc__,'actualSourceOriginalPalettes':len(proof),'exactAdmittedSourceUV2Pairs':sum(x['exactSourceUV2Pairs']for x in proof),'exactOriginalTapChannelValues':sum(x['exactSourceTapValues']for x in proof),
  'actualSourceTriangles':len(triangles),'sourceLightmapSampleCallsBeforeDedup':before,'sourceLightmapSampleCallsAfterDedup':after,
  'actualSourcePerTriangleWorkCounts':{k:{'before':v[0],'after':v[1]}for k,v in groups.items()},'syntheticFloat32ColorArithmeticControlsExact':len(triangles),'proof':proof,'actualGpuOrFPS':False}
 a.out.write_text(json.dumps(result,indent=2)+'\n');print({k:v for k,v in result.items()if k!='proof'})
if __name__=='__main__':main()
