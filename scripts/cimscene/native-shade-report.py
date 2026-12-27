#!/usr/bin/env python3
"""Verify real Create Catnip pre/post diffuse and default Flywheel mesh receipts.
Derive a scoped unshaded shaft capture from true instancer vertex colors,
not inferred image colors; preserve original sprite-local UV + topology.
"""
import argparse
import collections
import csv
import hashlib
import json
import math
from pathlib import Path
import re
import shutil

import numpy as np


def fallback_receipt(path):
    groups=collections.defaultdict(list)
    with path.open() as f:
        for r in csv.DictReader(f):
            groups[int(r["sample"])].append(r)
    if not groups:
        raise ValueError("no native fallback samples")
    shade=phase=normal=0.
    speeds=collections.Counter()
    rest=None
    for sample,rows in groups.items():
        if len(rows)!=24 or {int(r["index"]) for r in rows}!=set(range(24)):
            raise ValueError(f"incomplete native draw sample {sample}")
        for r in rows:
            v=lambda k:float(r[k])
            if not (r["diffuse"]=="true" and r["realNormal"]=="true"):
                raise ValueError("not native shaded shaft input")
            n=np.array([v("n"+k) for k in "xyz"])
            directions=[np.array([v("l"+str(j)+k) for k in "xyz"]) for j in (0,1)]
            if not np.all(np.isfinite([*n,*directions[0],*directions[1],v("renderTime"),v("angleRadians"),v("rpm")])):
                raise ValueError("nonfinite native input")
            factor=min(1.,.6*sum(max(0,np.dot(n,d)) for d in directions)+.4)
            shade=max(shade,*(abs(v("post"+c)-v("pre"+c)*factor) for c in "RGB"))
            phase=max(phase,abs(math.remainder(v("angleRadians")-math.radians((v("renderTime")*v("rpm")*.3+22.5)%360),2*math.pi)))
            normal=max(normal,abs(np.linalg.norm(n)-1.))
        rpm=float(rows[0]["rpm"]);speeds[rpm]+=1
        if rpm==0 and rest is None:rest=rows
    if len(speeds)!=2 or not (speeds[0.] and speeds[16.]) or shade>1e-5 or phase>1e-4 or normal>1e-5:
        raise ValueError("native fallback observation failed")
    return {"draws":len(groups),"vertices":sum(map(len,groups.values())),"draws_by_rpm":dict(speeds),
            "max_diffuse_error":shade,"max_phase_rad_error":phase,"max_normal_length_error":normal},rest


def default_receipt(path):
    lines=path.read_text().splitlines()
    if not lines or not lines[0].startswith("instance rpm=0.0 "):
        raise ValueError("missing real Flywheel stationary instance")
    if "offset=22.5 axis=127,0,0" not in lines[0] or not re.search(r"rotation=\( 0\.000E\+0  0\.000E\+0 -7\.071E-1  7\.071E-1\)",lines[0]):
        raise ValueError("unrecognized native instance transform")
    if not lines[1].startswith("mesh count=24 indexCount=36 cardinal=ENTITY ") or "useLight=true" not in lines[1]:
        raise ValueError("unexpected actual native material")
    vertices=list(csv.DictReader(lines[2:27]))
    if len(vertices)!=24 or any(None in r.values() for r in vertices):
        raise ValueError("incomplete Flywheel model")
    # Actual default instancer quaternion: -90° about Z, then +22.5°
    # around X, which rotates the measured mesh and normals identically.
    a=math.radians(22.5)
    z=np.array([[0,1,0],[-1,0,0],[0,0,1.]])
    x=np.array([[1.,0,0],[0,math.cos(a),-math.sin(a)],[0,math.sin(a),math.cos(a)]])
    matrix=x@z
    positions=np.array([matrix@(np.array([float(r[k]) for k in "xyz"])-.5)+.5 for r in vertices])
    normals=np.array([matrix@np.array([float(r["normal"+k]) for k in ("X","Y","Z")]) for r in vertices])
    return lines[0],lines[1],vertices,positions,normals


