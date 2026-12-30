#!/usr/bin/env python3
"""Compare original local source block SFX definitions/bytes against stock target.
No music, external fetches, or broad vanilla sound replacements."""
import collections,hashlib,json,shlex,zipfile
from pathlib import Path
import argparse
arg=argparse.ArgumentParser()
arg.add_argument('--profiles',type=Path,required=True)
arg.add_argument('--source-assets',type=Path,required=True);arg.add_argument('--source-index',type=Path,required=True)
arg.add_argument('--target-assets',type=Path,required=True);arg.add_argument('--target-index',type=Path,required=True)
arg.add_argument('--source-mod-jar',type=Path,action='append',default=[])
arg.add_argument('--output',type=Path,required=True)
a=arg.parse_args();w=a.output.resolve();w.mkdir(parents=True,exist_ok=True)
def data(root,index):
    root=root.resolve();ind=json.loads(index.read_text())['objects']
    h=ind['minecraft/sounds.json']['hash'];p=root/'objects'/h[:2]/h
    assert hashlib.sha1(p.read_bytes()).hexdigest()==h
    return root,ind,{'minecraft:'+k:v for k,v in json.loads(p.read_bytes()).items()}
sr,si,sd=data(a.source_assets,a.source_index);tr,ti,td=data(a.target_assets,a.target_index)
for mod in a.source_mod_jar:
    with zipfile.ZipFile(mod) as z:
        for path in z.namelist():
            parts=path.split('/')
            if len(parts)==3 and parts[0]=='assets' and parts[2]=='sounds.json':
                namespace=parts[1];sd.update({namespace+':'+k:v for k,v in json.loads(z.read(path)).items()})
def id_of(name,ns='minecraft'):return name if ':' in name else ns+':'+name
def file_ref(name,idx):
    ns,p=name.split(':',1)
    return idx.get(ns+'/sounds/'+p+'.ogg')
def canonical(event,defs,idx,seen=()):
    if event in seen:return {'cycle':event}
    if event not in defs:return {'missing_event':event}
    j=defs[event];out=[];ns=event.split(':')[0]
    for v in j.get('sounds',[]):
        e={'name':v} if isinstance(v,str) else dict(v)
        name=id_of(e.pop('name'),ns);typ=e.pop('type','sound')
        # Defaults matter; source special extra fields are retained.
        props={'volume':1.0,'pitch':1.0,'weight':1,'stream':False,'preload':False,'attenuation_distance':16,**e}
        if typ=='event':ref=canonical(name,defs,idx,seen+(event,));out.append([typ,name,props,ref])
        elif typ=='sound':
            meta=file_ref(name,idx);out.append([typ,name,props,meta['hash'] if meta else None])
        else:out.append([typ,name,props,'unsupported_type'])
    return out
profiles=json.loads(a.profiles.read_text())
keys=sorted({x[k] for x in profiles for k in ('break','step','place','hit','fall')})
same=[];changed=[];missing=[];diffBytesOnly=[];sourceFiles={};nested=set()
def source_graph(event,seen=()):
    if event in seen:raise ValueError('event cycle')
    if event not in sd:raise ValueError('source event missing')
    nested.add(event);j=sd[event];ns=event.split(':')[0]
    for v in j.get('sounds',[]):
        e={'name':v} if isinstance(v,str) else dict(v)
        name=id_of(e['name'],ns);typ=e.get('type','sound')
        if any(s in name.lower() for s in ('music/','records/','record/','music_disc')):raise ValueError('not a block effect')
        if typ=='event':source_graph(name,seen+(event,));continue
        if typ!='sound':raise ValueError('unsupported source type')
        m=file_ref(name,si)
        if not m:raise ValueError('source asset absent in index:'+name)
        sha=m['hash'];p=sr/'objects'/sha[:2]/sha
        if not p.is_file():raise ValueError('source local asset unavailable:'+name)
        raw=p.read_bytes()
        if len(raw)!=m['size'] or hashlib.sha1(raw).hexdigest()!=sha or raw[:4]!=b'OggS':raise ValueError('source checksum/header mismatch:'+name)
        sourceFiles[name]=dict(sha1=sha,bytes=len(raw),path=str(p))
def strip_hash(o):
    if isinstance(o,list):
        if len(o)==4 and o[0]=='sound':return o[:3]
        return [strip_hash(x) for x in o]
    return o
for event in keys:
    a=canonical(event,sd,si);b=canonical(event,td,ti)
    if a==b:same.append(event);continue
    try:source_graph(event)
    except ValueError as ex:missing.append((event,str(ex)));continue
    changed.append(event)
    if strip_hash(a)==strip_hash(b):diffBytesOnly.append(event)
summary=dict(sourceDefaultEvents=len(keys),stockEquivalent=len(same),sourceAliasCandidateEvents=len(changed),exactDefinitionButBytesChanged=len(diffBytesOnly),modEventCount=sum(not x.startswith('minecraft:') for x in keys),unavailableSourceEvents=missing,sourceGraphEventCount=len(nested),sourceAudioFileRefs=len(sourceFiles),sourceUniqueAudioFiles=len({x['sha1'] for x in sourceFiles.values()}),sourceUniqueAudioBytes=sum(x['bytes'] for x in {x['sha1']:x for x in sourceFiles.values()}.values()),sameEvents=same,changedEvents=changed,bytesOnlyEvents=diffBytesOnly,scope='Actual authorized local original source block SFX only. No global stock sound override; native event receipts may map to explicit CIM source aliases after runtime validation.')
(w/'source-sound-audit.json').write_text(json.dumps(summary,indent=2,sort_keys=True)+'\n')
# Save source graph with original references; do not copy any audio until candidate builder validates full graph.
(w/'source-sound-graph.json').write_text(json.dumps(dict(events={k:sd[k] for k in sorted(nested)},sourceFiles=sourceFiles,aliasRoots=changed),separators=(',',':'),sort_keys=True))
print(json.dumps({k:v for k,v in summary.items() if isinstance(v,int) or k=='unavailableSourceEvents'},indent=2))
