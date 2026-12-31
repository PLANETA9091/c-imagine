#!/usr/bin/env python3
"""Actual source residual diagnosis: native original dispatcher shadow equation.
Only existing source conservative source-pixel residual pixels examined. Source
original texture/constructor bytecode/raw source entity position used; not a
claim of full shadow draw coverage (separate source native dispatch draw hook).
"""
import argparse,pathlib,json,sys,struct,hashlib,zipfile,io,re,subprocess,math,collections
import numpy as np
from PIL import Image
p=argparse.ArgumentParser();p.add_argument('source',type=pathlib.Path);p.add_argument('masks',type=pathlib.Path);p.add_argument('original_client_resources',type=pathlib.Path);p.add_argument('source_mods',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
J=lambda p:json.loads(p.read_text());F=lambda x:struct.unpack('<f',struct.pack('<I',x&0xffffffff))[0];sha=lambda b:hashlib.sha256(b).hexdigest();ff=lambda x:struct.unpack('<f',struct.pack('<f',x))[0]
path='assets/minecraft/textures/misc/shadow.png'
with zipfile.ZipFile(a.original_client_resources)as z:raw=z.read(path)
# Actual source authorized native mod bank has no override of vanilla shadow.
for mod in a.source_mods.glob('*.jar'):
 with zipfile.ZipFile(mod)as z:assert path not in z.namelist(),str(mod)
tex=np.asarray(Image.open(io.BytesIO(raw)).convert('RGBA'));assert np.max(tex[:,:,:3])==0
rows=J(a.source/'actual-source-entity-frames.json');frames=J(a.source/'actual-source-presented-frame-receipts.json');report=[];radii={}
def radius(row):
 renderer=row['sourceOriginalRendererClassResources'][0];h=renderer['sourceClassResourceSha256'];f=a.source/'classes'/(h+'.class');assert sha(f.read_bytes())==h
 if h not in radii:
  b=subprocess.run(['javap','-p','-c',str(f)],check=True,text=True,capture_output=True).stdout
  found=re.findall(r'// float ([0-9.]+)f\s+\d+: invokespecial[^\n]*MobRenderer\."<init>"[^\n]*',b);assert len(found)==1
  radii[h]=ff(float(found[0]))
 return radii[h]
for fr in frames:
 k=fr['sourceFrame'];mask=np.load(a.masks/f'frame-{k:02}-known-interior.npy');pred=np.load(a.masks/f'frame-{k:02}-source-predicted-rgb.npy');source=np.asarray(Image.open(a.source/fr['sourceFramebufferFile']).convert('RGB'));bad=mask&np.any(pred!=source,axis=-1);owner=np.load(a.masks/f'frame-{k:02}-original-source-model-owner.npy')
 known=[r for r in rows if r['sourceFrame']==k and r['sourceTypeId'] in ('minecraft:pig','minecraft:chicken')] # source-qualified original body models in actual masks
 for idx,row in enumerate(known,1):
  sel=bad&(owner==idx)
  if not np.any(sel):continue
  # Exact original native EntityRenderer constructor shadowStrength=1,
  # native adult unit scale and no custom renderer shadow override as audited.
  base=next(q for q in row['sourceOriginalRendererClassResources']if q['sourceClass']=='net.minecraft.client.renderer.entity.EntityRenderer');assert base['sourceClassResourceSha256']=='b307ff4083cfb34e87698d65c951454623ea8cfd7259bf74ff50bb4c2ac265bb'
  assert not row['sourceLivingInputs']['sourceBaby'] and F(row['sourceNativeLivingRendererBranchInputs']['sourceScaleF32Bits'])==1.
  cam=np.asarray(fr['actualSourceCameraXYZ']);pos=np.asarray(row['sourceCurrentPosition']);interp=np.asarray(row['sourceInterpolatedPosition'])
  d2=float(np.sum((pos-cam)**2));strength=ff(1.-d2/256.);rad=radius(row);groundY=100. # native source private fixture full stone below at y99
  assert abs(interp[1]-groundY)<.01 and (row['actualNativeRendererPackedLight']>>20)&15==15
  a0=math.floor(ff(ff(ff(strength-ff((interp[1]-groundY)*.5))*.5)*255.))
  M=np.asarray([F(x)for x in row['actualNativeSourceModelViewBits']]).reshape(4,4).T;P=np.asarray([F(x)for x in row['actualNativeSourceProjectionBits']]).reshape(4,4).T;im=np.linalg.inv(M);ip=np.linalg.inv(P);ro=(im@np.array([0.,0.,0.,1.]))[:3]
  ys,xs=np.where(sel);z=np.c_[(xs+.5)/source.shape[1]*2-1,1-(ys+.5)/source.shape[0]*2,np.zeros(len(xs)),np.ones(len(xs))];far=(ip@z.T).T;rd=(im@np.c_[far[:,:3],np.zeros(len(xs))].T).T[:,:3];rd/=np.linalg.norm(rd,axis=1)[:,None];t=(groundY-cam[1]-ro[1])/rd[:,1];world=cam+ro+rd*t[:,None]
  uv=.5-(world[:,[0,2]]-interp[[0,2]])/(2.*rad);pix=np.clip(np.floor(uv*np.array([tex.shape[1],tex.shape[0]])).astype(int),0,np.array([tex.shape[1]-1,tex.shape[0]-1]));alpha=tex[pix[:,1],pix[:,0],3].astype(float)/255.
  result=np.rint(pred[sel].astype(float)*(1.-(a0/255.)*alpha[:,None])).astype('uint8');exact=np.count_nonzero(np.all(result==source[sel],axis=1));report.append({'frame':k,'sourceTypeId':row['sourceTypeId'],'sourceActualRendererRadiusFromOriginalCtor':rad,'actualSourceCameraDistanceSquared':d2,'nativeOriginalShadowVertexAlpha':a0,'sourceTextureAlphaValues':sorted(set(alpha.tolist())),'sourceResidualPixels':len(xs),'nativeSourceShadowFormulaExact':int(exact)})
proof={'scope':'Residual source pixels only: exact original native EntityRenderDispatcher shadow strength formula, original native renderer constructor radius, original local source vanilla shadow texture and actual original source camera/entity raw position; no direct native shadow buffer capture or coverage claim.','originalShadowTextureSHA256':sha(raw),'rows':report,'totalResidual':sum(x['sourceResidualPixels']for x in report),'exactShadowFormulaResidual':sum(x['nativeSourceShadowFormulaExact']for x in report)}
a.out.write_text(json.dumps(proof,indent=2));print(proof)
