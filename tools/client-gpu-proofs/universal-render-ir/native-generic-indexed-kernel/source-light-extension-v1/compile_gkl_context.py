#!/usr/bin/env python3
"""Compact native GKL1 local context wire + actual original corpus oracle.
All neutral leaf candidates bound to raw source state/optical context; no
chosen wrapper child, final source vertex RGBA/UV2, face mask or palette in wire.
Existing fixture lacks exact source native fog/pose admission, so outputs
remain invisible mode 0. Original source mesh is oracle only.
"""
import argparse,hashlib,importlib.util,json,pathlib,struct,sys,uuid
from collections import defaultdict
P=pathlib.Path
sha=lambda b:hashlib.sha256(b).hexdigest()
F=lambda n:struct.unpack('<f',struct.pack('<I',int(n)&0xffffffff))[0]
B=lambda n:struct.unpack('<I',struct.pack('<f',n))[0]
U=lambda n:int(n)&0xffffffff
DIRS=((0,-1,0),(0,1,0),(0,0,-1),(0,0,1),(-1,0,0),(1,0,0))
NAMES=['down','up','north','south','west','east']
ENV=['skyDarken','skyFlashTicks','dimensionAmbient','forceBrightMap','blockFlicker','darknessOption','darknessGammaRaw','darknessPulseBeforeOption','hasNightVision','nightVisionScale','waterVision','conduitPower','worldDarken','gamma','nativeJomlFma','nativeDimensionHookNoop']
ENVBOOL={3,8,11,14,15}
def need(x,m):
 if not x:raise ValueError(m)
def js(p):return json.loads(p.read_bytes())
def module(p):
 sys.path.insert(0,str(p.parent));s=importlib.util.spec_from_file_location(p.stem,p);m=importlib.util.module_from_spec(s);sys.modules[s.name]=m;s.loader.exec_module(m);return m
def word(v,n=5):
 need(0<=v<2**32,'source raw uint32')
 out=[0]*n
 for k in range(n-1,-1,-1):out[k]=v%192;v//=192
 need(v==0,'source base192 width');return bytes(out)
def rd(p,at,n=5):
 need(0<=at<=len(p)-n,'source page range');v=0
 for b in p[at:at+n]:need(b<192,'invalid raw symbol');v=v*192+b
 need(v<2**32,'source uint32 width');return v
def words(ws):return b''.join(word(U(v))for v in ws)
def fnv(ws):
 h=0x811c9dc5
 for v in ws:h=((h^v)*0x1000193)&0xffffffff
 return h
def rawcell(f):
 i=f['nativeStatePlusOne'];sky=f['sky'];bl=f['block'];lb=f['lightBlock'];em=f['lightEmission'];flags=f['flags'];sb=U(f['shadeBrightnessBits'])
 need(0<i<=77600 and all(0<=v<=15 for v in (sky,bl,lb,em)) and 0<=flags<=255 and 0<=F(sb)<=1,'unqualified actual source optical cell')
 return (i|(sky<<17)|(bl<<21),lb|(em<<4)|(flags<<8),sb)
def tuplewire(x):return word(x[0],4)+word(x[1],3)+word(x[2])
def ctxindex(x,y,z):return ((y+2)*5+(z+2))*5+(x+2)
def source_context(sample):
 actual={tuple(c['offset']):rawcell(c['facts'])for c in sample['sourceOpticalContext']}
 need(len(actual)==125,'source exact 5 cubed optical dependencies')
 cells=[actual[x,y,z]for y in range(-2,3)for z in range(-2,3)for x in range(-2,3)]
 center=cells[ctxindex(0,0,0)][0]&131071
 need(center==sample['sourceNativeId']+1,'actual source center state mismatch')
 dictionary=[(0,0,0)]+list(dict.fromkeys(cells))
 need(len(dictionary)<=192,'raw dictionary capacity')
 lookup={v:i for i,v in enumerate(dictionary)}
 return center,dictionary,cells,bytes(lookup[v]for v in cells)
def envwords(j):
 e=j['sourceLightmapRecipeInput'];need(e['sourceEpoch']==j['sourceEpoch'] and e['sourceNativeFramePaletteRGBAHash']==e['sourceNativeUpdatePaletteRGBAHash'] and e['sourceNativeUpdateRecipeReadOnly'],'actual same-frame source LightTexture input unbound')
 v=[U(e[k])for k in ENV];need(all(v[i]<=1 for i in ENVBOOL) and v[14]==0 and v[15]==1,'unsupported custom original lightmap')
 # FogStart not captured by this original source fixture. Explicit NaN sentinel
 # is unknown and rejected by GLSL; never authorize runtime mode2 here.
 return v+[0xffffffff]
