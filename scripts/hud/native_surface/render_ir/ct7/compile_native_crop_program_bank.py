#!/usr/bin/env python3
"""Lower authenticated source crop operations to immutable geometry programs.
Input resource operations describe source-local crop bounds/translation/skip faces;
source runtime material, face culling and connected texture selection stay separate.
No native model class or block-name dispatch is used by this compiler.
"""
import argparse,hashlib,json,struct
from pathlib import Path
D=((0,-1,0),(0,1,0),(0,0,-1),(0,0,1),(-1,0,0),(1,0,0))
N=('down','up','north','south','west','east')
def sha(x):return hashlib.sha256(x).hexdigest()
def q16(x):
    n=round(x*16)
    if n/16!=x or not -128<=n<=127:raise ValueError('unsupported crop coordinate')
    return n

def descriptor(piece):
    lo,hi,move,skip=piece; a=tuple(map(q16,lo));b=tuple(map(q16,hi));m=tuple(map(q16,move));sk={tuple(x)for x in skip}
    if not sk<=set(D) or any(not 0<=l<h<=16 for l,h in zip(a,b)) or any(not 0<=l+t<h+t<=16 for l,h,t in zip(a,b,m)):raise ValueError('invalid crop operation')
    return (*a,*b,*m,sum(1<<D.index(x)for x in sk))

def uv(normal,pre):
    x,y,z=normal
    if z:r=(z,0,0);u=(0,1,0)
    elif x:r=(0,0,-x);u=(0,1,0)
    else:r=(1,0,0);u=(0,0,-y)
    return (sum(a*b for a,b in zip(pre,r))+int(any(x<0 for x in r)),1-sum(a*b for a,b in zip(pre,u))-int(any(x<0 for x in u)))

def compile_bank(source,oracle):
    programs={}; state_to_id={}; immutable=[]
    for row in source['sourceProceduralGeometry']:
        if not row['outlineCollisionVisualOcclusionExact']:raise ValueError('unqualified native crop shape')
        ds=tuple(descriptor(x)for x in row['rawCropSourceBoxes']);
        if len(ds)>255:raise ValueError('too many crop operations')
        expected=sum(6-d[-1].bit_count()for d in ds)
        if expected!=row['sourceExteriorQuadsBeforeWorldOcclusion']:raise ValueError('source exterior count mismatch')
        if ds not in programs:programs[ds]=len(immutable);immutable.append(ds)
        state_to_id[row['state']]=(row['wireId'],programs[ds])
    q=0;c=0
    for ctx in oracle['actualOriginalSourceContexts']:
        _,idx=state_to_id[ctx['state']];ds=immutable[idx]
        for face in ctx['faces']:
            side=N.index(face['normal']);n=D[side];d=ds[face['cropPiece']];lo=d[:3];hi=d[3:6];m=d[6:9]
            if d[-1]&(1<<side):raise ValueError('original oracle visible skipped crop')
            axis=next(i for i,v in enumerate(n)if v); plane=(hi if n[axis]>0 else lo)[axis]
            for xyz,expected_uv in zip(face['sourcePosition'],face['sourcePreCropUV']):
                point=tuple(q16(x)-t for x,t in zip(xyz,m));
                if point[axis]!=plane or any(not lo[i]<=v<=hi[i] for i,v in enumerate(point)):raise ValueError('native source geometry mismatch')
                if uv(n,tuple(x/16 for x in point))!=tuple(expected_uv):raise ValueError('native source UV mismatch')
                c+=1
            q+=1
    blob=bytearray(b'CRP1');blob+=struct.pack('<HH',len(state_to_id),len(immutable));
    for _,(native_id,program) in sorted(state_to_id.items(),key=lambda x:x[1][0]):blob+=struct.pack('<IH',native_id,program)
    for ops in immutable:
        blob.append(len(ops))
        for d in ops:blob+=struct.pack('<9bB',*d)
    return bytes(blob),{'schema':'cim.native-source-crop-program-bank.v1','sourceRawNativeStates':len(state_to_id),'uniqueSourcePrograms':len(immutable),'sourceCropOperations':sum(map(len,immutable)),'originalNativeGeometryQuads':q,'originalNativeGeometryUvCorners':c,'sourceOutputGeometryTransported':False,'runtimeMaterialSelectionRequired':True,'nativeWorldVisibilityStillSeparate':True,'bankBytes':len(blob),'bankSha256':sha(blob)}

def main():
    a=argparse.ArgumentParser();a.add_argument('source',type=Path);a.add_argument('oracle',type=Path);a.add_argument('out',type=Path);v=a.parse_args();v.out.mkdir(exist_ok=False);source=v.source.read_bytes();oracle=v.oracle.read_bytes();b,r=compile_bank(json.loads(source),json.loads(oracle));r.update(sourceResourceReceiptSha256=sha(source),sourceOriginalGeometryOracleSha256=sha(oracle));(v.out/'source-crop-programs.crp').write_bytes(b);(v.out/'receipt.json').write_text(json.dumps(r,indent=2));print(json.dumps(r))
if __name__=='__main__':main()
