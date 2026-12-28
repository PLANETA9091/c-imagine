#!/usr/bin/env python3
"""Compile a finite source-tested neighbor equivalence rule, NOT global proof.

Anchor a virtual source native decision sweep to an actual source baseline
receipt and validate each decision class against real source-world assembly
observations with identical other block reads. Only observed registered
default exact states participate; dynamic/unmeasured states stay gaps.
"""
import argparse,json,collections
from pathlib import Path

def compile_rules(decisions,baseline,assemblies,out):
    d=json.loads(decisions.read_text());a=json.loads(assemblies.read_text());b=json.loads(baseline.read_text())
    if not d["baselineTwinMatches"] or d["failedNonDynamicStates"]:
        raise ValueError("unverified source native decision sweep")
    source_state=d["actualBaseline"];off=tuple(map(int,d["neighborOffset"].split(",")))
    groups=d["classes"];baseline_classes=[(h,g)for h,g in groups.items()if g["matchesActualBaseline"]]
    if len(baseline_classes)!=1:raise ValueError("ambiguous baseline mesh class")
    h,g=baseline_classes[0]
    # Actual source baseline must have the original same set of real source
    # visible/hidden geometry receipts and support member in this class.
    expected=[v[2]for v in g["buckets"] if v[4]]
    def reads(row):return {tuple(pos):s for pos,s in row["directBlockReads"]}
    baselines=[]
    for row in b["contexts"]:
        r=reads(row)
        if row["state"]==source_state and not row["gaps"] and row["opaqueReads"]==0 and r.get(off) in g["states"] and row["visibleBuckets"]==expected:
            baselines.append(row)
    if not baselines:raise ValueError("no matching actual source baseline receipt")
    def fixed(row):return {k:v for k,v in reads(row).items()if k!=off}
    fixed_sets={tuple(sorted(fixed(row).items()))for row in baselines}
    if len(fixed_sets)!=1:raise ValueError("baseline read signature not unique")
    anchor=dict(next(iter(fixed_sets)));rules=[]
    for decision,group in groups.items():
        expected=[v[2]for v in group["buckets"] if v[4]]
        actual=[]
        for row in a["contexts"]:
            r=reads(row)
            if row["state"]!=source_state or fixed(row)!=anchor or r.get(off) not in group["states"] or row["gaps"] or row["opaqueReads"]!=0:continue
            if row["visibleBuckets"]!=expected:raise ValueError("real source-world geometry disagrees with virtual decision class")
            if not row.get("alternativeSeedTrials") or not all(v["matchesObserved"] for v in row["alternativeSeedTrials"]):
                raise ValueError("original candidate seed evidence missing")
            actual.append(row)
        if not actual:raise ValueError(f"no real source-world member for decision {decision}")
        meshes={x["visibleMesh"]for x in actual}
        if len(meshes)!=1 or None in meshes:raise ValueError("physical mesh identity not uniform")
        rules.append({"state":source_state,"dimension":actual[0]["dimension"],"fixedReads":[[list(k),v]for k,v in sorted(anchor.items())],
            "variableOffset":list(off),"testedNeighborDefaultStates":sorted(group["states"]),
            "visibleMesh":next(iter(meshes)),"visibleFaces":actual[0]["visibleFaces"],"sourceModelClass":actual[0]["sourceModelClass"],
            "sourceDecision":decision,"virtualRepresentatives":group["representativeStates"],
            "actualWorldSupportStates":sorted({reads(row)[off]for row in actual}),
            "actualWorldReceipts":len(actual),"servingAllowed":False})
    result={"scope":"one_observed_neighbor_state_in_fixed_source_read_context",
        "rules":rules,"classifiedDefaultStates":sum(len(r["testedNeighborDefaultStates"])for r in rules),
        "actualWorldValidationReceipts":sum(r["actualWorldReceipts"]for r in rules),
        "allCombinationsProven":False,"physicalVanillaPlacementMeasured":False}
    out.write_text(json.dumps(result,indent=2)+"\n")
    print({k:v for k,v in result.items()if k!="rules"})
    for rule in rules:print(rule["sourceDecision"][:8],len(rule["testedNeighborDefaultStates"]),rule["actualWorldSupportStates"],rule["visibleMesh"][:8])
if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("decisions",type=Path);p.add_argument("baseline",type=Path);p.add_argument("assemblies",type=Path);p.add_argument("out",type=Path);a=p.parse_args()
    compile_rules(a.decisions,a.baseline,a.assemblies,a.out)
