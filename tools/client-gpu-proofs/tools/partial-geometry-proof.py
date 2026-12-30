#!/usr/bin/env python3
"""Actual native source partial model geometry -> compact raw-state ray intersection proof.
No synthetic meshes; CPU and independent oracle compare source native triangles.
No source-world contextual, alpha-pass, or stock GPU visual claim yet.
"""
import json, math, hashlib, struct, random
from pathlib import Path
import numpy as np
import argparse
arg=argparse.ArgumentParser();arg.add_argument('run',type=Path);arg.add_argument('--texture-manifest',type=Path,required=True);arg.add_argument('--registry-sha256',required=True);a=arg.parse_args();w=a.run.resolve()
out=w/'partial-geometry';out.mkdir(exist_ok=True)
wanted=['create:andesite_ladder','minecraft:oak_slab','minecraft:oak_stairs','minecraft:lever','minecraft:wall_torch']
selected={}
for l in (w/'states.jsonl').open():
    x=json.loads(l)
    n=x.get('canonical','').split('[')[0]
    if n not in wanted or n in selected or x.get('fluid') or x.get('blockEntity') or not x.get('baseModel') or x.get('differsBetweenSeeds') or x.get('modelClass')!='net.minecraft.client.resources.model.SimpleBakedModel':continue
    selected[n]=x
assert set(selected)==set(wanted)
want={x['baseGeometry0'] for x in selected.values()}
models={}
for l in (w/'base-geometry-bank.jsonl').open():
    x=json.loads(l)
    if x['sha256'] in want:models[x['sha256']]=x['geometry']
    if len(models)==len(want):break
atlas={x['name']:x['spriteId'] for x in json.loads(a.texture_manifest.read_text())}
def f(bits):return struct.unpack('>f',struct.pack('>I',bits&0xffffffff))[0]
def d(v,n):
    if not 0<=v<192**n:raise ValueError((v,n))
    a=bytearray(n)
    for i in range(n-1,-1,-1):a[i]=v%192;v//=192
    return bytes(a)
def ud(a):
    x=0
    for v in a:
        assert v<192;x=x*192+v
    return x
def bits(x):return struct.unpack('>I',struct.pack('>f',x))[0]
layers=['solid','cutout','cutout_mipped','translucent'];directions=['down','up','north','south','west','east'];buckets=['unculled',*directions]
palette={};programs=[];qbank=[];srcmap={};stats={}
for pid,(name,state) in enumerate(selected.items(),1):
    g=models[state['baseGeometry0']]
    start=len(qbank);nonaxis=0;outside=0;minimum=0.;maximum=1.
    for qi,q in enumerate(g['quads']):
        raw=q['rawPackedVertices'];pos=[tuple(f(x) for x in raw[i:i+3]) for i in range(0,32,8)]
        minimum=min(minimum,*[v for p in pos for v in p]);maximum=max(maximum,*[v for p in pos for v in p])
        if any(v<0 or v>1 for p in pos for v in p):outside+=1
        if not any(max(p[j] for p in pos)-min(p[j] for p in pos)<1e-6 for j in range(3)):nonaxis+=1
        u0,v0,u1,v1=q['sourceAtlasBounds']
        # Actual source UV normalized to its exact original sprite; full packed source bits remain in general bank.
        vertices=[]
        for i,p in zip(range(0,32,8),pos):
            uv=((f(raw[i+4])-u0)/(u1-u0),(f(raw[i+5])-v0)/(v1-v0))
            attrs=[bits(x) for x in (*p,*uv)]
            for a in attrs:
                if a not in palette:palette[a]=len(palette)
            vertices.append(attrs)
        qbank.append(dict(spriteId=atlas[q['sprite']],layer=layers.index(q['layer']),bucket=buckets.index(q['bucket']),direction=directions.index(q['direction']),tint=q['tint'],shade=q['shade'],vertices=vertices))
    # Out-of-owner-cell models require neighborhood traversal; explicitly refuse.
    stats[name]=dict(nativeId=state['nativeId'],canonical=state['canonical'],quadCount=len(qbank)-start,nonAxisQuads=nonaxis,outsideCellQuads=outside)
    assert minimum>=-1.0 and maximum<=2.0,(name,minimum,maximum)
    stats[name]["minimumCoordinate"]=minimum;stats[name]["maximumCoordinate"]=maximum
    programs.append(dict(programId=pid,wireId=state['nativeId']+1,sourceGeometrySha=state['baseGeometry0'],start=start,count=len(qbank)-start,ambientOcclusion=g['ambientOcclusion'],name=name))
    srcmap[name]=pid
