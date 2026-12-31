#!/usr/bin/env python3
"""CPU-only generic source depth draw cohort qualification. Geometry oracle stays local."""
import argparse,hashlib,json,math,struct,pathlib,zipfile,io,itertools
from PIL import Image
F=lambda x:struct.unpack('<f',struct.pack('<i',x))[0]
D=lambda x:struct.unpack('<d',struct.pack('<q',x))[0]
sha=lambda b:hashlib.sha256(b).hexdigest()
EPS=5e-7

def oriented_match(source,target,tolerance=EPS):
    """Preserve native QUADS vertex winding AND original triangulation diagonal.
    An even cyclic rotation is legal (same diagonal); odd rotation would alter
    nonplanar face triangulation and is deliberately refused."""
    if len(source)!=len(target) or len(source)%4: return None
    n=len(source)//4
    edges=[]
    for f in range(n):
        choices=[]
        for t in range(n):
            for shift in (0,2):
                err=max(abs(source[4*f+k][c]-target[4*t+(k+shift)%4][c]) for k in range(4) for c in range(3))
                if err<=tolerance: choices.append((err,t,shift))
        if not choices:return None
        edges.append(sorted(choices))
    # Bipartite exact face assignment; no duplicate target faces are accepted.
    assignment={}
    def augment(f,seen):
        for err,t,shift in edges[f]:
            if t in seen:continue
            seen.add(t)
            old=assignment.get(t)
            if old is None or augment(old[0],seen):
                assignment[t]=(f,err,shift);return True
        return False
    if not all(augment(f,set()) for f in range(n)):return None
    return sorted(((f,t,shift,err) for t,(f,err,shift) in assignment.items()))

def xyz(raw,stride):return [struct.unpack_from('<fff',raw,i) for i in range(0,len(raw),stride)]
def target_xyz(d):return [tuple(map(F,v))for v in d['positionsF32Bits']]
def check(x,msg):
    if not x:raise ValueError(msg)

def source_state(j):
    """Fixture adapter verifies actual original 1.21.1 native field/accessor proof.
    No source actor registry name conditions. New original native layouts refuse."""
    check(j['actualNativeSingleSourceRendererInvocation'], 'original native callback missing')
    check(j['sourceCurrentPosition']==j['sourcePreviousPosition']==j['sourceInterpolatedPosition'],'source moving interpolation not qualified')
    check(j['sourceVelocity']==[0,0,0] and not j['sourceInWater'] and not j['sourceInvisible'],'only held native dry pose is qualified')
    st=j['sourceNativeEntityEnumResourceStateFields']
    check(st['net.minecraft.world.entity.vehicle.Boat.status']['sourceEnumName']=='ON_LAND' and st['net.minecraft.world.entity.vehicle.Boat.oldStatus']['sourceEnumName']=='ON_LAND','original water state not qualified')
    fs=j['sourceNativeEntityPrimitiveStateFields']
    check(F(fs['net.minecraft.world.entity.vehicle.Boat.bubbleAngle'])==F(fs['net.minecraft.world.entity.vehicle.Boat.bubbleAngleO'])==0,'source bubble animation not qualified')
    syn=j['sourceNativeSyncedData']['sourceNativeDataValues']
    source_wire={d['sourceAccessorId']:d['sourceSourceWireHex'] for d in syn}
    # Original source VehicleEntity/Boat accessor layout (verified actual raw receipt).
    check(all(source_wire.get(k)==v for k,v in {8:'080100',9:'090101',10:'0a0300000000',12:'0c0800',13:'0d0800',14:'0e0100'}.items()),'source hurt/paddle/bubble state refused')
    check(j['sourceOnGround'],'source dry onGround required')
    check(F(j['actualNativeRendererYawBits'])==F(j['sourceYawPitchF32Bits'][0])==F(j['sourceYawPitchF32Bits'][2]),'source yaw changing')
    check(F(j['sourceYawPitchF32Bits'][1])==F(j['sourceYawPitchF32Bits'][3])==0,'source pitch unsupported')
    return {'held':True,'sourceOriginalWaterStatus':'ON_LAND','sourceMaskSubmitted':True,'sourceYaw':F(j['actualNativeRendererYawBits']),'position':j['sourceCurrentPosition'],'sourceHurtTime':0,'sourceDamage':0,'sourceHurtDir':1,'sourcePaddles':[False,False],'sourceBubble':0}

