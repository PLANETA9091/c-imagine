#!/usr/bin/env python3
"""Lossless random-access transport of real original Voxy-produced native
packed quad sections. Does not generate LODs, meshes, materials or geometry;
all source words and source section metadata are preserved exactly. Split the
26-bit packed local geometry word from the original upper source attributes
and dictionary-compress the latter. Map body only; transport footer untouched.
"""
import argparse,hashlib,json,math,struct,pathlib,collections
from native_voxy_mesh_abi import section_key,quad,geometry_section_metadata
P=pathlib.Path;BASE=192;CAP=16128;MAGIC=bytes([181,73,20,119,38,172,54,94]);VERSION=1;HEADER=80;MASK26=(1<<26)-1
sha=lambda b:hashlib.sha256(b).hexdigest()
def need(ok,msg):
 if not ok:raise ValueError(msg)
def number(x,n):
 need(0<=x<BASE**n,'source wire digit overflow');b=bytearray(n)
 for i in range(n-1,-1,-1):x,b[i]=divmod(x,BASE)
 return bytes(b)
def read(x):
 r=0
 for d in x:need(d<BASE,'source byte outside optical alphabet');r=r*BASE+d
 return r
def u64(x):return number(x&0xffffffff,5)+number(x>>32,5)
def read64(b):return read(b[:5])|(read(b[5:])<<32)
def grouping(k):
 if k==1:return (1,0)
 best=None
 for d in range(1,5):
  for g in range(1,32):
   power=k**g
   if power>BASE**d or power>2**32:break
   score=(d/g,d,-g)
   if best is None or score<best[0]:best=(score,g,d)
 need(best is not None,'source upper palette capacity');return best[1:]
def section_meta(key,aabb,children,groups,model_width,raw):
 k=section_key(key);need(0<=k['level']<=4 and k['reservedLow4']==0,'original native Voxy section key range');need(0<=aabb<2**32 and 0<=children<=256 and model_width in (16,20),'source original native mesh metadata bounds');need(len(groups)==8 and all(type(x)is int and 0<=x<=65535 for x in groups),'original native eight geometry group counts');need(sum(groups)*8==len(raw) and 0<sum(groups)<=65535,'source original geometry buffer length disagreement');return {'key':key,'level':k['level'],'xyz':k['sectionXYZ'],'aabb':aabb,'children':children,'groups':groups,'modelWidth':model_width,'total':sum(groups),'sourceRawSHA256':sha(raw)}
def encode_tile(w,start,m):
 v=sorted(set(x>>26 for x in w));k=len(v);ix={x:i for i,x in enumerate(v)};g,d=grouping(k);data=[]
 if d:
  for i in range(0,len(w),g):
   x=0
   for j in range(g):x=x*k+(ix[w[i+j]>>26]if i+j<len(w)else 0)
   data.append(number(x,d))
 h=MAGIC+bytes([VERSION,m['modelWidth'],m['level']])+u64(m['key'])+number(m['aabb'],5)+number(m['children'],2)+number(m['total'],5)+number(start,5)+number(len(w),5)+b''.join(number(v0,3)for v0 in m['groups'])+number(int(m['sourceRawSHA256'][:8],16),5)+number(k,3)+bytes([g,d])+bytes([0,0,0]);need(len(h)==HEADER,'original Voxy mesh header width drift')
 return h+b''.join(number(x,6)for x in v)+b''.join(number(x&MASK26,4)for x in w)+b''.join(data)
def encode_mesh(raw,m):
 w=struct.unpack('<%dQ'%m['total'],raw);need(sha(raw)==m['sourceRawSHA256'],'source mesh hash changed');pages=[];start=0
 while start<len(w):
  n=len(w)-start
  while True:
   p=encode_tile(w[start:start+n],start,m)
   if len(p)<=CAP:break
   n//=2;need(n>0,'original source quad exceeds map body')
  pages.append(p);start+=n
 return pages

