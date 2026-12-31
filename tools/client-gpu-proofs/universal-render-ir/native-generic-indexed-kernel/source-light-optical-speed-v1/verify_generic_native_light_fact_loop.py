#!/usr/bin/env python3
"""Independent actual native source AO/flat fact collection loop equivalence.
Native original vertex output is oracle only, not a rendered target proof.
Current runtime still requires authenticated actual source flat invariance.
"""
import argparse,json,pathlib,struct,hashlib,sys
P=pathlib.Path
def need(x,m):
 if not x:raise ValueError(m)
def F(n):return struct.unpack('<f',struct.pack('<I',int(n)&0xffffffff))[0]
def U(n):return int(n)&0xffffffff
def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('ao',type=P);a.add_argument('out',type=P);a.add_argument('runs',type=P,nargs='+');a=a.parse_args()
 sys.path.insert(0,str(a.ao.parent));import native_light_lowering as m
 def same(ctx,face,pos,shadeFactor,modelAO,quadAO,bucket,rgba,baked,tint,flatWitness):
  cf=ctx[(0,0,0)];n=m.N[face];shape,offset,partial=m.quad_shape(pos,face,cf.fullCollision)
  countOld=1;countNew=0 # source consumer center read shared before both paths
  if not modelAO or not quadAO:
   sample=m.N[bucket] if not modelAO and bucket!='unculled' else n if offset else (0,0,0)
   sf=ctx[sample];l=cf.packed()
   if sample!=(0,0,0):
    countOld+=2;countNew+=1 # original flat fact callback samples and center separately.
    l=0xf000f0 if cf.emissiveRendering else (sf.sky<<20)|(max(sf.block,cf.emission)<<4)
   else:countOld+=2 # original reads center twice; optimized already known
   if l!=flatWitness:return None
   sh=[m.f(shadeFactor)]*4;lv=[l]*4
  else:
   origin=n if offset else (0,0,0);d=[m.N[z]for z in m.T[face]['directions']]
   facts=[None]*9;diag=[];i=0;count=5
   while i<count:
    dest=i
    if i==0:sample=n
    elif i<5:sample=m.add(origin,d[i-1])
    else:
     k=diag[i-5];ai=0 if k<2 else 1;bi=3 if k in (0,3)else 2
     sample=m.add(m.add(origin,d[ai]),d[bi]);dest=5+k
    facts[dest]=ctx[sample];countOld+=1;countNew+=1
    if i==4:
     for k in range(4):
      ai=0 if k<2 else 1;bi=3 if k in (0,3)else 2
      if facts[1+ai].open() or facts[1+bi].open():diag.append(k)
      else:facts[5+k]=facts[1+ai]
     count=5+len(diag)
    i+=1
   front=facts[0];baseAO=front.shadeBrightness if offset else cf.shadeBrightness
   baseLight=(front if offset or not front.solidRender else cf).packed()
   rawShade=[];rawLight=[]
   for k in range(4):
    ai=0 if k<2 else 1;bi=3 if k in (0,3)else 2;d0=facts[5+k]
    rawShade.append(m.avg4(facts[1+bi].shadeBrightness,facts[1+ai].shadeBrightness,d0.shadeBrightness,baseAO))
    rawLight.append(m.blend4(facts[1+bi].packed(),facts[1+ai].packed(),d0.packed(),baseLight))
   sh=[None]*4;lv=[None]*4
   for k,j in enumerate(m.T[face]['vertexRemap']):
    if partial and m.T[face]['doNonCubicWeight']:
     w=m.T[face]['weights'][k];wt=[m.mulf(shape[w[i]],shape[w[i+1]])for i in range(0,8,2)]
     s=m.sum4(rawShade,wt);v=m.weighted4(rawLight,wt)
    else:s=rawShade[k];v=rawLight[k]
    sh[j]=m.mulf(s,shadeFactor);lv[j]=v
  out=[{'brightness':s,'rgba':m.source_rgba(c,s,tint),'packedUV2':m.baked_merge(v,b)}for s,v,c,b in zip(sh,lv,rgba,baked,strict=True)]
  return out,countOld,countNew
 def optic(f):
  fl=f['flags'];return m.Optic(f['sky'],f['block'],F(f['shadeBrightnessBits']),bool(fl&2),f['lightBlock'],bool(fl&1),bool(fl&8),f['lightEmission'],bool(fl&4))
 total=old=fast=refused=quad=actualAO=actualFlat=0;scenarios=[]
 for root in a.runs:
  for f in sorted(root.glob('*-native-context.json')):
   frame=json.loads(f.read_bytes());n0=0
   for s in frame['samples']:
    ctx={tuple(v['offset']):optic(v['facts'])for v in s['sourceOpticalContext']};shade=s['sourceDimensionShade']
    for l in s['sourceLayers']:
     raw=(root/l['meshFile']).read_bytes();need(hashlib.sha256(raw).hexdigest()==l['meshSha256'],'actual native source output oracle changed')
     tri=l['modelAmbientTriState'];need(tri in ('TRUE','DEFAULT','FALSE'),'original source tri-state')
     modelAO=l['sourceGlobalAO'] and (tri=='TRUE'or tri=='DEFAULT'and ctx[0,0,0].emission==0)
     for qi,q in enumerate(l['sourceBakedQuads']):
      rw=q['rawPackedVertices'];pos=[[F(rw[i*8+j])for j in range(3)]for i in range(4)]
      rgba=[[(U(rw[i*8+3])>>(8*k))&255 for k in range(4)]for i in range(4)];baked=[U(rw[i*8+6])for i in range(4)]
      tint=[(q['tintRGB']>>shift)&255 for shift in (16,8,0)];face=q['face'];bucket=q['bucket']
      sf=F(shade['shadedF32Bits'if q['shade']else'unshadedF32Bits'][m.NAMES.index(face)])
      flat=None
      if not modelAO or not q['quadHasAO']:
       _,offset,_=m.quad_shape(pos,face,ctx[0,0,0].fullCollision)
       if not modelAO and bucket!='unculled'and 'flatBucketPacked'in q:flat=q['flatBucketPacked']
       else:
        if not modelAO and bucket!='unculled'and bucket!=face:refused+=1;continue
        flat=q['flatAdjacentPacked']if (not modelAO and bucket!='unculled')or offset else q['flatCenterPacked']
      pred=m.shade_quad(ctx,(0,0,0),face,pos,shadeFactor=sf,mode='terrain',quadHasAO=q['quadHasAO'],modelHasAO=modelAO,sourceAOEnabled=l['sourceGlobalAO'],cullBucket=bucket,bakedRGBA=rgba,bakedLight=baked,tintRGB=tint,flatSamplePacked=flat)
      new=same(ctx,face,pos,sf,modelAO,q['quadHasAO'],bucket,rgba,baked,tint,flat)
      if new is None:refused+=1;continue
      got,before,after=new;need(got==pred,'actual source loop computed different summary')
      for i,z in enumerate(got):
       off=(qi*4+i)*32
       need(list(raw[off+12:off+16])==z['rgba']and struct.unpack_from('<I',raw,off+24)[0]==z['packedUV2'],'actual original native vertex source output mismatch')
       total+=1;n0+=1
      quad+=1;old+=before;fast+=after;actualAO+=int(modelAO and q['quadHasAO']);actualFlat+=int(not(modelAO and q['quadHasAO']))
   scenarios.append({'sourceFrame':str(f),'actualNativeCornersExact':n0})
 result={'scope':__doc__,'actualOriginalNativeSourceCornerOutputMatches':total,'sourceActualNativeQuads':quad,'originalSourceAOQuads':actualAO,'originalSourceFlatQuads':actualFlat,
  'sourceContextDependentFlatNotAdmitted':refused,'redundantReceiverCenterAndRawFactReadsBefore':old,'sourceRawFactReadsAfter':fast,'sameOriginalRawSourceOperationFloatBits':True,'actualGpuOrFPS':False,'scenarios':scenarios}
 a.out.write_text(json.dumps(result,indent=2)+'\n');print({k:v for k,v in result.items()if k!='scenarios'})
if __name__=='__main__':main()