def metawords(meta,layer):
 ts=layer['modelAmbientTriState'];need(ts in ('TRUE','DEFAULT','FALSE'),'original source model AO tri-state')
 out=[]
 for q in meta:
  need(q['tintIndex']==-1 and q['face']in NAMES and q['bucket']in NAMES+['unculled'],'unbound source q tint or bucket')
  bits=int(q['shade'])|int(q['quadHasAO'])*2|int(ts=='TRUE')*4|int(layer['sourceGlobalAO'])*8|((6 if q['bucket']=='unculled' else NAMES.index(q['bucket']))<<4)|int(ts=='DEFAULT')*256
  # Center-at-neighbor emission invariance NOT inferred from a snapshot.
  out.extend([NAMES.index(q['face']),bits,0xffffff])
 return out
def relation(center,keys,cfm,eval3):
 rows=[]
 for state in sorted(set(keys)):
  v=k=0
  for d in range(6):
   y=eval3(cfm,center,state,d)
   if y is not None:k|=1<<d;v|=int(y)<<d
  rows.append((state,v|(k<<6)))
 return rows
def rawrelation(rows,state,face):
 for k,b in rows:
  if k==state:return bool(b&(1<<face))if b&(1<<(face+6))else None
 return None
def leaves(g,id,seen=()):
 need(id not in seen,'original source wrapper graph cycle')
 q=g['sourceObjectNodes'][str(id)]
 if q['operator']=='childUnbound':return [id]
 need(q['operator']in ('ordered_weighted_child','ordered_selector_children_reseed'),'unqualified original source graph')
 return [leaf for ch in q['orderedChildren']for leaf in leaves(g,ch['sourceChildId'],seen+(id,))]
def build(raw,bank,sample,frame,profile,eval3,banks,phaseHash):
 h,v,ix,_,_=banks.decode_bank(raw);meta=bank['sourceDetail']['sourceOriginalQuadMetadata'];layer=sample['sourceLayers'][0]
 need(len(meta)*2==h[3] and len(v)==4*len(meta) and h[22]==bank['sourceImmutableGeometryEnd'],'native neutral CIJ1 source shape')
 need(sha(raw[:h[22]])==bank['originalImmutableBankSHA256'],'original immutable geometry changed')
 center,dictionary,cells,ids=source_context(sample);keys={x[0]&131071 for x in cells}
 metaWords=metawords(meta,layer)
 shade=sample['sourceDimensionShade'];need(len(set(shade['unshadedF32Bits']))==1,'direction-dependent unshaded raw source')
 shades=list(map(U,shade['shadedF32Bits']))+[U(shade['unshadedF32Bits'][0])]
 need(len(shades)==7 and all(0<=F(x)<=1 for x in shades),'source direction raw shade')
 env=envwords(frame);rel=relation(center,keys,profile,eval3)
 start=h[22];d=start+80;c=d+len(dictionary)*12;m=c+125;sh=m+len(metaWords)*5;en=sh+35;end=en+85+5+len(rel)*10
 need(end<=15600,'source GKL capacity')
 revision=frame['sourceEpoch'];rec=int(phaseHash[:8],16)
 w=[0x4349474c,1,h[23],revision,rec,h[24],len(meta),len(dictionary),d,c,m,sh,en,end,3];w+=[fnv(w)]
 payload=words(w)+b''.join(tuplewire(x)for x in dictionary)+ids+words(metaWords)+words(shades)+words(env)+words([len(rel)]+[n for row in rel for n in row])
 need(len(payload)==end-start,'exact GKL range')
 page=bytearray(raw);page[start:end]=payload
 # Keep all native wrapper alternatives invisible. Original source lifetime
 # and epoch are real; no source-selected geometry or invented transform.
 footer=[rd(raw,15600+5*i)for i in range(40)]
 footer[1]=2;footer[6]=revision;footer[7:11]=struct.unpack('>4I',uuid.UUID(frame['sourceFixtureLifetime']).bytes)
 footer[11:14]=map(U,sample['sourcePosition']);footer[36]=center;footer[37]=rec;footer[38]=start
 footer[39]=fnv(footer[:39]);need(footer[33]==0,'do not admit source context without selector/fog')
 page[15600:15800]=words(footer)
 return page,h,v,meta,rel,cells,metaWords,shades,env
