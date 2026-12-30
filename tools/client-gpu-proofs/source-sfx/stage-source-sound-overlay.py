#!/usr/bin/env python3
"""Stage source-only event aliases using already-authorized local original block SFX.
All ordinary vanilla sound IDs remain untouched. Existing pack is read-only."""
import hashlib,json,zipfile
from pathlib import Path
import argparse
arg=argparse.ArgumentParser();arg.add_argument('--graph',type=Path,required=True);arg.add_argument('--base-pack',type=Path,required=True);arg.add_argument('--output',type=Path,required=True)
a=arg.parse_args();w=a.output.resolve();w.mkdir(parents=True,exist_ok=True)
graph=json.loads(a.graph.read_text());active=a.base_pack.resolve();out=w/'source-audio-overlay';out.mkdir(exist_ok=True)
def source_alias(event):
    ns,p=event.split(':',1)
    return 'cim-audio:source_1211/'+ns+'/'+p
def local(name,ns):return name if ':' in name else ns+':'+name
encoded={}
for event,j in graph['events'].items():
    ns=event.split(':',1)[0];row=dict(j);sounds=[]
    for s in j.get('sounds',[]):
        e={'name':s} if isinstance(s,str) else dict(s)
        name=local(e['name'],ns);typ=e.get('type','sound')
        if typ=='event':
            assert name in graph['events'];e['name']=source_alias(name)
        elif typ=='sound':
            meta=graph['sourceFiles'][name]
            assert not any(x in name.lower() for x in ('music/','records/','record/','music_disc'))
            e['name']='cim-audio:source_files/'+meta['sha1']
        else:raise ValueError(typ)
        sounds.append(e)
    row['sounds']=sounds
    encoded[source_alias(event).split(':',1)[1]]=row
mapping={k:source_alias(k) for k in graph['aliasRoots']}
defs_path='assets/cim-audio/sounds.json';cat_path='assets/cimhud/native-sound-effects.json';map_path='assets/cimhud/native-source-sound-aliases.json'
with zipfile.ZipFile(active) as old:
    names=set(old.namelist());old_defs=json.loads(old.read(defs_path)) if defs_path in names else {}
    old_cat=json.loads(old.read(cat_path)) if cat_path in names else []
    assert not(set(old_defs)&set(encoded)), 'existing sound key collision'
    assert map_path not in names
defs={**old_defs,**encoded}; catalog=sorted(set(old_cat)|set(mapping.values())|{source_alias(k) for k in graph['events']})
updates={defs_path:json.dumps(defs,separators=(',',':'),sort_keys=True).encode(),
         cat_path:json.dumps(catalog,separators=(',',':')).encode(),
         map_path:json.dumps(dict(schema='cim-native-source-sound-alias-v1',sourceVersion='1.21.1',rootEvents=mapping,sourceFileSha1s={k:v['sha1'] for k,v in graph['sourceFiles'].items()}),separators=(',',':'),sort_keys=True).encode()}
for meta in graph['sourceFiles'].values():
    h=meta['sha1'];name='assets/cim-audio/sounds/source_files/'+h+'.ogg'
    b=Path(meta['path']).read_bytes()
    assert hashlib.sha1(b).hexdigest()==h and len(b)==meta['bytes'] and b[:4]==b'OggS'
    assert name not in names
    updates[name]=b
# BOP source subtitle only, scoped sound definition keeps original subtitle key.
lang_path='assets/cim-audio/lang/en_us.json'
with zipfile.ZipFile(active) as old:
    lang=json.loads(old.read(lang_path)) if lang_path in names else {}
    key='subtitles.block.biomesoplenty.pus_bubble.pop'
    if key not in lang:lang[key]='Pus Bubble pops'
updates[lang_path]=json.dumps(lang,separators=(',',':'),sort_keys=True).encode()
# Overlay is composable with future tag49/50 pack rather than mutate active pack.
for n,b in updates.items():
    p=out/n;p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(b)
candidate=w/'source-audio-additive-v54-candidate.zip'
with zipfile.ZipFile(active) as old,zipfile.ZipFile(candidate,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=5) as z:
    for info in old.infolist():
        if info.filename in updates:continue
        z.writestr(info,old.read(info.filename))
    for n,b in sorted(updates.items()):z.writestr(n,b)
with zipfile.ZipFile(active) as old,zipfile.ZipFile(candidate) as z:
    assert z.testzip() is None
    for n in old.namelist():
        if n not in updates:assert old.read(n)==z.read(n)
    for n,b in updates.items():assert z.read(n)==b
    new_defs=json.loads(z.read(defs_path))
    assert all(new_defs[k]==v for k,v in old_defs.items())
    assert set(old_cat)<=set(json.loads(z.read(cat_path)))
    for k,j in encoded.items():
        for e in j['sounds']:
            if e.get('type','sound')=='event':assert e['name'].split(':',1)[1] in encoded
            else:
                h=e['name'].split('/')[-1];b=z.read('assets/cim-audio/sounds/source_files/'+h+'.ogg');assert hashlib.sha1(b).hexdigest()==h
report=dict(originalPackSha1=hashlib.sha1(active.read_bytes()).hexdigest(),candidateSha1=hashlib.sha1(candidate.read_bytes()).hexdigest(),candidateBytes=candidate.stat().st_size,sourceOnlyEventAliases=len(mapping),exactLocalSfxFiles=len({v['sha1'] for v in graph['sourceFiles'].values()}),additiveEntries=len(updates),priorSoundDefinitionsPreserved=len(old_defs),ordinaryMinecraftSoundDefinitionsUnchanged=True,scope='Private staged resource candidate; original local 1.21.1 block SFX exact byte aliases, no music and no global vanilla override. Actual server receipt mapping and native client sound playback validation required. Not deployed.')
(w/'source-audio-overlay-proof.json').write_text(json.dumps(report,indent=2,sort_keys=True)+'\n')
print(json.dumps(report,indent=2))