def build_capture(original, fallback, default, out):
    report,rest=fallback_receipt(fallback)
    instance,material,vertices,positions,normals=default_receipt(default)
    # First confirm fallback+default actual positions, normal vectors and
    # native atlas UVs agree. Position offset is camera-relative translation
    # only; compute it from centroids, then enforce one-to-one geometry+UV.
    rp=np.array([[float(r[k]) for k in "xyz"] for r in rest])
    rn=np.array([[float(r["n"+k]) for k in "xyz"] for r in rest])
    rp=rp-rp.mean(axis=0)+.5
    match=[];normal_error=position_error=uv_error=0.
    for j,r in enumerate(rest):
        p=np.linalg.norm(positions-rp[j],axis=1)
        n=np.linalg.norm(normals-rn[j],axis=1)
        uv=np.array([math.hypot(float(v["u"])-float(r["u"]),float(v["v"])-float(r["v"])) for v in vertices])
        k=int(np.argmin(p+n))
        match.append(k)
        position_error=max(position_error,p[k]);normal_error=max(normal_error,n[k]);uv_error=max(uv_error,uv[k])
    if len(set(match))!=24 or max(position_error,normal_error)>1e-5:
        raise ValueError(f"native fallback/default mesh differs: {position_error}, {normal_error}, {uv_error}")
    # Original CI source rows already name exact atlas sprites and UVs.
    # Match their positional/normal geometry to native pre-diffuse defaults.
    raw=original/"quads/f8d0a3175db61654.tsv"
    new=[]; used=set(); position_error_raw=0.; default_uv_changes=0; uv_fit_error=0.
    for line in raw.read_text().splitlines():
        c=line.split("\t")
        pts=np.array([[float(q)/16 for q in c[3+5*j:6+5*j]] for j in range(4)])
        n=np.cross(pts[1]-pts[0],pts[2]-pts[0]); n/=np.linalg.norm(n)
        paired=[]
        for j,p in enumerate(pts):
            distances=np.linalg.norm(positions-p,axis=1)
            normal_dist=np.linalg.norm(normals-n,axis=1)
            k=int(np.argmin(distances+normal_dist))
            if distances[k]>1e-5 or normal_dist[k]>1e-4 or k in used:
                raise ValueError("original captured quad not one-to-one with native instancer")
            position_error_raw=max(position_error_raw,distances[k])
            used.add(k);paired.append(k)
            for i,ch in enumerate("rgb"):c[23+3*j+i]=format(float(vertices[k][ch]),".6f")
        # Translate the *native default* atlas UV to the original sprite-local
        # coordinate system. The fallback actual atlas UV paired with the CI
        # sprite-local UV determines the affine texture rectangle, not pixels.
        # Default mesh really has a different end-face texture orientation.
        for axis,key in enumerate("uv"):
            ci=np.array([float(c[6+5*j+axis]) for j in range(4)])
            old=np.array([float(rest[match.index(k)][key]) for k in paired])
            if np.ptp(old)<1e-6:raise ValueError("degenerate atlas mapping")
            slope=(ci[np.argmax(old)]-ci[np.argmin(old)])/np.ptp(old)
            intercept=ci[np.argmin(old)]-slope*min(old)
            residual=max(abs(ci-(old*slope+intercept)))
            uv_fit_error=max(uv_fit_error,residual)
            if residual>1e-4 or slope<=0:raise ValueError("native atlas coordinate conversion inconsistent")
            for j,k in enumerate(paired):
                value=float(vertices[k][key])*slope+intercept
                if not 0<=value<=16:raise ValueError("native mesh changed sprite")
                default_uv_changes+=int(abs(value-ci[j])>1e-4)
                c[6+5*j+axis]=format(value,".6f")
        # Actual fallback shader consumed fixed packed light at this live
        # fixture, not original isolated capture's unrelated sky=14.
        if len({r["light"] for r in rest})!=1:raise ValueError("gradient light needs a separate replay")
        packed=int(rest[0]["light"]);c[-2:]=[str((packed>>4)&15),str((packed>>20)&15)]
        new.append("\t".join(c))
    if len(used)!=24:raise ValueError("missing native surface")
    content="\n".join(new)+"\n"
    qhash=hashlib.sha1(content.encode()).hexdigest()[:16]
    if out.exists():raise ValueError("refuse overwrite evidence")
    out.mkdir(parents=True)
    shutil.copytree(original/"quads",out/"quads")
    (out/"quads/f8d0a3175db61654.tsv").unlink()
    (out/"quads"/(qhash+".tsv")).write_text(content)
    for name in ("visual-gallery.tsv","quads/rows.tsv"):
        (out/name).write_text((original/name).read_text().replace("qf8d0a3175db61654","q"+qhash))
    report.update({"source_default_instance":instance,"source_default_material":material,"native_mesh_vertices":24,
                   "fallback_default_position_error":position_error,"fallback_default_normal_error":normal_error,
                   "fallback_default_atlas_uv_max_difference":uv_error,"ci_atlas_conversion_residual":uv_fit_error,"default_uv_components_changed":default_uv_changes,"original_capture_position_error":position_error_raw,
                   "native_pre_diffuse_colors":sorted({tuple(float(r[c]) for c in "rgba") for r in vertices}),
                   "fallback_light":packed,"derived_qhash":qhash,"source_input_hashes":{
                       str(p.name):hashlib.sha256(p.read_bytes()).hexdigest() for p in (fallback,default,raw)}})
    (out/"native-shade-receipt.json").write_text(json.dumps(report,indent=2)+"\n")
    print(json.dumps(report,indent=2))


def main():
    p=argparse.ArgumentParser(description=__doc__)
    for n in ("original","fallback","default","out"):p.add_argument("--"+n,type=Path,required=True)
    a=p.parse_args();build_capture(a.original,a.fallback,a.default,a.out)
if __name__=="__main__":main()
