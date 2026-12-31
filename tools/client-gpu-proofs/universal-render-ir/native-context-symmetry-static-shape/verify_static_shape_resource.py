#!/usr/bin/env python3
"""Compare original isolated construction expression output with independently
captured full original live world logical shape and the native shape census.
A writable resource is NOT qualified for persistent generation use."""
import argparse,hashlib,json,collections
from pathlib import Path
def load(p):return json.loads(Path(p).read_text())
def sha(p):
    h=hashlib.sha256()
    with Path(p).open('rb') as f:
        for b in iter(lambda:f.read(1<<20),b''):h.update(b)
    return h.hexdigest()
def boxes(x):return sorted(tuple(int(v)&0xffffffffffffffff for v in b)for b in x)
def main():
    a=argparse.ArgumentParser()
    for x in ('plan','oracle','run','shapeCensus','shapeBank','out'):a.add_argument(x,type=Path)
    p=a.parse_args();plans=load(p.plan);oracle=load(p.oracle);assert len(plans)==len(oracle)
    originalRows=collections.defaultdict(list)
    for s in ('baseline','state-edit','neighbor-edit','diagonal-edit','restore'):
        d=load(p.run/(s+'-resource-snapshot.json'))
        for r in d['actualSourceRawStateMethodBindings']:originalRows[r['nativeStateId']].append(r)
    shapeRows={}
    for line in p.shapeCensus.open():
        x=json.loads(line)
        if x.get('nativeId')in originalRows:shapeRows[x['nativeId']]=x
        if len(shapeRows)==len(originalRows):break
    bank={x['sha256']:boxes(x['boxesRawDoubleBits'])for x in map(json.loads,p.shapeBank.open())}
    results=[]
    for q,r in zip(plans,oracle):
        assert r['mode']=='isolated-original-construction-expression' and r['selectedIdentityExact'] and not r['generationInvarianceProven']
        c=q['sourceCallback'];rows=[]
        for i,rs in originalRows.items():
            dispatch=rs[0]['occlusionDispatch']
            if (dispatch['declaringClass'].replace('.','/'),dispatch['methodName'],dispatch['descriptor'],dispatch['sourceClassResourceSha256'])!=(c['owner'],c['name'],c['descriptor'],c['sourceClassSha256']):continue
            base=boxes(r['selected']['boxesBinary64Raw'])
            assert all(boxes(s['actualSourceOcclusion']['boxesBinary64Raw'])==base and boxes(s['emptyContextOcclusion']['boxesBinary64Raw'])==base for s in rs)
            native=shapeRows[i];assert bank[native['occlusion']]==base
            for f in ('down','up','north','south','west','east'):
                assert bank[native['occlusion_'+f]]==boxes(r['selected']['nativeFaceBoxes'][f]),f
            rows.append({'nativeStateId':i,'actualOriginalWorldAndBaseShapeRowsExact':len(rs),'actualOriginalCensusBaseExact':True,'actualOriginalCensusNativeFaceProjectionsExact':6})
        assert rows,'no actual source oracle matched'
        results.append({'sourceCallback':c,'resourcePlanWritable':q['sourceResourceMapWritable'],'isolatedOriginalNativeFactoryExecuted':True,'selectedResourceIdentityExact':r['selectedIdentityExact'],'nativeMapEntries':len(r['mapEntries']),'actualSourceRows':rows,'persistentSourceResourceQualified':False})
    rec={'schema':'cim.native-shape-resource-construction-proof.v1','originalSourcePlanSha256':sha(p.plan),'isolatedNativeOracleSha256':sha(p.oracle),'actualOriginalSourceWorldShapeRowsExact':sum(t['actualOriginalWorldAndBaseShapeRowsExact']for x in results for t in x['actualSourceRows']),'actualNativeCensusFaceProjectionsExact':sum(t['actualOriginalCensusNativeFaceProjectionsExact']for x in results for t in x['actualSourceRows']),'sourceResourceGenerationBindingStillRequired':True,'sourceOutputReplay':False,'results':results}
    p.out.write_text(json.dumps(rec,indent=2)+'\n');print(rec)
if __name__=='__main__':main()