def decode_tile(p):
 need(p[:8]==MAGIC and HEADER<=len(p)<=CAP and all(x<BASE for x in p),'original Voxy mesh map header/alphabet');v,mw,level=p[8:11];need(v==VERSION and mw in (16,20),'source native mesh wire version');key=read64(p[11:21]);aabb=read(p[21:26]);children=read(p[26:28]);total=read(p[28:33]);start=read(p[33:38]);n=read(p[38:43]);groups=[read(p[43+3*i:46+3*i])for i in range(8)];digest=read(p[67:72]);k=read(p[72:75]);g,d=p[75:77];
 need(p[77:80]==bytes(3) and k>0 and (g,d)==grouping(k),'original Voxy mesh upper palette header');need(section_key(key)['level']==level and section_key(key)['reservedLow4']==0 and 0<=level<=4 and aabb<2**32 and children<=256 and 0<total<=65535 and sum(groups)==total and all(x<=65535 for x in groups) and n>0 and start+n<=total,'source native mesh section range');dictEnd=HEADER+6*k;loEnd=dictEnd+4*n;need(loEnd+math.ceil(n/g)*d==len(p),'source native mesh page length');values=[read(p[HEADER+6*i:HEADER+6*i+6])for i in range(k)];need(values==sorted(set(values))and all(x<2**38 for x in values),'source native upper attribute dictionary');lower=[read(p[dictEnd+4*i:dictEnd+4*i+4])for i in range(n)];need(all(x<1<<26 for x in lower),'native source packed position/face/span word width');upper=[]
 if k==1:upper=[values[0]]*n
 else:
  for i in range(math.ceil(n/g)):
   x=read(p[loEnd+d*i:loEnd+d*(i+1)]);idx=[0]*g
   for j in range(g-1,-1,-1):x,idx[j]=divmod(x,k)
   need(x==0,'source native attribute radix group out of range');upper.extend(values[v]for v in idx)
  upper=upper[:n]
 return {'key':key,'level':level,'aabb':aabb,'children':children,'total':total,'groups':groups,'modelWidth':mw,'digestPrefix':digest,'start':start,'words':[lo|(hi<<26)for lo,hi in zip(lower,upper)]}

