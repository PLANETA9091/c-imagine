#!/usr/bin/env python3
"""Diagnostic source-geometry/alpha mask for matched close-orbit captures.

Rasterizes actual source model-space polygons and decoded native sprites to
identify where the selected model should be visible. It reports unmodified
RGB differences in both foreground and non-foreground regions, including
silhouette boundaries. It does NOT modify any screenshot, served resource,
or acceptance gate. The mask is a geometric prediction, not a proof of
native raster/depth conventions or exact shader equivalence.
"""
import argparse
import importlib.util
import json
from pathlib import Path
import math
import numpy as np
from PIL import Image

spec=importlib.util.spec_from_file_location("oj",Path(__file__).with_name("orbit-join.py"))
oj=importlib.util.module_from_spec(spec);spec.loader.exec_module(oj)


def load_meshes(plan,quads):
    aliases={}
    for line in (quads/"sprite-aliases.tsv").read_text().splitlines():
        if line.startswith("#") or not line:continue
        name,key=line.split("\t");aliases[name]=key
    textures={}; meshes=[]
    for p in plan["plans"]:
        coord=np.asarray(p["coordinate"])
        for row in (quads/(p["native_hash"]+".tsv")).read_text().splitlines():
            cols=row.split("\t")
            verts=np.asarray([float(x) for x in cols[3:23]]).reshape(4,5)
            xyz=verts[:,:3]/16+coord
            uv=verts[:,3:]/16
            key=cols[0] if cols[0].startswith("~") else aliases[cols[0]]
            if key not in textures:
                im=np.asarray(Image.open(quads/"textures"/(key[1:]+".png")).convert("RGBA"))
                # Same first-frame native strip convention as pack builder.
                if im.shape[0]>im.shape[1] and im.shape[0]%im.shape[1]==0:
                    im=im[:im.shape[1]]
                textures[key]=im[:,:,3]
            material=cols[39] if len(cols) in (40,42,48) else "cutout"
            if material=="translucent":raise ValueError("translucent diagnostic not supported")
            meshes.append((tuple(coord),xyz,uv,textures[key],material))
    return meshes


def project_camera(points,eye,yaw,pitch):
    f,r,u=map(np.asarray,oj.camera_basis(yaw,pitch))
    v=points-np.asarray(eye)
    return np.column_stack((-v@r,-v@u,v@f))


def clip_near(q,near=.05):
    clipped=[]
    for a,b in zip(q,np.roll(q,-1,axis=0)):
        a_in=a[2]>=near;b_in=b[2]>=near
        if a_in:clipped.append(a)
        if a_in!=b_in:clipped.append(a+(b-a)*((near-a[2])/(b[2]-a[2])))
    return np.asarray(clipped)


def triangle(tri,alpha,material,depth,owner,selected,origin):
    x=oj.W/2+oj.F*tri[:,0]/tri[:,2]-origin[0]
    y=oj.H/2+oj.F*tri[:,1]/tri[:,2]-origin[1]
    x0=max(0,math.floor(min(x)));x1=min(depth.shape[1],math.ceil(max(x)))
    y0=max(0,math.floor(min(y)));y1=min(depth.shape[0],math.ceil(max(y)))
    if x0>=x1 or y0>=y1:return
    den=(y[1]-y[2])*(x[0]-x[2])+(x[2]-x[1])*(y[0]-y[2])
    if abs(den)<1e-8:return
    Y,X=np.mgrid[y0:y1,x0:x1]; X=X+.5;Y=Y+.5
    b0=((y[1]-y[2])*(X-x[2])+(x[2]-x[1])*(Y-y[2]))/den
    b1=((y[2]-y[0])*(X-x[2])+(x[0]-x[2])*(Y-y[2]))/den
    b2=1-b0-b1
    bary=np.stack((b0,b1,b2),axis=-1)
    inner=np.min(bary,axis=-1)>=-1e-7
    reciprocal=np.sum(bary/tri[:,2],axis=-1)
    inner &= reciprocal>0
    reciprocal=np.where(reciprocal>0,reciprocal,1)
    z=1/reciprocal
    valid=inner&(z<depth[y0:y1,x0:x1])
    if material!="solid":
        coords=np.sum((bary/tri[:,2])[...,None]*tri[:,3:5],axis=-2)/reciprocal[...,None]
        U=np.clip(np.floor(coords[:,:,0]*alpha.shape[1]).astype(int),0,alpha.shape[1]-1)
        V=np.clip(np.floor(coords[:,:,1]*alpha.shape[0]).astype(int),0,alpha.shape[0]-1)
        valid &= alpha[V,U]>=26
    depth[y0:y1,x0:x1][valid]=z[valid]
    owner[y0:y1,x0:x1][valid]=selected


