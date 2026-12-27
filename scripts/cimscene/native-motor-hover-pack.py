#!/usr/bin/env python3
"""Source asset extraction, not a screenshot replay: native ValueBox icon."""
import argparse,hashlib,io,json,zipfile
from pathlib import Path
from PIL import Image

def build(source,base,out):
    with zipfile.ZipFile(source) as z:
        native=z.read('assets/create/textures/gui/icons.png')
    atlas=Image.open(io.BytesIO(native)).convert('RGBA')
    if atlas.size!=(256,256):raise ValueError('unexpected Create icon atlas')
    # Actual AllIcons static newRow()/next() sequence: VALUE_BOX_HOVER_6PX at (2,8); ScrollValueRenderer invokes wideOutline().
    # AllIcons.render uses a 16x16 icon from its original atlas, never a screen capture.
    sprite=atlas.crop((32,128,48,144));b=io.BytesIO();sprite.save(b,format='PNG')
    base_name='c-imagine:item/native_motor_hover'
    added={'assets/c-imagine/textures/item/native_motor_hover.png':b.getvalue(),
           'assets/c-imagine/models/native_motor_hover.json':json.dumps({'ambientocclusion':False,'gui_light':'front',
            'textures':{'s':base_name,'particle':base_name},'elements':[{'from':[0,0,8],'to':[16,16,8],'shade':False,
             'faces':{f:{'uv':[0,0,16,16],'texture':'#s'} for f in ('south','north')}}]},separators=(',',':')).encode(),
           'assets/c-imagine/items/native_motor_hover.json':json.dumps({'model':{'type':'minecraft:model','model':'c-imagine:native_motor_hover'}},separators=(',',':')).encode()}
    out.mkdir(parents=True,exist_ok=False)
    with zipfile.ZipFile(base) as old,zipfile.ZipFile(out/'pack.zip','w',zipfile.ZIP_DEFLATED) as new:
        if set(added)&set(old.namelist()):raise ValueError('resource collision')
        for n in old.namelist():new.writestr(n,old.read(n))
        for n,v in added.items():new.writestr(n,v)
    with zipfile.ZipFile(base) as old,zipfile.ZipFile(out/'pack.zip') as new:
        if any(old.read(n)!=new.read(n) for n in old.namelist()):raise ValueError('base resource changed')
    h=hashlib.sha1((out/'pack.zip').read_bytes()).hexdigest();(out/'pack.sha1').write_text(h+'\n')
    (out/'native-hover-pack-receipt.json').write_text(json.dumps({'source_atlas_sha256':hashlib.sha256(native).hexdigest(),
      'native_icon':'VALUE_BOX_HOVER_6PX','atlas_rect':[32,128,16,16],'resources':len(added),'sha1':h},indent=2)+'\n')
    print(h,len(added))
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--source',type=Path,required=True);p.add_argument('--base',type=Path,required=True);p.add_argument('--out',type=Path,required=True);a=p.parse_args();build(a.source,a.base,a.out)
