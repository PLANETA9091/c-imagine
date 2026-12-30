#!/usr/bin/env python3
"""Build a pinned private native static block model atlas from local source proof.
No textures or game files included; only local input assets are read.
Requires Python 3.9+ and Pillow. Existing output archive is never overwritten.
"""
import argparse, hashlib, io, json, zipfile
from pathlib import Path
from PIL import Image

BASE_SHA1 = "1fe79f8df459f89c504356651d0580b125cc275e"
PRIOR_NOTE_SHA1 = "a1dedd039c90929b01b2670f9fb1ada7ee452c24"
SOURCE_SHA256 = "b2f44a2c4382452c00409a292d9a4b28e1fb4c36f5de66fd6389e9a0b89fb6db"
PACK_SHA1 = "a24a56b8c23c27e53bcc56dba718d9fa2e11afdc"
NOTE_PATH = "assets/minecraft/blockstates/note_block.json"
STOCK_MODEL = {"model":"minecraft:block/note_block"}

def digest(p, kind):
    return hashlib.new(kind, p.read_bytes()).hexdigest()

def build(base, prior, source_file, output):
    if digest(base,"sha1") != BASE_SHA1 or digest(prior,"sha1") != PRIOR_NOTE_SHA1 or digest(source_file,"sha256") != SOURCE_SHA256:
        raise ValueError("unverified local input versions")
    candidates = json.loads(source_file.read_text())
    rows=[]
    with zipfile.ZipFile(base) as z:
        names=set(z.namelist())
        for row in candidates:
            state=row["canonical"];mod,block=state.split(":",1)
            if mod=="minecraft" or "[" in block or not row["simpleOpaqueUnlitBakedCandidate"]:continue
            shape=row["sourceStaticShape"]
            if not shape["fullCollision"] or shape["blockEntity"] or shape["hasFluid"] or shape["hasOffsetFunction"] or shape["lightEmission"]!=0 or shape["lightBlock"]!=15:continue
            path=f"assets/cim-native-placed/models/{mod}/block/{block}.json"
            if path not in names:continue
            model=json.loads(z.read(path))
            if model.get("parent")!="cim-native-placed:minecraft/block/cube_all" or model.get("elements") or set(model.get("textures",{}))!={"all"}:continue
            tex=model["textures"]["all"];prefix="cim-native-placed:"
            if not tex.startswith(prefix):continue
            path_tex="assets/cim-native-placed/textures/"+tex[len(prefix):]+".png"
            if path_tex not in names or path_tex+".mcmeta" in names:continue
            if Image.open(io.BytesIO(z.read(path_tex))).convert("RGBA").getchannel("A").getextrema()!=(255,255):continue
            rows.append((state,path,row["wireId"]))
    if len(rows)!=79 or len({r[0] for r in rows})!=79:raise ValueError("exact opaque source census differs")
    with zipfile.ZipFile(prior) as z:
        old=json.loads(z.read(NOTE_PATH))["variants"]
        instruments=sorted({n.split(",")[0].split("=")[1] for n in old})
    if len(instruments)!=27:raise ValueError("target note registry")
    mapping={"create:cut_calcite_bricks":("harp",0),"create:cut_andesite_bricks":("bass",0)}
    slots=[(i,n) for i in ("harp","bass","basedrum","snare") for n in range(25) if (i,n) not in mapping.values()]
    for state,_,_ in rows:
        if state not in mapping:mapping[state]=slots.pop(0)
    if len(set(mapping.values()))!=79:raise ValueError("carrier state collision")
    variants={f"instrument={i},note={n},powered={p}":STOCK_MODEL for i in instruments for n in range(25) for p in ("false","true")}
    models={}
    for state,path,wire in rows:
        i,n=mapping[state];ref="cim-native-placed:"+path.removeprefix("assets/cim-native-placed/models/")[:-5]
        variants[f"instrument={i},note={n},powered=true"]={"model":ref}
        models[state]={"instrument":i,"note":n,"model":ref,"wire":wire}
    if len(variants)!=1350 or sum(v!=STOCK_MODEL for v in variants.values())!=79:raise ValueError("invalid carrier partition")
    output.mkdir()
    pack=output/"pack.zip"
    with zipfile.ZipFile(base) as z,zipfile.ZipFile(pack,"w") as out:
        for i in z.infolist():out.writestr(i,z.read(i.filename))
        info=zipfile.ZipInfo(NOTE_PATH,date_time=(2026,12,30,18,34,58))
        info.compress_type=zipfile.ZIP_DEFLATED;info.create_system=3;info.external_attr=25165824
        out.writestr(info,json.dumps({"variants":variants},separators=(",",":")))
    if digest(pack,"sha1")!=PACK_SHA1:raise ValueError("generated pack byte SHA mismatch")
    with zipfile.ZipFile(base) as z,zipfile.ZipFile(pack) as o:
        if set(o.namelist())-set(z.namelist())!={NOTE_PATH} or any(z.read(n)!=o.read(n) for n in z.namelist()):raise ValueError("unrelated resource entry changed")
    (output/"catalog.json").write_text(json.dumps({"baseSha1":BASE_SHA1,"packSha1":PACK_SHA1,"count":79,"models":models},indent=2))
    print("verified exact private native cube pack:",PACK_SHA1)

if __name__=="__main__":
    p=argparse.ArgumentParser();p.add_argument("base",type=Path);p.add_argument("prior_note",type=Path);p.add_argument("source_proof",type=Path);p.add_argument("output",type=Path)
    a=p.parse_args();build(a.base,a.prior_note,a.source_proof,a.output)
