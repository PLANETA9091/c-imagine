#!/usr/bin/env python3
"""Separate existing native motor housing from its moving shaft, using the
actual default Flywheel instance mesh and shared source texture atlas.
No screenshot pixels, no estimated model geometry.
"""
import argparse,csv,hashlib,json,math,re,shutil
from pathlib import Path
import numpy as np

MOTOR='create:creative_motor[facing=east]'
SHAFT='create:shaft[axis=x,waterlogged=false]'
Q_SHAFT='f3e51eb8e85d2c31'
Q_MOTOR_CI='74e5e2ebbd9916c1'

def sha(data):return hashlib.sha256(data).hexdigest()
def qhash(data):return hashlib.sha1(data).hexdigest()[:16]
def faces(path):
    return [l.split('\t') for l in path.read_text().splitlines() if l]
def pos(row):return np.array([[float(row[3+j*5+i]) for i in range(3)] for j in range(4)])/16
def uv(row):return np.array([[float(row[6+j*5+i]) for i in range(2)] for j in range(4)])
def rotation_quat(q):
    x,y,z,w=np.array(q)/np.linalg.norm(q)
    return np.array([[1-2*(y*y+z*z),2*(x*y-z*w),2*(x*z+y*w)],
                     [2*(x*y+z*w),1-2*(x*x+z*z),2*(y*z-x*w)],
                     [2*(x*z-y*w),2*(y*z+x*w),1-2*(x*x+y*y)]])
def read_instance(path):
    lines=path.read_text().splitlines()
    if not lines[0].startswith('instance rpm=') or not lines[1].startswith('mesh count=24 indexCount=36 cardinal=ENTITY ') or 'useLight=true' not in lines[1]:
        raise ValueError(f'not actual six-face native Flywheel mesh: {path}')
    m=re.search(r'offset=([-0-9.]+) axis=([-0-9,]+) rotation=\(\s*([^)]*)\)',lines[0])
    if not m or m[2] not in ('127,0,0','-127,0,0'):raise ValueError('unsupported source X instancer')
    # Source shader: base oriented quaternion, then offset about its world spin axis.
    q=rotation_quat([float(v) for v in m[3].split()])
    theta=math.radians(float(m[1]))*(1 if m[2]=='127,0,0' else -1)
    c,s=math.cos(theta),math.sin(theta)
    spin=np.array([[1,0,0],[0,c,-s],[0,s,c]])
    verts=np.array([[float(r[k]) for k in ('x','y','z','r','g','b','a','u','v','normalX','normalY','normalZ')] for r in csv.DictReader(lines[2:27])])
    if verts.shape!=(24,12):raise ValueError('incomplete source mesh')
    verts[:,:3]=(verts[:,:3]-.5)@(spin@q).T+.5
    verts[:,9:]=(verts[:,9:])@(spin@q).T
    return lines[0],lines[1],verts.reshape(6,4,12)
def atlas_mapping(shaft,reference):
    samples={};used=set();maxpos=0.
    for face in shaft:
        candidates=[]
        for idx,r in enumerate(reference):
            distances=np.linalg.norm(face[:,None,:3]-pos(r)[None,:,:],axis=2)
            indexes=np.argmin(distances,axis=1);err=float(np.max(np.min(distances,axis=1)))
            if len(set(indexes))==4 and err<1e-4:candidates.append((idx,r,indexes,err))
        if len(candidates)!=1:raise ValueError('native shaft face does not uniquely match measured q')
        idx,r,indexes,err=candidates[0]
        if idx in used:raise ValueError('duplicate mapped shaft face')
        used.add(idx);maxpos=max(maxpos,err)
        samples.setdefault(r[0],[]).extend(zip(face[:,7:9],uv(r)[indexes]))
    maps={};residual=0.
    for sprite,pairs in samples.items():
        a,b=map(np.array,zip(*pairs));coef=[]
        for k in range(2):
            l,h=np.argmin(a[:,k]),np.argmax(a[:,k]);slope=(b[h,k]-b[l,k])/(a[h,k]-a[l,k]);intercept=b[l,k]-slope*a[l,k]
            residual=max(residual,float(np.max(abs(a[:,k]*slope+intercept-b[:,k]))))
            if slope<=0:raise ValueError('unsupported reversed atlas')
            coef.append((slope,intercept))
        maps[sprite]=np.array(coef)
    if residual>1e-4 or set(maps)!={'create:block/axis','create:block/axis_top'}:raise ValueError('source atlas mapping inconsistent')
    return maps,maxpos,residual
