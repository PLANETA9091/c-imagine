#!/usr/bin/env python3
"""Source-data-only Voxy packed-face geometry consumer and audit.
Original native mesh and material words define all geometry here. This is
not an LOD or model generator. Native original transformed vertex GPU
readback and complete target rendering are separate validation gates.
"""
import argparse,json,struct,collections,math
from native_voxy_mesh_abi import quad,model_metadata,section_key
from voxy_native_mesh_wire import P,sha,need

def axes(axis,u,v,d):
 return (u,d,v) if axis==0 else (u,v,d) if axis==1 else (d,u,v)
def descriptor(q,model):
 f=q['sourceFace'];fd=model['sourceFaceData'][f];need(fd!=0xffffffff,'native absent original Voxy face')
 mins=(fd&15,(fd>>8)&15);maxs=(1+((fd>>4)&15),1+((fd>>12)&15));need(all(l<r for l,r in zip(mins,maxs)),'native source invalid face extent')
 lo=[v/16-0.00005 for v in mins];extent=[span-1+r/16-l for span,r,l in zip(q['sourceSpan'],maxs,lo)];rawD=(fd>>16)&63;d=(64 if rawD==63 else rawD)/64;d=d if f%2==0 else 1-d
 origin=tuple(p+k for p,k in zip(q['sourcePosition'],axes(f//2,*lo,d)));flags=model['sourceFlagsA']
 return {'origin':origin,'extent':extent,'repeatOrigin':lo,'axis':f//2,'tintMode':(fd>>24)&3,'cutout':bool(fd&(1<<22)or fd&(1<<23)and max(q['sourceSpan'])>1),'shaded':bool(flags&8),'modelTranslucent':bool(flags&4),'biomeTint':bool(flags&2),'sourceColorTint':model['sourceColorTint'],'sourceCustomId':model['sourceCustomId']}
def corner(d,c):
 uv=((c>>1)&1,c&1);ext=d['extent'];return tuple(x+y for x,y in zip(d['origin'],axes(d['axis'],ext[0]*uv[0],ext[1]*uv[1],0))),tuple(x+y*z for x,y,z in zip(d['repeatOrigin'],ext,uv))
def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('sourceRun',type=P);a.add_argument('out',type=P);a=a.parse_args();comp=json.loads((a.sourceRun/'complete.json').read_text());need(comp['actualNativeVoxyRuntime']and comp['originalSourceVoxyDataOnly']and comp['sourceObserverNeverGeneratedLOD'],'actual source runtime proof missing');life=comp['sourceFixtureLifetime'];counts=collections.Counter();rows=[];groups=collections.Counter();different=[]
 for p in sorted(a.sourceRun.glob('gpu-*/receipt.json')):
  r=json.loads(p.read_text());need(r['sourceFixtureLifetime']==life and r['sourceGPUOriginalNativeDrawSubmissionObserved'],'actual source native submitted draw proof missing');models={}
  for m in r['sourceNativeModelResources']:
   i=m['sourceNativeModelId'];original=(p.parent/f'model-{i}-metadata.bin').read_bytes();need(sha(original)==m['sourceNativeGPUModelRecordSHA256'],'native source material changed');models[i]=model_metadata(original)
  for si,x in enumerate(r['sourceNativeActualDrawnSectionSamples']):
   key=section_key(int(x['keyUnsigned']));lev=key['level'];scale=1<<lev;worldOrigin=tuple(v*32*scale for v in key['sectionXYZ']);raw=(p.parent/f'section-{si}-native-quads.u64le').read_bytes();need(sha(raw)==x['sourceNativeGPUGeometrySHA256'],'native source mesh changed');words=struct.unpack('<%dQ'%(len(raw)//8),raw);offset=0
   for group,n in enumerate(x['sourceNativeEightGeometryGroupCounts']):
    for w in words[offset:offset+n]:
     q=quad(w,16 if r['sourceActualGL_ARB_gpu_shader_int64']else 20);d=descriptor(q,models[q['sourceVoxyModelId']]);need(group<2 or q['sourceFace']==group-2,'native original geometry direction bucket mismatch')
     if (group==0)!=d['modelTranslucent']:different.append({'sourceFrame':p.parent.name,'sourceSection':str(x['keyUnsigned']),'sourceOriginalRawQuad':str(w),'sourceNativeGroup':group,'sourceModelTranslucentFlag':d['modelTranslucent'],'sourceModel':q['sourceVoxyModelId']})
     groups[group]+=1;counts['actualSourceNativeQuadDescriptors']+=1;counts['actualSourceNativeLod'+str(lev)+'QuadDescriptors']+=1;counts['sourceTintMode'+str(d['tintMode'])]+=1
     pts=[corner(d,i)for i in range(4)]
     need(all(math.isfinite(v)for pos,uv in pts for v in pos+uv),'source native face descriptor nonfinite')
     normalAxis=(1,2,0)[d['axis']];need(len({pos[normalAxis]for pos,uv in pts})==1 and len({pos for pos,uv in pts})==4,'native source face rectangle degeneracy')
     need(all(-0.000051<=v<=48.000001 for pos,_ in pts for v in pos),'source source local face decode outside representable packed domain')
     for pos,uv in pts:
      wp=tuple(s+v*scale for s,v in zip(worldOrigin,pos));need(all(math.isfinite(v)for v in wp),'source original world point nonfinite');counts['sourceDerivedCornerPositions']+=1
    offset+=n
   need(offset==len(words),'native source original geometry group coverage');rows.append({'frame':p.parent.name,'sourceSectionKeyUnsigned':x['keyUnsigned'],'sourceOriginalRawMeshSHA256':sha(raw),'level':lev,'sourceOriginalQuadDescriptors':len(words),'sourceDerivedCorners':4*len(words)})
 proof={'scope':__doc__,'sourceFixtureLifetime':life,'sourceActualNativeVoxyRuntime':True,'sourceOriginalLODGeneratedByCim':False,'counts':dict(counts),'sourceOriginalNativeGroupCounts':dict(groups),'sourceNativeGroupVsModelTranslucencyDifference':different,'sourceNativeGroupAuthoritativeDoNotInferFromModelTranslucency':True,'sourceActualOriginalTransformedCornerReadback':False,'originalAtlasNeighborFilteringNotQualified':True,'sourceVoxyNativeShaderLightingNotQualified':True,'stockTargetVisualEquivalence':False,'rows':rows};a.out.write_text(json.dumps(proof,indent=2)+'\n');print({k:v for k,v in proof.items()if k!='rows'})
if __name__=='__main__':main()
