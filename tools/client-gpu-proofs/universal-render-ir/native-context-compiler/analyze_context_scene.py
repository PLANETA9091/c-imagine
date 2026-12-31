#!/usr/bin/env python3
"""Verify actual original staged source geometry/optical capture receipts.
Compare same positions at known source revisions. Final submitted vertex colors
and UV2 are independent source oracles, not client-side selection inputs.
"""
import argparse,collections,hashlib,json,struct
from pathlib import Path
STAGES=('baseline','state-edit','neighbor-edit','diagonal-edit','restore')
def sha(b):return hashlib.sha256(b).hexdigest()
def digest(x):return sha(json.dumps(x,sort_keys=True,separators=(',',':'),ensure_ascii=False).encode())
def need(x,msg):
    if not x:raise ValueError(msg)
def geometry(s):
    out=[]
    for l in s['sourceLayers']:
        out.append({'layer':l['layer'],'sourceNativeModel':l['sourceNativeModel'],'sourceSeed':l['sourceSeed'],'sourceOffset':l['sourceOffset'],'sourceBakedQuads':[{k:v for k,v in q.items() if k in ('bucket','face','shade','quadHasAO','tintIndex','rawPackedVertices','sprite','atlasBoundsBits')} for q in l['sourceBakedQuads']]})
    return out
