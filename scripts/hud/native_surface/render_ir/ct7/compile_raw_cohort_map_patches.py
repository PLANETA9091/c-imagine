#!/usr/bin/env python3
"""Compile an authenticated raw scene revision to one ordered native map bundle.
Each root map remains resident. No model selection, world rendering or packet send.
The caller must validate original raw CIJ1/GIK pages and allowed mutable ranges.
"""
import collections, hashlib

def sha(x): return hashlib.sha256(x).hexdigest()

def rectangles(old,new):
    if len(old)!=16384 or len(new)!=16384: raise ValueError('native map size')
    changed=[i for i,(a,b) in enumerate(zip(old,new)) if a!=b]; rows=collections.defaultdict(list)
    for i in changed: rows[i//128].append(i%128)
    out=[]; rebuilt=bytearray(old)
    for y,xs in sorted(rows.items()):
        x0=min(xs);x1=max(xs)+1;start=y*128+x0;end=y*128+x1
        data=new[start:end];rebuilt[start:end]=data;out.append((x0,y,x1-x0,1,data))
    if bytes(rebuilt)!=new: raise AssertionError('patch not exact')
    return changed,out

def build_bundle(previous,current,phase,mutable):
    if not phase['bundleEligible'] or not phase['cohortComplete']: raise ValueError('incomplete source cohort')
    if previous.keys()!=current.keys() or previous.keys()!=mutable.keys(): raise ValueError('resident root identity changed')
    expected={tuple(p) for p in phase['stableRootPositions']}; affected={tuple(p) for p in phase['affectedRoots']}
    if set(current)!=expected: raise ValueError('source root membership changed')
    if len({v[0] for v in current.values()})!=len(current): raise ValueError('aliased native map IDs')
    packets=[]; pages=[]
    for p in sorted(current):
        old_id,old=previous[p];new_id,new=current[p]
        if old_id!=new_id: raise ValueError('resident map ID changed')
        changed,rects=rectangles(old,new)
        if changed and p not in affected: raise ValueError('unaffected root mutated')
        if any(i>=15800 or not any(a<=i<b for a,b in mutable[p]) for i in changed): raise ValueError('immutable map resource mutated')
        for x,y,w,h,raw in rects: packets.append({'root':p,'mapId':new_id,'x':x,'y':y,'width':w,'height':h,'payload':raw,'payloadSha256':sha(raw)})
        pages.append({'root':p,'mapId':new_id,'oldSha256':sha(old),'newSha256':sha(new),'changedBytes':len(changed)})
    return {'revision':phase['revision'],'rawFactDigest':phase['rawFactDigest'],'packetBundleRequired':True,'nativeMapIdsStable':True,'fullMapRebuildExact':True,'resourcePackReloadRequired':False,'nativeAtomicPresentationProven':False,'pages':pages,'packets':packets}
