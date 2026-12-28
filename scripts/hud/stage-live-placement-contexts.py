#!/usr/bin/env python3
"""Build original source-visible meshes for already observed world contexts.

This does not declare a general state lookup or produce a serving ledger.
Original native cull visibility decides which exact face buckets participate.
Keep exact observed position/seed/dimension, full neighborhood, and direct
world-read dependency signature (including opaque handles) for later proof.
"""
import argparse,collections,hashlib,json,re,shutil
from pathlib import Path
HASH=re.compile(r"[0-9a-f]{64}")

def stage(proof,buckets,out,manifest):
    source=json.loads(proof.read_text())
    out.mkdir(parents=True,exist_ok=True)
    records={};unique={};dependency_variants=collections.defaultdict(set)
    family_offsets=collections.defaultdict(set);gaps=collections.Counter()
    total_visible=total_hidden=0
    for row in source["observations"]:
        if row.get("traceMatchesDirect") is not True:raise ValueError("unverified direct/trace twin")
        if not row.get("dimension") or len(row["neighbors"])!=27:raise ValueError("missing exact source context")
        trace=row["worldReadTrace"]
        if not trace or trace["truncated"]:raise ValueError("truncated source dependency trace")
        state=row["state"];family=state.split("[",1)[0];reads={}
        for call in trace["calls"]:
            if call["method"]!="getBlockState":continue
            if len(call["offsets"])!=1 or "state" not in call:raise ValueError("unresolved direct block read")
            x,y,z=offset=tuple(call["offsets"][0])
            if not all(-1<=v<=1 for v in offset):
                raise ValueError(f"source read exceeds recorded context: {offset}")
            # Native source observer orders dy, dz then dx.
            neighbor=row["neighbors"][(y+1)*9+(z+1)*3+x+1]
            if neighbor!=call["state"]:raise ValueError("world changed or trace disagrees with source snapshot")
            reads[offset]=neighbor;family_offsets[family].add(offset)
        dep=tuple(sorted(reads.items()))
        chosen=[];hidden=[];layers=set();count=0
        for b in row["buckets"]:
            h=b["mesh"]
            if not HASH.fullmatch(h) or "visibleInObservedWorld" not in b or "nativeLayer" not in b:
                raise ValueError("unverified source bucket metadata")
            if b["visibleInObservedWorld"]:
                data=(buckets/(h+".tsv")).read_bytes()
                if hashlib.sha256(data).hexdigest()!=h or len(data.splitlines())!=b["faces"]:
                    raise ValueError("native bucket hash/count disagreement")
                chosen.append((h,data));count+=b["faces"];layers.add(b["nativeLayer"])
            else:hidden.append(h);total_hidden+=b["faces"]
        total_visible+=count
        if len(layers)>1:raise ValueError("mixed native layers require separate passes")
        mesh=None
        if chosen:
            payload=b"".join(data for _,data in chosen)
            mesh=hashlib.sha256(payload).hexdigest()
            if mesh not in unique:
                target=out/(mesh+".tsv")
                if target.exists() and target.read_bytes()!=payload:raise ValueError("visible mesh collision")
                target.write_bytes(payload); unique[mesh]=count
            elif unique[mesh]!=count:raise ValueError("visible face count collision")
        # Same read set/values does NOT imply globally interchangeable results:
        # exact position, source seed, dimension, BE, and opaque data still matter.
        dependency_variants[(state,dep)].add(mesh)
        key=json.dumps([state,row["dimension"],row["pos"],row["sourceSeed"],row["neighbors"]],separators=(",",":"))
        result={"state":state,"dimension":row["dimension"],"pos":row["pos"],"seed":row["sourceSeed"],
                "neighbors":row["neighbors"],"directBlockReads":[[list(k),v] for k,v in dep],
                "opaqueReads":trace["opaqueReads"],"visibleMesh":mesh,"visibleFaces":count,
                "visibleBuckets":[h for h,_ in chosen],"hiddenBuckets":hidden,
                "nativeLayer":next(iter(layers),None),"selection":row["selection"],"collision":row["collision"],
                "gaps":row["gaps"],"observedOnly":True,"sourceModelClass":row.get("sourceModelClass"),
                "alternativeSeedTrials":row.get("alternativeSeedTrials"),"allSeedsProven":False}
        previous=records.setdefault(key,result)
        if previous!=result:raise ValueError("identical exact source context emitted inconsistent result")
        gaps.update(row["gaps"])
    shutil.copytree(buckets/"textures",out/"textures",dirs_exist_ok=True)
    shutil.copyfile(buckets/"sprite-aliases.tsv",out/"sprite-aliases.tsv")
    report={"observations":len(source["observations"]),"uniqueExactContexts":len(records),
            "uniqueVisibleModels":len(unique),"uniqueVisibleNativeFaces":sum(unique.values()),
            "observedVisibleFaces":total_visible,"observedHiddenFaces":total_hidden,
            "readOffsetsByFamily":{k:[list(o)for o in sorted(v)]for k,v in family_offsets.items()},
            "ambiguousReadSignatures":sum(len(v)>1 for v in dependency_variants.values()),"gapCounts":dict(gaps),
            "targetWorldRenderMeasured":False,"placementMeasured":False,"contexts":list(records.values())}
    manifest.write_text(json.dumps(report,indent=2)+"\n")
    print({k:v for k,v in report.items()if k!="contexts"})

if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("proof",type=Path);p.add_argument("buckets",type=Path);p.add_argument("out",type=Path);p.add_argument("manifest",type=Path);a=p.parse_args()
    stage(a.proof,a.buckets,a.out,a.manifest)
