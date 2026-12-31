#!/usr/bin/env python3
"""Actual native neutral static model + CFM2 raw source visibility resident
ABI4 page. Original selected source world quads are independent oracles only.
Static per-quad AO metadata may bind only an entire original neutral geometry
identity with actual native raw BakedQuad field evidence. Missing ANY neutral
quad metadata rejects the model, not an inferred default. No per-mod rules.
"""
import argparse,collections,hashlib,json,math,re,struct
from pathlib import Path
from compile_native_context_quad_programs import Q,FACES,BUCKETS,LAYERS
from compile_scene_optical_field import BASE,word,checksum
from compile_native_visible_map_page import QWORDS,align128
from scene_optical_context_wire import source_cell,tuple_symbols,untuple
from resolve_native_atlas_uv import AtlasResolver
from append_visible_map_bvh import make_tree,certify,bits,f32,union
from compile_native_face_mask_v2 import evaluate
PHASES=('baseline','state-edit','neighbor-edit','diagonal-edit','restore')
def need(c,m):
 if not c:raise ValueError(m)
def L(p):return json.loads(Path(p).read_text())
def sha(b):return hashlib.sha256(b).hexdigest()
def file_sha(p):
 h=hashlib.sha256()
 with Path(p).open('rb') as f:
  for b in iter(lambda:f.read(1<<20),b''):h.update(b)
 return h.hexdigest()
def u(x):return x&0xffffffff
def sd(x):return x if x<1<<31 else x-(1<<32)
def syms(xs):return [v for x in xs for v in word(x)]
def digits(x,n):
 out=[0]*n
 for i in range(n-1,-1,-1):out[i]=x%BASE;x//=BASE
 need(x==0,'native symbol width overflow');return out
def indexed(xs,palette):
 inv={x:i for i,x in enumerate(palette)};n=1 if len(palette)<=BASE else 2
 need(len(palette)<=BASE**2,'native index dictionary capacity')
 return [s for q in xs for s in digits(inv[q],n)],n
def qkey(raw):
 return tuple(raw)
def actual_key(l,q,spriteByName):
 ly=LAYERS.index(l['layer'].split('[',1)[1].split(':',1)[0])
 return (spriteByName[q['sprite']]['nativeSpriteId'],BUCKETS.index(q['bucket']),FACES.index(q['face']),ly,int(q['shade']),q['tintIndex'],*map(u,q['atlasBoundsBits']),*map(u,q['rawPackedVertices']))
def raw_q_to_source(q,sprites):
 return {'sprite':sprites[q[0]]['name'],'atlasBoundsBits':list(q[6:10]),'rawPackedVertices':list(q[10:])}
def compile_bvh(desc):
 bounds=[]
 for row in desc:
  pts=[[f32(row[4+4*j+k])for k in range(3)]for j in range(4)]
  need(all(math.isfinite(x)and -1<=x<=2 for p in pts for x in p),'native quad bounds')
  bounds.append(tuple(min(p[k]for p in pts)for k in range(3))+tuple(max(p[k]for p in pts)for k in range(3)))
 root=union(bounds,range(len(bounds)));nodes,ids=make_tree(bounds)
 rays=certify(bounds,nodes,ids)
 bh=[0x43494256,1,len(nodes),len(ids),0 if nodes else 0xffffffff,*map(bits,root)];bh.append(checksum(bh))
 packed=[ids[i]|((ids[i+1] if i+1<len(ids)else 0)<<9)for i in range(0,len(ids),2)]
 return bh+[x for n in nodes for x in n]+packed,root,rays
def rect_flags(row):
 # Exact source native axis rectangle winding; no guessed nominal normal.
 # Keep full original vertices. Vertex shader independently validates the
 # flag and reconstructed p1/p3 bit patterns; fall back general otherwise.
 pts=[row[4+4*j:7+4*j]for j in range(4)];p0,p1,p2,p3=pts
 for axis in range(3):
  tg=[j for j in range(3)if j!=axis]
  if not all(p[axis]==p0[axis]for p in pts)or any(p0[j]==p2[j]for j in tg):continue
  for swap,ch in enumerate(tg):
   b=list(p0);d=list(p2);b[ch]=p2[ch];d[ch]=p0[ch]
   if b!=p1 or d!=p3:continue
   positive=((f32(p2[tg[0]])>f32(p0[tg[0]]))==(f32(p2[tg[1]])>f32(p0[tg[1]])))!=(axis==1)
   positive=positive!=(swap==1)
   return 8|(axis<<4)|(swap<<6)|(128 if positive else 0)
 return 0
