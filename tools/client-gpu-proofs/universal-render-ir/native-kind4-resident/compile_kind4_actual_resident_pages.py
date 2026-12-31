#!/usr/bin/env python3
"""Actual source raw optical world + immutable neutral child resource bank.
Resident kind4 native common ABI4 page compiler. No source-selected leaf queue,
visible quads, per-frame pose or lightmap pixels transmitted. Native source
actual world receipts are independent admission/verification only.
"""
import argparse,pathlib,json,hashlib,struct,collections,re,subprocess,sys
P=argparse.ArgumentParser(description=__doc__);P.add_argument('source_world',type=pathlib.Path);P.add_argument('wrapper_payload',type=pathlib.Path);P.add_argument('geometry_bank',type=pathlib.Path);P.add_argument('seed_dispatch',type=pathlib.Path);P.add_argument('world_quad_proof',type=pathlib.Path);P.add_argument('cfm3_dir',type=pathlib.Path);P.add_argument('palette',type=pathlib.Path);P.add_argument('common_words',type=pathlib.Path);P.add_argument('out',type=pathlib.Path);a=P.parse_args();a.out.mkdir(parents=True,exist_ok=False)
sha=lambda b:hashlib.sha256(b).hexdigest();read=lambda p:json.loads(p.read_text());u=lambda v:int(v)&0xffffffff
BASE=192;PAGE=16384;PHASES=('baseline','neighbor-edit','restore')
FIELDS=('skyDarken','skyFlashTicks','dimensionAmbient','forceBrightMap','blockFlicker','darknessOption','darknessGammaRaw','darknessPulseBeforeOption','hasNightVision','nightVisionScale','waterVision','conduitPower','worldDarken','gamma','nativeJomlFma','nativeDimensionHookNoop')
def digits(x,n):
 assert 0<=x<BASE**n
 a=bytearray(n)
 for i in range(n-1,-1,-1):a[i]=x%BASE;x//=BASE
 return a
def dec(xs):
 v=0
 for x in xs:assert 0<=x<BASE;v=v*BASE+x
 return v
def words(ws):return b''.join(digits(x,5)for x in ws)
def fnv(ws):
 h=0x811c9dc5
 for x in ws:h=((h^x)*0x01000193)&0xffffffff
 return h
def tuple_symbols(t):return digits(t[0],4)+digits(t[1],3)+digits(t[2],5)
def untuple(b):return dec(b[:4]),dec(b[4:7]),dec(b[7:])
def source_cell(f):
 state,sky,block=int(f['nativeStatePlusOne']),int(f['sky']),int(f['block']);lb,em,flags=int(f['lightBlock']),int(f['lightEmission']),int(f['flags']);shade=u(f['shadeBrightnessBits'])
 assert 0<state<=77600 and all(0<=v<=15 for v in (sky,block,lb,em))and 0<=flags<=255
 return (state|(sky<<17)|(block<<21),lb|(em<<4)|(flags<<8),shade)