def mesh(run,s):
    records=[]
    for l in s['sourceLayers']:
        f=run/l['meshFile'];raw=f.read_bytes();need(sha(raw)==l['meshSha256'],'native mesh hash mismatch')
        need(l['vertexStride']==32 and len(raw)==l['vertexCount']*32 and l['vertexCount']==4*len(l['sourceBakedQuads']),'native mesh length mismatch')
        bo='<' if l['nativeByteOrder']=='LITTLE_ENDIAN' else '>'
        for seq,v in enumerate(struct.iter_unpack(bo+'8I',raw)):
            # Use original final native exact position, UV, normal and
            # actual layer as corner key. Ordered multiplicity preserved.
            q=l['sourceBakedQuads'][seq//4]
            key=(l['layer'],q['bucket'],q['face'],q['sprite'],v[:3],v[4],v[5],v[7]&0x00ffffff)
            records.append((key,v[3],v[6]))
    return records
def trace(s):
    t=s['dependencyObservation']; receipt=t['sourceObservedTrace'];events=receipt['orderedEvents']
    return {'wrapperMatchesActualNative':t['wrapperMatchesActualNative'],'wrapperOnly':t['wrapperOnly'],'globalAndLowerObjectEscapeCoverage':t['globalAndLowerObjectEscapeCoverage'],'runtimeGeometrySelectionCertified':t['runtimeGeometrySelectionCertified'],'observedCaptureCertified':receipt['certifiedCapture'],'geometryFacts':len(receipt['geometryFacts']),'phaseReads':dict(collections.Counter(e['phase'] for e in events)),'operations':dict(collections.Counter(e['operation'] for e in events)),'opaqueOperations':dict(collections.Counter(e['operation'] for e in events if e['opaque'])),'refusals':receipt['refusalReasons'],'traceSha256':receipt['exactTraceSha256'],'geometryDependencySha256':receipt['exactDependencySha256']}
def optical(s):
    raw={tuple(x['offset']):x['facts'] for x in s['sourceOpticalContext']}
    need(len(raw)==125 and (0,0,0) in raw,'incomplete optical field')
    need(raw[(0,0,0)]['nativeStatePlusOne']==s['sourceNativeId']+1,'center source registry mismatch')
    return raw
def props(s):
    a=[]
    for l in s['sourceLayers']:a.append(l['actualSourceModelBinding'])
    return a
def delta_native(old,new):
    a=collections.defaultdict(list);b=collections.defaultdict(list)
    for k,c,uv in old:a[k].append((c,uv))
    for k,c,uv in new:b[k].append((c,uv))
    total=co=uv=both=0;changes=[]
    for key in a.keys() & b.keys():
        for x,y in zip(a[key],b[key]):
            total+=1;co+=x[0]!=y[0];uv+=x[1]!=y[1];both+=x!=y
            if x!=y and len(changes)<12:changes.append({'key':str(key),'beforeRGBA':x[0],'afterRGBA':y[0],'beforeUV2':x[1],'afterUV2':y[1]})
    return {'matchingNativeCornerKeys':total,'changedRGBA':co,'changedUV2':uv,'changedRGBAorUV2':both,'oldCorners':len(old),'newCorners':len(new),'examples':changes}
def main():
    a=argparse.ArgumentParser();a.add_argument('run',type=Path);a.add_argument('out',type=Path);a.add_argument('--partial',action='store_true');ns=a.parse_args();run=ns.run
    states=[];stageNames=[]
    for name in STAGES:
        fp=run/(name+'-native-context.json')
        if not fp.exists() and ns.partial:break
        x=json.loads(fp.read_text());need(x['schema']=='cim.native-original-contextual-geometry-fixture.v1' and x['capture']==name,'unexpected source geometry fixture')
        need(x['sourceCaptureRevision']==len(states),'bad source stage revision')
        ss={tuple(s['sourcePosition']):(s,'primary') for s in x['samples']}
        ss.update({tuple(s['sourcePosition']):(s,'vanilla-neighbor') for s in x.get('vanillaNeighborSamples',[])})
        need(len(ss)==len(x['samples'])+len(x.get('vanillaNeighborSamples',[])),'duplicate source positions')
        compiled={}
        for pos,(s,kind) in ss.items():
            compiled[pos]={'source':s,'kind':kind,'geometrySha':digest(geometry(s)),'native':mesh(run,s),'raw':optical(s),'trace':trace(s),'derivedModelDataSha':digest(props(s))}
        states.append((x,compiled));stageNames.append(name)
    need(states,'no complete source stages')
    base=states[0][1]; summaries=[];prev=None;rowCount=0;quadCount=0;opticalCount=0
    for name,(x,cur) in zip(stageNames,states):
        need(set(base)==set(cur),'source position identity changed')
        need(x['sourceFixtureLifetime']==states[0][0]['sourceFixtureLifetime'],'source scene lifetime changed')
        rows=[]
        for pos,y in sorted(cur.items()):
            s=y['source'];b=base[pos];p=prev[pos] if prev else b
            bc=s['sourceNativeId']!=b['source']['sourceNativeId'];pc=s['sourceNativeId']!=p['source']['sourceNativeId']
            changes=[{'offset':k,'from':p['raw'][k],'to':v} for k,v in y['raw'].items() if p['raw'][k]!=v]
            geometryChanged=y['geometrySha']!=p['geometrySha']
            sameAsBase=y['geometrySha']==b['geometrySha']
            nativeDelta=delta_native(p['native'],y['native'])
            nativeBaseDelta=delta_native(b['native'],y['native'])
            derivedChanged=y['derivedModelDataSha']!=p['derivedModelDataSha']
            rows.append({'sourcePosition':pos,'kind':y['kind'],'sourceState':s['sourceState'],'sourceNativeId':s['sourceNativeId'],'nativeGeometrySha256':y['geometrySha'],'centerStateChangedFromPrevious':pc,'centerStateChangedFromBaseline':bc,'geometryChangedFromPrevious':geometryChanged,'geometryExactBaseline':sameAsBase,'sourceRawChangeCount':len(changes),'sourceRawStateChanges':sum(c['from']['nativeStatePlusOne']!=c['to']['nativeStatePlusOne'] for c in changes),'sourceRawSkyBlockChanges':sum((c['from']['sky'],c['from']['block'])!=(c['to']['sky'],c['to']['block']) for c in changes),'changes':changes,'nativeCornerDeltaFromPrevious':nativeDelta,'nativeCornerDeltaFromBaseline':nativeBaseDelta,'derivedModelDataChangedFromPrevious':derivedChanged,'derivedModelDataOnlyOracle':True,'sourceBinding':props(s),'dependencyTrace':y['trace']})
            rowCount+=len(y['native']);quadCount+=len(y['native'])//4;opticalCount+=len(y['raw'])
        shot=run/(name+'.png');summaries.append({'stage':name,'captureSha256':sha((run/(name+'-native-context.json')).read_bytes()),'sourceScreenshotSha256':sha(shot.read_bytes()),'rows':rows})
        prev=cur
    complete=(run/'complete.json').exists()
    if not ns.partial:need(complete and len(states)==5,'source fixture incomplete')
    out={'schema':'cim.actual-source-context-scene-analysis.v1','run':str(run),'sourceSceneLifetime':states[0][0]['sourceFixtureLifetime'],'captureStages':stageNames,'completed':complete,'actualNativeFinalCornerCount':rowCount,'actualNativeQuadCount':quadCount,'actualNativeRawOpticalCells':opticalCount,'rawSourceFactsNotDerivedModelSelection':True,'stages':summaries}
    ns.out.write_text(json.dumps(out,indent=2)+'\n')
    print({k:v for k,v in out.items() if k!='stages'})
    for st in summaries:
        print(st['stage'], 'different previous geometry',[(r['sourcePosition'],r['sourceState']) for r in st['rows'] if r['geometryChangedFromPrevious']],'same as baseline',sum(r['geometryExactBaseline'] for r in st['rows']),'wrapper matches',sum(r['dependencyTrace']['wrapperMatchesActualNative'] for r in st['rows']))
        print('vanilla-neighbor native common keys changed RGBA/UV2',[(r['sourcePosition'],r['nativeCornerDeltaFromPrevious']['changedRGBA'],r['nativeCornerDeltaFromPrevious']['changedUV2']) for r in st['rows'] if r['kind']=='vanilla-neighbor' and r['nativeCornerDeltaFromPrevious']['changedRGBAorUV2']])
if __name__=='__main__':main()