def moving_rows(motor,maps):
    lines=[]
    for f in motor:
        candidates=[]
        for name,c in maps.items():
            local=f[:,7:9]*c[:,0]+c[:,1]
            if np.all(local>=-1e-3) and np.all(local<=16.001):candidates.append((name,np.clip(local,0,16)))
        if len(candidates)!=1:raise ValueError('motor native atlas sprite ambiguous')
        name,local=candidates[0]
        if not np.allclose(f[:,3:7],1,atol=1e-7):raise ValueError('unexpected native pre-diffuse material')
        vals=[name,'0','-1']
        for p,t in zip(f[:,:3],local):
            vals.extend([*(f'{v*16:.6f}' for v in p),*(f'{v:.6f}' for v in t)])
        vals.extend(['1.000000']*16+['solid','0','15'])
        lines.append('\t'.join(vals))
    return ('\n'.join(lines)+'\n').encode()
def build(seed,shaft_root,source_prefix,out):
    mc=seed/Q_MOTOR_CI
    housing=faces(Path(str(mc)+'.tsv'))
    if len(housing)!=76:raise ValueError('expected 70 native housing quads and six moving quads')
    # Source block asset has 70 static baked faces; final six CI rows are
    # actual half-shaft bounds (local X spans 8..16), verify before splitting.
    moving=housing[70:]
    if set(x[0] for x in moving)!={'create:block/axis','create:block/axis_top'} or         abs(min(pos(x)[:,0].min() for x in moving)-.5)>1e-5 or abs(max(pos(x)[:,0].max() for x in moving)-1)>1e-5:
        raise ValueError('old CI moving part partition invalid')
    static=('\n'.join('\t'.join(x) for x in housing[:70])+'\n').encode()
    refs=faces(shaft_root/'quads'/f'{Q_SHAFT}.tsv')
    srcs={x:read_instance(Path(f'{source_prefix}-x{x}.txt')) for x in (31,32,33)}
    maps,posres,uvres=atlas_mapping(srcs[32][2],refs)
    if not np.allclose(srcs[32][2],srcs[33][2],atol=1e-7):raise ValueError('neighbor model differs; separate representation needed')
    native=srcs[31][2]
    # The actual default motor half-shaft must cover same center-axis and same
    # longitudinal span as captured CI, independent of rotational phase.
    if abs(native[:,:,0].min()-.5)>1e-5 or abs(native[:,:,0].max()-1)>1e-5:raise ValueError('native motor shaft extent differs')
    if not np.allclose(np.linalg.norm(native[:,:,1:3]-.5,axis=2),math.sqrt(2)*.125,atol=1e-5):raise ValueError('native motor radius differs')
    moving_data=moving_rows(native,maps)
    h,m=qhash(static),qhash(moving_data)
    if out.exists():raise ValueError('refuse overwrite existing fixture')
    out.mkdir(parents=True)
    shutil.copytree(shaft_root/'quads',out/'quads')
    (out/'quads'/f'{h}.tsv').write_bytes(static);(out/'quads'/f'{m}.tsv').write_bytes(moving_data)
    rows=[f'{SHAFT}#q{Q_SHAFT}',f'{MOTOR}#q{h}',f'{MOTOR}#q{m}']
    (out/'quads/rows.tsv').write_text('\n'.join(rows)+'\n')
    (out/'visual-gallery.tsv').write_text('\n'.join([SHAFT,MOTOR,*rows])+'\n')
    receipt={'housing_hash':h,'motor_hash':m,'shaft_hash':Q_SHAFT,'housing_quads':70,'motor_quads':6,'neighbor_native_mesh_equal':True,
             'source_ci_motor_sha256':sha(Path(str(mc)+'.tsv').read_bytes()),
             'source_models':{str(x):{'instance':v[0],'material':v[1],'sha256':sha(Path(f'{source_prefix}-x{x}.txt').read_bytes())} for x,v in srcs.items()},
             'source_atlas_mapping_max_coordinate_error':uvres,'source_existing_shaft_max_position_error':posres,
             'scope':'actual CI housing 70 quads; actual default Flywheel moving model; captured light field not claimed identical'}
    (out/'fixture-model-receipt.json').write_text(json.dumps(receipt,indent=2)+'\n')
    print(json.dumps(receipt))
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--seed',type=Path,required=True);p.add_argument('--shaft-root',type=Path,required=True);p.add_argument('--source-prefix',type=Path,required=True);p.add_argument('--out',type=Path,required=True)
    a=p.parse_args();build(a.seed,a.shaft_root,a.source_prefix,a.out)
