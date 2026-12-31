#!/usr/bin/env python3
"""Actual original source connected CT raw-state edit sequence. Immutable source
candidate geometry/material/root relation bank stays fixed. Only raw cell state
indices and source revision/receipt words change. Native source actual q are
independent validation, never data inputs to the page.
"""
import argparse,json,pathlib,struct,uuid,collections,importlib.util,sys
from compile_gik_ct_source_banks import sha,need,enc,dec
from compile_gik_ct_candidate_pages import fnv,words
from compile_gik_ct_relation_lut import compile_lut
from compile_gik_ct_fact_bank import compile_facts
from gik_ct_static_relation_cache import StaticRelationCache
P=pathlib.Path
FACES=['down','up','north','south','west','east']
DIRS=((0,-1,0),(0,1,0),(0,0,-1),(0,0,1),(-1,0,0),(1,0,0))
PHASES=('baseline','state-edit','neighbor-edit','diagonal-edit','restore')
U=lambda x:int(x)&0xffffffff
B=lambda x:struct.unpack('<I',struct.pack('<f',x))[0]
def load(p):return json.loads(p.read_bytes())
def at(b,o,w=5):return dec(b[o:o+w])
def module(path,name):
 sys.path[:0]=[str(path.parent),str(path.parent.parent)]
 spec=importlib.util.spec_from_file_location(name,path);m=importlib.util.module_from_spec(spec);sys.modules[name]=m;spec.loader.exec_module(m);return m
