#!/usr/bin/env python3
"""Bind immutable source CT candidate pages to actual original raw source context.
This compiler does not select leaf, face visibility, CT tile or pixel.
Only actual source sample matching independent source native receipts is accepted.
"""
import argparse,json,pathlib,uuid,struct,importlib.util,sys
from compile_gik_ct_source_banks import sha,need,enc,dec
from compile_gik_ct_candidate_pages import fnv,words
from compile_gik_ct_relation_lut import compile_lut
from gik_ct_static_relation_cache import StaticRelationCache
from compile_gik_ct_fact_bank import compile_facts
P=pathlib.Path
U=lambda x:int(x)&0xffffffff
B=lambda x:struct.unpack('<I',struct.pack('<f',x))[0]
def load(p):return json.loads(p.read_bytes())
def module(p):
 sys.path[:0]=[str(p.parent),str(p.parent.parent)];spec=importlib.util.spec_from_file_location('cimActualCFM3',p);m=importlib.util.module_from_spec(spec);sys.modules[spec.name]=m;spec.loader.exec_module(m);return m
def main():
 p=argparse.ArgumentParser(description=__doc__)
 for x in ('candidate-pages','selectors','root-profiles','static-materials','source-run','prior-raw-pages','cfm-profiles','cfm-compiler','source-seed-codes','native-type-proof','palette','out'):p.add_argument('--'+x,type=P,required=True)
 p.add_argument('--static-relation-catalog',type=P);p.add_argument('--samples',nargs='+',type=int,required=True);a=p.parse_args();a.out.mkdir(exist_ok=False)
 pages=load(a.candidate_pages/'page-directory.json');sel={x['sourceRawState']:x for x in load(a.selectors/'source-selector-directory.json')};selector=(a.selectors/'source-compact-selector.optical-symbols.u8').read_bytes();need(sha(selector)==load(a.selectors/'proof.json')['sha256'],'source compact selector identity')
 root={x['raw']:x for x in load(a.root_profiles/'source-root-program-directory.json')};rootblob=(a.root_profiles/'source-root-programs.optical-symbols.u8').read_bytes();need(sha(rootblob)==load(a.root_profiles/'proof.json')['sourceRootProfileSHA256'],'source root source generation identity')
 rootProof=load(a.root_profiles/'proof.json');staticCache=StaticRelationCache(a.static_relation_catalog,rootProof['sourceGeneration'],rootProof['sourceRootProfileSHA256'])if a.static_relation_catalog else None
 mat={x['sourceRawState']:x for x in load(a.static_materials/'source-root-material-bindings.json')}
 palette=load(a.palette)['packetBytes'];inv={b:i for i,b in enumerate(palette)};need(len(inv)==192,'actual stock raw optical palette')
 codes=(a.source_seed_codes/'source-static-position-seed-offset-code.u8').read_bytes();seedproof=load(a.source_seed_codes/'proof.json');need(sha(codes)==seedproof['sourceStaticSeedOffsetCodeSHA256'],'native source seed registry identity')
 cfm=module(a.cfm_compiler);types=load(a.native_type_proof)['sourceOriginalTypes'];receipt=[]
 for i in a.samples:
  stem=f'block-{i:02}';ctxFile=a.source_run/(stem+'-native-context.json');ctx=load(ctxFile);s=ctx['samples'][0];raw=s['sourceNativeId']+1
  need(raw in mat and raw in sel and raw in root,'source qualifying root')
  old=a.prior_raw_pages/stem;oldrec=load(old/'receipt.json');oldpage=(old/'baseline.map').read_bytes();need(sha(oldpage)==oldrec['sourceNativeMapSHA256'],'prior exact source raw context auth');oldpage=bytes(inv[x]for x in oldpage)
  factbase,factlen=oldrec['sourceStaticSections']['source_native_raw_facts'];facts=oldpage[factbase:factbase+factlen];need(len(facts)%4==0,'source original raw CCT words')
  # Actual source raw state halo, not original selected native face decisions.
  h={tuple(q['offset']):q['facts']['nativeStatePlusOne']for q in s['sourceOpticalContext']};need(len(h)==125 and h[0,0,0]==raw,'actual source original raw halo center')
  halow=[h[x,y,z]for y in range(-2,3)for z in range(-2,3)for x in range(-2,3)];factWords=[dec(facts[i:i+4])for i in range(0,len(facts),4)];factIDs={factWords[10+11*j]:j for j in range(factWords[2])};need(len(factIDs)<191,'source fact palette');halo=bytes(factIDs[x]for x in halow)
  rs=root[raw];rdesc=rootblob[rs['offset']+rs['wrapperSymbols']:rs['offset']+rs['symbols']];need(len(rdesc)==48,'source actual CT rule root');lut=compile_lut([dec(rdesc[i:i+4])for i in range(0,48,4)],factWords,types,staticCache);facts=compile_facts(factWords,lut)
  row=sel[raw];st=selector[row['offset']:row['offset']+row['length']]
  # Raw state pair relation, independently qualified from original native CFM3 cache.
  cr=a.cfm_profiles/stem;cp=load(cr/'receipt.json');payload=(cr/'native-live-face-relation-CFM3.u24').read_bytes()
  need(sha(payload)==cp['sourceNativeRelationProfileSHA256'] and cp['sourceActualNativeCFM3ProfileExact'],'source actual native CFM3 authorization')
  cv=[int.from_bytes(payload[j:j+3],'big')for j in range(0,len(payload),3)]
  rel=[]
  for key in sorted(set(halow)):
   bits=0
   for d in range(6):
    v=cfm.eval3(cv,raw,key,d)
    if v is not None:bits|=(1<<(d+6))|(int(v)<<d)
   rel.extend([key,bits])
  relation=words([len(rel)//2,*rel]);layers=s['sourceLayers'];need(len(layers)==1 and layers[0]['layerIndex']==0,'material diagnostic only actual solid sample')
  # Raw original seed method offset code (one original registry state descriptor).
  need(1<=raw<=len(codes) and codes[raw-1]<64,'source native position seed method unbound');seedcode=codes[raw-1]
  pos=s['sourcePosition'];lifetime=struct.unpack('>4I',uuid.UUID(ctx['sourceFixtureLifetime']).bytes);phase=sha(ctxFile.read_bytes());rev=ctx['sourceEpoch']
  for cand,key in enumerate(mat[raw]['sourceLeafProgramKeys'],1):
   for page in [x for x in pages if x['sourceCandidateKey']==key]:
    native=(a.candidate_pages/page['nativeMapFile']).read_bytes();need(sha(native)==page['sourceStaticPageSHA256'],'exact immutable candidate bank')
    q=bytearray(inv[x]for x in native);begin=page['sourceStaticCTEnd'];start=begin;cursor=start+100
    sb=cursor;cursor+=len(st);rb=cursor;cursor+=len(rdesc);fb=cursor;cursor+=len(facts);hb=cursor;cursor+=len(halo);cb=cursor;cursor+=len(relation);lb=cursor;cursor+=len(lut)
    need(cursor<=15600,'source raw context partition requires separate page')
    w=[0x43475434,3,page['sourceStaticCTBase'],begin,raw,cand,1,seedcode,sb,len(st),rb,fb,len(facts),hb,cb,cursor,int(phase[:8],16),rev,lb]
    w.append(fnv(w));q[begin:cursor]=words(w)+st+rdesc+facts+halo+relation+lut
    f=[dec(q[15600+5*j:15605+5*j])for j in range(40)]
    f[1]=4;f[6]=rev;f[7:11]=lifetime;f[11:14]=map(U,pos);f[17:26]=[B(1),0,0,0,B(1),0,0,0,B(1)]
    f[29]=1;f[30]=B(0);f[31]=1;f[32]=1;f[33]=4;f[34]=1;f[36]=raw;f[37]=int(phase[:8],16);f[38]=begin;f[39]=fnv(f[:39])
    q[15600:15800]=words(f);n=bytes(palette[x]for x in q);name=f'{stem}-candidate-{cand:02}-q{page["firstOriginalQuad"]}.map'
    (a.out/name).write_bytes(n)
    receipt.append({'nativeMapFile':name,'sha256':sha(n),'sourceState':raw,'candidateLocalIndex':cand,'sourceOriginalPosition':pos,'sourceRawContextSHA256':phase,'sourceStaticPageSHA256':page['sourceStaticPageSHA256'],'sourceStaticBankEnd':begin,'sourceRawContextEnd':cursor,'sourceNativeLayerBit':1,'sourceRawRuntimeMode':4,'sourceCompactRelationSymbols':len(lut),'sourcePackedFactSymbols':len(facts),'sourceImmutablePairLUTNoSelectedOutput':True,'sourceCachedImmutableRegistryRows':staticCache is not None,'sourceMaterialOnlyDiagnostic':True,'sourceOriginalLightingParityAdmitted':False,'sourceSelectedLeafOrTileTransported':False})
 (a.out/'receipt.json').write_text(json.dumps({'actualSourceSamples':len(a.samples),'actualCandidatePages':len(receipt),'runtimeMaximumPageSymbols':max(x['sourceRawContextEnd']for x in receipt),'sourceCandidateRows':receipt,'sourceTargetStockRuntimeExecuted':False},indent=2));print(receipt)
if __name__=='__main__':main()