print('source partial geometry',json.dumps(stats))
# Numeric raw map, state dictionary 0 unknown, 1 air, then actual original state IDs.
SIDE=12;N=SIDE**3;OFFSET=128;cells=np.ones((SIDE,SIDE,SIDE),dtype=np.int32)
scene=[(3,3,3,wanted[0]),(7,3,3,wanted[1]),(3,3,7,wanted[2]),(7,3,7,wanted[3]),(5,6,5,wanted[2]),(9,6,5,wanted[4])]
for x,y,z,name in scene:cells[y,z,x]=srcmap[name]+1
ids=[0,1]+[x['wireId'] for x in programs]
state_bank=b''.join(d(i,3) for i in ids)
encoded_cells=b''.join(d(int(i),2) for i in cells.reshape(-1))
assert all(ud(encoded_cells[2*i:2*i+2])==int(v) for i,v in enumerate(cells.reshape(-1)))
words=list(palette)
pdigits=1 if len(words)<=192 else 2
quadenc=bytearray()
for q in qbank:
    quadenc+=d(q['spriteId'],2)+d(q['layer'],1)+d(q['bucket'],1)+d(q['direction'],1)+d(q['tint']+1,2)+d(int(q['shade']),1)
    for v in q['vertices']:
        for a in v:quadenc+=d(palette[a],pdigits)
rowlen=8+20*pdigits
assert len(quadenc)==rowlen*len(qbank)
palettebin=b''.join(d(a,5) for a in words)
programbin=b''.join(d(p['wireId'],3)+d(p['start'],2)+d(p['count'],2)+d(int(p['ambientOcclusion']),1) for p in programs)
stateoff=OFFSET+len(encoded_cells);programoff=stateoff+len(state_bank);paletteoff=programoff+len(programbin);quadoff=paletteoff+len(palettebin);used=quadoff+len(quadenc)
assert used<16384
header=bytearray(OFFSET);header[:8]=bytes([169,17,142,38,95,156,61,187]);header[8]=50
for i,v in enumerate([stateoff,programoff,paletteoff,quadoff,len(ids),len(programs),len(words),len(qbank),rowlen,pdigits,used]):header[9+2*i:11+2*i]=d(v,2)
registry=bytes.fromhex(a.registry_sha256)
header[32:96]=b''.join(d(v,2) for v in registry)
page=bytes(header)+encoded_cells+state_bank+programbin+palettebin+quadenc+bytes(16384-used)
(out/'partial-state-geometry.symbols').write_bytes(page)
# Verify full raw native vertex data recovered from numeric page.
checks=0;decoded=[]
for i,q in enumerate(qbank):
    p=quadoff+i*rowlen
    vv=[]
    for j in range(4):
        attrs=[]
        for k in range(5):
            off=p+8+(j*5+k)*pdigits;idx=ud(page[off:off+pdigits]);b=ud(page[paletteoff+idx*5:paletteoff+idx*5+5])
            assert b==q['vertices'][j][k];checks+=1;attrs.append(f(b))
        vv.append(attrs)
    decoded.append(np.asarray(vv,dtype=np.float64))
# Independent brute force ray oracle on all source native model triangles.
triangles=[];cell_models={}
for x,y,z,name in scene:
    pid=srcmap[name];p=programs[pid-1];cell_models[x,y,z]=[]
    for qi in range(p['start'],p['start']+p['count']):
        v=decoded[qi][:,:3]+np.array([x,y,z])
        for t,inds in enumerate(((0,1,2),(2,3,0))):
            a,b,c=v[list(inds)]
            idx=len(triangles);triangles.append((a,b,c,qi,pid));cell_models[x,y,z].append(idx)
a=np.array([v[0] for v in triangles]);b=np.array([v[1] for v in triangles]);c=np.array([v[2] for v in triangles])
e1=b-a;e2=c-a
def brute(O,D):
    # Independent ray-plane + barycentric dot-product reference.
    n=np.cross(e1,e2);den=n@D;valid=np.abs(den)>1e-11
    t=np.divide(np.einsum('ij,ij->i',n,a-O),den,out=np.full(len(n),np.inf),where=valid)
    P=O+t[:,None]*D;dv=P-a
    aa=np.einsum('ij,ij->i',e1,e1);bb=np.einsum('ij,ij->i',e2,e2);ab=np.einsum('ij,ij->i',e1,e2)
    xx=np.einsum('ij,ij->i',dv,e1);yy=np.einsum('ij,ij->i',dv,e2);det=aa*bb-ab*ab
    u=np.divide(bb*xx-ab*yy,det,out=np.full(len(n),-1.),where=abs(det)>1e-16);v=np.divide(aa*yy-ab*xx,det,out=np.full(len(n),-1.),where=abs(det)>1e-16)
    hit=valid&(t>=0)&(u>=-1e-9)&(v>=-1e-9)&(u+v<=1+1e-9)
    if not hit.any():return math.inf,-1
    t[~hit]=np.inf;i=int(np.argmin(t));return float(t[i]),i
