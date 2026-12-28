#!/usr/bin/env python3
"""Independent byte/UV/geometry checks for the original source mining lane."""
import argparse,hashlib,io,json,re,subprocess,tempfile
from pathlib import Path
from zipfile import ZipFile
from PIL import Image,ImageOps

def verify(old,new,source,target):
    with ZipFile(old) as a,ZipFile(new) as b,ZipFile(source) as s,ZipFile(target) as t:
        assert all(a.read(n)==b.read(n) for n in a.namelist()),'original entry changed'
        originals={}
        for n in a.namelist():
            if n.startswith('assets/cim-native-placed/textures/') and n.endswith('.png'):
                data=a.read(n);originals[hashlib.sha256(data).hexdigest()[:20]]=data
        masks=[Image.open(io.BytesIO(s.read(f'assets/minecraft/textures/block/destroy_stage_{i}.png'))).convert('RGBA') for i in range(10)]
        material_count=0;cells=0
        for n in b.namelist():
            if not n.startswith('assets/cim-mining/textures/block/crack/'):continue
            key,mirror=Path(n).stem.rsplit('_',1)
            raw=originals[key];base=Image.open(io.BytesIO(raw)).convert('RGBA')
            packed=Image.open(io.BytesIO(b.read(n))).convert('RGBA')
            assert packed.size==(256,16)
            assert packed.crop((16,0,32,16)).tobytes()==base.tobytes()
            for stage,m in enumerate(masks):
                if mirror=='1':m=ImageOps.mirror(m)
                want=bytes(c for r,g,b_,alpha in m.get_flattened_data() for c in (r if alpha>=26 else 0,19,241,255))
                assert packed.crop((48+16*stage,0,64+16*stage,16)).tobytes()==want
                cells+=256
            material_count+=1
        catalog=json.loads(b.read('assets/cimhud/native-crack.json'))['items']
        meshes=set()
        for item,prefix in catalog.items():
            n=prefix.split(':',1)[1]
            for stage in range(10):
                d=json.loads(b.read(f'assets/cim-mining/items/{n}{stage}.json'))['model']
                assert d['tints']==[{'type':'minecraft:constant','value':(0xff000000|13<<16|(97+stage)<<8|211)-2**32}]
                mesh=d['model'].split(':',1)[1];meshes.add(mesh)
                model=json.loads(b.read(f'assets/cim-mining/models/{mesh}.json'))
                assert model['elements'][0]['from']==[0,0,0] and model['elements'][0]['to']==[16,16,16]
                for face in model['elements'][0]['faces'].values():assert face['uv']==[1,0,2,16] and face['tintindex']==0
        # Exact byte signature disjoint from all existing pack and vanilla
        # art assets. This is stronger than an observed shader screenshot alone.
        scanned=0
        for z in (a,t):
            for n in z.namelist():
                if '/textures/' not in n or not n.endswith('.png'):continue
                try:data=Image.open(io.BytesIO(z.read(n))).convert('RGBA').tobytes()
                except Exception:continue
                scanned+=1
                assert not any(bytes((v,19,241,255)) in data for v in (0,61,155)),('signature conflict',n)
        return {'old_entries_exact':len(a.namelist()),'decoded_shader_materials':material_count,'source_decal_texels_exact':cells,'model_variants':len(catalog)*10,'unique_original_cube_meshes':len(meshes),'existing_textures_signature_disjoint':scanned}

if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    for n in ('old','new','source','target'):p.add_argument(n,type=Path)
    a=p.parse_args();print(json.dumps(verify(a.old,a.new,a.source,a.target),indent=2))
