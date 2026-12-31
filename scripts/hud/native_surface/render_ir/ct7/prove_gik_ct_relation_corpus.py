#!/usr/bin/env python3
"""Build original raw root×registry property palettes across every actual CT source root.
Raw source states selected by immutable registry properties only, no world scene.
"""
import argparse,json,pathlib,struct,collections
from compile_gik_ct_relation_lut import compile_lut,relation_row
from compile_gik_ct_source_banks import sha,dec,need
P=pathlib.Path
def load(p):return json.loads(p.read_bytes())
def main():
 p=argparse.ArgumentParser(description=__doc__)
 for x in ('root-profiles','native-run','appearance','custom-pair','cog-facts','native-type-proof','out'):p.add_argument('--'+x,type=P,required=True)
 a=p.parse_args();d=load(a.root_profiles/'source-root-program-directory.json');blob=(a.root_profiles/'source-root-programs.optical-symbols.u8').read_bytes();need(sha(blob)==load(a.root_profiles/'proof.json')['sourceRootProfileSHA256'],'original raw root source profiles')
 types=load(a.native_type_proof)['sourceOriginalTypes']
 raw=(a.appearance/'source-raw-appearance-outline-facts.bin').read_bytes();cp={r:(m,f,h)for r,m,f,h in struct.iter_unpack('<IBBBx',(a.appearance/'source-raw-copycat-appearance-state-map.bin').read_bytes())}
 custom={r:(m,v)for r,m,v in struct.iter_unpack('<IBB',(a.custom_pair/'source-raw-custom-pair-properties.bin').read_bytes())}
 roof=list(struct.iter_unpack('<IBB',(a.custom_pair/'source-raw-roof-physical-facts.bin').read_bytes()))
 cog=(a.cog_facts/'source-raw-original-cog-size-axis.u8').read_bytes()
 casing={x['sourceRawNativeStatePlusOne']:x for line in (a.native_run/'source-current-original-casing-connectivity-registry.jsonl').open()if(x:=json.loads(line))}
 facts={};blocks=collections.defaultdict(list);groups=collections.defaultdict(list);modeRep={};copyRep={};roofRep={};cogRep={}
 for i,(b,fl,o)in enumerate(struct.iter_unpack('<HBB',raw),1):
  m,f,h=cp.get(i,(0,0,0));c=casing.get(i,{});cm,cv=custom.get(i,(0,0));rh,sl,sound=roof[i-1]
  facts[i]=[i,b,fl,o,c.get('sourceOriginalRegistryGroupId',0),c.get('sourceOriginalSideValidMask',0),m|(f<<2)|(h<<5),cm<<8|cv,rh,sl|sound<<2,cog[i-1]]
  blocks[b].append(i)
  if facts[i][4]:groups[facts[i][4]].append(i)
  if cm:modeRep.setdefault((cm,cv),i)
  if m:copyRep.setdefault((m,f,h),i)
  roofRep.setdefault((sl,sound,rh),i)
  cogRep.setdefault(cog[i-1],i)
 # Exact original raw source class/property scope, representative catalog only;
 # per-root full same original block and group variant coverage bounded palette.
 modeGlobal={}
 for (mode,prop),i in modeRep.items():modeGlobal.setdefault(mode,i)
 baseline={1,2,*modeGlobal.values(),*list(copyRep.values())[:6],*list(roofRep.values())[:4],*list(cogRep.values())[:5]}
 report=[];actionCounts=collections.Counter();modes=collections.Counter()
 for x in d:
  rawID=x['raw'];r=[dec(blob[i:i+4])for i in range(x['offset']+x['wrapperSymbols'],x['offset']+x['symbols'],4)];need(r[2]==rawID,'source root raw id')
  original=facts[rawID];p=sorted(baseline|{rawID}|set(blocks[original[1]][:32])|set(groups[original[4]][:16])|{i for (m,v),i in modeRep.items()if m==x['mode'] and v%7==0})
  if len(p)>=191:p=sorted(set(p[:190])|{rawID})
  fs=[0x434354,4,len(p),0,0,10,10+11*len(p),10+11*len(p),10+11*len(p),0]+[z for i in p for z in facts[i]]
  payload=compile_lut(r,fs,types);h=[dec(payload[i:i+4])for i in range(0,48,4)]
  for i,key in enumerate(p):
   row=h[7]+73*payload[h[6]+i];rr=payload[row:row+73];need(rr==relation_row(r,original,facts[key]),'source exact compact immutable LUT row')
   for k in range(0,64,2):
    v=dec(rr[k:k+2]);actionCounts[(v>>8)&15]+=1;actionCounts[(v>>4)&15]+=1;actionCounts[v&15]+=1
  report.append({'raw':rawID,'mode':r[3],'sourceRegistryPalette':len(p),'sourceDedupRelationRows':h[5],'symbols':len(payload),'sha256':sha(payload)});modes[r[3]]+=1
 out={'sourceActualOriginalRoots':len(report),'sourceModes':dict(modes),'sourceRegistryRawPropertyStateCount':len(facts),'sourceStaticRawPairActionControls':sum(actionCounts.values()),'sourceActionCounts':dict(actionCounts),'sourceCompactLUTMaxSymbols':max(x['symbols']for x in report),'sourceDistinctRawRegistryPalettes':sum(x['sourceRegistryPalette']for x in report),'sourceNoCurrentWorldSelectionTransported':True,'sourceOriginalCorpusRows':report}
 a.out.write_text(json.dumps(out,separators=(',',':')));print({k:v for k,v in out.items()if k!='sourceOriginalCorpusRows'})
if __name__=='__main__':main()
