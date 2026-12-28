#!/usr/bin/env python3
"""Extend certified native crack materials to source geometry with exact UV projection.

Only opaque static 16px faces whose original UVs exactly equal the native
block-coordinate projection are admitted. A renderer with custom geometry,
rotations, tint, animation or differing UVs is explicitly withheld.
"""
import argparse, collections, hashlib, importlib.util, io, json
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED
from PIL import Image

spec=importlib.util.spec_from_file_location("cim_native_crack",Path(__file__).with_name("native-crack-pack.py"))
c=importlib.util.module_from_spec(spec);spec.loader.exec_module(c)

def face_uv(direction,a,b):
    x,y,z=a;X,Y,Z=b
    return {"down":[x,16-Z,X,16-z],"up":[x,z,X,Z],
            "north":[16-X,16-Y,16-x,16-y],"south":[x,16-Y,X,16-y],
            "west":[z,16-Y,Z,16-y],"east":[16-Z,16-Y,16-z,16-y]}[direction]

def source_elements(z,model):
    chain=[];seen=set()
    while model:
        if model in seen:raise c.Gap("model cycles")
        seen.add(model);d=c.js(z,c.resource(model,"models",".json"));chain.append(d)
        model=d.get("parent")
        if model and ":" not in model:model="minecraft:"+model
    tex={}
    for d in reversed(chain):tex.update(d.get("textures",{}))
    elements=next((x["elements"] for x in chain if "elements" in x),[])
    if not elements or len(elements)>128:raise c.Gap("invalid or excessive elements")
    if len(elements)==1 and elements[0].get("from")==[0,0,0] and elements[0].get("to")==[16,16,16]:
        raise c.Gap("full cube handled separately")
    resolved=[]
    for e in elements:
        a,b=e["from"],e["to"]
        if "rotation" in e or not e.get("shade",True) or e.get("light_emission",0)!=0 or not all(0<=i<j<=16 for i,j in zip(a,b)):
            raise c.Gap("non-axis-aligned or nonlocal original geometry")
        fs={}
        for d,f in e.get("faces",{}).items():
            uv=face_uv(d,a,b)
            if f.get("uv",uv)!=uv or f.get("rotation",0)!=0 or f.get("tintindex",-1)!=-1:
                raise c.Gap("face UV not equal to source crumbling projection")
            t=f["texture"];visited=set()
            while t.startswith("#"):
                if t in visited or t[1:] not in tex:raise c.Gap("unresolved original texture")
                visited.add(t);t=tex[t[1:]]
            if ":" not in t:t="minecraft:"+t
            file=c.resource(t,"textures",".png")
            if file+".mcmeta" in z.namelist():raise c.Gap("animated source face")
            raw=z.read(file);img=Image.open(io.BytesIO(raw)).convert("RGBA")
            if img.size!=(16,16) or img.getchannel("A").getextrema()!=(255,255):raise c.Gap("nonopaque or non-16px material")
            fs[d]=(uv,raw)
        if not fs:raise c.Gap("no faces")
        resolved.append(fs)
    return elements,resolved

def build(base,source,looks,out):
    with ZipFile(base) as z,ZipFile(source) as src:
        existing=json.loads(z.read("assets/cimhud/native-crack.json"))
        manifest=existing["items"].copy()
        masks=[]
        for i in range(10):
            im=Image.open(io.BytesIO(src.read(f"assets/minecraft/textures/block/destroy_stage_{i}.png"))).convert("RGBA")
            if im.size!=(16,16) or any(a>=26 and (r!=g or r!=b or r not in (61,155)) for r,g,b,a in im.get_flattened_data()):raise ValueError("unexpected source mask")
            masks.append(im)
        candidates={}
        for line in looks.read_text().splitlines():
            if line.startswith("#") or not line:continue
            block,state,weight,item,rx,ry=line.split("\t")
            if rx=="0" and ry=="0" and item not in manifest:candidates[item]=block
        generated={};textures={};added={};reasons=collections.Counter()
        for item,block in sorted(candidates.items()):
            try:
                definition=c.js(z,c.resource(item,"items",".json"))["model"]
                if definition.get("type")!="minecraft:model" or definition.get("tints"):raise c.Gap("complex item")
                model=definition["model"];elements,faces=source_elements(z,model)
            except (c.Gap,KeyError,ValueError,TypeError) as e:
                reasons[str(e)]+=1;continue
            model_hash=hashlib.sha256(model.encode()).hexdigest()[:20]
            prefix=f"cim-mining:crack/{model_hash}/s"
            added[item]=prefix
            if model_hash in generated:continue
            mesh=json.loads(json.dumps(elements));bindings={}
            for i,res in enumerate(faces):
                for direction,(uv,raw) in res.items():
                    mirror=direction in ("west","east")
                    key=f"{hashlib.sha256(raw).hexdigest()[:20]}_{int(mirror)}"
                    name=f"cim_{i}_{direction}";bindings[name]=f"cim-mining:block/crack/{key}"
                    path=f"assets/cim-mining/textures/block/crack/{key}.png"
                    if path not in z.namelist() and key not in textures:
                        textures[key]=c.png(c.packed(Image.open(io.BytesIO(raw)).convert("RGBA"),masks,mirror))
                    u,v,U,V=uv
                    mesh[i]["faces"][direction].update(texture="#"+name,uv=[1+u/16,v,1+U/16,V],tintindex=0)
            generated[model_hash]={"parent":model,"textures":bindings,"elements":mesh}
        if not added:raise ValueError("no partial faces eligible")
        manifest.update(added)
        dump=lambda x:json.dumps(x,separators=(",",":"))
        with ZipFile(out,"w",ZIP_DEFLATED) as w:
            for info in z.infolist():
                if info.filename=="assets/cimhud/native-crack.json":continue
                w.writestr(info,z.read(info))
            for key,raw in textures.items():w.writestr(f"assets/cim-mining/textures/block/crack/{key}.png",raw)
            for key,mesh in generated.items():
                path=f"crack/{key}/mesh"
                w.writestr(f"assets/cim-mining/models/{path}.json",dump(mesh))
                for i in range(10):
                    name=f"crack/{key}/s{i}"
                    w.writestr(f"assets/cim-mining/items/{name}.json",dump({"model":{"type":"minecraft:model","model":"cim-mining:"+path,"tints":[{"type":"minecraft:constant","value":c.tintint(i)}]}}))
            w.writestr("assets/cimhud/native-crack.json",dump({"version":1,"items":manifest}))
        return {"old_variants":len(existing["items"]),"new_variants":len(added),"unique_meshes":len(generated),"new_materials":len(textures),"withheld":dict(reasons),"eligible_examples":[(item,candidates[item]) for item in added if "slab" in candidates[item]][:12],"native_verified":False}
if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    for n in ("base","source","looks","output"):p.add_argument(n,type=Path)
    a=p.parse_args()
    if a.base.resolve()==a.output.resolve():raise ValueError("separate output required")
    print(json.dumps(build(a.base,a.source,a.looks,a.output),indent=2))
