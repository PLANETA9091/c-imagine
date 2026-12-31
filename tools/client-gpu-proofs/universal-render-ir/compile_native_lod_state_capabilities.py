#!/usr/bin/env python3
"""Conservative original-source cube-depth LOD candidate classification.
No block-name whitelist: actual source native base/neutral leaf quad positions,
original atlas alpha, original native selected wrapper resource graph, source
base shape/optics. Still requires source current runtime context/lighting
admission. Unknown geometry never becomes opaque. Material/color not LOD proof.
"""
import argparse,pathlib,json,hashlib,struct,collections
import numpy as np
from compile_native_geometry_bvh import word,floats3
from compile_native_particle_material_binding import decode as decode_mat
from emit_compact_ir import decode as decode_u24
from compile_native_state_binding import BASE,BLOCK_ENTITY,FLUID,SEED_VARIANT,MODEL_SHAPE,GAP
sha=lambda x:hashlib.sha256(x).hexdigest()
f=lambda b:struct.unpack('<f',struct.pack('<I',int(b)&0xffffffff))[0]
def quad_class(pts,opaque):
 if any(not(np.isfinite(p).all())or any(v<0 or v>1 for v in p)for p in pts):return None,None
 if not opaque:return True,None
 coords=[set(p[i]for p in pts)for i in range(3)];axis=[i for i in range(3)if len(coords[i])==1]
 if len(axis)!=1 or len(set(pts))!=4:return True,None
 k=axis[0];other=[j for j in range(3)if j!=k];v=next(iter(coords[k]));
 if v not in (0.,1.)or any(coords[j]!={0.,1.}for j in other):return True,None
 # Exact original CCW outward normal, both triangles; no invented face.
 p0,p1,p2,p3=map(np.array,pts);n=np.cross(p1-p0,p2-p0);n2=np.cross(p3-p2,p0-p2);sign=1 if v==1 else -1
 if n[k]*sign<=0 or n2[k]*sign<=0:return True,None
 return True,2*k+int(v==1)
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('geom',type=pathlib.Path);p.add_argument('states',type=pathlib.Path);p.add_argument('shape',type=pathlib.Path);p.add_argument('materials',type=pathlib.Path);p.add_argument('atlas',type=pathlib.Path);p.add_argument('wrapper',type=pathlib.Path);p.add_argument('lod_section',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 m=json.loads((a.geom/'manifest.json').read_text());g=(a.geom/'geometry.u24').read_bytes();assert sha(g)==m['files']['geometry.u24'];tab=m['layout']['tables'];pos=[floats3(g,tab['positions']['start']+4*i)for i in range(m['palettes']['positions'])];sprites=json.loads((a.geom/'sprites.json').read_text());programs=json.loads((a.geom/'programs.json').read_text());mat=json.loads((a.materials/'receipt.json').read_text());bank=(a.materials/'material-symbol-bank.bin').read_bytes();assert sha(bank)==mat['bankSha256'];materials={x['sourceSheetSha']:x for x in mat['sheets']};atlas={x['id']:x for l in a.atlas.open()if(x:=json.loads(l)).get('type')=='sprite' and x['atlas']=='minecraft:textures/atlas/blocks.png'};opa={}
 def opaque(sheet):
  if sheet not in opa:
   if sheet not in materials:opa[sheet]=False;return False
   x=materials[sheet];d=bank[x['offset']:x['offset']+x['compressedSymbols']];assert sha(d)==x['payloadSha256'];r=decode_mat(d);assert sha(r.tobytes())==x['sourceDecodedRGBAHash'];opa[sheet]=bool(np.all(r[:,:,3]==255))
  return opa[sheet]
 quad=[]
 for i in range(m['nativeQuadCount']):
  st=tab['quads']['start']+9*i;ps=[pos[word(g,st+1+2*j)&65535]for j in range(4)];sid=word(g,st)&4095;quad.append(quad_class(ps,opaque(sprites[sid]['nativeSheetSha256'])))
 def full(refs):
  mask=0
  for valid,side in refs:
   if not valid:return False
   if side is not None:mask|=1<<side
  return mask==63
 base=[]
 for i in range(m['nativeProgramCount']):
  st=tab['models']['start']+3*i;begin,x,y=(word(g,st+j)for j in range(3));total=(x&511)+((x>>9)&511)+(y&511)+((y>>9)&511);refs=[word(g,tab['references']['start']+begin+j)for j in range(total)];base.append(full([quad[q]for q in refs]) and programs[i]['layerCounts'][3]==0)
 # Actual same-generation native wrapper leaves and state selector graph.
 leaf={};graph=json.loads((a.wrapper/'wrapper-resources/actual-native-wrapper-resources.json').read_text());nodes=graph['sourceObjectNodes'];roots=graph['sourceNativeStateRoots'];assert graph['sourceGeneration']==m['nativeRegistry'];layers=json.loads((a.wrapper/'actual-native-state-default-layers.json').read_text())['nativeStatePlusOneToLayerSet'];leafStrict=0
 for line in (a.wrapper/'actual-native-neutral-leaves.jsonl').open():
  r=json.loads(line);q=[]
  for bucket in r['sourceNeutralBuckets']:
   for v in bucket['quads']:
    vertices=v['rawPackedVertices'];ps=[tuple(f(vertices[i*8+j])for j in range(3))for i in range(4)];sprite=atlas.get(v['sprite']);alpha=all(((vertices[i*8+3]&0xffffffff)>>24)==255 for i in range(4));q.append(quad_class(ps,sprite is not None and opaque(sprite['sheetSha256'])and alpha))
  # Native default state layer will be checked per actual state; fixed
  # cutout source leaves may be opaque too, but keep this first LOD strict.
  eligible=r['sourceNeutralLeafComplete'] and (r['sourceRenderLayerPolicy']=='nativeStateRenderLayerFallback' or all(v['nativeChunkLayerOrdinal'] in (0,1,2)for v in r['sourceRepresentativeNativeLayers'])) and full(q);leaf[str(r['sourceChildId'])]=eligible;leafStrict+=eligible
 def evalRoot(i,masks):
  k=str(i);node=nodes[k];op=node['operator']
  if op=='childUnbound':return leaf.get(k,False)
  if op=='ordered_weighted_child':return bool(node['orderedChildren']) and all(evalRoot(c['sourceChildId'],masks)for c in node['orderedChildren'])
  if op=='ordered_selector_children_reseed':
   mk=masks.get(k);assert mk is not None;sel=[c for j,c in enumerate(node['orderedChildren'])if j//64<len(mk)and (int(mk[j//64])&((1<<64)-1))>>(j%64)&1];return bool(sel)and all(evalRoot(c['sourceChildId'],masks)for c in sel)
  raise AssertionError('unsupported source wrapper')
 direct=decode_u24((a.states/'state-direct.u24').read_bytes());metadata=json.loads((a.states/'state-metadata.json').read_text());assert metadata['registrySha256']==m['nativeRegistry'];n=len(metadata['states']);stateMap={x['canonical']:x['nativeId']for x in metadata['states']};off=direct[5];assert direct[0:3]==[0xc14954,2,n]
 classes=np.full(n,2,dtype='u1');reasons=collections.Counter();fullShape='36794344fc510540e1135c3681ba3f8585618677f6f09f039df4fc6d7513298c'
 for l in (a.shape/'state-shapes.jsonl').open():
  r=json.loads(l)
  if r.get('type')!='state':continue
  i=r['nativeId'];assert stateMap[r['canonical']]==i
  if r['air']:
   classes[i]=0;reasons['nativeSourceAir']+=1;continue
  if r['blockEntity']or r['hasFluid']or r['hasOffsetFunction']or not r['fullCollision']or not r['canOcclude']or r['lightBlock']!=15 or r['occlusion']!=fullShape:
   reasons['unqualifiedCurrentBaseOpticalShape']+=1;continue
  g0,packed,_=direct[off+3*i:off+3*i+3];flags=packed&255;sourceClass=metadata['states'][i]['modelClass'];root=roots.get(str(i+1));ok=False
  if root is not None and layers.get(str(i+1))in(1,2,4):
   ok=evalRoot(root['sourceRootResourceId'],root['sourceStaticNativeSelectorCacheMasks'])
  elif sourceClass=='net.minecraft.client.resources.model.SimpleBakedModel' and flags&BASE and flags&MODEL_SHAPE and not flags&(BLOCK_ENTITY|FLUID|GAP|SEED_VARIANT):
   ok=base[g0]
  if ok:classes[i]=1;reasons['exactOriginalBaseGeometryFullOpacityCandidate']+=1
  else:reasons['unqualifiedNativeModelOrMaterial']+=1
 (a.out/'native-lod-source-state-candidates.u8').write_bytes(classes.tobytes());sec=json.loads(a.lod_section.read_text());palette=[]
 for name in sec['actualPalette']:
  # Source native registry keys preserved exactly; source chunk palette uses
  # canonical sorted properties and source generation. No guessed alias.
  key=stateMap.get(name);palette.append(int(classes[key])if key is not None else 2)
 old=np.array(sec['classification']);ids=np.array(sec['stateIds']);new=np.array(palette);report={'scope':'Conservative exact original base geometry/atlas/shape capability candidates, not current live source-world occlusion certification. Unknown state never becomes opaque without runtime admission; no collision change or final source visual output.','sourceRegistrySHA256':m['nativeRegistry'],'originalBaseFullOpaqueModelPrograms':sum(base),'actualWrapperFullOpaqueLeafCandidates':leafStrict,'sourceClassificationCounts':dict(reasons),'actualSourceSectionPaletteClassification':palette,'actualSourceSectionCounts':dict(collections.Counter(map(int,new[ids]))),'previousHandWhitelistSectionCounts':dict(collections.Counter(map(int,old[ids]))),'actualRawSourceSectionStateClassificationMatchesOld':int(np.sum(new[ids]==old[ids])),'candidateTableSHA256':sha(classes.tobytes())};(a.out/'proof.json').write_text(json.dumps(report,indent=2));print(json.dumps(report,indent=2))
if __name__=='__main__':main()
