#!/usr/bin/env python3
"""Stage observed source block geometry for an isolated render candidate.

The bucket identity is the actual source SHA, not a cropped screenshot.
Keep cull and layer, seed, context and shape provenance. Unknown tint, fluid,
BE playback, and absent source cull-visibility receipts cannot be promoted
to an exact placement look. This tool deliberately emits no serving ledger.
"""
import argparse,base64,collections,hashlib,json,math,re,shutil
from pathlib import Path

HASH=re.compile(r"[0-9a-f]{64}")
SHORTHASH=re.compile(r"~[0-9a-f]{16}")
LAYERS={"solid","cutout","translucent"}
CULL={"unculled","down","up","north","south","west","east"}

def verify_sprite(ref, aliases, textures):
    target=aliases.get(ref,ref)
    if not SHORTHASH.fullmatch(target):
        raise ValueError(f"unverified source sprite: {ref}")
    png=textures/(target[1:]+".png")
    data=png.read_bytes()
    if not data.startswith(b"\x89PNG\r\n\x1a\n"):raise ValueError("invalid native sprite PNG")
    meta=png.with_suffix(".png.mcmeta")
    raw=meta.read_text() if meta.exists() else "{}"
    actual=hashlib.sha1((base64.b64encode(data).decode()+raw).encode()).hexdigest()[:16]
    if actual!=target[1:]:raise ValueError(f"source sprite content hash mismatch: {target}")
    return target

def stage(receipt,meshes,output,manifest):
    output.mkdir(parents=True,exist_ok=True)
    aliases={}
    for line in (meshes/"sprite-aliases.tsv").read_text().splitlines():
        k,v=line.split("\t")
        if k in aliases and aliases[k]!=v:raise ValueError("ambiguous native sprite aliases")
        aliases[k]=v
    known={};sprites={};observations=[];gaps=collections.Counter();states=collections.defaultdict(set)
    for line in receipt.read_text().splitlines():
        row=json.loads(line)
        if row.get("type")!="cell":continue
        pos,state,neighbors=row["pos"],row["state"],row["neighbors"]
        if len(pos)!=3 or len(neighbors)!=27 or neighbors[13]!=state:
            raise ValueError("invalid center or context receipt")
        if row.get("gap"):gaps["source_exception"]+=1;continue
        blockers=[]
        if row.get("fluid"):blockers.append("fluid_pass_unmeasured")
        if row.get("blockEntity"):blockers.append("block_entity_pass_unmeasured")
        if row.get("renderShape")!="MODEL":blockers.append("nonstatic_render_shape")
        if "dimension" not in row:blockers.append("source_dimension_unrecorded")
        buckets=[]
        for bucket in row["buckets"]:
            h,layer,cull,n=bucket["mesh"],bucket["layer"],bucket["cull"],bucket["faces"]
            if not HASH.fullmatch(h) or layer not in LAYERS or cull not in CULL or n<=0:
                raise ValueError("invalid native bucket identity")
            data=(meshes/(h+".tsv")).read_bytes()
            if hashlib.sha256(data).hexdigest()!=h or len(data.splitlines())!=n:
                raise ValueError("native face/hash mismatch")
            if h not in known:
                for l in data.decode().splitlines():
                    f=l.split("\t")
                    if len(f)!=40 or f[1] not in ("0","1") or f[-1]!=layer:
                        raise ValueError(f"unexpected native face record: {h}")
                    if not all(math.isfinite(float(x)) for x in f[3:-1]):
                        raise ValueError("nonfinite original vertices/color")
                    sprites[f[0]]=verify_sprite(f[0],aliases,meshes/"textures")
                known[h]={"faces":n,"layer":layer}
                dest=output/(h+".tsv")
                if dest.exists() and dest.read_bytes()!=data:raise ValueError("geometry output collision")
                dest.write_bytes(data)
            if bucket.get("tinted"):blockers.append("source_tint_dynamic")
            if "visibleInObservedWorld" not in bucket:blockers.append("source_cull_visibility_unrecorded")
            if "nativeLayer" not in bucket:blockers.append("source_native_layer_unrecorded")
            buckets.append(bucket)
        if not buckets:blockers.append("empty_static_geometry")
        blockers=sorted(set(blockers));gaps.update(blockers)
        signature=tuple((b["layer"],b["cull"],b["mesh"])for b in buckets)
        states[state].add(signature)
        observations.append({"state":state,"pos":pos,"dimension":row.get("dimension"),"sourceSeed":row["seed"],
           "neighbors":neighbors,"recordedContextRadius":row.get("contextRadius"),"selection":row["selection"],"collision":row["collision"],
           "buckets":buckets,"gaps":blockers,"completePlacementLook":False,
           "traceMatchesDirect":row.get("traceMatchesDirect"),"traceGap":row.get("traceGap"),
           "worldReadTrace":row.get("worldReadTrace"),"sourceModelClass":row.get("sourceModelClass"),
           "alternativeSeedTrials":row.get("alternativeSeedTrials"),"allSeedsProven":False})
    if not observations:raise ValueError("no actual native observations")
    shutil.copytree(meshes/"textures",output/"textures",dirs_exist_ok=True)
    (output/"sprite-aliases.tsv").write_text("".join(k+"\t"+v+"\n" for k,v in sorted(sprites.items())))
    result={"actualObservations":len(observations),"actualStates":len(states),"uniqueBuckets":len(known),
      "uniqueNativeFaces":sum(b["faces"] for b in known.values()),"sourceSprites":len(sprites),
      "sameStateDistinctGeometry":{k:len(v)for k,v in states.items()if len(v)>1},
      "gapCounts":dict(gaps),"targetRenderMeasured":False,"placementMeasured":False,"observations":observations}
    manifest.write_text(json.dumps(result,indent=2)+"\n")
    print({k:v for k,v in result.items() if k!="observations"})

if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("receipt",type=Path);p.add_argument("meshes",type=Path);p.add_argument("out",type=Path);p.add_argument("manifest",type=Path);a=p.parse_args()
    stage(a.receipt,a.meshes,a.out,a.manifest)