def check_pages(raw,m,pages):
 words=[]
 for p in pages:
  t=decode_tile(p);need(t['start']==len(words)and all(t[k]==m[k]for k in ('key','level','aabb','children','total','groups','modelWidth'))and t['digestPrefix']==int(m['sourceRawSHA256'][:8],16),'source native mesh section identity differs');words.extend(t['words'])
 out=struct.pack('<%dQ'%len(words),*words);need(out==raw,'original native Voxy mesh roundtrip differs');return len(words)

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('sourceRun',type=P);p.add_argument('out',type=P);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False);source=a.sourceRun;comp=json.loads((source/'complete.json').read_text());need(comp['actualNativeVoxyRuntime']and comp['originalSourceVoxyDataOnly']and comp['sourceObserverNeverGeneratedLOD']and not comp['ownerWorldModified'],'actual original native Voxy source receipt missing');life=comp['sourceFixtureLifetime'];items=[];allModels=set();materialByFrame={};cpuModels=set();allNativeGpuModel=set();materialMeta={};materialTiles={};cpuByHash=set();
 for f in sorted(source.glob('gpu-*/receipt.json')):
  r=json.loads(f.read_text());need(r['sourceFixtureLifetime']==life and r['sourceGPUOriginalNativeDrawSubmissionObserved']and r['sourceNativeModelResourceCoverageComplete'],'actual original native GPU source coverage missing');frame=f.parent.name;model_width=16 if r['sourceActualGL_ARB_gpu_shader_int64']else 20;materialByFrame[frame]={m['sourceNativeModelId']for m in r['sourceNativeModelResources']};allNativeGpuModel.update(materialByFrame[frame]);
  for m in r['sourceNativeModelResources']:
   id=m['sourceNativeModelId'];meta=(f.parent/f'model-{id}-metadata.bin').read_bytes();need(len(meta)==64 and sha(meta)==m['sourceNativeGPUModelRecordSHA256'],'source native actual GPU model record hash');materialMeta.setdefault(id,set()).add(sha(meta));mt=[]
   for q in m['sourceNativeModelTileMipRGBA']:
    raw=(f.parent/f'model-{id}-mip{q["level"]}.rgba').read_bytes();need(len(raw)==q['width']*q['height']*4 and sha(raw)==q['sha256'],'source actual native GPU Voxy texture tile digest');mt.append(q['sha256'])
   materialTiles.setdefault(id,set()).add(tuple(mt))
  for j,q in enumerate(r['sourceNativeActualDrawnSectionSamples']):
   key=int(q['keyUnsigned']);meta=(f.parent/f'section-{j}-metadata.bin').read_bytes();raw=(f.parent/f'section-{j}-native-quads.u64le').read_bytes();need(sha(meta)==q['sourceNativeGPUSectionMetadataSHA256']and sha(raw)==q['sourceNativeGPUGeometrySHA256'],'actual native GPU source mesh/metadata receipt differs');d=geometry_section_metadata(meta);need(d['key']==key and d['groupCounts']==q['sourceNativeEightGeometryGroupCounts']and d['totalQuads']==q['sourceNativeSectionQuadCount'],'actual original GPU Voxy section metadata crosswalk');m=section_meta(key,int(q['sourceNativeSectionAABB']),256,d['groupCounts'],model_width,raw);name=frame+f'-section-{j:02d}';models={quad(x,model_width)['sourceVoxyModelId']for x in struct.unpack('<%dQ'%m['total'],raw)};need(models<=materialByFrame[frame],'actual source GPU Voxy geometry lacks original model material in same frame');allModels.update(models);items.append((name,'actual-original-source-GPU-resident-mesh',m,raw,models,frame,q['sameActualOriginalBuiltSectionWitness']))
 for f in sorted(source.glob('mesh-*/receipt.json')):
  r=json.loads(f.read_text());need(r['sourceFixtureLifetime']==life and r['sourceOriginalVoxyOutput']and r['sourceNativeWorldSectionCopyDataAPIExact'],'original native source BuiltSection receipt missing');raw=(f.parent/'native-built-quads.u64le').read_bytes();need(sha(raw)==r['sourceNativeOriginalMeshSHA256']and len(raw)==r['sourceNativeOriginalMeshBytes'],'actual native source BuiltSection mesh hash');ifEmpty=r['sourceNativeOriginalBuiltSectionEmpty'];
  if ifEmpty:continue
  off=r['sourceNativeOriginalQuadOffsets'];need(len(off)==8 and off[0]==0 and all(0<=x<=y<=len(raw)//8 for x,y in zip(off,off[1:])),'actual native Voxy BuiltSection group offsets');g=[y-x for x,y in zip(off,off[1:]+[len(raw)//8])];model_width=16;key=int(r['keyUnsigned']);m=section_meta(key,int(r['sourceNativeOriginalBuiltSectionAABB']),int(r['sourceNativeOriginalBuiltSectionChildExistence']),g,model_width,raw);models={quad(x,16)['sourceVoxyModelId']for x in struct.unpack('<%dQ'%m['total'],raw)};cpuModels.update(models);cpuByHash.add((key,sha(raw)));items.append((f.parent.name,'actual-original-source-BuiltSection-mesh',m,raw,models,None,False))
 rows=[];stats=collections.Counter();stable={k for k in materialMeta if len(materialMeta[k])==1 and len(materialTiles[k])==1}
 for name,kind,m,raw,models,frame,match in items:
  q=struct.unpack('<%dQ'%m['total'],raw);need(all(x!=0 and quad(x,m['modelWidth'])['sourceFace']<6 and quad(x,m['modelWidth'])['sourceVoxyModelId']<65536 for x in q),'actual original Voxy mesh has invalid source face/model index');pages=encode_mesh(raw,m);n=check_pages(raw,m,pages);d=a.out/name;d.mkdir();
  for i,p0 in enumerate(pages):(d/f'page-{i:03}.symbols').write_bytes(p0)
  row={'sourceName':name,'sourceNativeProducer':kind,'sourceFixtureLifetime':life,'sourceNativeKeyUnsigned':str(m['key']),'sourceNativeLevel':m['level'],'sourceNativeSectionXYZ':m['xyz'],'sourceNativePackedAABB':m['aabb'],'sourceNativeChildExistence':m['children'],'sourceChildExistenceUnknown':m['children']==256,'sourceNativeGroupCounts':m['groups'],'sourceModelWidth':m['modelWidth'],'sourceNativeRawMeshSHA256':m['sourceRawSHA256'],'sourceNativeQuadWordsExact':n,'sourceNativeUpperAttributeUniqueWords':len({x>>26 for x in q}),'nativeMapPages':len(pages),'nativeMapSymbols':sum(map(len,pages)),'sourceModelIds':sorted(models),'sameFrameOriginalSourceMaterialCoverage':frame is not None and models<=materialByFrame[frame],'sameSourceLifetimeStableMaterialResourceCoverage':models<=stable,'unresolvedSourceModelIds':sorted(models-stable),'sourceActualGPUFrame':frame,'sourceExactOriginalBuiltSectionToGPUResidentCrosswalk':bool(match and (m['key'],m['sourceRawSHA256'])in cpuByHash),'sourcePageSHAs':[sha(p0)for p0 in pages],'sourceWorldVisualClaim':False};(d/'receipt.json').write_text(json.dumps(row,indent=2)+'\n');rows.append(row);stats[kind+' sections']+=1;stats[kind+' exact quads']+=n;stats[kind+' raw bytes']+=len(raw);stats[kind+' logical base192 symbols']+=row['nativeMapSymbols'];stats[kind+' map pages']+=row['nativeMapPages']
 proof={'scope':__doc__,'sourceFixtureLifetime':life,'sourceActualNativeVoxyRuntime':True,'sourceOriginalVoxyLODGeneratedByCim':False,'sourceActualNativeMeshSections':len(rows),'sourceNativeGPUFrameModelIds':len(allNativeGpuModel),'sourceNativeCPUModelIds':len(cpuModels),'sourceNativeStableMaterialModelIds':len(stable),'sourceNativeCPUMaterialIdsUnresolved':sorted(cpuModels-stable),'sourceStats':dict(stats),'rows':rows};(a.out/'proof.json').write_text(json.dumps(proof,indent=2)+'\n');print({k:v for k,v in proof.items()if k!='rows'})
if __name__=='__main__':main()
