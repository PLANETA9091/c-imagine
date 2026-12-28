#!/usr/bin/env python3
"""Build a dry source-world observation manifest from original mod resources.

Each cell is isolated, with real same-block neighbors where an original
multipart condition requires them. This is a fixture plan, never evidence of
a placement or even a source state: only live source observations can certify
the final settled state and its model data. Unsupported selectors are gaps.
"""
import argparse,itertools,json,zipfile
from pathlib import Path

DIRECTIONS={"north":(0,0,-1),"south":(0,0,1),"west":(-1,0,0),"east":(1,0,0),
            "up":(0,1,0),"down":(0,-1,0)}

def plan(z,ids,origin):
    commands=[]; targets=[]; gaps={}
    for bid in ids:
        ns,path=bid.split(":",1)
        try:
            model=json.loads(z.read(f"assets/{ns}/blockstates/{path}.json"))
            if "multipart" in model:
                # A boolean direction is the only supported fixture construction
                # here. Other predicates need a source-driven fixture, not guesses.
                props={}
                for part in model["multipart"]:
                    for k,v in part.get("when",{}).items():
                        if k not in DIRECTIONS or v not in ("true","false"):
                            raise ValueError(f"unhandled multipart condition {k}={v}")
                        props.setdefault(k,set()).add(v)
                if not props or any(values!={"true","false"} for values in props.values()):
                    raise ValueError("incomplete directional multipart conditions")
                states=[dict(zip(sorted(props),values)) for values in itertools.product(("false","true"),repeat=len(props))]
                connect=True
            elif "variants" in model:
                states=[]
                for raw in model["variants"]:
                    state=dict(kv.split("=",1) for kv in raw.split(",") if kv)
                    if state.get("waterlogged","false")!="false" or state.get("turn","false")!="false":
                        continue
                    states.append(state)
                connect=False
            else:
                raise ValueError("unknown source blockstate form")
            if not states or len(states)>128:raise ValueError("unbounded fixture state set")
            for s in states:
                i=len(targets);x=origin[0]+(i%8)*5;y=origin[1];zpos=origin[2]+(i//8)*5
                pos=[x,y,zpos]
                # Provide support and empty neighborhood only in the isolated
                # private world. Source may still normalize any requested state.
                commands.append(f"fill {x-2} {y} {zpos-2} {x+2} {y+2} {zpos+2} minecraft:air")
                commands.append(f"fill {x-2} {y-1} {zpos-2} {x+2} {y-1} {zpos+2} minecraft:stone")
                if connect:
                    for side,v in s.items():
                        if v=="true":
                            dx,dy,dz=DIRECTIONS[side]
                            commands.append(f"setblock {x+dx} {y+dy} {zpos+dz} {bid}")
                expected=bid+("["+",".join(k+"="+v for k,v in sorted(s.items()))+"]" if s else "")
                commands.append(f"setblock {x} {y} {zpos} {expected}")
                targets.append({"pos":pos,"requested":expected,"family":"multipart-neighbors" if connect else "dry-static-variant"})
        except (ValueError,TypeError,KeyError) as e:
            gaps[bid]=str(e)
    return {"fixtureOnly":True,"targets":targets,"gaps":gaps,"commands":commands}

if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("jar",type=Path);p.add_argument("out",type=Path);p.add_argument("ids",nargs="+");p.add_argument("--origin",nargs=3,type=int,default=[64,-57,64]);a=p.parse_args()
    with zipfile.ZipFile(a.jar) as z:result=plan(z,a.ids,a.origin)
    a.out.mkdir(parents=True,exist_ok=True)
    (a.out/"plan.json").write_text(json.dumps(result,indent=2)+"\n")
    (a.out/"positions.txt").write_text("".join(" ".join(map(str,row["pos"]))+"\n" for row in result["targets"]))
    (a.out/"commands.txt").write_text("\n".join(result["commands"])+"\n")
    print("Fixture only:",len(result["targets"]),"requested cells;",len(result["gaps"]),"planning gaps")