world=a.source_world;geom=a.geometry_bank;wp=a.wrapper_payload
G=read(geom/'receipt.json');W=read(wp/'proof.json');S=read(a.seed_dispatch);Q=read(a.world_quad_proof);C=read(a.cfm3_dir/'receipt.json');assert G['sourceGeneration']==W['sourceGeneration']==S['sourceRegistryGeneration']==Q['sourceGeneration'];generation=G['sourceGeneration'];assert Q['actualSourceWorldRootLayerChecks']==6 and Q['exactNativeVisibleOrderedQuadChecks']==45
for name,meta in G['files'].items():b=(geom/name).read_bytes();assert len(b)==meta['bytes']and sha(b)==meta['sha256']
payload=(wp/'resident-wrapper.optical-symbols.u8').read_bytes();cfm=(a.cfm3_dir/'native-live-face-relation-CFM3-optical-symbols.u8').read_bytes();assert sha(payload)==W['payloadSHA256'];assert sha(cfm)==C['sourceNativeRelationProfileSymbolsSHA256'];assert len(cfm)==4*C['u24Words']
pal=read(a.palette);packet=pal['packetBytes'];assert pal['actualStockMapPatchCodec'] and len(packet)==len(set(packet))==BASE;inverse={v:i for i,v in enumerate(packet)}
common=[int(v,16)for v in re.findall(r'0x([0-9a-fA-F]{8})u',a.common_words.read_text())];commonSha=sha(a.common_words.read_bytes());assert len(common)==len(set(common))==64 and commonSha==G['sourceCommonDictionarySha256']
worlds={};positions=None;statesAt=collections.defaultdict(set);contexts={}
lightProofPath=world/'independent-native-wrapper-lightmap-recipe-proof.json';lightProof=read(lightProofPath);assert lightProof['sourceFrames']==3 and lightProof['nativeLightmapPixels']==lightProof['nativeLightmapPixelsExact']==768
lightProofSHA=sha(lightProofPath.read_bytes());lightResults={x['frame']:x for x in lightProof['results']}
for phase in PHASES:
 f=world/(phase+'-native-context.json');ctx=read(f);assert ctx['sourceRegistrySha256']==generation;contexts[phase]=ctx;w={};pos=[]
 for s in ctx['samples']:
  p=tuple(s['sourcePosition']);pos.append(p);raw=s['sourceNativeId']+1;statesAt[p].add(raw);assert raw in W['actualRawStateIds'];assert len(s['sourceOpticalContext'])==125
  for x in s['sourceOpticalContext']:
   k=tuple(p[i]+x['offset'][i]for i in range(3));t=source_cell(x['facts']);assert w.setdefault(k,t)==t,'actual source context overlap mismatch'
  center=next(x['facts']for x in s['sourceOpticalContext']if x['offset']==[0,0,0]);assert center['lightEmission']==0 and not(center['flags']&8)
  for l in s['sourceLayers']:
   assert l['sourceGlobalAO'] and l['modelAmbientTriState']=='DEFAULT' and l['modelAmbientOcclusion'] and all(x==0 for x in l['sourceOffset'])
   mesh=(world/l['meshFile']).read_bytes();assert sha(mesh)==l['meshSha256'];assert all(row[6]&65535==0 for row in struct.iter_unpack('<8I',mesh)),'source-era block-zero gate refused'
 if positions is None:positions=sorted(pos)
 else:assert sorted(pos)==positions
 assert len(positions)==2;worlds[phase]=w
 env=ctx['sourceLightmapRecipeInput'];lp=lightResults[f.name];assert lp['sourceNativeUpdateSerial']==env['sourceNativeLightUpdateSerial'] and lp['sourcePaletteRGBAHash']==env['sourceNativeFramePaletteRGBAHash']==env['sourceNativeUpdatePaletteRGBAHash']==lp['derivedPaletteRGBAHash']and lp['exactPixels']==256 and lp['maxChannelError']==0
 assert env['nativeDimensionHookNoop'] and not env['nativeJomlFma'] and env['dimensionAmbient']==0
coords=set(worlds[PHASES[0]]);assert all(set(w)==coords for w in worlds.values());origin=tuple(min(p[i]for p in coords)for i in range(3));dims=tuple(max(p[i]for p in coords)-origin[i]+1 for i in range(3));points=[(x+origin[0],y+origin[1],z+origin[2])for y in range(dims[1])for z in range(dims[2])for x in range(dims[0])]
# Existing native common ABI4 static resource sections; map dynamic raw cells
# remain at symbol128 and append-only optical dictionary capacity192.
cursor=(128+len(points)+127)&~127;sections={}
def place(name,b):
 global cursor
 sections[name]=(cursor,bytes(b));cursor+=len(b)