def cell_hit(O,D,indices,lo,hi):
    best=math.inf;idx=-1
    for i in indices:
        # Moller-Trumbore independent of brute ray-plane algorithm.
        p=np.cross(D,e2[i]);det=np.dot(e1[i],p)
        if abs(det)<1e-11:continue
        inv=1/det;s=O-a[i];u=np.dot(s,p)*inv
        if not -1e-9<=u<=1+1e-9:continue
        q=np.cross(s,e1[i]);v=np.dot(D,q)*inv
        if v< -1e-9 or u+v>1+1e-9:continue
        t=np.dot(e2[i],q)*inv
        if lo-1e-7<=t<=hi+1e-7 and t<best:best=float(t);idx=i
    return best,idx
def dda(O,D,neighbors=True):
    low=np.divide(-O,D,out=np.full(3,-np.inf),where=D!=0);high=np.divide(SIDE-O,D,out=np.full(3,np.inf),where=D!=0)
    if any((D==0)&((O<0)|(O>SIDE))):return math.inf,-1
    lo=max(0,float(np.min([np.max(np.minimum(low,high))])));hi=float(np.min(np.maximum(low,high)))
    if hi<lo:return math.inf,-1
    pos=O+D*(lo+1e-8);cell=np.clip(np.floor(pos).astype(int),0,SIDE-1);step=np.sign(D).astype(int)
    delta=np.divide(1,np.abs(D),out=np.full(3,np.inf),where=D!=0)
    nxt=np.divide(cell+(step>0)-O,D,out=np.full(3,np.inf),where=D!=0)
    for _ in range(3*SIDE+4):
        if any(cell<0) or any(cell>=SIDE) or lo>hi:return math.inf,-1
        k=int(np.argmin(nxt));end=min(float(nxt[k]),hi)
        if neighbors:
            # One-cell source geometry halo. All candidate geometry remains original and local;
            # surrounding raw owner cells are consulted by DDA, not an uploaded server mesh.
            candidates=[]
            for dy in (-1,0,1):
                for dz in (-1,0,1):
                    for dx in (-1,0,1):
                        candidates.extend(cell_models.get((int(cell[0])+dx,int(cell[1])+dy,int(cell[2])+dz),[]))
        else:candidates=cell_models.get(tuple(cell),[])
        tp,i=cell_hit(O,D,candidates,lo,end)
        if i>=0:return tp,i
        lo=float(nxt[k]);nxt[k]+=delta[k];cell[k]+=step[k]
    return math.inf,-1
rng=np.random.default_rng(95413);rays=0;hits=0;error=0.;coverage=None;naive_mismatch=0
from collections import Counter
coverage=Counter()
seeded=[]
for view in [np.array([6.,5.,-3.]),np.array([15.,7.,6.]),np.array([-3.,8.,8.]),np.array([6.,15.,6.])]:
    for j in range(1024):
        target=np.array([6.,4.5,6.])+rng.uniform(-4,4,3);direction=target-view;direction/=np.linalg.norm(direction)
        tb,ib=brute(view,direction);td,id=dda(view,direction);tn,inn=dda(view,direction,False);rays+=1
        if (ib<0)!=(inn<0) or (ib>=0 and inn>=0 and abs(tb-tn)>1e-7):naive_mismatch+=1
        assert (ib<0)==(id<0),(view,direction,tb,td)
        if ib>=0:
            assert abs(tb-td)<1e-7,(tb,td)
            assert triangles[ib][3:]==triangles[id][3:],(ib,id)
            hits+=1;error=max(error,abs(tb-td));coverage[programs[triangles[id][4]-1]['name']]+=1
        seeded.append([*view.tolist(),*direction.tolist(),td if id>=0 else -1,triangles[id][3] if id>=0 else -1])
(out/'ray-fixtures.json').write_text(json.dumps(seeded,separators=(',',':')))
proof=dict(nativeSourcePrograms=stats,rawCells=N,sourceStateIds=ids,uniqueLocalCoordinateUvWords=len(words),quadRecordSymbols=rowlen,localQuads=len(qbank),totalMapSymbols=used,exactOriginalAttributeChecks=checks,independentRayComparisons=rays,nonvacuousHits=hits,maxDistanceError=error,naiveOwnCellTraversalMismatches=naive_mismatch,oneCellGeometryHalo=True,hitCoverage=dict(coverage),scope='Actual title-screen native source base partial geometry in compact numeric map; isolated direct ray test, two-sided geometry only; no native stock GPU, cutout alpha, source-world context, out-of-cell beyond one-cell halo, or lighting parity claimed.')
(out/'proof.json').write_text(json.dumps(proof,indent=2,sort_keys=True)+'\n')
print(json.dumps(proof,indent=2))
