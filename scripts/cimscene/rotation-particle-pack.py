#!/usr/bin/env python3
"""Opt-in source-sprite billboard model pack; no screenshot pixels or global shader change."""
import argparse, hashlib, io, json, zipfile
from pathlib import Path
from PIL import Image

def build(source,base,out):
    added={};entries=[]
    def obj(name,value):added[name]=json.dumps(value,separators=(',',':')).encode()
    sprites={}
    with zipfile.ZipFile(source) as src:
        for sprite in range(8):
            path=f'assets/minecraft/textures/particle/glitter_{sprite}.png'
            data=src.read(path);sprites[path]=hashlib.sha256(data).hexdigest()
            image=Image.open(io.BytesIO(data)).convert('RGBA')
            if image.size!=(8,8):raise ValueError('unexpected actual source glitter shape')
            for alpha in range(110,256):
                key=f'p{sprite}_{alpha}'
                tex=f'c-imagine:item/rotation_indicator/{key}'
                frame=image.copy();frame.putalpha(frame.getchannel('A').point(lambda a:(a*alpha+127)//255))
                stream=io.BytesIO();frame.save(stream,format='PNG');added[f'assets/c-imagine/textures/item/rotation_indicator/{key}.png']=stream.getvalue()
                model=f'c-imagine:rotation_indicator/{key}'
                # One double-sided physical plane, centered at model origin, billboarded by the entity.
                # RGB tint follows the actual native particle per tick. No quad shade.
                obj(f'assets/c-imagine/models/rotation_indicator/{key}.json',
                    {'ambientocclusion':False,'gui_light':'front','textures':{'s':tex,'particle':tex},
                     'elements':[{'from':[0,0,8],'to':[16,16,8],'shade':False,
                     'faces':{face:{'uv':[0,0,16,16],'texture':'#s','tintindex':0} for face in ('south','north')}}]})
                entries.append({'threshold':sprite*256+alpha,'model':{'type':'minecraft:model','model':model,
                     'tints':[{'type':'minecraft:custom_model_data','index':0,'default':16777215}]}})
    obj('assets/c-imagine/items/rotation_indicator.json',{'model':{'type':'minecraft:range_dispatch','property':'minecraft:custom_model_data',
         'entries':entries,'fallback':{'type':'minecraft:empty'}}})
    # Explicit, isolated equipment marker, not a production goggles model.
    obj('assets/c-imagine/items/rotation_goggles_marker.json',{'model':{'type':'minecraft:empty'}})
    out.mkdir(parents=True,exist_ok=False)
    with zipfile.ZipFile(base) as old,zipfile.ZipFile(out/'pack.zip','w',zipfile.ZIP_DEFLATED) as new:
        if set(added)&set(old.namelist()):raise ValueError('particle overlay collision')
        for n in old.namelist():new.writestr(n,old.read(n))
        for n,v in added.items():new.writestr(n,v)
    with zipfile.ZipFile(base) as a,zipfile.ZipFile(out/'pack.zip') as b:
        if any(a.read(n)!=b.read(n) for n in a.namelist()):raise ValueError('base resources changed')
    sha=hashlib.sha1((out/'pack.zip').read_bytes()).hexdigest();(out/'pack.sha1').write_text(sha+'\n')
    (out/'particle-pack-receipt.json').write_text(json.dumps({'source_sprites':sprites,'new_resources':len(added),'sha1':sha,
       'scope':'source sprite alpha variants + billboard geometry; client alpha and tint acceptance pending'},indent=2)+'\n')
    print(sha,len(added))
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--source',required=True,type=Path);p.add_argument('--base',required=True,type=Path);p.add_argument('--out',required=True,type=Path);a=p.parse_args();build(a.source,a.base,a.out)
