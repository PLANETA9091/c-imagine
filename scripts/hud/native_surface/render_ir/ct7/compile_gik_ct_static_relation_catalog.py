#!/usr/bin/env python3
"""Compile exact immutable source root×property class catalogs with full raw registry coverage.
The runtime source page publisher looks up a cached relation row by immutable
raw registered state facts; no current cell or selected visual operand is used.
"""
import argparse,json,pathlib,struct,collections
from compile_gik_ct_relation_lut import relation_row
from compile_gik_ct_source_banks import sha,need,dec
P=pathlib.Path
def load(p):return json.loads(p.read_bytes())
def signature(mode,a,b):
 # All fields consumed by relation_row after unreachable operands canonicalized.
 same=int(a[1]==b[1]);group=int(a[4]!=0 and a[4]==b[4])
 if mode in (4,13):return ()
 if mode in (1,2):return (same,)
 if mode==3:return (group,b[5]if group else 0)
 if mode in (5,6,7,10,11):return (same,b[7]if same else 0)
 if mode==8:return (b[8],b[9])
 if mode==9:return (same,b[7]if same else 0,group,b[5]if group else 0,b[10])
 if mode==12:return (int(a[0]==b[0]),)
 raise ValueError('original source mode unsupported')
def main():
 p=argparse.ArgumentParser(description=__doc__)
 for x in ('root-profiles','native-run','appearance','custom-pair','cog-facts','out'):p.add_argument('--'+x,type=P,required=True)
 a=p.parse_args();a.out.mkdir(exist_ok=False);d=load(a.root_profiles/'source-root-program-directory.json');blob=(a.root_profiles/'source-root-programs.optical-symbols.u8').read_bytes();need(sha(blob)==load(a.root_profiles/'proof.json')['sourceRootProfileSHA256'],'native root source profiles')
 raw=(a.appearance/'source-raw-appearance-outline-facts.bin').read_bytes();cp={r:(m,f,h)for r,m,f,h in struct.iter_unpack('<IBBBx',(a.appearance/'source-raw-copycat-appearance-state-map.bin').read_bytes())}
 custom={r:(m,v)for r,m,v in struct.iter_unpack('<IBB',(a.custom_pair/'source-raw-custom-pair-properties.bin').read_bytes())};roof=list(struct.iter_unpack('<IBB',(a.custom_pair/'source-raw-roof-physical-facts.bin').read_bytes()));cog=(a.cog_facts/'source-raw-original-cog-size-axis.u8').read_bytes()
 casing={x['sourceRawNativeStatePlusOne']:x for line in (a.native_run/'source-current-original-casing-connectivity-registry.jsonl').open()if(x:=json.loads(line))}
 facts={};blocks=collections.defaultdict(list);groups=collections.defaultdict(list);roofs=collections.defaultdict(list);cogs=collections.defaultdict(list)
 for i,(b,fl,o)in enumerate(struct.iter_unpack('<HBB',raw),1):
  m,f,h=cp.get(i,(0,0,0));c=casing.get(i,{});cm,cv=custom.get(i,(0,0));rh,sl,sound=roof[i-1]
  facts[i]=[i,b,fl,o,c.get('sourceOriginalRegistryGroupId',0),c.get('sourceOriginalSideValidMask',0),m|(f<<2)|(h<<5),cm<<8|cv,rh,sl|sound<<2,cog[i-1]]
  blocks[b].append(i)
  if facts[i][4]:groups[facts[i][4]].append(i)
  roofs[(rh,sl|sound<<2)].append(i);cogs[cog[i-1]].append(i)
 allIDs=list(facts);rows=[];bank=bytearray();dedup={};control=0
 # Full-domain proof by disjoint raw registry property classes. No exhaustive
 # 2918×77600 redundant shader rows or current world selection.
 for x in d:
  rid=x['raw'];r=[dec(blob[i:i+4])for i in range(x['offset']+x['wrapperSymbols'],x['offset']+x['symbols'],4)];mode=r[3];center=facts[rid];sameBlock=blocks[center[1]];sameGroup=groups[center[4]]
  reps=[]
  if mode in (4,13):reps=[(rid,len(facts))]
  elif mode in (1,2,5,6,7,10,11):
   reps.extend((i,1)for i in sameBlock);other=next((i for i in allIDs if facts[i][1]!=center[1]),None)
   if other is not None:reps.append((other,len(facts)-len(sameBlock)))
  elif mode==3:
   if center[4]:reps.extend((i,1)for i in sameGroup)
   other=next((i for i in allIDs if center[4]==0 or facts[i][4]!=center[4]),None)
   if other is not None:reps.append((other,len(facts)-(len(sameGroup)if center[4]else 0)))
  elif mode==8:reps=[(v[0],len(v))for v in roofs.values()]
  elif mode==9:
   union=set(sameBlock)|set(sameGroup);reps.extend((i,1)for i in sorted(union))
   inside=collections.Counter(facts[i][10]for i in union)
   for c,group in cogs.items():
    rem=len(group)-inside[c]
    if rem:reps.append((next(i for i in group if i not in union),rem))
  elif mode==12:reps=[(rid,1),(next(i for i in allIDs if i!=rid),len(facts)-1)]
  else:raise ValueError('source mode')
  classes={}
  for i,count in reps:
   b=facts[i];key=signature(mode,center,b);row=relation_row(r,center,b)
   if key in classes:need(classes[key][0]==row,'source exact raw state property signature collision');classes[key]=(row,classes[key][1]+count)
   else:classes[key]=(row,count)
  need(sum(v[1]for v in classes.values())==len(facts),'source full raw registry property partition')
  records=[]
  for key,(row,count)in sorted(classes.items()):
   if row not in dedup:dedup[row]=len(bank)//73;bank.extend(row)
   records.append([list(key),dedup[row],count])
  rows.append({'sourceRawCenter':rid,'sourceMode':mode,'sourceRawRegistryClasses':records});control+=len(facts)
 (a.out/'source-static-ct-relation-rows.u8').write_bytes(bank);(a.out/'source-static-ct-relation-directory.json').write_text(json.dumps(rows,separators=(',',':')))
 report={'sourceGeneration':load(a.root_profiles/'proof.json')['sourceGeneration'],'sourceRawRootProfileSHA256':sha(blob),'sourceRawPropertyFactsSHA256':sha(raw),'sourceRawRoofFactsSHA256':sha((a.custom_pair/'source-raw-roof-physical-facts.bin').read_bytes()),'sourceRawCustomPairFactsSHA256':sha((a.custom_pair/'source-raw-custom-pair-properties.bin').read_bytes()),'sourceRawCogFactsSHA256':sha(cog),'sourceRawCopycatFactsSHA256':sha((a.appearance/'source-raw-copycat-appearance-state-map.bin').read_bytes()),'sourceRawCasingFactsSHA256':sha((a.native_run/'source-current-original-casing-connectivity-registry.jsonl').read_bytes()),'sourceActualOriginalRoots':len(rows),'sourceActualRegisteredRawStates':len(facts),'sourceExactPropertyDomainPairCoverage':control,'sourceDistinctImmutableRawRelationRows':len(dedup),'sourceTotalRootPropertyClasses':sum(len(x['sourceRawRegistryClasses'])for x in rows),'sourceLargestRootPropertyClassCount':max(len(x['sourceRawRegistryClasses'])for x in rows),'sourceStaticRelationBankSymbols':len(bank),'sourceStaticRelationBankSHA256':sha(bank),'sourceNoCurrentWorldSelectionTransported':True,'sourceCurrentNativeJVMCallbackExecution':False}
 (a.out/'proof.json').write_text(json.dumps(report,indent=2));print(report)
if __name__=='__main__':main()