def decode(page,start):
 w=[rd(page,start+i*5)for i in range(16)]
 need(w[:2]==[0x4349474c,1] and fnv(w[:15])==w[15] and w[8]==start+80,'source GKL header')
 dc=w[7];dictionary=[(rd(page,w[8]+12*i,4),rd(page,w[8]+12*i+4,3),rd(page,w[8]+12*i+7,5))for i in range(dc)]
 need(dictionary[0]==(0,0,0),'source unknown entry')
 cells=[dictionary[rd(page,w[9]+i,1)]for i in range(125)]
 meta=[rd(page,w[10]+5*i)for i in range(3*w[6])]
 shades=[rd(page,w[11]+5*i)for i in range(7)];env=[rd(page,w[12]+5*i)for i in range(17)]
 at=w[12]+85;n=rd(page,at);rel=[(rd(page,at+5+i*10),rd(page,at+10+i*10))for i in range(n)]
 need(w[13]==at+5+10*n,'source GKL exact end')
 return cells,meta,shades,env,rel
def opt(c,m):
 raw,pr,sb=c;fl=pr>>8
 return m.Optic((raw>>17)&15,(raw>>21)&15,F(sb),bool(fl&2),pr&15,bool(fl&1),bool(fl&8),(pr>>4)&15,bool(fl&4))