def source_mask(meshes,frame):
    target=tuple(frame["cell"])
    eye,yaw,pitch=frame["camera"],frame["yaw"],frame["pitch"]
    v=np.concatenate([xyz for cell,xyz,*_ in meshes if cell==target])
    camera=project_camera(v,eye,yaw,pitch)
    if np.min(camera[:,2])<=0:raise ValueError("target behind camera")
    xs=oj.W/2+oj.F*camera[:,0]/camera[:,2]
    ys=oj.H/2+oj.F*camera[:,1]/camera[:,2]
    x0=max(0,math.floor(xs.min()-3));x1=min(oj.W,math.ceil(xs.max()+3))
    y0=max(0,math.floor(ys.min()-3));y1=min(oj.H,math.ceil(ys.max()+3))
    if x0>=x1 or y0>=y1:raise ValueError("target outside frame")
    depth=np.full((y1-y0,x1-x0),np.inf);owner=np.zeros(depth.shape,dtype=bool)
    for cell,xyz,uv,alpha,material in meshes:
        cam=project_camera(xyz,eye,yaw,pitch)
        # Discard back-facing source face; world face winding is preserved.
        # Double-sided cutout cases have two source rows.
        normal=np.cross(xyz[1]-xyz[0],xyz[2]-xyz[0])
        if np.dot(normal,np.asarray(eye)-xyz[0]) < -1e-10:continue
        verts=np.column_stack((cam,uv))
        for ids in ((0,1,2),(0,2,3)):
            q=clip_near(verts[list(ids)])
            for j in range(1,len(q)-1):
                triangle(q[[0,j,j+1]],alpha,material,depth,owner,cell==target,(x0,y0))
    return owner,(x0,y0,x1,y1)


def metrics(delta,mask):
    v=delta[mask]
    return {"pixels":len(v),"raw_mae":float(v.mean()) if len(v) else None,
            "nonidentical":int(np.count_nonzero(np.any(v!=0,axis=1)))}


def compare(truth,target,plan,quads,out):
    t=json.loads((truth/"close-orbit-receipt.json").read_text())
    o=json.loads((target/"close-orbit-receipt.json").read_text())
    if t["stack"]!="truth" or o["stack"]!="ours" or t["manifest_cells"]!=plan["cells"] or o["manifest_cells"]!=plan["cells"]:
        raise ValueError("wrong native capture receipts")
    tf={(tuple(f["cell"]),f["angle"]):f for f in t["frames"]}
    of={(tuple(f["cell"]),f["angle"]):f for f in o["frames"]}
    if set(tf)!=set(of) or len(tf)!=len(t["frames"]) or len(of)!=len(o["frames"]):
        raise ValueError("missing/duplicate close-orbit views")
    meshes=load_meshes(plan,quads);results=[]
    for key,a in tf.items():
        b=of[key]
        for k in ("camera","yaw","pitch","state"):
            if a[k]!=b[k]:raise ValueError("pose or state mismatch")
        if oj.ow.sha(truth/a["file"])!=a["sha256"] or oj.ow.sha(target/b["file"])!=b["sha256"]:
            raise ValueError("native capture hash mismatch")
        mask,rect=source_mask(meshes,a);x0,y0,x1,y1=rect
        A,B=[np.asarray(Image.open(path).convert("RGB")).astype(np.int16)[y0:y1,x0:x1] for path in (truth/a["file"],target/b["file"])]
        delta=np.abs(A-B)
        # Interior is a separate diagnostic, not a substituted mask: all
        # model pixels (including edges) and all ROI pixels are reported.
        padded=np.pad(mask,1,constant_values=False)
        interior=mask.copy()
        for dy,dx in ((0,1),(2,1),(1,0),(1,2)):
            interior &= padded[dy:dy+mask.shape[0],dx:dx+mask.shape[1]]
        result={"cell":key[0],"angle":key[1],"state":a["state"],"roi":rect,
                "all":metrics(delta,np.ones_like(mask)),"source_model":metrics(delta,mask),
                "source_model_interior":metrics(delta,interior),"other":metrics(delta,~mask)}
        results.append(result)
    report={"schema":"native-model-mask-diagnostic-v1","views":len(results),
            "scope":"geometric diagnostic only; acceptance remains full native crops","results":results}
    out.write_text(json.dumps(report,indent=2)+"\n")
    for r in results:
        print(r["cell"],r["angle"],r["source_model"],r["other"])
    return report


def main():
    p=argparse.ArgumentParser(description=__doc__)
    for n in ("truth","target","plan","quads","out"):p.add_argument("--"+n,type=Path,required=True)
    a=p.parse_args();compare(a.truth,a.target,json.loads(a.plan.read_text()),a.quads,a.out)
if __name__=="__main__":main()
