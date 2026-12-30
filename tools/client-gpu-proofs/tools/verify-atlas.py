#!/usr/bin/env python3
"""Verify complete native atlas dump with exact decoded original resource PNGs."""
import collections,hashlib,io,json,sys,zipfile
from pathlib import Path
from PIL import Image
import argparse
arg=argparse.ArgumentParser();arg.add_argument('run',type=Path);arg.add_argument('--static-manifest',type=Path,required=True);arg.add_argument('--base-jar',type=Path,required=True);arg.add_argument('--mod-dir',type=Path,required=True);a=arg.parse_args();r=a.run.resolve()
records=[json.loads(line) for line in (r/'atlas.jsonl').read_text().splitlines()]
assert records[0]['type']=='open'
complete=json.loads((r/'complete.json').read_text())
assert records[-1]['type']=='end'
assert records[-1]['observed']==records[0]['spriteCount']==complete['observed']
rows=[x for x in records[1:-1] if x['type']=='sprite']
gaps=[x for x in records[1:-1] if x['type']=='gap']
assert len(rows)+len(gaps)==records[0]['spriteCount'] and len(gaps)==complete['gaps']
assert len({x['id'] for x in rows+gaps})==len(rows)+len(gaps)
registry=json.loads((r/'registry.json').read_text())
assert len(registry['blocks'])==records[0]['blockCount'] and len(registry['items'])==records[0]['itemCount']
static=json.loads(a.static_manifest.read_text());src=a.mod_dir.resolve()
jars={p.name:p for p in src.glob('*.jar')}
p=a.base_jar.resolve();jars[p.name]=p
zipcache={}
checked={}
by_namespace=collections.Counter(); result=collections.Counter(); divergent=[]; generated=[]; bad=[]; animated=[]
for x in rows:
    id=x['id'];sha=x['sheetSha256'];by_namespace[id.split(':')[0]]+=1
    try:
        if sha not in checked:
            raw=(r/'sprites'/f'{sha}.png').read_bytes()
            assert hashlib.sha256(raw).hexdigest()==sha
            with Image.open(io.BytesIO(raw)) as im:
                checked[sha]=(im.size,im.convert('RGBA').tobytes())
        dim,rgba=checked[sha]
        assert dim==(x['sheetWidth'],x['sheetHeight'])
        assert x['frameWidth']>0 and x['frameHeight']>0 and dim[0]%x['frameWidth']==0 and dim[1]%x['frameHeight']==0
        if 'animation' in x:
            animated.append(id)
            a=x['animation'];n=dim[0]//x['frameWidth']*(dim[1]//x['frameHeight'])
            assert a['defaultFrameTime']>=1
            assert all(0<=f['index']<n and (f['time']==-1 or f['time']>=1) for f in a['explicitFrames'])
        s=static.get(id)
        if not s:
            generated.append(id);result['not_present_as_original_png_id']+=1;continue
        z=zipcache.get(s['jar'])
        if z is None:z=zipcache[s['jar']]=zipfile.ZipFile(jars[s['jar']])
        raw=z.read(s['entry'])
        assert hashlib.sha256(raw).hexdigest()==s['sha256']
        with Image.open(io.BytesIO(raw)) as im:
            if im.size==dim and im.convert('RGBA').tobytes()==rgba:
                result['exact_static_decoded_rgba']+=1
            else:
                result['native_differs_from_static_png']+=1
                divergent.append(id)
    except Exception as exc:
        bad.append(dict(id=id,problem=str(exc) or type(exc).__name__))
for z in zipcache.values():z.close()
report=dict(native_stitched_sprites=records[0]['spriteCount'],captured=len(rows),native_gaps=gaps,unique_original_image_hashes=len(checked),registered_blocks=len(registry['blocks']),registered_block_states=sum(registry['blocks'].values()),registered_items=len(registry['items']),native_animation_metadata_count=len(animated),native_namespace_counts=dict(by_namespace),comparison=dict(result),static_absent_ids=generated,divergent_ids=divergent,verification_failures=bad,
    scope='Actual original native stitched block atlas, no world material behavioral/render coverage claim. Static-absent IDs may be generated or synthetic atlas entries; captured native images are authoritative for this atlas session.')
(r/'verified-coverage.json').write_text(json.dumps(report,indent=2,sort_keys=True)+'\n')
print(json.dumps({k:v for k,v in report.items() if isinstance(v,int) or k=='comparison'},indent=2)); print('failures',len(bad),'native gaps',len(gaps))
assert not bad and not gaps
