#!/usr/bin/env python3
"""Verify one-neighbor source-native decision sweep. Finite registry-default
fixtures, not physical placement or universal equivalence. A single observed
collision invalidates promotion rather than blessing partial classes."""
import argparse,collections,hashlib,json,re
from pathlib import Path
HASH=re.compile(r"[0-9a-f]{64}")
def analyze(receipt,meshes,report):
    rows=[json.loads(l)for l in receipt.read_text().splitlines()]
    first=rows[0];last=rows[-1]
    if first.get("type")!="open" or not first.get("baselineTwinMatches") or last.get("type")!="end":
        raise ValueError("uncompleted native decision sweep")
    candidates=[x for x in rows if x.get("type")=="candidate"]
    if len(candidates)!=first["registeredDefaultStates"] or len(candidates)!=last["registeredDefaultStates"]:
        raise ValueError("registry sweep count disagreement")
    if len({x["state"]for x in candidates})!=len(candidates):
        raise ValueError("duplicate registered source defaults")
    groups=collections.defaultdict(list);representatives={};gaps=collections.Counter();errors=[]
    def buckets(raw):
        values=[]
        for b in raw:
            h=b["mesh"]
            if not HASH.fullmatch(h) or "visibleInObservedWorld" not in b:
                raise ValueError("missing native original mesh identity")
            data=(meshes/(h+".tsv")).read_bytes()
            if hashlib.sha256(data).hexdigest()!=h or len(data.splitlines())!=b["faces"]:
                raise ValueError("source representative mesh hash/face count mismatch")
            values.append((b["nativeLayer"],b["cull"],h,b["faces"],b["visibleInObservedWorld"]))
        return values
    baseline=buckets(first["actualBaselineBuckets"])
    for row in candidates:
        if "gap"in row:
            gaps[row["gap"]]+=1
            if row["gap"]!="unobserved dynamic neighbor":errors.append(row)
            continue
        h=row["decision"]
        if not HASH.fullmatch(h):raise ValueError("malformed original model decision")
        groups[h].append(row["state"])
        if "buckets"in row:
            if row.get("representativeMatches")is not True:raise ValueError("unverified representative")
            raw=buckets(row["buckets"]);p=representatives.setdefault(h,{"buckets":raw,"representativeStates":[],"fields":row["decisionFields"]})
            if p["buckets"]!=raw or p["fields"]!=row["decisionFields"]:raise ValueError("decision signature collision")
            p["representativeStates"].append(row["state"])
    if sum(gaps.values())!=last["gaps"]:raise ValueError("native gap count disagreement")
    for h,group in groups.items():
        p=representatives.get(h)
        if p is None or len(p["representativeStates"])!=min(2,len(group)):raise ValueError("missing independent native representative")
        p["states"]=group
        p["matchesActualBaseline"]=p["buckets"]==baseline
    result={"registeredDefaultStates":len(candidates),"actualBaseline":first["sourceState"],"neighborOffset":first["offset"],
      "baselineTwinMatches":True,"observedDecisionClasses":len(groups),"classifiedDefaultStates":sum(map(len,groups.values())),
      "sourceGaps":dict(gaps),"failedNonDynamicStates":len(errors),"allSeedOrContextCombinationsProven":False,
      "physicalPlacementMeasured":False,"classes":representatives}
    report.write_text(json.dumps(result,indent=2)+"\n")
    print({k:v for k,v in result.items()if k!="classes"})
    return result
if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("receipt",type=Path);p.add_argument("meshes",type=Path);p.add_argument("report",type=Path);a=p.parse_args()
    analyze(a.receipt,a.meshes,a.report)
