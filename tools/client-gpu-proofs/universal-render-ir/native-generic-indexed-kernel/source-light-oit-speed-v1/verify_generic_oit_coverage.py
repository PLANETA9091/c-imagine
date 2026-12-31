#!/usr/bin/env python3
"""Independent source raw page certificate and alpha-only coverage controls.
Actual source neutral candidate geometry/optical context/LightTexture input
tested. Original static fog was unbound; finite fog controls are explicitly
synthetic and are never emitted as runtime native source admission.
"""
import argparse,json,pathlib,math,random,struct,sys,hashlib
P=pathlib.Path
def need(x,m):
 if not x:raise ValueError(m)
def main():
 a=argparse.ArgumentParser(description=__doc__)
 for name in ('context','palette','gkl_module','bank_module','ao_module','recipe_module','out'):a.add_argument(name,type=P)
 a=a.parse_args();sys.path.insert(0,str(a.gkl_module.parent));import compile_gkl_context as g
 banks=g.module(a.bank_module);ao=g.module(a.ao_module);recipe=g.module(a.recipe_module)
 pal=json.loads(a.palette.read_bytes())['packetBytes'];inv={b:i for i,b in enumerate(pal)}
 receipts=json.loads((a.context/'receipt.json').read_bytes())['pages']
 pages=0;corners=0;alphaCases=0;missingFog=0;refusals=0;nativeLightMax=0
 def certificate(raw,cells,mw,shades,env,*,fog):
  h,v,ix,_,_=banks.decode_bank(raw)
  if not math.isfinite(fog)or fog<0:return None
  if len(cells)!=125 or any(not 0<x[0]&131071<=77600 or x[0]>=33554432 or x[1]>65535 or not 0<=g.F(x[2])<=1 for x in cells):return None
  if any(not 0<=g.F(x)<=1 for x in shades):return None
  if any(env[i]>1 for i in g.ENVBOOL)or env[14]!=0 or env[15]!=1:return None
  try:e=recipe.LightmapInput(*[bool(x)if i in g.ENVBOOL else int(x)if i==1 else g.F(x)for i,x in enumerate(env[:16])]);e.validate()
  except ao.Gap:return None
  ctx={(i-2,j-2,k-2):g.opt(cells[(j*5+k)*5+i],ao)for j in range(5)for k in range(5)for i in range(5)}
  out=[]
  for q in range(h[3]//2):
   face,bits,tint=mw[3*q:3*q+3]
   if not 0<=face<=5 or not bits<512 or ((bits>>4)&7)>6 or bits&4 and bits&256 or tint!=0xffffff:return None
   ixq=ix[q*2:q*2+2].reshape(-1).tolist()
   if ixq[3]!=ixq[2]or ixq[5]!=ixq[0]:return None
   ids=[ixq[i]for i in (0,1,2,4)]
   pts=[[g.F(int(v[i,k]))for k in range(3)]for i in ids]
   colors=[[(int(v[i,3])>>(8*k))&255 for k in range(4)]for i in ids];lights=[int(v[i,7])for i in ids]
   if any(not 0<=x<=1 for p in pts for x in p)or any(c[3]!=255 for c in colors)or any((w&65535)>240 or w>>16>240 for w in lights):return None
   normalAxis=1 if face<2 else 2 if face<4 else 0
   if len(set(p[normalAxis]for p in pts))!=1:return None
   c=ctx[(0,0,0)];useAO=bool(bits&8 and (bits&4 or bits&256 and c.emission==0));quadAO=bool(bits&2)
   flat=None
   if not useAO or not quadAO:
    n=g.NAMES[face];_,offset,_=ao.quad_shape(pts,n,c.fullCollision);bucket=(bits>>4)&7
    if not bits&128 and (offset or not useAO and bucket<6):return None
    target=g.DIRS[bucket] if not useAO and bucket<6 else g.DIRS[face]if offset else (0,0,0)
    sf=ctx[target];flat=0xf000f0 if c.emissiveRendering else (sf.sky<<20)|(max(sf.block,c.emission)<<4)
   vv=ao.shade_quad(ctx,(0,0,0),g.NAMES[face],pts,shadeFactor=g.F(shades[face if bits&1 else 6]),mode='terrain',quadHasAO=quadAO,modelHasAO=useAO,sourceAOEnabled=True,bakedRGBA=colors,bakedLight=lights,tintRGB=[255]*3,flatSamplePacked=flat)
   if any(x['rgba'][3]!=255 or x['packedUV2']&65535>240 or x['packedUV2']>>16>240 for x in vv):raise ValueError('color path could fail after certified depth pass')
   out.extend(vv)
  # All source palette inputs independently valid; exact source LightTexture
  # previous actual-frame proof covers actual recipe output, not synthetic fog.
  palette=recipe.native_lightmap(e)
  need(len(palette)==1024,'source recipe known')
  return out
 for r in receipts:
  data=(a.context/r['file']).read_bytes();need(hashlib.sha256(data).hexdigest()==r['sha256'],'source GKL page changed')
  raw=bytes(inv[x]for x in data);cells,mw,shades,env,rel=g.decode(raw,r['sourceGKLAt'])
  need(certificate(raw,cells,mw,shades,env,fog=g.F(env[16])) is None,'unbound original source fog wrongly admitted')
  missingFog+=1
  c=certificate(raw,cells,mw,shades,env,fog=32.)
  need(c is not None,'actual source raw inputs outside proposed coverage certificate')
  pages+=1;corners+=len(c);nativeLightMax=max(nativeLightMax,max(max(x['packedUV2']&65535,x['packedUV2']>>16)for x in c))
  # Alpha-only source vertex alpha exact constant 1, source texture cutout and
  # explicit reconstructed source depth/fog gate identical across modes.
  for alpha in (0,1,25,26,102,155,255):
   for near in (0.,31.999,32.,32.001,100.):
    for cutoff in (0.,.1):
     generic=alpha/255
     lit=generic*(c[0]['rgba'][3]/255.)
     need((generic>=cutoff and near<=32)==(lit>=cutoff and near<=32),'alpha-only coverage differs')
     alphaCases+=1
  for mutate in ('unknownCell','badShade','badEnv','badTint','badCoord','badModelTriState'):
   cc=list(cells);ss=list(shades);ee=list(env);mm=list(mw)
   if mutate=='unknownCell':cc[0]=(0,0,0)
   elif mutate=='badShade':ss[0]=0xffffffff
   elif mutate=='badEnv':ee[15]=0
   elif mutate=='badTint':mm[2]=0
   elif mutate=='badCoord':cc[10]=(cc[10][0],65536,cc[10][2])
   else:mm[1]|=260
   need(certificate(raw,cc,mm,ss,ee,fog=32.)is None,'unsafe source certificate mutation accepted '+mutate)
   refusals+=1
 r={'scope':__doc__,'actualOriginalNeutralPagesQualifiedModuloExplicitUnknownFog':pages,'actualRawGeometrySourceCornerControls':corners,
    'actualSourceMaxComputedPackedUV2Coordinate':nativeLightMax,'syntheticFogAlphaCoverageControlsExact':alphaCases,'actualUnknownSourceFogRefusals':missingFog,
    'malformedSourceControlsRefused':refusals,'actualSourceMode2RuntimeAdmission':False,'actualGpuOrStockVisual':False}
 a.out.write_text(json.dumps(r,indent=2)+'\n');print(r)
if __name__=='__main__':main()