def main():
 p=argparse.ArgumentParser(description=__doc__)
 for x in ('candidate-pages','selectors','root-profiles','static-materials','source-run','native-run','appearance','custom-pair','cog-facts','native-type-proof','static-relation-catalog','cfm-live-run','cfm-compiler','cfm-global','source-seed-codes','palette','out'):p.add_argument('--'+x,type=P,required=True)
 p.add_argument('--raw-state',type=int,required=True);a=p.parse_args();a.out.mkdir(exist_ok=False)
 ctx=[];allraw=set();actualFaceNeighbors=set()
 for phase in PHASES:
  f=a.source_run/(phase+'-native-context.json');x=load(f);s=next(z for z in x['samples']if z['sourceNativeId']+1==a.raw_state)
  h={tuple(q['offset']):q['facts']['nativeStatePlusOne']for q in s['sourceOpticalContext']};need(len(h)==125 and h[0,0,0]==a.raw_state,'actual original source fixed raw root')
  allraw.update(h.values());actualFaceNeighbors.update(h[d]for d in DIRS);ctx.append((phase,f,x,s,h))
 need(len({x['sourceRegistrySha256']for _,_,x,_,_ in ctx})==1 and len({x['sourceFixtureLifetime']for _,_,x,_,_ in ctx})==1 and len({tuple(s['sourcePosition'])for _,_,_,s,_ in ctx})==1,'actual original source edit lifetime/root position')
 registry=ctx[0][2]['sourceRegistrySha256'];lifetime=struct.unpack('>4I',uuid.UUID(ctx[0][2]['sourceFixtureLifetime']).bytes);raw=a.raw_state;pos=ctx[0][3]['sourcePosition']
 # Rebind exact native class and current observed logical full/empty occlusion
 # shapes on every actual edit phase against independent original broad live
 # cache source shape IDs and default source method resource identities.
 broad={r['sourceNativeStatePlusOne']:r for l in (a.cfm_live_run/'native-live-face-cache-states.jsonl').open()if(r:=json.loads(l))['sourceNativeStatePlusOne']in actualFaceNeighbors|{raw}}
 dispatch={x['sourceRuntimeBlockClassId']:x for x in load(a.cfm_live_run/'native-live-face-cache-dispatch.json')}
 rebind=0
 for phase,_,_,_,_ in ctx:
  snap=load(a.source_run/(phase+'-resource-snapshot.json'))
  for i in actualFaceNeighbors|{raw}:
   z=next((x for x in snap['actualSourceRawStateMethodBindings']if x['nativeStateId']+1==i),None)
   need(z is not None,'source actual current method binding missing')
   r=broad[i];d=dispatch[r['sourceRuntimeBlockClassId']]
   need(z['runtimeBlockClass']==d['sourceRuntimeBlockClass'] and z['runtimeBlockClassResourceSha256']==d['sourceOriginalBlockClassSha256'] and z['skipRenderingDispatch']==d['skipRenderingDispatch'],'exact original current source callback class identity')
   oc=z['actualSourceOcclusion'];empty=z['emptyContextOcclusion'];need(oc==empty,'actual current original native shape differs from static context')
   expected=63 if r['sourceCanOcclude']else 0
   need(oc['facesFullMask']==expected and (not oc['boxesBinary64Raw']if expected==0 else oc['boxesBinary64Raw']==[['0','0','0','4607182418800017408','4607182418800017408','4607182418800017408']]),'actual source full/empty exact shape authority')
   rebind+=1
 cfm=module(a.cfm_compiler,'cimLiveCFM3');g=cfm.readnative(a.cfm_global);cfmWords,cfmReceipt=cfm.compile_profile(sorted(allraw),a.cfm_live_run/'independent-native-face-cache-proof',g)
 rel=[]
 for state in sorted(allraw):
  bits=0
  for d in range(6):
   yes=cfm.eval3(cfmWords,raw,state,d)
   if yes is not None:bits|=1<<(d+6)|int(yes)<<d
   if state in actualFaceNeighbors:need(yes is not None,'original source current direct neighbor relation unresolved')
  rel.extend([state,bits])
 relation=words([len(rel)//2,*rel])
 # Original source raw registry facts, immutable palette union over all phases.
 rawbits=(a.appearance/'source-raw-appearance-outline-facts.bin').read_bytes();copycat={r:(m,f,h)for r,m,f,h in struct.iter_unpack('<IBBBx',(a.appearance/'source-raw-copycat-appearance-state-map.bin').read_bytes())}
 custom={r:(m,v)for r,m,v in struct.iter_unpack('<IBB',(a.custom_pair/'source-raw-custom-pair-properties.bin').read_bytes())};roof=list(struct.iter_unpack('<IBB',(a.custom_pair/'source-raw-roof-physical-facts.bin').read_bytes()));cog=(a.cog_facts/'source-raw-original-cog-size-axis.u8').read_bytes()
 casing={x['sourceRawNativeStatePlusOne']:x for line in (a.native_run/'source-current-original-casing-connectivity-registry.jsonl').open()if(x:=json.loads(line))}
 ids=sorted(allraw);byid={r:i for i,r in enumerate(ids)};rows=[]
 for i in ids:
  b,fl,o=struct.unpack_from('<HBB',rawbits,(i-1)*4);m,f,h=copycat.get(i,(0,0,0));c=casing.get(i,{});cm,cv=custom.get(i,(0,0));rh,sl,sound=roof[i-1]
  rows.append([i,b,fl,o,c.get('sourceOriginalRegistryGroupId',0),c.get('sourceOriginalSideValidMask',0),m|(f<<2)|(h<<5),cm<<8|cv,rh,sl|sound<<2,cog[i-1]])
 n=len(rows);facts=[0x434354,4,n,0,0,10,10+11*n,10+11*n,10+11*n,0]+[v for row in rows for v in row]
 roots={x['raw']:x for x in load(a.root_profiles/'source-root-program-directory.json')};rp=load(a.root_profiles/'proof.json');blob=(a.root_profiles/'source-root-programs.optical-symbols.u8').read_bytes();need(rp['sourceGeneration']==registry and sha(blob)==rp['sourceRootProfileSHA256'],'original source CT resource generation')
 r=roots[raw];rdesc=blob[r['offset']+r['wrapperSymbols']:r['offset']+r['symbols']];rwords=[dec(rdesc[i:i+4])for i in range(0,48,4)]
 cache=StaticRelationCache(a.static_relation_catalog,registry,rp['sourceRootProfileSHA256']);types=load(a.native_type_proof)['sourceOriginalTypes'];lut=compile_lut(rwords,facts,types,cache);packed=compile_facts(facts,lut)
 sel=next(x for x in load(a.selectors/'source-selector-directory.json')if x['sourceRawState']==raw);stblob=(a.selectors/'source-compact-selector.optical-symbols.u8').read_bytes();need(sha(stblob)==load(a.selectors/'proof.json')['sha256'],'source exact original compact selector identity');st=stblob[sel['offset']:sel['offset']+sel['length']]
 mats=next(x for x in load(a.static_materials/'source-root-material-bindings.json')if x['sourceRawState']==raw)
 need(len(mats['sourceLeafProgramKeys'])==1,'actual original direct root raw patch fixture')
 static=[x for x in load(a.candidate_pages/'page-directory.json')if x['sourceCandidateKey']==mats['sourceLeafProgramKeys'][0]]
 need(len(static)==1 and static[0]['sourceImmutableOpacityAuthority'],'actual original source static root candidate exact page')
 b=static[0];pal=load(a.palette)['packetBytes'];inv={x:i for i,x in enumerate(pal)}
 native=(a.candidate_pages/b['nativeMapFile']).read_bytes();need(sha(native)==b['sourceStaticPageSHA256'],'original immutable GIK candidate page')
 base=bytearray(inv[x]for x in native);begin=b['sourceStaticCTEnd'];start=begin;cursor=start+100
 sb=cursor;cursor+=len(st);rb=cursor;cursor+=len(rdesc);fb=cursor;cursor+=len(packed);hb=cursor;cursor+=125;cb=cursor;cursor+=len(relation);lb=cursor;cursor+=len(lut);need(cursor<=15600,'source raw edit page capacity')
 codes=(a.source_seed_codes/'source-static-position-seed-offset-code.u8').read_bytes();need(sha(codes)==load(a.source_seed_codes/'proof.json')['sourceStaticSeedOffsetCodeSHA256'],'original seed offset source identity');seed=codes[raw-1]
 prev=None;baseline=None;receipt=[]
 for phase,file,x,s,h in ctx:
  need(len(s['sourceLayers'])==1 and s['sourceLayers'][0]['layerIndex']==0,'actual source solid layer')
  q=base.copy();halo=bytes(byid[h[k,l,j]]for l in range(-2,3)for j in range(-2,3)for k in range(-2,3))
  rev=x['sourceEpoch'];phaseDigest=sha(file.read_bytes())
  w=[0x43475434,3,b['sourceStaticCTBase'],begin,raw,1,1,seed,sb,len(st),rb,fb,len(packed),hb,cb,cursor,int(phaseDigest[:8],16),rev,lb];w.append(fnv(w))
  q[begin:cursor]=words(w)+st+rdesc+packed+halo+relation+lut
  f=[at(q,15600+5*j)for j in range(40)];f[1]=4;f[6]=rev;f[7:11]=lifetime;f[11:14]=map(U,pos);f[17:26]=[B(1),0,0,0,B(1),0,0,0,B(1)]
  f[29]=1;f[30]=B(0);f[31]=1;f[32]=1;f[33]=4;f[34]=1;f[36]=raw;f[37]=int(phaseDigest[:8],16);f[38]=begin;f[39]=fnv(f[:39]);q[15600:15800]=words(f)
  if baseline is None:baseline=q
  changes=[] if prev is None else [j for j,(u,v)in enumerate(zip(prev,q))if u!=v]
  # Each edit can update raw halo and revision/receipt/FNV header only.
  need(all((hb<=j<hb+125)or(begin+16*5<=j<begin+18*5)or(begin+19*5<=j<begin+20*5)or(15600+6*5<=j<15600+7*5)or(15600+37*5<=j<15600+38*5)or(15600+39*5<=j<15800)for j in changes),'source raw edit changed immutable geometry/material/context rule bytes')
  native=bytes(pal[v]for v in q);name=phase+'.map';(a.out/name).write_bytes(native)
  receipt.append({'capture':phase,'nativeMapFile':name,'sha256':sha(native),'sourceRawContextSHA256':phaseDigest,'sourceRevision':rev,'rawHaloOffset':hb,'rawHaloChanges':sum(hb<=j<hb+125 for j in changes),'sourceTotalRawPacketByteChanges':len(changes),'sourceSelectedOutputTransported':False,'sourceImmutablePrefixSHA256':sha(q[:begin]),'sourceActualNativeVisibleQOracleOnly':len(s['sourceLayers'][0]['sourceBakedQuads'])});prev=q
 need(baseline[hb:hb+125]==prev[hb:hb+125],'original raw restore')
 out={'sourceActualOriginalRawRoot':raw,'sourceOriginalRawContextLifetime':ctx[0][2]['sourceFixtureLifetime'],'sourceRegistryGeneration':registry,'sourceActualShapeClassLifetimeRebindControls':rebind,'sourceActualRawStateUnion':ids,'sourceActualDirectNeighborRawStates':sorted(actualFaceNeighbors),'sourceLocalOriginalCFM3PairControls':cfmReceipt['sourceLocalGlobalNativeRelationPairControls'],'sourceStaticBankEnd':begin,'sourceRawRuntimeEnd':cursor,'sourceAllGeometryAndMaterialBytesInvariant':True,'sourceRawHaloRestoreExact':True,'sourceTargetStockRuntimeExecuted':False,'sourceProjectionCameraNotOriginallyCaptured':True,'phases':receipt}
 (a.out/'receipt.json').write_text(json.dumps(out,indent=2));print(json.dumps(out))
if __name__=='__main__':main()
