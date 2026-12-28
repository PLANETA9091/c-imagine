#!/usr/bin/env python3
"""Model-space reparameterization of source-shaded Ponder item carriers.

The vanilla item shader applies a second diffuse term even on shade:false.
For each planar native quad, choose a near-south baked plane and an affine
item-local transform which preserves all four original corners and UVs,
but carries a normal into screen-up (world-up for the level-camera fixture).
This avoids modifying global shaders, textures, or the source geometry.

An actual source view-dependent normal is required. Reject shared meshes
whose observed view normal differs, rather than silently using the first.
The output is an opt-in fixture candidate; target visual proof is separate.
"""
import argparse
import collections
import copy
import hashlib
import json
import math
from pathlib import Path
import zipfile

import numpy as np


def rotation(angles):
    x,y,z=np.radians(angles)
    a,b,c=np.cos([x,y,z]); u,v,w=np.sin([x,y,z])
    return np.array([[c*b,c*v*u-w*a,c*v*a+w*u],
                     [w*b,w*v*u+c*a,w*v*a-c*u],[-v,b*u,b*a]])


def euler(r):
    y=math.asin(float(np.clip(-r[2,0],-1,1)))
    x=math.atan2(r[2,1],r[2,2])
    z=math.atan2(r[1,0],r[0,0])
    return np.degrees([x,y,z]).tolist()


def unit(v):
    size=np.linalg.norm(v)
    if not np.isfinite(size) or size<1e-10: raise ValueError("invalid native normal")
    return v/size


def reparameterize(element, desired):
    if set(element["faces"])!={"south"}:
        raise ValueError("unsupported non-south materialized source plane")
    base=element["rotation"]
    if set(base)!={"origin","x","y","z"}:raise ValueError("unknown rotation")
    lo=np.array(element["from"])/16;hi=np.array(element["to"])/16
    center=np.array([(lo[0]+hi[0])/2,(lo[1]+hi[1])/2,hi[2]])
    pivot=np.array(base["origin"])/16
    a=rotation([base[k] for k in "xyz"])
    n=unit(desired)
    # Choose the third row of the baked rotation such that its south
    # normal is cardinal SOUTH.  The first two tangents map exactly.
    x,y=(a.T@n)[:2]/2
    z=math.sqrt(1-x*x-y*y)
    b=np.array([[1-x*x/(1+z),-x*y/(1+z),-x],
                [-x*y/(1+z),1-y*y/(1+z),-y],[x,y,z]])
    d=float(a[:,2]@n)
    third=2*z*n+(1 if d>=0 else -1)*(a[:,2]-d*n)
    target=np.column_stack([a[:,0],a[:,1],third])
    m=target@b.T
    old_center=pivot+a@(center-pivot)
    # Affine origin shared by all parallel source faces. The preimage of
    # each center is baked into the child element, so translation does not
    # require a separate item layer. Fall back only if vanilla's element
    # coordinate bounds would be exceeded.
    midpoint=np.full(3,.5)
    shared_translation=midpoint-m@midpoint
    candidate=np.linalg.solve(m,old_center-shared_translation)
    delta=candidate-center
    if np.min(lo+delta)>=-1 and np.max(hi+delta)<=2:
        t=shared_translation
        baked_center=candidate
        blo,bhi=lo+delta,hi+delta
    else:
        t=old_center-m@center
        baked_center=center
        blo,bhi=lo,hi
    # Reconstruct the actually serialized rotation and transform.
    angles=euler(b)
    br=rotation(angles)
    v=np.array([[i,j,hi[2]] for i in [lo[0],hi[0]] for j in [lo[1],hi[1]]])
    old=(v-pivot)@a.T+pivot
    bv=np.array([[i,j,bhi[2]] for i in [blo[0],bhi[0]] for j in [blo[1],bhi[1]]])
    baked=(bv-baked_center)@br.T+baked_center
    new=baked@m.T+t
    residual=float(np.max(np.abs(old-new)))
    recovered=unit(np.linalg.solve(m.T,np.array([0.,0.,1.])))
    normal_error=float(np.linalg.norm(recovered-n))
    if residual>1e-9 or normal_error>1e-9 or br[2,2]<.85:
        raise ValueError("geometry or neutral-normal certificate failed")
    out=copy.deepcopy(element)
    out.pop("shade_direction_override",None)
    out["from"]=(blo*16).tolist()
    out["to"]=(bhi*16).tolist()
    out["rotation"]={"origin":(baked_center*16).tolist(),**dict(zip("xyz",angles))}
    mat=np.eye(4); mat[:3,:3]=m;mat[:3,3]=t
    return out,mat,residual,normal_error,old,baked


