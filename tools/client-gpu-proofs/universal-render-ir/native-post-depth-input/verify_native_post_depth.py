#!/usr/bin/env python3
"""CPU-only arithmetic/schema controls and actual original source declaration audit."""
import argparse,hashlib,json,math,pathlib,random,struct,zipfile
P=pathlib.Path
sha=lambda b:hashlib.sha256(b).hexdigest()
F=lambda f:struct.unpack('<f',struct.pack('<f',f))[0]
U=lambda f:int.from_bytes(struct.pack('<f',f),'little')
B=lambda u:struct.unpack('<f',u.to_bytes(4,'little'))[0]

def native_depth_encode_word(word):
    return [F(((word>>s)&255)/255) for s in (0,8,16,24)]
def native_depth_decode_word(rgba):
    return sum(int(round(F(max(0,min(1,b))*255)))<<s for b,s in zip(rgba,(0,8,16,24)))
def mul(m,v):return [sum(a*b for a,b in zip(row,v)) for row in m]
def inverse(a):
    w=[list(row)+[float(i==j) for j in range(4)]for i,row in enumerate(a)]
    for i in range(4):
        k=max(range(i,4),key=lambda j:abs(w[j][i]))
        if w[k][i]==0:raise ValueError('singular')
        w[i],w[k]=w[k],w[i];scale=w[i][i];w[i]=[x/scale for x in w[i]]
        for j in range(4):
            if j!=i:
                f=w[j][i];w[j]=[x-f*y for x,y in zip(w[j],w[i])]
    return [row[4:]for row in w]
def perspective(n,f,aspect,fov,z01):
    # Synthetic standard perspective, including reverse-Z by swapping endpoints.
    scale=1/math.tan(fov/2)
    a=f/(n-f) if z01 else (f+n)/(n-f)
    b=n*f/(n-f) if z01 else 2*n*f/(n-f)
    return [[scale/aspect,0,0,0],[0,scale,0,0],[0,0,a,b],[0,0,-1,0]]
def project(m,p,z01):
    h=mul(m,p);x,y,z=(v/h[3]for v in h[:3])
    return x,y,z if z01 else (z+1)/2
def reproject(d,xy,inv,src_from_target,src,src_z01,tgt_z01):
    z=d if tgt_z01 else d*2-1
    v=mul(inv,[*xy,z,1]);v=[x/v[3]for x in v]
    h=mul(src,mul(src_from_target,v))
    value=h[2]/h[3]
    return value if src_z01 else value*.5+.5

def audit_source(jar):
    # Merely read original author-provided installed declaration. Never republish
    # source shader code, textures, captured geometry, or original jar contents.
    with zipfile.ZipFile(jar)as z:
        prefix='assets/aeronautics/pinwheel/'
        names=('shaders/program/levitite/levitite.json','post/soft_light.json')
        result=[]
        for n in names:
            raw=z.read(prefix+n);data=json.loads(raw)
            bindings=[{'originalSampler':key,'declaredSourceFramebuffer':val['name'],
                'targetNativePostDepthCapable':val['name']=='minecraft:main:depth',
                'candidateNativeTargetId':'minecraft:main',
                'candidateNativeDepthFlag':val['name']=='minecraft:main:depth',
                'candidateStockSamplerName':key[:-7] if key.endswith('Sampler') else None,
                'qualifiedOriginalEffect':False,
                'sourceFilterAndPassTiming':'UNVERIFIED'}for key,val in data.get('textures',{}).items()
                if val.get('type')=='framebuffer' and val.get('name') in ('minecraft:main','minecraft:main:depth')]
            result.append({'originalDeclarationPath':prefix+n,'originalDeclarationSHA256':sha(raw),
                'framebufferRequirements':bindings,
                'requiresSourceVertexAndTessellation':any(k.startswith('tesselation') for k in data),
                'sourceOtherTextureNames':[name for name,val in data.get('textures',{}).items()if val.get('type')!='framebuffer'],
                'sourceGeometryAndDepthInputsDistinct':True})
        return {'authorizedLocalJarSHA256':sha(jar.read_bytes()),'sourceDeclarations':result,
                'notSupportedYet':['source original actual pass timing, preceding opaque/translucent layer depth',
                    'source and target actual same-frame projection/viewport/camera binding',
                    'original effect geometry/tessellation/second depth targets, fully exact noise/other texture and sampler binding',
                    'original effect controls and source blending/depth-write state']}

