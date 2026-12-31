#!/usr/bin/env python3
"""Compile an actual original multi-root raw source cohort into resident GIK4
pages for one authenticated immutable direct root resource. Copycat material
operands enter the existing generic CFC relation scheduler, not source-selected
face/texture output. Other model root capabilities remain explicitly separate.
"""
import argparse,json,struct,uuid
from pathlib import Path
from compile_gik_ct_actual_raw_edits import load,module,at,sha,need,words,U,B,DIRS
from compile_gik_ct_relation_lut import compile_lut
from compile_gik_ct_fact_bank import compile_facts
from gik_ct_static_relation_cache import StaticRelationCache
from compile_gik_ct_candidate_pages import fnv
from compile_gik_ct_source_banks import dec
P=Path

def main():
 p=argparse.ArgumentParser(description=__doc__)
 for x in ('source-run','operands','external-hide-proof','template-map','palette','appearance','custom-pair','cog-facts','native-run','root-profiles','static-relation-catalog','native-type-proof','cfm-live-run','cfm-compiler','cfm-global','out'):p.add_argument('--'+x,type=P,required=True)
 a=p.parse_args();a.out.mkdir(exist_ok=False);source=load(a.operands);ep=load(a.external_hide_proof);pal=load(a.palette)['packetBytes'];inv={x:i for i,x in enumerate(pal)};base=bytearray(inv[x]for x in a.template_map.read_bytes());footer=[at(base,15600+5*j)for j in range(40)];begin=footer[38];old=[at(base,begin+5*j)for j in range(20)];raw=footer[36];need(old[0]==0x43475434 and old[1]==3 and old[4]==raw,'authentic GIK4 immutable root template');st=base[old[8]:old[8]+old[9]];rdesc=base[old[10]:old[10]+48];rwords=[dec(rdesc[i:i+4])for i in range(0,48,4)]
 rp=load(a.root_profiles/'proof.json');registry=source['sourceRegistrySha256'];root_bank=(a.root_profiles/'source-root-programs.optical-symbols.u8').read_bytes();need(rp['sourceGeneration']==registry and sha(root_bank)==rp['sourceRootProfileSHA256'],'native root source bank mismatch');root_dir=next(r for r in load(a.root_profiles/'source-root-program-directory.json')if r['raw']==raw);need(rdesc==root_bank[root_dir['offset']+root_dir['wrapperSymbols']:root_dir['offset']+root_dir['symbols']],'template original source root profile differs')
 phases=[r['phase']for r in source['roots'][0]['phaseOperands']];ctx={phase:load(a.source_run/(phase+'-native-context.json'))for phase in phases};bindings={phase:load(a.source_run/(phase+'-raw-bindings.json'))['actualSourceRawStateMethodBindings']for phase in phases};lifetime=struct.unpack('>4I',uuid.UUID(ctx[phases[0]]['sourceFixtureLifetime']).bytes)
 cfm=module(a.cfm_compiler,'cimCohortCFM3');g=cfm.readnative(a.cfm_global);allraw=sorted({i for r in source['roots']for i in r['sourceStatePalettePlusOne']});cfmWords,cfmReceipt=cfm.compile_profile(allraw,a.cfm_live_run/'independent-native-face-cache-proof',g);broad={r['sourceNativeStatePlusOne']:r for l in (a.cfm_live_run/'native-live-face-cache-states.jsonl').open()if(r:=json.loads(l))['sourceNativeStatePlusOne']in allraw};dispatch={r['sourceRuntimeBlockClassId']:r for r in load(a.cfm_live_run/'native-live-face-cache-dispatch.json')};external={r['nativeStatePlusOne']:r for r in ep['sourceDifferentBlockCallbackPrograms']};physical=set(ep['sourcePhysicalNativeStatesPlusOne']);materialset=set(ep['sourceMaterialNativeStatesPlusOne']);need(raw not in external and ep['sourceOriginalMaterialSkipAllFalse'],'source external callback closure');rebind=0
 for phase in phases:
  for i in physical:
   z=next(r for r in bindings[phase]if r['nativeStateId']+1==i);br=broad[i];d=dispatch[br['sourceRuntimeBlockClassId']];need(z['runtimeBlockClass']==d['sourceRuntimeBlockClass'] and z['runtimeBlockClassResourceSha256']==d['sourceOriginalBlockClassSha256'] and z['skipRenderingDispatch']==d['skipRenderingDispatch'],'actual native source class/skip identity')
   if i in external:need(z['runtimeBlockClassResourceSha256']==external[i]['sourceClassSha256'] and not br['sourceCanOcclude'] and br['sourceSupportsExternalFaceHiding'],'actual original source external callback scope')
   else:
    oc=z['actualSourceOcclusion'];need(oc==z['emptyContextOcclusion'],'actual source current occlusion shape not static');expected=63 if br['sourceCanOcclude'] else 0;need(oc['facesFullMask']==expected and (not oc['boxesBinary64Raw']if expected==0 else oc['boxesBinary64Raw']==[['0','0','0','4607182418800017408','4607182418800017408','4607182418800017408']]),'actual source full/empty shape proof')
   rebind+=1
 def visible(state,d):
  if state in external:
   need(state!=raw and not broad[state]['sourceCanOcclude'],'external callback different-block raw material rule');return True
  return cfm.eval3(cfmWords,raw,state,d)
 relation=[]
 for i in allraw:
  bits=0
  for d in range(6):
   x=visible(i,d)
   if i in physical:need(x is not None,'actual source physical neighbor cull unresolved')
   if x is not None:bits|=(1<<(d+6))|(int(x)<<d)
  relation.extend([i,bits])
 relation=words([len(allraw),*relation]);face_checks=0
 for phase in phases:
  for r in ctx[phase]['samples']:
   if r['sourceNativeId']+1!=raw:continue
   for face in r['sourceActualFaceVisibility']:
    need(visible(face['neighborNativeState']+1,face['sourceDirection'])==face['visible'],'independent original native world face visibility mismatch');face_checks+=1
 rawbits=(a.appearance/'source-raw-appearance-outline-facts.bin').read_bytes();copycat={r:(m,f,h)for r,m,f,h in struct.iter_unpack('<IBBBx',(a.appearance/'source-raw-copycat-appearance-state-map.bin').read_bytes())};custom={r:(m,v)for r,m,v in struct.iter_unpack('<IBB',(a.custom_pair/'source-raw-custom-pair-properties.bin').read_bytes())};roof=list(struct.iter_unpack('<IBB',(a.custom_pair/'source-raw-roof-physical-facts.bin').read_bytes()));cog=(a.cog_facts/'source-raw-original-cog-size-axis.u8').read_bytes();casing={x['sourceRawNativeStatePlusOne']:x for line in (a.native_run/'source-current-original-casing-connectivity-registry.jsonl').open()if(x:=json.loads(line))};cache=StaticRelationCache(a.static_relation_catalog,registry,rp['sourceRootProfileSHA256']);types=load(a.native_type_proof)['sourceOriginalTypes'];results=[];refused=[]
 for root in source['roots']:
  pos=root['root'];ops=root['phaseOperands'];states=root['sourceStatePalettePlusOne'];native_initial=ops[0]['rootNativeStatePlusOne']
  if native_initial!=raw:refused.append({'root':pos,'nativeStatePlusOne':native_initial,'reason':'separate material-dependent geometry root capability'});continue
  need(states==allraw,'source cohort local raw palette differs');rows=[]
  for i in states:
   b,fl,o=struct.unpack_from('<HBB',rawbits,(i-1)*4);
   if i in external:need(external[i]['sourceShapeStaticDirectionalResourceCallback'] and external[i]['sourceImmutableOutlineFaceFullMask']==o,'actual source original outline resource binding mismatch');fl|=2
   m,f,h=copycat.get(i,(0,0,0));c=casing.get(i,{});cm,cv=custom.get(i,(0,0));rh,sl,sound=roof[i-1];rows.append([i,b,fl,o,c.get('sourceOriginalRegistryGroupId',0),c.get('sourceOriginalSideValidMask',0),m|(f<<2)|(h<<5),cm<<8|cv,rh,sl|sound<<2,cog[i-1]])
  n=len(rows);m=len(root['materialSlotKeys']);first=10+11*n;end=first+2*m
  def facts(op):
   mats=[v for k,s in zip(root['materialSlotKeys'],op['rawMaterialSourceStatePlusOne'])for v in (k,s)];need(all(x is not None and x in materialset for x in op['rawMaterialSourceStatePlusOne']),'unknown external raw material not admitted');return [0x434354,4,n,m,0,10,first,end,end,0]+[v for r in rows for v in r]+mats
  lut=compile_lut(rwords,facts(ops[0]),types,cache);packed=compile_facts(facts(ops[0]),lut);sb=begin+100;rb=sb+len(st);fb=rb+48;hb=fb+len(packed);cb=hb+125;lb=cb+len(relation);cursor=lb+len(lut);need(cursor<=15600,'source raw context page overflow');mutable=[(fb+40+12*n,fb+40+12*n+4*m),(hb,hb+125),(begin+80,begin+90),(begin+95,begin+100),(15630,15635),(15785,15790),(15795,15800)];prev=None;out=[]
  for op in ops:
   phase=op['phase'];j=ctx[phase];generation=int(sha((a.source_run/(phase+'-native-context.json')).read_bytes())[:8],16);revision=j['tick'];packed=compile_facts(facts(op),lut);need(packed[40+12*n:40+12*n+4*m]==bytes(op['rawMaterialSymbols']),'exact raw source CFC material sideband');q=base.copy();q[begin:15600]=bytes(15600-begin);h=[0x43475434,3,old[2],begin,raw,1,1,old[7],sb,len(st),rb,fb,len(packed),hb,cb,cursor,generation,revision,lb];h.append(fnv(h));q[begin:cursor]=words(h)+st+rdesc+packed+bytes(op['rawHaloSymbols'])+relation+lut;f=footer.copy();f[6]=revision;f[7:11]=lifetime;f[11:14]=map(U,pos);f[37]=generation;f[39]=fnv(f[:39]);q[15600:15800]=words(f);changed=[] if prev is None else [i for i,(u,v)in enumerate(zip(prev,q))if u!=v];need(all(any(l<=i<r for l,r in mutable)for i in changed),'CFC cohort mutable byte scope violated');native=bytes(pal[v]for v in q);name=f'root-{pos[0]}-{pos[1]}-{pos[2]}-{phase}.map';(a.out/name).write_bytes(native);out.append({'phase':phase,'rootPresent':op['rootNativeStatePlusOne']==raw,'nativeMapFile':name,'sha256':sha(native),'changedRawSymbols':len(changed),'rawContextSourceDigest':op['sourceRawFactDigest']});prev=q
  results.append({'root':pos,'nativeStatePlusOne':raw,'mutableRanges':mutable,'rawHaloOffset':hb,'rawMaterialOffset':fb+40+12*n,'sourceImmutablePrefixSHA256':sha(base[:begin]),'phases':out})
 receipt={'schema':'cim.actual-native-ct-cohort-pages.v1','sourceRegistrySha256':registry,'sourceRootProgramNativeStatePlusOne':raw,'sourceOriginalFaceControls':face_checks,'sourceCurrentNativeClassShapeRebindControls':rebind,'sourceBoundRoots':len(results),'nativeMaps':sum(len(r['phases'])for r in results),'sourceOriginalRawMaterialOnly':True,'sourceSelectedWorldOutputsTransported':False,'targetExecuted':False,'rootResults':results,'explicitOtherRootRefusals':refused};(a.out/'receipt.json').write_text(json.dumps(receipt,indent=2));print(json.dumps({k:v for k,v in receipt.items()if k!='rootResults'},indent=2))
if __name__=='__main__':main()