def read_normals(receipt,sections):
    normals={}
    observations=0
    for line in receipt.read_text().splitlines():
        frame=json.loads(line)
        if frame.get("type")!="frame":continue
        g=np.array(frame["nativeGuiTransform"]).reshape(4,4,order="F")
        for element in frame["elements"]:
            source=element.get("nativeShadedSectionMesh")
            if not source or not source["mesh"]:continue
            s=np.array(element["nativeFadedSectionMatrix"]).reshape(4,4,order="F")
            n=unit(-(g@s)[1,:3])
            for part in sections[source["mesh"]]["parts"]:
                key=part["mesh"];observations+=1
                if key in normals and np.linalg.norm(normals[key]-n)>1e-8:
                    raise ValueError("source view changes for shared carrier; variant required")
                normals[key]=n
    if not normals:raise ValueError("empty source normal catalog")
    return normals,observations


def compact(data):
    return json.dumps(data,separators=(",",":"),allow_nan=False).encode()


def build(receipt,section_manifest,base_pack,new_pack,report):
    if base_pack.resolve()==new_pack.resolve():raise ValueError("write independent candidate pack")
    plan=json.loads(section_manifest.read_text())
    if plan.get("sourceField")!="nativeShadedSectionMesh":
        raise ValueError("requires actual post-shaded source receipt")
    normals,observations=read_normals(receipt,plan["sections"])
    with zipfile.ZipFile(base_pack) as z:
        entries={i.filename:z.read(i) for i in z.infolist() if not i.is_dir()}
    old_entries=dict(entries)
    maximum=normalmax=groupmax=0.0
    faces=layers=0
    for key,n in sorted(normals.items()):
        model_path="assets/c-imagine/models/ponder_entity/"+key+".json"
        item_path="assets/c-imagine/items/ponder_entity/"+key+".json"
        model=json.loads(entries[model_path]);item=json.loads(entries[item_path])
        if item["model"]!={"type":"minecraft:model","model":"c-imagine:ponder_entity/"+key}:
            raise ValueError("unrecognized original item carrier")
        groups=collections.OrderedDict()
        for e in model["elements"]:
            new,mat,error,nerror,original,baked=reparameterize(e,n)
            maximum=max(maximum,error);normalmax=max(normalmax,nerror)
            # Only merge genuinely equivalent affine nodes. Revalidate each
            # original corner and desired normal using the group's matrix.
            group_key=tuple(np.round(mat,10).ravel())
            if group_key not in groups:groups[group_key]=(mat,[])
            selected,children=groups[group_key]
            fit=baked@selected[:3,:3].T+selected[:3,3]
            merge_error=float(np.max(np.abs(fit-original)))
            merge_normal=float(np.linalg.norm(unit(np.linalg.solve(selected[:3,:3].T,[0,0,1.]))-n))
            if merge_error>1e-8 or merge_normal>1e-8:raise ValueError("merged layer alters geometry or normal")
            groupmax=max(groupmax,merge_error)
            children.append(new);faces+=1
        nodes=[]
        for mat,elements in groups.values():
            child=copy.deepcopy(model);child["elements"]=elements
            data=compact(child);identity=hashlib.sha256(data).hexdigest()
            path="assets/c-imagine/models/ponder_neutral/"+identity+".json"
            if path in entries and entries[path]!=data:raise ValueError("child identity collision")
            entries[path]=data
            nodes.append({"type":"minecraft:model","model":"c-imagine:ponder_neutral/"+identity,
                          "transformation":mat.ravel().tolist()})
        item["model"]={"type":"minecraft:composite","models":nodes}
        entries[item_path]=compact(item);layers+=len(nodes)
    changed=[k for k in old_entries if entries[k]!=old_entries[k]]
    if any(not k.startswith("assets/c-imagine/items/ponder_entity/") for k in changed) or len(changed)!=len(normals):
        raise ValueError("unscoped pack change")
    with zipfile.ZipFile(new_pack,"w",compression=zipfile.ZIP_DEFLATED) as z:
        for key,data in sorted(entries.items()):z.writestr(key,data)
    result={"actual_section_material_parts":len(normals),"source_part_observations":observations,
            "original_faces":faces,"composite_layers":layers,"max_corner_error":maximum,
            "max_normal_error":normalmax,"max_group_corner_error":groupmax,
            "texture_changes":0,"target_render_measured":False}
    report.write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))


if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    for name in ["receipt","section_manifest","base_pack","new_pack","report"]:p.add_argument(name,type=Path)
    a=p.parse_args();build(a.receipt,a.section_manifest,a.base_pack,a.new_pack,a.report)
