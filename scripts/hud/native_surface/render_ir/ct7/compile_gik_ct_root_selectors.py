#!/usr/bin/env python3
"""Compact direct/ordered-state-mask/weighted native source selectors.
Inputs are authenticated immutable WTP source programs. No selected runtime output.
"""
import argparse,json,pathlib,collections
from compile_gik_ct_source_banks import sha,need,enc,dec
P=pathlib.Path
def compile_selector(wtp,expected_raw):
    h=[dec(wtp[i:i+4])for i in range(0,48,4)]
    need(h[:3]==[0x575450,1,1],'source WTP ABI')
    _,_,_,nleaf,nweight,nmulti,state,leaf,weight,multi,data,end=h
    need(0<nleaf<=16 and len(wtp)==end*4+nleaf+1,'qualified source flat candidate limits')
    w=[dec(wtp[i:i+4])for i in range(0,end*4,4)]
    raw,form,maskbase,nmask=w[state:state+4]
    need(raw==expected_raw,'source state binding')
    rows=[];mask=0;total=0
    if form&0x400000:
        op=1;rows=[(form&0x3fffff,1)];need(nmask==0,'source direct mask')
    elif form&0x800000:
        op=3;idx=form&0x7fffff;at=w[weight+idx-1];n,total=w[at:at+2]
        rows=[tuple(w[at+2+2*j:at+4+2*j])for j in range(n)]
        need(nmask==0 and sum(x[1]for x in rows)==total and 0<total<192,'source weighted total')
    else:
        need((form&0x200000)==0 and nweight==0 and nmulti==1 and nmask<=1,'source actual flat multipart')
        op=2;at=w[multi+form-1];n=w[at];rows=[(v,1)for v in w[at+1:at+1+n]]
        mask=w[maskbase]if nmask else 0
        need(n<=16 and mask>>n==0,'source immutable predicate mask')
    need(0<len(rows)<=16 and all(0<j<=nleaf and 0<wt<192 for j,wt in rows),'source flat rows')
    default=wtp[-1];policy=wtp[end*4:end*4+nleaf]
    need(all(0<x<=8 and x&(x-1)==0 for x in [default]+[z for z in policy if z]),'source exact native single layer')
    # 16-symbol compact header: magic4, ABI/op/count/default, state3, mask3,
    # total1, reserved1. Three optical bytes per ordered candidate: local leaf,
    # native source layer policy (0=state), original weight.
    blob=enc(0x435247,4)+bytes([1,op,len(rows),default])+enc(raw,3)+enc(mask,3)+bytes([total,0])
    blob+=b''.join(bytes([j,policy[j-1],wt])for j,wt in rows)
    return blob,{'operator':op,'candidateCount':len(rows),'sourceStaticPredicateMask':mask,'sourceOriginalOrderedLeafRows':rows,'sourceLayerMaskDefault':default}
def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--root-profiles',type=P,required=True);p.add_argument('--out',type=P,required=True);a=p.parse_args()
    d=json.loads((a.root_profiles/'source-root-program-directory.json').read_text());q=(a.root_profiles/'source-root-programs.optical-symbols.u8').read_bytes();need(sha(q)==json.loads((a.root_profiles/'proof.json').read_text())['sourceRootProfileSHA256'],'original WTP source auth')
    a.out.mkdir(exist_ok=False); blob=bytearray();rows=[]
    for r in d:
        b,meta=compile_selector(q[r['offset']:r['offset']+r['wrapperSymbols']],r['raw']);rows.append({'sourceRawState':r['raw'],'sourceRoot':r['root'],'offset':len(blob),'length':len(b),'sourceLocalLeafIDs':r['leafIDs'],**meta});blob.extend(b)
    (a.out/'source-compact-selector.optical-symbols.u8').write_bytes(blob);(a.out/'source-selector-directory.json').write_text(json.dumps(rows,separators=(',',':')))
    report={'sourceRoots':len(rows),'compactSymbolMax':max(x['length']for x in rows),'compactSymbolsTotal':len(blob),'sourceOperatorModes':dict(collections.Counter(x['operator']for x in rows)),'sha256':sha(blob),'sourceWorldOutputTransported':False}
    (a.out/'proof.json').write_text(json.dumps(report,indent=2));print(report)
if __name__=='__main__':main()