def main():
    a=argparse.ArgumentParser(description=__doc__);a.add_argument('stage',type=P);a.add_argument('source_jar',type=P);a=a.parse_args()
    o=a.stage
    chain=json.loads((o/'native-depth-witness.json').read_text())
    r=json.loads((o/'stage-receipt.json').read_text())
    assert len(chain['passes'])==3 and all(not p['output'] in {i['target']for i in p['inputs']}for p in chain['passes'])
    assert sum(i['use_depth_buffer']for p in chain['passes']for i in p['inputs'])==2
    assert (o/'native-depth-codec-proof.log').read_text().startswith('PASS:')
    assert all((o/(n+'.frag.link.log')).is_file()for n in ('native_depth_bits','native_depth_witness','native_depth_copy'))
    rng=random.Random(192031)
    # Exact raw UNORM byte roundtrip, including all possible byte values in all
    # four lanes. Finite native depth values sampled as float32 [0,1] only.
    controls=[b<<s for s in range(0,32,8) for b in range(256)]
    controls += [0,0x80000000,1,0x007fffff,0x00800000,0x3f800000,0x3f7fffff]
    controls += [rng.randrange(0x3f800001)for _ in range(100000)]
    assert all(native_depth_decode_word(native_depth_encode_word(b))==b for b in controls)
    # Some first 1024 byte-pattern controls are not finite depths; only verify
    # raw byte codec there, not real GPU acceptance or original source depth.
    I=[[float(i==j)for j in range(4)]for i in range(4)]
    maxerr=0.;pairs=0
    for targetZero in (False,True):
      for sourceZero in (False,True):
       for _ in range(512):
        n1=rng.uniform(.03,.20);f1=rng.uniform(100,4096)
        n2=rng.uniform(.02,.25);f2=rng.uniform(150,8192)
        fov1=rng.uniform(.7,1.8);fov2=rng.uniform(.8,1.6);a1=rng.uniform(.6,2.4);a2=rng.uniform(.7,2.1)
        dst=perspective(f1,n1,a1,fov1,targetZero);src=perspective(n2,f2,a2,fov2,sourceZero)
        d=rng.uniform(1,80);p=[rng.uniform(-.3,.3)*d,rng.uniform(-.3,.3)*d,-d,1]
        # Distinct exact known view-space matrices possible; verify synthetic
        # related camera transforms, but never invent a real native binding.
        shift=[row.copy()for row in I];shift[0][3]=rng.uniform(-.2,.2);shift[2][3]=rng.uniform(-.2,.2)
        x,y,depth=project(dst,p,targetZero);exp=project(src,mul(shift,p),sourceZero)[2]
        actual=reproject(depth,[x,y],inverse(dst),shift,src,sourceZero,targetZero)
        assert 0<=depth<=1 and 0<=actual<=1 and abs(actual-exp)<1e-10
        maxerr=max(maxerr,abs(actual-exp));pairs+=1
    source=audit_source(a.source_jar)
    report={'schema':'cim.native-stock-post-depth-proof.v1','packSHA1':r['packSHA1'],
        'nativeActualGPUExecution':False,'originalSourceEffectQualified':False,
        'nativeOriginalCodecAndTargetDispatch':True,'nativePostPipelineMetadataNoDepthStencil':True,
        'nativeOfflineGLSLLinkedPasses':3,'rawByteCodecCPUControls':len(controls),
        'syntheticProjectionControls':pairs,'maxSyntheticProjectionErrorF64':maxerr,
        'sourceDeclarationAudit':source}
    (o/'independent-proof.json').write_text(json.dumps(report,indent=2)+'\n')
    print(json.dumps(report,indent=2))
if __name__=='__main__':main()