def main():
 ap=argparse.ArgumentParser(description=__doc__)
 for k in ('sourceRun','baseStates','baseRaw','baseBank','nativeAtlas','palette','common','nativeModelProof','cfm2','originalFaceProof','out'):ap.add_argument(k,type=Path)
 ap.add_argument('--max-instances',type=int,default=6)
 ap.add_argument('--tile-index',type=int,default=-1,help='partition admitted positions; -1 requires one complete tile')
 a=ap.parse_args();need(1<=a.max_instances<=6,'native resident tile limit')
 comp=L(a.sourceRun/'complete.json');need(comp.get('actualNativeSource') and comp.get('sourceRegistryVerified') and not comp.get('ownerWorldModified'),'actual authorized original source closure missing')
 manifest=L(a.baseBank/'manifest.json');need(file_sha(a.baseRaw/'quad-raw.bin')==manifest['sourceReceipt']['quad-raw.bin'],'original base geometry bank hash mismatch')
 allSprites=L(a.baseBank/'sprites.json');sprites={s['nativeSpriteId']:s for s in allSprites};spriteByName={s['name']:s for s in allSprites}
 resolver=AtlasResolver(a.nativeAtlas,spriteByName)
 classes={x['sourceRuntimeModelClass']:x for x in L(a.nativeModelProof)}
 src=[];byId=collections.defaultdict(list);byPos=collections.defaultdict(set);worlds={};sourceNodes={}
 for phase in PHASES:
  f=a.sourceRun/(phase+'-native-context.json');d=L(f)
  need(d['sourceRegistrySha256']==manifest['nativeRegistry'],'original native registry generation differs')
  rows=d['samples']+d['vanillaNeighborSamples'];w={}
  for sample,s in enumerate(rows):
   i=s['sourceNativeId'];pos=tuple(s['sourcePosition']);r=(phase,sample,s)
   src.append(r);byId[i].append(r);byPos[pos].add(i);sourceNodes[phase,pos]=s
   for q in s['sourceOpticalContext']:
    p=tuple(pos[j]+q['offset'][j]for j in range(3));r0=q['facts'];z=source_cell(r0['nativeStatePlusOne'],r0['sky'],r0['block'],u(r0['shadeBrightnessBits']),r0['lightBlock'],r0['lightEmission'],r0['flags'])
    need(w.setdefault(p,z)==z,'actual source context overlap mismatch')
  worlds[phase]=w
 need(src,'actual original model observations missing')
 # Optional newer source-neutral full native resource metadata snapshots.
 # These are complete source BakedModel bucket reads, never visible outputs.
 neutralMeta=collections.defaultdict(list)
 for phase in PHASES:
  rs=a.sourceRun/(phase+'-resource-snapshot.json')
  if not rs.is_file():continue
  snap=L(rs);rows=snap.get('actualSourceNeutralStaticModels',[])
  if rows:
   need(snap['sourceStaticNativeModelProofSha256']==file_sha(a.nativeModelProof),'neutral native source class proof changed')
   for r in rows:
    if 'sourceNeutralMetadataRefusal' not in r:neutralMeta[r['nativeStateId']].append((phase,r))
 states={}
 for line in a.baseStates.open():
  x=json.loads(line)
  if x.get('nativeId')in byId:states[x['nativeId']]=x
  if len(states)==len(byId):break
 models={m['geometrySha']:m for m in L(a.baseRaw/'models.json')};refs=(a.baseRaw/'model-quad-ids.symbols').read_bytes();raw=(a.baseRaw/'quad-raw.bin').read_bytes()
 cf=L(a.cfm2);need(cf[1]==2 and cf[2]==len(cf),'CFM2 source resource payload mismatch')
 actual_face=L(a.originalFaceProof);faceProof={(q['phase'],tuple(q['pos'])):q for q in actual_face['cases']}
 need(len(faceProof)==len(src) and not actual_face.get('refused'),'current original face source proof incomplete')
 staticStates={};refused={};oracle=[];corners=0
 for i,rs in sorted(byId.items()):
  st=states[i]
  try:
   need(st['baseModel']and st['shape']=='MODEL' and not st['blockEntity'] and not st['fluid'],'original native dynamic/BE/fluid model unresolved')
   need(st['modelClass']in classes,'original source model geometry not native static bucket class')
   need(not st['differsBetweenSeeds'] and st['baseGeometry0']==st['baseGeometry1'],'original neutral source seeded model differs')
   c=classes[st['modelClass']];m=models[st['baseGeometry0']];base=[]
   for k in range(m['quadCount']):
    a0,b0,c0=refs[m['quadIndexOffset']+3*k:m['quadIndexOffset']+3*(k+1)];ix=a0*BASE*BASE+b0*BASE+c0;q=Q.unpack_from(raw,ix*Q.size);base.append((ix,q))
   # Native block renderer calls directional buckets first then general,
   # preserve original within-bucket source list order exactly.
   base.sort(key=lambda t:(t[1][3],t[1][1] if t[1][1]else 7))
   meta={};observations=[]
   for phase,sample,s in rs:
    need(len(s['sourceLayers'])==1,'multiple original source layers unresolved')
    l=s['sourceLayers'][0];model=l['actualSourceModelBinding'];pos=tuple(s['sourcePosition'])
    need(model['runtimeClass']==st['modelClass'] and model['sourceClassResourceSha256']==c['sourceModelClassSha256'],'actual native runtime model identity differs')
    field=model['runtimeInstanceFields'];need(field.get(c['unculledField'],{}).get('runtimeClass')=='java.util.ArrayList' and field.get(c['culledField'],{}).get('runtimeClass')=='java.util.EnumMap','actual native bucket resource container differs')
    need(model['derivedModelDataProperties']==[] and all(x==0 for x in l['sourceOffset']),'source dynamic model data/offset unresolved')
    center=next(q['facts']for q in s['sourceOpticalContext']if q['offset']==[0,0,0])
    ao=l['sourceGlobalAO'] and (l['modelAmbientTriState']=='TRUE' or l['modelAmbientTriState']=='DEFAULT' and center['lightEmission']==0)
    # Exact current source generation raw native source state light policy.
    # This candidate admits source ordinary nonemissive AO only.
    need(ao and center['lightEmission']==0 and not(center['flags']&8),'non-AO/emissive native context separate')
    fp=faceProof[phase,pos];v={f['sourceDirection']:f['visible']for f in fp['faces']}
    expected=[(ix,q)for ix,q in base if q[1]==0 or v[q[1]-1]]
    got=[actual_key(l,q,spriteByName)for q in l['sourceBakedQuads']]
    # Compare every original geometry/attribute/bucket/order bit, not just
    # native source bucket count. Source actual final native selected
    # geometry is not included in the resident geometry payload.
    need([tuple(q)for ix,q in expected]==got,'source current neutral+raw visibility does not reproduce original ordered BakedQuad attributes')
    for (ix,bq),q in zip(expected,l['sourceBakedQuads']):
     need(q['tintIndex']==-1 and q['tintRGB']==0xffffff,'source runtime tint requires separate native rule')
     need(not q['flatCenterStateEmissionAtSample'] and not q['flatCenterStateEmissiveAtSample'] and not q['flatAdjacentCenterStateEmissionAtSample'] and not q['flatAdjacentCenterStateEmissiveAtSample'],'native dynamic flat context missing')
     fm=(bool(ao),bool(q['quadHasAO']),u(s['sourceDimensionShade']['shadedF32Bits'if bq[4]else'unshadedF32Bits'][bq[2]]))
     need(meta.setdefault(ix,fm)==fm,'same native neutral original quad lighting metadata changed')
    observations.append({'phase':phase,'sample':sample,'position':pos,'sourceNativeStateId':i,'actualOriginalVisibleQuads':len(got),'actualOriginalVisibleNativeOrderedWordsExact':len(got)*len(base[0][1]),'sourceCFM2Faces':v})
   completeNeutral=False;nativeNeutralRows=neutralMeta.get(i,[])
   if nativeNeutralRows:
    originalResourceIdentity=None
    for phase,r in nativeNeutralRows:
     need(r['runtimeModelClass']==st['modelClass'] and r['sourceModelClassSha256']==c['sourceModelClassSha256'] and r['neutralResourceThreeSeedExact'] and not r['sourceWorldVisibilityApplied'] and not r['sourceWorldLightingComputed'],'source neutral complete native bucket witness missing')
     resource=(r['modelResourceIdentity'],r['unculledBucketResourceIdentity'],r['culledMapResourceIdentity'],r['directionBucketResourceIdentities'],r['nativeLayers'],r['modelAmbientOcclusion'])
     if originalResourceIdentity is None:originalResourceIdentity=resource
     else:need(resource==originalResourceIdentity,'source static model resource identity/contents changed within actual generation')
     nl=r['nativeLayers'];need(len(nl)==1 and r['modelAmbientOcclusion'],'neutral native layer/AO qualification differs')
     rawNeutral=[actual_key(nl[0],q,spriteByName)for q in nl[0]['nativeNeutralBakedQuads']]
     need(rawNeutral==[tuple(q)for ix,q in base],'actual complete source neutral resource does not exactly match independent base geometry')
     # Dimension shade from actual original native context of same center
     # source state and capture, never from selected visibility.
     sample=next(s0 for ph,si,s0 in rs if ph==phase);l=sample['sourceLayers'][0]
     need(nl[0]['nativeModelAmbientTriState']==l['modelAmbientTriState'],'native neutral original model AO tri-state mismatch')
     for (ix,bq),q in zip(base,nl[0]['nativeNeutralBakedQuads']):
      need(q['tintIndex']==-1,'neutral source tint rule missing')
      fm=(True,bool(q['quadHasAO']),u(sample['sourceDimensionShade']['shadedF32Bits'if bq[4]else'unshadedF32Bits'][bq[2]]))
      # A never-visible non-AO quad also needs exact source flat emission
      # policy; keep this limited neutral metadata lane conservative.
      need(ix in meta or fm[1],'unseen original non-AO quad requires source flat-light facts')
      need(meta.setdefault(ix,fm)==fm,'actual neutral/visible source BakedQuad metadata differs')
    completeNeutral=True
   missing=[(ix,BUCKETS[q[1]])for ix,q in base if ix not in meta]
   need(not missing,'neutral native BakedQuad AO metadata missing: '+str(missing))
   need(len(base)<=64 and all(q[5]==-1 for _,q in base),'original native neutral quad bound/tint')
   staticStates[i]={'state':st,'base':base,'meta':meta,'positions':sorted({tuple(x[2]['sourcePosition'])for x in rs}),'sourceStaticModelProof':c,'originalObservations':observations,'actualCompleteNeutralResourceSnapshot':completeNeutral}
   oracle.extend(observations);corners+=sum(r['actualOriginalVisibleQuads']*4 for r in observations)
  except (ValueError,AssertionError,KeyError)as e:refused[i]={'sourceState':st.get('canonical'),'reason':str(e),'actualSourceObservations':len(rs)}
 need(staticStates,'no complete original neutral static model admission')
 # All resident model programs shared by native state, not per source
 # position/history. A raw state change selects a different admitted model.
 allPositions=sorted(p for p,ids in byPos.items()if ids<=set(staticStates))
 if a.tile_index<0:
  need(0<len(allPositions)<=a.max_instances,'native resident instance bound; partition explicit')
  positions=allPositions
 else:
  positions=allPositions[a.tile_index*a.max_instances:(a.tile_index+1)*a.max_instances]
  need(positions,'native resident tile index out of source coverage')
 pageObs=[q for q in oracle if tuple(q['position'])in positions]
 # Stage genuine actual original raw cells around each admitted instance.
 # Use all observed source contexts, source holes explicit unknown.
 origin=tuple(min(p[j]for p in positions)-2 for j in range(3));dims=tuple(max(p[j]for p in positions)+3-origin[j]for j in range(3))
 points=[(x+origin[0],y+origin[1],z+origin[2])for y in range(dims[1])for z in range(dims[2])for x in range(dims[0])]
 pal=L(a.palette);packet=pal['packetBytes'];need(pal['actualStockMapPatchCodec'] and len(set(packet))==BASE,'actual stock map symbol palette invalid')
 inv={v:i for i,v in enumerate(packet)}
 common=[int(v,16)for v in re.findall(r'0x([0-9a-fA-F]{8})u',a.common.read_text())];need(len(common)==64 and len(set(common))==64,'native common geometry word dictionary')
 commonSHA=file_sha(a.common);need(commonSHA.startswith('a88039c8'),'native actual common ABI4 source generation')
 # Native model program geometry and raw immutable source material words.
 qwords=[];mrefs=[];bwords=[];directory=[];materials=[];materialIds={};programRows=[];rectangleCount=0;rays=0
 for program,(i,row)in enumerate(sorted(staticStates.items())):
  base=row['base'];meta=row['meta'];resolved=[resolver.resolve(raw_q_to_source(q,sprites))for _,q in base]
  localNames=sorted(set(x[0]for x in resolved));need(len(localNames)<=16,'native material reference bound')
  desc=[]
  for ordinal,((ix,q),tex)in enumerate(zip(base,resolved)):
   native,bucket,face,layer,shade,tint=q[:6];b=q[6:10];verts=q[10:];ao,qao,sourceShade=meta[ix]
   flags=int(ao)|(int(qao)<<1)|(int(bucket!=0)<<2)|(bucket<<8)
   h=[program,face,sourceShade,flags]
   for j in range(4):h.extend(verts[8*j:8*j+4])
   h.extend(verts[8*j+6]for j in range(4));h.extend((255,255,255,layer));h.extend((0,0,0,0))
   for uv in tex[1]:h.extend(uv)
   h.extend(verts[8*j+7]for j in range(4));h.extend((localNames.index(tex[0]),ordinal,u(tint)))
   need(len(h)==47,'native source descriptor length');r=rect_flags(h);h[3]|=r;rectangleCount+=bool(r)
   desc.append(h+[checksum(h)])
  bvh,bounds,nr=compile_bvh(desc);rays+=nr
  geomSha=row['state']['baseGeometry0'];pos=row['positions'][0]
  directory.extend((program,*map(u,pos),len(qwords),len(desc),len(mrefs),len(localNames),len(bwords),len(bvh),i,int(geomSha[:8],16),int(geomSha[8:16],16),int(manifest['files']['geometry.u24'][:8],16)))
  # cluster directory quadStart is a 48-word index, not quad ordinal.
  qwords.extend(v for q in desc for v in q);bwords.extend(bvh)
  for k in localNames:
   if k not in materialIds:
    slot,w,h,rgba=resolver.material(k);materialIds[k]=len(materials);materials.append((slot,w,h,rgba,k))
   mrefs.append(materialIds[k])
  programRows.append({'program':program,'nativeStateId':i,'sourceBaseGeometrySha256':geomSha,'sourceNativeModelClass':row['state']['modelClass'],'originalNeutralQuadCount':len(desc),'originalNeutralQuadIds':[ix for ix,_ in base],'actualNativeStaticAORecords':len(meta),'actualCompleteNeutralResourceSnapshot':row['actualCompleteNeutralResourceSnapshot'],'sourceOriginalPositions':row['positions'],'sourceWorldSelectedQuadsUsedAsPayload':False,'materialNames':[x[0]for x in localNames],'nativeExactBounds':bounds,'sourceModelResourceRequiresGenerationBinding':True})
 need(len(directory)==14*len(programRows),'native program directory')
 gdict=sorted(set(qwords)-set(common));qix,qw=indexed(qwords,common+gdict)
 colorData=[];mtable=[]
 for slot,w,h,rgba,k in materials:
  need(len(rgba)==w*h*4,'source original material byte count')
  c=[int.from_bytes(rgba[j:j+4],'little')for j in range(0,len(rgba),4)]
  mtable.extend((slot,w,h,len(colorData),int(all(x==255 for x in rgba[3::4])),int(sha(rgba)[:8],16)));colorData.extend(c)
 colors=sorted(set(colorData));pixix,pw=indexed(colorData,colors);need(len(materials)<=BASE,'native material dictionary bound')
 # Same immutable source geometry, rules, material data across raw updates.
 capacity=192;optic=[(0,0,0)];ids={optic[0]:0};cursor=align128(128+len(points));doff=cursor
 sections={}
 def place(name,data):
  nonlocal cursor
  sections[name]=(cursor,data);cursor+=len(data)
 place('optical_dictionary',[0]*(capacity*12));place('directory',syms(directory));place('geometry_dictionary',syms(gdict));place('quad_indices',qix);place('material_refs',mrefs);place('material_table',syms(mtable));place('color_dictionary',syms(colors));place('pixel_indices',pixix);place('bvh_words',syms(bwords))
 dispatch=cursor;cursor+=65
 # All admitted states possible at every fixed position; no current model
 # selection in payload. Single CFM2 resource closure shared across programs.
 inst=[];variants=[];progPerState={q['nativeStateId']:q['program']for q in programRows}
 for pos in positions:
  inst.extend((*map(u,pos),len(variants)//5,len(programRows)))
  for pr in programRows:variants.extend((pr['program'],pr['nativeStateId']+1,3,0,len(cf)))
 instOff=cursor;place('resident_instances',syms(inst))
 varOff=cursor;cursor+=len(variants)*5
 dictOff=cursor;place('resident_witness_dictionary',[0]*12)
 witnessOff=cursor;cfOff=cursor
 place('cfm2_payload',[v for x in cf for v in digits(x,4)])
 for i in range(0,len(variants),5):variants[i+3]=cfOff
 sections['resident_variants']=(varOff,syms(variants))
 end=cursor
 dh=[0x43495253,2,len(positions),len(variants)//5,1,1,instOff,varOff,dictOff,witnessOff,end,int(commonSHA[:8],16)];dh.append(checksum(dh))
 need(end<=16384 and len(positions)<=6 and len(variants)//5<=192,'native resident map capacity')
 a.out.mkdir(parents=True,exist_ok=False);receipts=[];staticSHA=None;actualUpds=0;prev=None
 def put(page,off,words):page[off:off+len(words)*5]=syms(words)
 phasesOracle=[]
 for phase in PHASES:
  w=worlds[phase];raw=[w.get(p,(0,0,0))for p in points]
  oldCount=len(optic)
  for x in raw:
   if x not in ids:need(len(optic)<capacity,'native optical source dictionary capacity');ids[x]=len(optic);optic.append(x)
  page=[0]*16384;page[128:128+len(points)]=[ids[x]for x in raw]
  epoch=next(s['sourceEpoch']for p,_,s in src if p==phase);need(all(s['sourceEpoch']==epoch for p,_,s in src if p==phase),'native source epoch mismatch')
  header=[0x43494d43,4,epoch,*map(u,origin),*dims,len(programRows),1,len(optic),qw,pw,*[sections[k][0]for k in ('optical_dictionary','directory','geometry_dictionary','quad_indices','material_refs','material_table','color_dictionary','pixel_indices','bvh_words')],end];need(len(header)==24,'native ABI4 header');header.append(checksum(header));put(page,0,header)
  page[125:128]=digits(dispatch,3);put(page,dispatch,dh)
  for off,values in sections.values():page[off:off+len(values)]=values
  oSyms=[v for t in optic for v in tuple_symbols(t)];page[doff:doff+len(oSyms)]=oSyms
  encoded=bytes(packet[x]for x in page)
  # Independent source native packet-decode back to full exact data and
  # shader program selection. Static bytes remain immutable.
  dec=[inv[x]for x in encoded]
  def read(off,n=5):
   z=0
   for x in dec[off:off+n]:z=z*BASE+x
   return z
  need([read(i*5)for i in range(25)]==header and read(125,3)==dispatch,'native source map header re-expansion')
  od=[untuple(dec[doff+12*i:doff+12*(i+1)])for i in range(len(optic))];need([od[dec[128+i]]for i in range(len(points))]==raw,'native optical source map exact')
  gi=sections['geometry_dictionary'][0];qd=sections['quad_indices'][0];gd=common+[read(gi+5*j)for j in range(len(gdict))]
  need([gd[read(qd+j*qw,qw)]for j in range(len(qwords))]==qwords,'native neutral quad words exact')
  ci=sections['color_dictionary'][0];pi=sections['pixel_indices'][0];pd=[read(ci+5*j)for j in range(len(colors))]
  need([pd[read(pi+j*pw,pw)]for j in range(len(colorData))]==colorData,'source material RGBA exact')
  need([read(cfOff+4*j,4)for j in range(len(cf))]==cf,'native CFM2 resource re-expansion')
  def raw_state(p):return w.get(tuple(p),(0,0,0))[0]&0x1ffff
  actual=[]
  for pos in positions:
   state=raw_state(pos)-1;need(state in progPerState,'current source static instance unknown')
   pidx=progPerState[state];vis=[evaluate(cf,state+1,raw_state(tuple(pos[j]+v[j]for j in range(3))),f)for f,v in enumerate(((0,-1,0),(0,1,0),(0,0,-1),(0,0,1),(-1,0,0),(1,0,0)))]
   q=faceProof[phase,pos];need(vis==[x['visible']for x in q['faces']],'actual CFM2 page native face gate mismatch')
   actual.append({'position':pos,'clientSelectedProgramOracleOnly':pidx,'nativeStateId':state,'faceVisibilityOracleOnly':vis})
  sd=sha(encoded[sections['directory'][0]:]);need(staticSHA is None or sd==staticSHA,'source static resident data changed');staticSHA=sd
  changed=0 if prev is None else sum(a!=b for a,b in zip(prev,encoded));actualUpds+=changed
  phasesOracle.append({'phase':phase,'actualClientSelectionsOracleOnly':actual})
  (a.out/(phase+'.map')).write_bytes(encoded);receipts.append({'phase':phase,'sha256':sha(encoded),'immutable_sha256':sd,'source_epoch':epoch,'optical_dictionary_count':len(optic),'newRawOpticalRows':len(optic)-oldCount,'actualChangedMapBytesFromPrior':changed});prev=encoded
 # No source visible quad list/face output in runtime data. Audit every
 # original source model observation separately and record unresolved models.
 admittedCases=sum(len(v['originalObservations'])for v in staticStates.values())
 rec={'scope':'Actual original native neutral BakedQuad geometry + actual raw source state selection and generic CFM2 visibility. Only static source BakedQuad fields independently bound to entire neutral identity; unknown complete models refused. No original source-selected geometry/face outcomes in runtime pages. CPU proof; actual stock render pending.',
 'sourceRegistrySha256':manifest['nativeRegistry'],'sourceGenerationSHA256':manifest['files']['geometry.u24'],
 'palette_sha':file_sha(a.palette),'common_dictionary_sha':commonSHA,'instances':len(positions),'positions':positions,'admittedSourcePositions':allPositions,'tileIndex':a.tile_index,'nativeTilePositionLimit':a.max_instances,'actualPageModelObservations':len(pageObs),'actualPageNativeVisibleQuads':sum(q['actualOriginalVisibleQuads']for q in pageObs),'resident_programs':len(programRows),'programs':programRows,'quads':len(qwords)//48,'neutral_original_quads':len(qwords)//48,'source_materials':len(materials),'actualOriginalModelObservationsAudited':len(src),'actualOriginalModelObservationsAdmitted':admittedCases,'originalSourceCasesRefused':sum(x['actualSourceObservations']for x in refused.values()),'nativeSourceRefusals':refused,
 'actualOriginalVisibleOrderedQuadObservationsExact':corners//4,'actualOriginalNeutralVertexCornersExact':corners,'nativeRectangleQuads':rectangleCount,'nativeBVHConservativeRayControls':rays,
 'sourceMaterialSamplingControls':resolver.sample_controls,'sourceMaterialAtlasRelocations':resolver.relocated,
 'raw_grid':{'origin':origin,'dimensions':dims,'cells':len(points)},'geometry_dictionary_words':len(gdict),'geometry_common_words':len(common),'color_dictionary_words':len(colors),'optical_dictionary_rows':len(optic),'optical_dictionary_capacity':capacity,'index_widths':[1,qw,pw],
 'used_symbols':end,'native_capacity':16384,'dynamic_index_symbols':len(points),'online_optical_append_only':True,'immutable_start':sections['directory'][0],'static_sections':{k:[v[0],len(v[1])]for k,v in sections.items()},
 'schema':{'dispatch_offset':dispatch,'instance_off':instOff,'variant_off':varOff,'witness_dict_off':dictOff,'witness_index_off':witnessOff,'witness_count':1,'witness_width':1,'cfm2_payload_off':cfOff,'cfm2_u24_words':len(cf),'cfm2_symbols':len(cf)*4,'used_end':end,'header':dh},'sourceCFM2PayloadSha256':sha(b''.join(x.to_bytes(3,'big')for x in cf)),'sourceRawResourceGenerationInvalidationRequired':True,'receipts':receipts}
 (a.out/'cluster-page-receipt.json').write_text(json.dumps(rec,indent=2)+'\n')
 (a.out/'cpu-original-context-oracle.json').write_text(json.dumps({'actualNeutralSourceObservations':oracle,'sourceRawClientSelectionsOracleOnly':phasesOracle,'selectedSourceOutputsNotTransported':True},indent=2)+'\n')
 print(json.dumps({k:v for k,v in rec.items()if k not in ('programs','static_sections','receipts')},indent=2))
if __name__=='__main__':main()
