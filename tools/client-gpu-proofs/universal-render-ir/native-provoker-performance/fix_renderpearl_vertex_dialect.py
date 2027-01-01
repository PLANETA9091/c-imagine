#!/usr/bin/env python3
"""Disable optional vertex-index guard shortcut on actual RenderPearl dialect refusal.
Native ordering, validation and sentinel semantics remain unchanged (all vertices
execute the original full 192-key guard). Do not guess backend builtins."""
import argparse,hashlib,json,pathlib,subprocess,zipfile
p=argparse.ArgumentParser(description=__doc__)
for n in ('pack','expanded','out'):p.add_argument(n,type=pathlib.Path)
a=p.parse_args()
V='assets/minecraft/shaders/core/text.vsh'
old='''            // Exact native map quad UVs: (0,1),(1,1),(1,0),(0,0).
            // Native indices 0,1,2,2,3,0: first AND last provoking vertices
            // are always 0/2. Odd base offsets fall back to all four guards.
            // Non-map marker patterns and noncanonical UVs retain validation.
            bool nonProvokingNativeMapCorner=(gl_VertexID&1)!=0&&
               (all(equal(UV0,vec2(1.)))||all(equal(UV0,vec2(0.))));
            if(!nonProvokingNativeMapCorner&&!cimDirectRankTailKnown(Sampler0)){'''
new='''            // Native RenderPearl translates text shaders through a dialect
            // without gl_VertexID. Retain the complete immutable rank guard
            // on all vertices; no guessed backend builtin or order dependence.
            if(!cimDirectRankTailKnown(Sampler0)){'''
def change(src):
    assert src.count(old)==1
    dst=src.replace(old,new)
    assert 'nonProvokingNativeMapCorner' not in dst and dst.count('gl_VertexID')==1 # comment only
    assert dst.count('0xfffffff2u')==src.count('0xfffffff2u')
    return dst
a.out.mkdir(parents=True,exist_ok=False)
pack=a.out/'CIM-GIK-RANK-ORIGINAL-VOXY-QA.zip'
with zipfile.ZipFile(a.pack) as z,zipfile.ZipFile(pack,'w') as w:
    for info in z.infolist():
        b=z.read(info)
        w.writestr(info,change(b.decode()).encode() if info.filename==V else b)
links=[]
for vv in sorted(a.expanded.glob('text-*.vert')):
    ff=vv.with_suffix('.frag');ov=a.out/vv.name;of=a.out/ff.name
    ov.write_text(change(vv.read_text()));of.write_bytes(ff.read_bytes())
    r=subprocess.run(['glslangValidator','-l',str(ov),str(of)],text=True,capture_output=True)
    (a.out/(vv.stem+'.link.log')).write_text(r.stdout+r.stderr)
    assert r.returncode==0,r.stdout+r.stderr
    links.append(int(vv.stem.split('-')[-1]))
assert sorted(links)==list(range(13))
sha=lambda b:hashlib.sha256(b).hexdigest()
with zipfile.ZipFile(a.pack) as z,zipfile.ZipFile(pack) as w:
    assert z.namelist()==w.namelist()
    dif=[n for n in z.namelist() if z.read(n)!=w.read(n)]
    assert dif==[V]
    content=hashlib.sha256()
    for n in sorted(w.namelist()):
        b=w.read(n); name=n.encode();content.update(len(name).to_bytes(4,'big'));content.update(name);content.update(len(b).to_bytes(8,'big'));content.update(hashlib.sha256(b).digest())
    report=dict(schema='cim.native-renderpearl-portable-rank-guard.v1',baseSHA1=hashlib.sha1(a.pack.read_bytes()).hexdigest(),packSHA1=hashlib.sha1(pack.read_bytes()).hexdigest(),packSHA256=sha(pack.read_bytes()),canonicalEntryContentSHA256=content.hexdigest(),entryCount=len(w.namelist()),changedEntries=dif,allVertexCompleteRankKeyGuard=True,allExistingModesAndFragmentBytesUnchanged=True,offlineLinks=sorted(links),actualRenderPearlRuntimePass=False)
(a.out/'receipt.json').write_text(json.dumps(report,indent=2)+'\n');print(json.dumps(report))
