#!/usr/bin/env python3
"""Validate complete same-revision source raw halos and independent native outputs.
Only raw input cells can enter the client cohort transport. Original rendered
quads, meshes and screenshots are independent oracle facts, not packet inputs.
"""
import argparse,hashlib,json
from pathlib import Path
from compile_native_raw_scene_cohort import compile_revisions,merge,halo,pos,digest

def sha(x):return hashlib.sha256(x).hexdigest()
def fail(condition,msg):
    if not condition:raise ValueError(msg)

def check(run,registry,phases):
    raw=registry.read_bytes();ids={int(k):v for k,v in json.loads(raw)['byNativeId'].items()};registry_sha=sha(raw);known_roots=None;lifetime=None;observed=[];results=[];first_q=None;first_materials=None
    for rev,phase in enumerate(phases):
        path=run/(phase+'-native-context.json');b=path.read_bytes();j=json.loads(b);snap=json.loads((run/(phase+'-raw-bindings.json')).read_bytes());
        fail(j['sourceRegistrySha256']==registry_sha and j['sourceCaptureRevision']==rev,'raw source identity/revision mismatch')
        fail(snap['sourceFixtureLifetime']==j['sourceFixtureLifetime'] and snap['sourceCaptureRevision']==rev,'raw binding lifetime/revision mismatch')
        if lifetime is None:lifetime=j['sourceFixtureLifetime']
        fail(lifetime==j['sourceFixtureLifetime'],'source resource lifetime changed')
        cells=merge(j['cells'],ids);roots={pos(r['sourcePosition']) for r in j['samples']};fail(len(roots)==len(j['samples']),'duplicate root')
        if known_roots is None:known_roots=roots
        fail(roots==known_roots,'source root set changed');required=set().union(*(halo(p) for p in roots));fail(required==set(cells),'source union incomplete/extraneous')
        binding={pos(r['sourcePosition']):r for r in snap['actualSourceRawStateMethodBindings']};fail(set(binding)==required and len(binding)==len(snap['actualSourceRawStateMethodBindings']),'raw binding coverage mismatch')
        optical={};quads={};material={};counts=[]
        for p,(native,mat) in cells.items():fail(binding[p]['nativeStateId']==native,'bound source native state differs')
        for s in j['samples']:
            p=pos(s['sourcePosition']);fail((s['sourceNativeId'],s.get('material'))==cells[p],'source root raw state/material disagreement')
            mat=s.get('material');material[p]=mat;seen=set()
            for entry in s['sourceOpticalContext']:
                q=tuple(a+b for a,b in zip(p,pos(entry['offset'])));f=entry['facts'];fail(q in halo(p) and q not in seen,'invalid/duplicate source halo offset');seen.add(q)
                fail(f['nativeStatePlusOne']==cells[q][0]+1,'root halo native state disagrees with raw union')
                fail(q not in optical or optical[q]==f,'same-revision overlapping native optical facts disagree');optical[q]=f
            fail(seen==halo(p),'source root optical halo incomplete')
            fail(s['geometryComplete'],'source original geometry refused: '+str(s.get('geometryRefusal')))
            qrows=[];nq=0
            for layer in s['sourceLayers']:
                qs=layer['sourceBakedQuads'];mesh=(run/layer['meshFile']).read_bytes();fail(sha(mesh)==layer['meshSha256'] and layer['vertexStride']==32 and len(mesh)==len(qs)*128 and layer['vertexCount']==4*len(qs),'native original mesh binding mismatch')
                for q in qs:
                    fail(len(q['rawPackedVertices'])==32 and len(q['atlasBoundsBits'])==4,'native original quad malformed')
                    qrows.append({k:q[k] for k in ('bucket','face','rawPackedVertices','sprite','atlasBoundsBits','shade','quadHasAO','tintIndex')});nq+=1
            quads[p]=qrows;counts.append({'root':p,'nativeStateId':cells[p][0],'rawMaterialState':mat,'originalVisibleQuads':nq})
        fail(set(optical)==required,'raw optical union incomplete');observed.append((phase,cells));
        if rev==0:first_q=quads;first_materials=material
        if rev==len(phases)-1:fail(quads==first_q and material==first_materials and cells==observed[0][1],'native source restoration differs')
        results.append({'phase':phase,'nativeContextSha256':sha(b),'sourceTick':j['tick'],'rawUnionCells':len(cells),'originalRootCount':len(roots),'overlapOpticalControls':len(roots)*125-len(optical),'originalVisibleQuads':sum(len(v) for v in quads.values()),'roots':counts})
    planned=compile_revisions(observed,known_roots);fail(all(r['cohortComplete'] for r in planned),'raw source cohort incomplete')
    return {'schema':'cim.actual-native-multi-root-source-proof.v1','sourceRegistrySha256':registry_sha,'sourceFixtureLifetime':lifetime,'nativeSourcePhases':results,'sourceRootCount':len(known_roots),'sourceOriginalRestorationExact':True,'rawCohortPlan':planned,'sourceChosenVisualOutputTransported':False,'targetNativeExecuted':False,'atomicTargetPresentationProven':False}

def main():
    p=argparse.ArgumentParser();p.add_argument('run',type=Path);p.add_argument('registry',type=Path);p.add_argument('output',type=Path);a=p.parse_args();r=check(a.run,a.registry,['baseline','first-material','second-material','neighbor-remove','diagonal-remove','restore']);a.output.write_text(json.dumps(r,indent=2));print(json.dumps({k:v for k,v in r.items() if k!='rawCohortPlan'},indent=2))
if __name__=='__main__':main()