def oracle(sdir,j,typed):
    src=next(x for x in j['actualNativeSourceRendererOracles'] if x['sourceOracleBufferOrdinal']==typed['actualSourceBufferOrdinal'])
    raw=(sdir/src['sourceActualRendererOracleMeshFile']).read_bytes()
    check(sha(raw)==src['sourceActualRendererOracleMeshSha256']==typed['sourceRawOracleDigest'],'source raw mesh digest')
    check(len(raw)==typed['sourceRawOracleVertexCount']*typed['contract']['nativeStride'],'source extent')
    return raw

def main():
    p=argparse.ArgumentParser()
    p.add_argument('source_dir',type=pathlib.Path);p.add_argument('ledger',type=pathlib.Path);p.add_argument('native_probe',type=pathlib.Path);p.add_argument('stock_jar',type=pathlib.Path);p.add_argument('base_pack',type=pathlib.Path);p.add_argument('output',type=pathlib.Path)
    a=p.parse_args();a.output.mkdir(exist_ok=True,parents=True)
    source_bytes=(a.source_dir/'actual-source-entity-frames.json').read_bytes()
    source=json.loads(source_bytes)
    census_bytes=(a.source_dir/'actual-source-entity-renderer-census.json').read_bytes();census=json.loads(census_bytes)
    check(census['actualRegisteredRenderers']==len(census['registered']) and len(census['registered'])+len(census['unregistered'])==census['sourceNativeEntityTypes'],'source registry incomplete')
    known_names=set(census['registered'])|set(census['unregistered'])
    src={(x['sourceUUID'],x['sourceFrame']):x for x in source}
    ledger=json.loads(a.ledger.read_bytes());target=json.loads(a.native_probe.read_bytes())
    l={(x['sourceUUID'],x['sourceFrame']):x for x in ledger['frames']}
    results=[];reserved={}
    for target_row in target['actualNativeCpuRendererProbes']:
        key=(target_row['sourceUUID'],target_row['sourceFrame']);j=src[key];r=l[key]
        check(j['sourceLifetime']==r['sourceLifetime']==census['sourceLifetime'],'source lifetime mismatch')
        state=source_state(j)
        draws=r['sourceTypedBuffers'];depth=[x for x in draws if x['contract']['operation']=='depth-only'];body=[x for x in draws if x['contract']['operation']=='textured-opaque-or-cutout']
        check(len(depth)==len(body)==1 and len(draws)==2,'complete source cohort differs')
        dc=depth[0]['contract'];bc=body[0]['contract']
        check(dc['primitive']=='QUADS' and dc['nativeStride']==12 and dc['nativeCull'] and dc['nativeDepthTest']=='<=' and dc['nativeWriteDepth'] and not dc['nativeWriteColor'] and not dc['nativeLightmap'] and not dc['nativeOverlay'] and dc['sourceTexture']['sourceResourceBinding']=='none','depth contract refused')
        check(bc['primitive']=='QUADS' and bc['nativeStride']==36 and not bc['nativeCull'] and bc['nativeBlend']=='none' and bc['nativeWriteColor'] and bc['nativeWriteDepth'],'source body contract refused')
        rq=r['actualOriginalBufferRequests'];check([x['typedOperationId'] for x in rq]==[body[0]['typedOperationId'],depth[0]['typedOperationId']],'raw source cohort request order changed')
        dm=oracle(a.source_dir,j,depth[0]);bm=oracle(a.source_dir,j,body[0])
        sv,bv=xyz(dm,12),xyz(bm,36)
        candidates=[]
        for cand in target_row['candidates']:
            native=cand['nativeNormalDraws'];check(len(native)==2 and not native[0]['isExactNativeMaskModel'] and native[1]['isExactNativeMaskModel'],'native target cohort order')
            check(cand['invisibleDrawCount']==2 and cand['submergedDrawCount']==1,'native target invisible/water branch')
            packet=cand['actualNativeCodecPacketProof'];name=packet['nativeType']
            check(name not in known_names,'native target carrier identity exists in original source registry')
            mask_match=oriented_match(sv,target_xyz(native[1])); body_match=oriented_match(bv,target_xyz(native[0]))
            if mask_match is None or body_match is None:continue
            uv=[struct.unpack_from('<ff',bm,i+16)for i in range(0,len(bm),36)]
            tuv=[tuple(map(F,v)) for v in native[0]['uvF32Bits']]
            uvmax=max(abs(uv[f*4+k][h]-tuv[t*4+(k+sh)%4][h])for f,t,sh,e in body_match for k in range(4) for h in range(2))
            if uvmax!=0:continue
            box=j['sourceNativeEntityStructuredRawInputs']['net.minecraft.world.entity.Entity.bb']['rawValues']
            aabb=[D(box[v])for v in ('minX','minY','minZ','maxX','maxY','maxZ')]
            check(packet['nativeAabb']==aabb,'source actor AABB differs')
            check(native[0]['nativeBodyShaderDefines'].get('ALPHA_CUTOUT')=='0.1','native transparent texture will not discard all hull fragments')
            source_mat=bc['sourceTexture'];check(source_mat['sourceResourceBinding']=='immutable-resource' and source_mat['sourceSHA256'],'native source body texture not resolved')
            texture=native[0]['nativeTextureArgument'];ns,path=texture.split(':',1); png_path=f'assets/{ns}/{path}'
            descriptor={'nativeType':name,'nativeTypeId':packet['nativeTypeId'],'targetTexture':png_path,'sourceRegistryLifetime':census['sourceLifetime'],'targetNativeBodyPipeline':native[0]['nativeBodyPipeline']}
            reserved[name]=descriptor
            candidates.append({'carrier':descriptor,'sourceDepthQuads':len(sv)//4,'sourceHullQuads':len(bv)//4,'sourceMaskMaxPositionError':max(e for _,_,_,e in mask_match),'sourceHullMaxPositionError':max(e for _,_,_,e in body_match),'sourceHullUvMaxError':uvmax,'sourceAabbBitExact':packet['nativeAabb']==aabb,'sourceMaterial':source_mat,'privateNativeCodecPacketProof':packet,'sourceGeometryCandidateOnly':True})
        check(len(candidates)==1,'native geometry/material matching carrier must be unique')
        results.append({'sourceUUID':key[0],'sourceFrame':key[1],'sourceTypeProvenanceOnly':j['sourceTypeId'],'state':state,'candidate':candidates[0]})
    check(len(results)==12 and len(reserved)==2,'actual source coverage')
    # Negative controls for generic ordered geometry admission.
    q=[(0.,0.,0.),(1.,0.,0.),(1.,1.,0.),(0.,1.,0.)]
    check(oriented_match(q,q) is not None,'identity')
    check(oriented_match(q,list(reversed(q))) is None,'reverse winding accepted')
    check(oriented_match(q,q[1:]+q[:1]) is None,'altered diagonal accepted')
    check(oriented_match(q+q,q+[(x,y,z+1)for x,y,z in q]) is None,'duplicate face accepted')
    check(oriented_match(q,[(x,y,z+1e-4)for x,y,z in q]) is None,'different source shape accepted')
    descriptors=target['targetDescriptors'];check(target['postDepthState']=='null','post descriptor unexpectedly depth writes')
    for route in ['WATER_MASK','OIT_WATER_MASK']:
        d=next(x for x in descriptors if x['route']==route);check(d['depthWrite'] and d['cull'] and d['textures']=='[]' and (d['colorStates']=='[]' or 'writeMask=0' in d['colorStates']),'native depth pipeline mismatch')
    # Explicit noncommutativity witness: two alpha layers with depth write.
    # These are basic blend controls, not source game rendered pixels.
    def blend(c,s,a):return [s[i]*a+c[i]*(1-a)for i in range(3)]
    black=[0.,0.,0.];red=[1.,0.,0.];blue=[0.,0.,1.]
    old_far_then_near=blend(blend(black,red,.5),blue,.5)
    old_near_then_far=blend(black,blue,.5) # far fails depth test
    check(old_far_then_near!=old_near_then_far,'source ordered alpha counterexample')
    # Stock pack override only two target-only entity textures; verify no masked
    # stable candidate entries (including active overlays) or rewritten entity shader.
    base_bytes=a.base_pack.read_bytes();stock_bytes=a.stock_jar.read_bytes()
    with zipfile.ZipFile(a.stock_jar) as stock,zipfile.ZipFile(a.base_pack) as base:
        entries=base.namelist();changes={}
        metadata=json.loads(base.read('pack.mcmeta'))
        required=[v['targetTexture'] for v in reserved.values()]
        for asset in required:
            check(not any(n==asset or n.endswith('/'+asset) for n in entries),'candidate already overrides reserved texture')
            original=stock.read(asset)
            with Image.open(io.BytesIO(original)) as im:
                sizes=im.size
            buf=io.BytesIO();Image.new('RGBA',sizes,(0,0,0,0)).save(buf,format='PNG');replacement=buf.getvalue()
            with Image.open(io.BytesIO(replacement)) as im:check(im.mode=='RGBA' and im.getchannel('A').getextrema()==(0,0),'opaque reserved pixel')
            changes[asset]=replacement
            for v in reserved.values():
                if v['targetTexture']==asset:
                    v.update({'originalTargetTextureSHA256':sha(original),'transparentTargetTextureSHA256':sha(replacement),'dimensions':list(sizes)})
        for asset in ['assets/minecraft/shaders/core/entity.fsh','assets/minecraft/shaders/core/entity.vsh']:
            current=stock.read(asset)
            for n in entries:
                if n==asset or n.endswith('/'+asset):check(base.read(n)==current,'current candidate rewrites native body entity shader; transparent proof invalid')
        with zipfile.ZipFile(a.output/'CIM-RESERVED-NATIVE-DEPTH-CARRIER-QA.zip','w',zipfile.ZIP_DEFLATED) as z:
            z.writestr('pack.mcmeta',json.dumps({'pack':metadata['pack']}))
            for n,b in sorted(changes.items()):z.writestr(n,b)
    receipt={'schema':'cim.native-reserved-depth-route-qualification.v1','actualSourceFrameSHA256':sha(source_bytes),'actualSourceRegistryReceiptSHA256':sha(census_bytes),'actualTargetProbeSHA256':sha(a.native_probe.read_bytes()),'actualStockClientSHA1':hashlib.sha1(stock_bytes).hexdigest(),'actualStableBaseSHA1':hashlib.sha1(base_bytes).hexdigest(),'actualSourceRegistryCount':len(known_names),'reservedTargetOnlyIds':list(reserved.values()),'nativeGeometryCohorts':results,'sourceTypeNeverDispatchKey':True,'actualNativeDepthMaskVertices':sum(x['candidate']['sourceDepthQuads']*4 for x in results),'actualNativeHullVertices':sum(x['candidate']['sourceHullQuads']*4 for x in results),'stockPostNoDepthWrite':True,'orderedAlphaCounterexample':{'farThenNear':old_far_then_near,'nearThenFar':old_near_then_far},'transparentOverlaySHA1':hashlib.sha1((a.output/'CIM-RESERVED-NATIVE-DEPTH-CARRIER-QA.zip').read_bytes()).hexdigest(),'limitations':['geometry CPU qualification only: actual graphics not launched','transparent carrier requires source opaque body native depth phase before mask','client packet carrier is pickable/collidable: must be actual existing actor proxy alias, no duplicate collision or unauthenticated interaction','dry held source only; target world fluid state controls native mask; wet, motion, and actual packet delivery unverified','invisible target carrier native shadow suppressed; separate original source shadow must remain','full native body candidate UV and geometry exact to specified epsilon, original texture/normal/light/overlay/material and source shadows still require exact rendering parity','new source registry generation must recertify reserved type absence and actual geometry','ordered alpha original draw order requires original source flush/sort authority and a non-OIT exact native target route or independent compositor; default target OIT cannot generally preserve semantics'],'productionAdmission':False}
    (a.output/'native-depth-route-qualification.json').write_text(json.dumps(receipt,indent=2))
    print('PASS native geometry cohorts',len(results),'mask vertices',receipt['actualNativeDepthMaskVertices'],'hull vertices',receipt['actualNativeHullVertices'],'target-only types',list(reserved),'private overlay',receipt['transparentOverlaySHA1'])
if __name__=='__main__':main()
