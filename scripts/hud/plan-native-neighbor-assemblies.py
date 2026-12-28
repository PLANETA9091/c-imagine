#!/usr/bin/env python3
"""Plan paged, real source-world directional multipart assembly observations.

Discover blockstate selectors from the original mod jar. Observe both the
requested center and actual connected cells/vertical partners. This fixture
does not claim the requested states survive original world neighbor updates:
the actual native renderer/state receipts remain authority.
"""
import argparse,itertools,json,zipfile
from pathlib import Path
DIRECTIONS={"north":(0,0,-1),"south":(0,0,1),"west":(-1,0,0),"east":(1,0,0),
            "up":(0,1,0),"down":(0,-1,0)}

def discover(jar):
    result={};skipped={}
    with zipfile.ZipFile(jar)as z:
        for path in sorted(z.namelist()):
            if not path.startswith("assets/") or "/blockstates/" not in path or not path.endswith(".json"):continue
            ns,tail=path[7:].split("/blockstates/",1);bid=ns+":"+tail[:-5]
            data=json.loads(z.read(path))
            if "multipart" not in data:continue
            try:
                props={}
                for part in data["multipart"]:
                    for k,v in part.get("when",{}).items():
                        if k not in DIRECTIONS or v not in ("true","false"):
                            raise ValueError(f"unhandled directional condition {k}={v}")
                        props.setdefault(k,set()).add(v)
                if not props or any(values!={"true","false"}for values in props.values()):
                    raise ValueError("incomplete directional predicate")
                result[bid]=sorted(props)
            except ValueError as e:skipped[bid]=str(e)
    return result,skipped

def relative(pos,offset):return [a+b for a,b in zip(pos,offset)]
def blockpos(pos):return " ".join(map(str,pos))
def plan(families,selected,origin,page_side,spacing,vertical_families,supports):
    cases=[]
    for bid in selected:
        props=families[bid]
        for values in itertools.product(("false","true"),repeat=len(props)):
            state=dict(zip(props,values))
            cases.append({"id":bid,"state":state,"extra":[],"support":"minecraft:stone","kind":"directional_state"})
        if bid not in vertical_families or any(k in props for k in ("up","down")):continue
        # Exact source-world assemblies: center joins all requested horizontal
        # cells, plus vertical neighbors with their own observed state.
        for values in itertools.product(("false","true"),repeat=len(props)):
            state=dict(zip(props,values))
            for extra in [[(0,1,0)],[(0,-1,0)],[(0,-1,0),(0,1,0)]]:
                cases.append({"id":bid,"state":state,"extra":extra,"support":"minecraft:stone","kind":"vertical_assembly"})
        for support in supports:
            cases.append({"id":bid,"state":{k:"false"for k in props},"extra":[],"support":support,"kind":"varied_support"})
    pages=[];targets=[];entries=[]
    per=page_side**2
    for i,case in enumerate(cases):
        page,local=divmod(i,per);px,pz=page%8,page//8
        start=[origin[0]+px*96,origin[1],origin[2]+pz*96]
        p=[start[0]+(local%page_side)*spacing,start[1],start[2]+(local//page_side)*spacing]
        x,y,z=p
        if local==0:
            pages.append({"page":page,"camera":[start[0]+(page_side-1)*spacing/2,origin[1]+4,start[2]+(page_side-1)*spacing/2],"commands":[]})
        commands=pages[-1]["commands"]
        commands.extend([f"fill {x-2} {y-2} {z-2} {x+2} {y+2} {z+2} minecraft:air",
                         f"fill {x-2} {y-2} {z-2} {x+2} {y-2} {z+2} minecraft:stone",
                         f"fill {x-2} {y-1} {z-2} {x+2} {y-1} {z+2} minecraft:stone"])
        if case["support"]!="minecraft:stone":commands.append(f"setblock {x} {y-1} {z} {case['support']}")
        offsets=[DIRECTIONS[k]for k,v in case["state"].items() if v=="true"]+case["extra"]
        unique=sorted(set(tuple(o)for o in offsets))
        bid=case["id"]
        for o in unique:
            neighbor=relative(p,o)
            commands.append(f"setblock {blockpos(neighbor)} {bid}")
            targets.append(neighbor)
        expected=bid+"["+",".join(k+"="+v for k,v in sorted(case["state"].items()))+"]"
        commands.append(f"setblock {blockpos(p)} {expected}")
        targets.append(p)
        entries.append({**case,"page":page,"center":p,"requestedCenter":expected,
                        "observedNeighbors":[relative(p,o)for o in unique]})
    if len({tuple(p)for p in targets})!=len(targets):raise ValueError("overlapping source fixture observations")
    return {"fixtureOnly":True,"cases":entries,"pages":pages,"targets":targets}

if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("jar",type=Path);p.add_argument("out",type=Path)
    p.add_argument("--id",action="append",default=[]);p.add_argument("--vertical",action="append",default=[])
    p.add_argument("--support",action="append",default=[]);p.add_argument("--origin",nargs=3,type=int,default=[300,-57,300])
    p.add_argument("--page-side",type=int,default=5);p.add_argument("--spacing",type=int,default=7);a=p.parse_args()
    families,skipped=discover(a.jar)
    selected=a.id or sorted(families)
    if a.spacing<5 or a.page_side<1 or a.page_side*a.spacing>40:raise ValueError("invalid fixture page spacing")
    if set(selected)-families.keys():raise ValueError("unknown directional source block family")
    r=plan(families,selected,a.origin,a.page_side,a.spacing,set(a.vertical),a.support)
    r["discoveredDirectionalFamilies"]=families;r["unsupportedMultipartFamilies"]=skipped
    a.out.mkdir(parents=True,exist_ok=True)
    (a.out/"plan.json").write_text(json.dumps(r,indent=2)+"\n")
    (a.out/"positions.txt").write_text("".join(blockpos(p)+"\n"for p in r["targets"]))
    for page in r["pages"]:
        (a.out/f"page{page['page']}.mcfunction").write_text("\n".join(page["commands"])+"\n")
    print("Original directional families:",len(families),"selected:",len(selected),"actual-world fixture cases:",len(r["cases"]),
          "observed positions:",len(r["targets"]),"pages:",len(r["pages"]))