place('optical_dictionary',bytes(192*12));directory=list(struct.unpack('<%dI'%((geom/'relative-program-directory.u32').stat().st_size//4),(geom/'relative-program-directory.u32').read_bytes()));programCount=G['sourceOriginalModelCandidatePrograms'];assert len(directory)==14*programCount and programCount==13
place('directory',words(directory))
for k,fn in [('geometry_dictionary','geometry-rare-dictionary.symbols'),('quad_indices','geometry-index.symbols'),('material_refs','material-refs.symbols'),('material_table','material-table.symbols'),('color_dictionary','material-rgba-dictionary.symbols'),('pixel_indices','material-pixel-index.symbols'),('bvh_words','bvh.symbols')]:place(k,(geom/fn).read_bytes())
dispatch=cursor;cursor+=65
inst=[];variantStates=[]
for p in positions:
 ss=sorted(statesAt[p]);inst.extend((*map(u,p),len(variantStates),len(ss)));variantStates.extend(ss)
assert len(variantStates)==3 and set(variantStates)==set(W['actualRawStateIds'])
instOff=cursor;place('resident_instances',words(inst));varOff=cursor;cursor+=25*len(variantStates);dictOff=cursor;place('resident_witness_dictionary',bytes(12));tail=cursor
graphBase=cursor;place('wrapper_graph',payload);contextBase=cursor;place('cfm3_source_relation',cfm)
offsets={}
for raw in sorted(variantStates):offsets[raw]=cursor;cursor+=80
end=cursor;assert end<=16000,'native map static source resource capacity exceeded'
layout={'scope':'Actual source native resident ABI4 map layout from immutable neutral leaf geometry bank and raw source scene; native graphics not run','residentTailStart':tail,'residentEnd':end,'wrapperGraphAbsOffset':graphBase,'cfm3AbsOffset':contextBase,'cfm3WordCount':C['u24Words'],'cfm3SymbolsSHA256':sha(cfm),'leafProgramBase':0,'nativeGeometryProgramCount':programCount,'envelopeAbsOffsetsByRawState':offsets}
layoutFile=a.out/'actual-kind4-resident-layout.json';layoutFile.write_text(json.dumps(layout,indent=2));subs=a.out/'kind4-envelopes'
subprocess.run([sys.executable,str(pathlib.Path(__file__).with_name('compile_kind4_resident_envelopes.py')),str(wp),str(geom),str(a.seed_dispatch),str(a.cfm3_dir/'native-live-face-relation-CFM3-optical-symbols.u8'),str(layoutFile),str(subs)],check=True,stdout=subprocess.DEVNULL)
E=read(subs/'proof.json');variantBy={x['nativeStatePlusOne']:x for x in E['nativeResidentVariantRows']};variants=[v for s in variantStates for v in variantBy[s]['residentVariantRowU32']];sections['resident_variants']=(varOff,words(variants))
for raw,off in offsets.items():sections['kind4_envelope_'+str(raw)]=(off,(subs/f'kind4-envelope-{raw}.symbols').read_bytes())
dh=[0x43495253,2,len(positions),len(variantStates),1,1,instOff,varOff,dictOff,tail,end,int(commonSha[:8],16)];dh.append(fnv(dh));assert len(dh)==13
# Exact reverse original common/rare typed geometry bank, never actual source
# selected root quad outputs in the page.
qwords=list(struct.unpack('<%dI'%((geom/'geometry-words.u32').stat().st_size//4),(geom/'geometry-words.u32').read_bytes()));rare=sections['geometry_dictionary'][1];gd=common+[dec(rare[i:i+5])for i in range(0,len(rare),5)];qw=G['sourceGeometryIndexWidth'];pw=G['sourceMaterialPixelIndexWidth'];gix=sections['quad_indices'][1];assert len(gix)==len(qwords)*qw and [gd[dec(gix[i:i+qw])]for i in range(0,len(gix),qw)]==qwords
optic=[(0,0,0)];ids={optic[0]:0};receipts=[];prev=None;prevRaw=None;immutableSHA=None
for phase in PHASES:
 w=worlds[phase];raw=[w.get(p,(0,0,0))for p in points];oldCount=len(optic)
 for x in raw:
  if x not in ids:assert len(optic)<192;ids[x]=len(optic);optic.append(x)
 ctx=contexts[phase];epoch=ctx['sourceEpoch'];assert all(s['sourceEpoch']==epoch for s in ctx['samples']);page=bytearray(PAGE);page[128:128+len(points)]=bytes(ids[x]for x in raw)
 header=[0x43494d43,4,epoch,*map(u,origin),*dims,programCount,1,len(optic),qw,pw,*[sections[k][0]for k in ('optical_dictionary','directory','geometry_dictionary','quad_indices','material_refs','material_table','color_dictionary','pixel_indices','bvh_words')],end];assert len(header)==24;header.append(fnv(header));page[:125]=words(header);page[125:128]=digits(dispatch,3);page[dispatch:dispatch+65]=words(dh)
 for off,data in sections.values():page[off:off+len(data)]=data
 data=b''.join(tuple_symbols(t)for t in optic);off=sections['optical_dictionary'][0];page[off:off+len(data)]=data
 env=ctx['sourceLightmapRecipeInput'];footer=[0x43494c4d,1,1,*[u(env[k])for k in FIELDS],int(lightProofSHA[:8],16),int(lightProofSHA[8:16],16)];footer.append(fnv(footer));assert len(footer)==22;page[16000:16110]=words(footer)
 native=bytes(packet[v]for v in page);rev=bytes(inverse[v]for v in native);assert rev==page
 assert [dec(rev[i:i+5])for i in range(0,125,5)]==header and dec(rev[125:128])==dispatch
 decoded=[untuple(rev[off+i*12:off+(i+1)*12])for i in range(len(optic))];assert [decoded[rev[128+i]]for i in range(len(points))]==raw
 # Independent center raw program variant lookup. Never a source chosen leaf.
 for i,p in enumerate(positions):
  state=w[p][0]&0x1ffff;first,count=inst[5*i+3:5*i+5];selected=[]
  for j in range(first,first+count):
   v=[dec(rev[varOff+25*j+5*k:varOff+25*j+5*(k+1)])for k in range(5)]
   if v[1]==state:selected.append(v)
  assert selected==[variantBy[state]['residentVariantRowU32']]
 for k,(i,d)in sections.items():
  if k!='optical_dictionary':assert rev[i:i+len(d)]==d
 imm=sha(native[sections['directory'][0]:end]);assert immutableSHA is None or immutableSHA==imm;immutableSHA=imm
 changed=0 if prev is None else sum(a!=b for a,b in zip(prev,native));cellChanges=0 if prevRaw is None else sum(a!=b for a,b in zip(prevRaw,raw))
 (a.out/(phase+'.map')).write_bytes(native);receipts.append({'phase':phase,'sha256':sha(native),'immutable_sha256':imm,'source_epoch':epoch,'optical_dictionary_count':len(optic),'newRawOpticalRows':len(optic)-oldCount,'actualChangedMapBytesFromPrior':changed,'actualRawCellsChangedFromPrior':cellChanges,'actualSourceLightmapRecipeInputHash':sha(json.dumps(env,sort_keys=True,separators=(',',':')).encode()),'sourceEraFooterSHA256':sha(native[16000:16110])});prev=native;prevRaw=raw
result={'scope':'Actual original native raw source world optical context, immutable complete neutral child candidate bank, source raw state/seed graph, actual static original CFM3 state relation, source-era raw same-phase environment fields. No source-selected q/seed/visibility/palette transport. Native ABI4 map pages CPU exact; actual stock native GPU/render parity still unverified.','sourceRegistrySha256':generation,'sourceGeometryGenerationSHA256':G['sourceNeutralLeavesSHA256'],'sourceCommonNativeGeometryAbiSHA256':commonSha,'sourceProgramDirectorySentinelNativeStateRequiresKind4Binding':True,'sourceIdentityExpectedUvec4':E['sourceIdentityExpectedUvec4'],'sourceOriginalNeutralPrograms':programCount,'sourceOriginalNeutralQuads':G['sourceNativeNeutralQuads'],'instances':len(positions),'positions':positions,'resident_programs':programCount,'quads':G['sourceNativeNeutralQuads'],'source_materials':G['sourceMaterialCount'],'raw_grid':{'origin':origin,'dimensions':dims,'cells':len(points)},'geometry_dictionary_words':len(rare)//5,'geometry_common_words':len(common),'common_dictionary_sha':commonSha,'palette_sha':sha(a.palette.read_bytes()),'optical_dictionary_rows':len(optic),'optical_dictionary_capacity':192,'index_widths':[1,qw,pw],'used_symbols':end,'native_capacity':PAGE,'immutable_start':sections['directory'][0],'immutable_end':end,'dynamic_index_symbols':len(points),'online_optical_append_only':True,'static_sections':{k:[v[0],len(v[1])]for k,v in sections.items()},'resident_dispatch':{'offset':dispatch,'header':dh,'instance_count':len(positions),'variant_count':len(variantStates),'witness_dictionary_count':1,'kind4':True},'sourceEraFooterOffset':16000,'sourceEraFooterSymbols':110,'sourceEraProofHashPrefix':[int(lightProofSHA[:8],16),int(lightProofSHA[8:16],16)],'sourceActualLightmapRecipeProofSHA256':lightProofSHA,'receipts':receipts}
(a.out/'cluster-page-receipt.json').write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))
