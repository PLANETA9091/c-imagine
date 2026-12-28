#!/usr/bin/env python3
"""Build a native item-particle sprite transport from verified source atlas pages.
Source RGB 0.6 modulation is folded into the resource, because ITEM has no
per-particle color property. Context-sensitive tint and animation are withheld."""
import argparse
import hashlib
import io
import json
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED
from PIL import Image

def build(source, base, out):
    rows = [json.loads(line) for line in source.read_text().splitlines() if line.strip()]
    if rows[0]['type'] != 'open' or rows[-1]['type'] != 'end' or rows[0]['states'] != len(rows)-2 or rows[-1]['states'] != len(rows)-2:
        raise ValueError('incomplete source census')
    states, pages, withheld, seen = {}, {}, {}, set()
    for row in rows[1:-1]:
        state = row['state']
        if state in seen: raise ValueError('duplicate state')
        seen.add(state)
        if 'gap' in row or not row.get('spawns'):
            withheld[state] = row.get('gap','nonspawning')
            continue
        if row.get('hasTintHandler') is not False:
            withheld[state] = 'contextual or unverified tint'
            continue
        if row.get('uniqueAnimationFrames') != 1:
            withheld[state] = 'animated or unverified sprite'
            continue
        sprite = row['sprite']
        w,h,digest = sprite['width'],sprite['height'],sprite['sha256']
        raw=(source.parent/'native-item-sprites'/f'{digest}.rgba').read_bytes()
        if len(raw)!=w*h*4 or hashlib.sha256(raw).hexdigest()!=digest:
            raise ValueError('source texture identity mismatch')
        if not (1<=w<=512 and 1<=h<=512) or sprite['encoding']!='GL_RGBA_UNSIGNED_BYTE':
            raise ValueError('invalid native sprite')
        # Preserve its original dimensions and alpha; source TerrainParticle
        # applies neutral .6 in the shader. This is a material transform, not
        # framebuffer capture or a made-up replacement texture.
        key=f'{digest}_{w}x{h}'
        if key not in pages:
            rgba=bytearray(raw)
            for i in range(len(rgba)):
                if i%4!=3: rgba[i]=round(rgba[i]*.6)
            stream=io.BytesIO();Image.frombytes('RGBA',(w,h),bytes(rgba)).save(stream,format='PNG')
            pages[key]=stream.getvalue()
        states[state]=f'cim-debris:{key}'
    with ZipFile(base) as old,ZipFile(out,'w',ZIP_DEFLATED) as new:
        for record in old.infolist():
            if record.filename.startswith('assets/cim-debris/') or record.filename=='assets/cimhud/native-debris.json':
                raise ValueError('base already contains debris lane')
            new.writestr(record,old.read(record))
        def put(name,obj): new.writestr(name,json.dumps(obj,separators=(',',':')))
        for key,png in pages.items():
            new.writestr(f'assets/cim-debris/textures/block/{key}.png',png)
            put(f'assets/cim-debris/models/item/{key}.json',{'parent':'minecraft:block/cube_all','textures':{'all':f'cim-debris:block/{key}','particle':f'cim-debris:block/{key}'}})
            put(f'assets/cim-debris/items/{key}.json',{'model':{'type':'minecraft:model','model':f'cim-debris:item/{key}'}})
        put('assets/cimhud/native-debris.json',{'version':1,'states':states})
    return {'native_source_states':len(seen),'eligible_states':len(states),'unique_transformed_sprites':len(pages),'withheld_states':len(withheld),'withheld_reasons':dict(__import__('collections').Counter(withheld.values())),'target_visual_parity':False,'target_velocity':'source distribution + stock ITEM provider residual jitter','pack_sha1':hashlib.sha1(out.read_bytes()).hexdigest()}

if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('source',type=Path);p.add_argument('base',type=Path);p.add_argument('out',type=Path)
    a=p.parse_args()
    print(json.dumps(build(a.source,a.base,a.out),indent=2))