def main():
 a=argparse.ArgumentParser(description=__doc__)
 for name in ('bank','bank_module','graph','source_run','profile_module','profile','ao_module','recipe_module','palette','out'):a.add_argument(name,type=P)
 a=a.parse_args();a.out.mkdir(parents=True,exist_ok=True)
 banks=module(a.bank_module);cfm=module(a.profile_module);ao=module(a.ao_module);recipe=module(a.recipe_module)
 graph=js(a.graph);profile=js(a.profile);palette=js(a.palette)['packetBytes'];inv={b:i for i,b in enumerate(palette)}
 need(len(palette)==len(inv)==192,'actual stock raw native palette')
 bankrows={r['sourceDetail']['originalLeafResourceId']:r for r in js(a.bank/'receipt.json')['pageReceipts']if r['sourceDetail']['family']=='original-neutral-BakedQuad'}
 result=[];checked=0;nativefaces=0;pairs=0;unknown=0;rawcount=0;nativecolors=0;palettes=0;maxspan=0
 for frameFile in sorted(a.source_run.glob('*-native-context.json')):
  frame=js(frameFile);phase=frame['capture'];hash0=sha(frameFile.read_bytes());need(frame['sourceRegistrySha256']==graph['sourceGeneration'],'original raw source generation')
  env=envwords(frame)
  vals=[bool(x)if i in ENVBOOL else int(x)if i==1 else F(x)for i,x in enumerate(env[:16])]
  e=recipe.LightmapInput(*vals);p=recipe.native_lightmap(e)
  need(sha(p)==frame['sourceLightmapRecipeInput']['sourceNativeFramePaletteRGBAHash'],'actual source LightTexture recipe exact same-frame palette')
  palettes+=256
  for sample in frame['samples']:
   center=sample['sourceNativeId']+1;root=graph['sourceNativeStateRoots'][str(center)]['sourceRootResourceId'];candidates=set(leaves(graph,root))
   original={};ctx=None;nativeRel=None
   for leaf in sorted(candidates):
    bank=bankrows[leaf];need(bank['sourceDetail']['sourceRegistryGeneration']==graph['sourceGeneration'],'original neutral source generation')
    rawP=(a.bank/bank['nativeMapFile']).read_bytes();need(sha(rawP)==bank['nativeMapSHA256'],'source bank receipt')
    raw=bytearray(inv[x]for x in rawP)
    page,h,v,meta,rel,cells,mw,shades,env=build(raw,bank,sample,frame,profile,cfm.eval3,banks,hash0)
    dc=decode(page,h[22]);need(dc==(cells,mw,shades,env,rel),'exact source GKL raw wire decode')
    need(page[:h[22]]==raw[:h[22]],'original source neutral geometry changed')
    ctx={tuple((i-2,j-2,k-2)):opt(cells[(j*5+k)*5+i],ao)for j in range(5)for k in range(5)for i in range(5)}
    for q,qm in enumerate(meta):
     r=v[q*4:q*4+4][:,[0,1,2,3,4,5,7,8]].reshape(-1).tolist();key=(qm['face'],qm['bucket'],tuple(r))
     original[key]=(q,dc,leaf)
    for k,b in rel:
     for d in range(6):
      got=rawrelation(rel,k,d);want=cfm.eval3(profile,center,k,d);need(got==want,'source immutable relation specialization differs')
      pairs+=1;unknown+=got is None
    nativeRel=rel;name=f'{phase}-state-{center}-leaf-{leaf}.map';data=bytes(palette[x]for x in page)
    need(bytes(inv[x]for x in data)==bytes(page),'native map byte roundtrip')
    (a.out/name).write_bytes(data);result.append({'file':name,'sha256':sha(data),'sourceContextSHA256':hash0,'sourceLifetime':frame['sourceFixtureLifetime'],'sourceStatePlusOne':center,'sourceRootResourceId':root,'allCandidateLeafResourceId':leaf,'sourceGKLAt':h[22],'payloadSymbols':rd(page,h[22]+13*5)-h[22],'runtimeVisualAdmission':False})
    maxspan=max(maxspan,result[-1]['payloadSymbols']);rawcount+=125
   for q in sample['sourceActualFaceVisibility']:
    got=rawrelation(nativeRel,q['neighborNativeState']+1,q['sourceDirection']);need(got==q['visible'],'actual original native visibility oracle differs');nativefaces+=1
   # Only now read actual source emitted vertices as independent oracle.
   layer=sample['sourceLayers'][0];mesh=(a.source_run/layer['meshFile']).read_bytes();need(sha(mesh)==layer['meshSha256'],'actual source mesh oracle changed')
   for qi,sourceQ in enumerate(layer['sourceBakedQuads']):
    r=[U(x)for x in sourceQ['rawPackedVertices']];key=(sourceQ['face'],sourceQ['bucket'],tuple(r));need(key in original,'actual source visible quad not from any original immutable candidate')
    q,(cells,mw,shades,env,rel),leaf=original[key]
    face,bits,tint=mw[3*q:3*q+3];need(bits&2 and bits&8 and (bits&4 or bits&256 and ctx[(0,0,0)].emission==0),'flat source oracle outside this proof')
    positions=[[F(r[i*8+j])for j in range(3)]for i in range(4)]
    colors=[[(r[i*8+3]>>(8*j))&255 for j in range(4)]for i in range(4)];lights=[r[i*8+6]for i in range(4)]
    pred=ao.shade_quad(ctx,(0,0,0),NAMES[face],positions,shadeFactor=F(shades[face if bits&1 else 6]),mode='terrain',quadHasAO=True,modelHasAO=True,sourceAOEnabled=True,bakedRGBA=colors,bakedLight=lights,tintRGB=[255]*3)
    for i,expected in enumerate(pred):
     pos=(qi*4+i)*32;need(list(mesh[pos+12:pos+16])==expected['rgba'] and struct.unpack_from('<I',mesh,pos+24)[0]==expected['packedUV2'],'actual native original source corner differs')
     nativecolors+=1
    checked+=1
 receipt={'scope':__doc__,'actualSourceFrames':len(set(x['sourceContextSHA256']for x in result)),'allNeutralCandidatePages':len(result),'actualRawOpticalCellsRoundtrip':rawcount,
  'actualOriginalSourceWorldVisibilityExact':nativefaces,'exactImmutableSourcePairSpecializations':pairs,'explicitUnqualifiedPairs':unknown,
  'actualOriginalVisibleQuadIdentityCrosswalk':checked,'actualOriginalNativeSourceRGBAAndUV2Exact':nativecolors,'sameFrameOriginalSourceLightmapRecipePixelsExact':palettes,
  'maxGKLNativeMapSymbols':maxspan,'actualGpuOrStockVisual':False,'runtimeFogOrWrapperSelectionAdmission':False,'sourceSelectedQuadOutputTransported':False,'pages':result}
 (a.out/'receipt.json').write_text(json.dumps(receipt,indent=2)+'\n');print({k:v for k,v in receipt.items()if k!='pages'})
if __name__=='__main__':main()
