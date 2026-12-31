#!/usr/bin/env python3
"""Exact source-derived NeoForge diagonal AO repair in prior verified stock
pack. Only text.fsh/text.vsh change, no pack install or GPU. Both shader
branches use the native corner0/opposite corner1 member of the selected pair."""
import argparse,pathlib,zipfile,hashlib,copy,json
p=argparse.ArgumentParser(description=__doc__);p.add_argument('base',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();assert a.base.resolve()!=a.out.resolve()and not a.out.exists();sha=lambda b:hashlib.sha256(b).hexdigest();assert hashlib.sha1(a.base.read_bytes()).hexdigest()=='532930f59497ef3a20a0ae2eeb3abab9d0c79856','wrong prior actual pack';base=zipfile.ZipFile(a.base);v='assets/minecraft/shaders/core/text.vsh';f='assets/minecraft/shaders/core/text.fsh';old={v:base.read(v),f:base.read(f)};assert sha(old[v])=='7bbc37d166c85a1facb40ff3c410d5ec82690de056517377cd7d1a70fc172d89'and sha(old[f])=='c6863f9e491b509a79f932a694d0e39b2ab11cd1e8a34b9a85fa48c33d69118c'
frag_old='int firstIndex=n.y<0?0:n.y>0?1:n.z<0?2:n.z>0?0:n.x<0?2:3;ivec4 dr=diagonal?ccRaw(q+dirs[ai]+dirs[bi]):sides[firstIndex];'
frag_new='int firstIndex=n.y<0?0:n.y>0?1:n.z<0?2:n.z>0?0:n.x<0?2:3;ivec4 dr=diagonal?ccRaw(q+dirs[ai]+dirs[bi]):sides[firstIndex<2?ai:bi];'
vert_old='ivec3 diag=(ccOpenAO(aheadA)||ccOpenAO(aheadB))?q+dirs[ai]+dirs[bi]:q+first;ivec4 dr=ccRaw(diag);'
vert_new='bool diagonal=ccOpenAO(aheadA)||ccOpenAO(aheadB);int firstIndex=n.y<0?0:n.y>0?1:n.z<0?2:n.z>0?0:n.x<0?2:3;ivec4 dr=diagonal?ccRaw(q+dirs[ai]+dirs[bi]):sides[firstIndex<2?ai:bi];'
new={}
for n,aa,bb in [(f,frag_old,frag_new),(v,vert_old,vert_new)]:
 s=old[n].decode();assert s.count(aa)==1,('missing exact source splice',n);s=s.replace(aa,bb);assert s.count(bb)==1 and s.replace(bb,aa).encode()==old[n];new[n]=s.encode();(a.out.parent/pathlib.Path(n).name).write_bytes(new[n])
with zipfile.ZipFile(a.out,'x')as z:
 for n in base.infolist():z.writestr(copy.copy(n),new.get(n.filename,base.read(n.filename)))
with zipfile.ZipFile(a.out)as z:
 assert z.testzip()is None and set(z.namelist())==set(base.namelist());changed=sorted(n for n in z.namelist()if z.read(n)!=base.read(n));assert changed==sorted([f,v]);r={'scope':'Exact source-derived patched NeoForge AO fallback pair selection; both fragment and cached vertex paths, no deployment/GPU. Prior actual pack unchanged except these two shader entries.','basePackSha1':hashlib.sha1(a.base.read_bytes()).hexdigest(),'candidatePackSha1':hashlib.sha1(a.out.read_bytes()).hexdigest(),'candidatePackSha256':sha(a.out.read_bytes()),'changed':changed,'unchangedEntryCount':len(z.namelist())-2,'shaderInputSha256':{k:sha(b)for k,b in old.items()},'shaderOutputSha256':{k:sha(b)for k,b in new.items()},'nativeNeoForgeClientJarSha256':'d0451b18ef65bad17170cebdee4684bbde840adc9161117bcfecd76cdc5390f2'}; (a.out.parent/'pack-receipt.json').write_text(json.dumps(r,indent=2)+'\n');print(json.dumps(r,indent=2))
