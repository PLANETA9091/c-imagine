#!/usr/bin/env python3
"""Actual original terrain BakedQuad → compact CIJ1/GIK1 bank adapter.

Source native static and moving capture programs are immutable resources,
not runtime selected geometry or baked lighting. Current GIK1 mode 1 is
PRIVATE raw-material/geometry diagnostic only at the exact captured source
context; data-only mode 0 for partial, partition order, tint and missing
source-lifetime dependencies. No final source lighting/color is published.
Raw source optics, quad rules, and original rigid pose/era inputs accompany
each bank for a separate client source-rule/lighting capability.
"""
import argparse,hashlib,importlib.util,json,math,pathlib,struct,uuid
import numpy as np
P=pathlib.Path
sha=lambda b:hashlib.sha256(b).hexdigest()
canon=lambda x:json.dumps(x,sort_keys=True,separators=(',',':')).encode()
U=lambda x:int(x)&0xffffffff
F=lambda x:struct.unpack('<f',struct.pack('<I',U(x)))[0]
B=lambda x:struct.unpack('<I',struct.pack('<f',float(x)))[0]
FOOTER=15600
BASE=192
DIRS=['down','up','north','south','west','east']
POLICIES={'solid':(1,0.),'cutout':(2,.1),'cutout_mipped':(2,.5)}
def read_json(p):return json.loads(p.read_bytes())
def syms(v,n=5):
    q=[0]*n
    for i in reversed(range(n)):q[i]=int(v)%BASE;v=int(v)//BASE
    assert v==0
    return bytes(q)
def words(v,n=5):return b''.join(syms(U(x),n)for x in v)
def rd(d,o,n=5):
    assert 0<=o<=len(d)-n
    v=0
    for b in d[o:o+n]:assert b<BASE;v=v*BASE+b
    assert v<=0xffffffff
    return v
def fnv(v):
    h=0x811c9dc5
    for a in v:h=((h^U(a))*0x1000193)&0xffffffff
    return h
def load_m(p):
    s=importlib.util.spec_from_file_location(p.stem,p);m=importlib.util.module_from_spec(s);s.loader.exec_module(m);return m
def raw_rows(records,center,registry_count):
    # Future generic raw A word 22-bit state + 4-bit sky + 4-bit block; same
    # native base192 row width as ABI6. Explicit standalone version, no
    # legacy 17-bit decoder ever sees these rows.
    rows=[]
    for r in records:
        x=r.get('facts',r);st=x['nativeStatePlusOne'];sky=x['sky'];bl=x['block']
        assert 0<st<=registry_count<2**22 and 0<=sky<=15 and 0<=bl<=15
        shade=U(x['shadeBrightnessBits']);lb=x['lightBlock'];em=x['lightEmission'];flags=x['flags']
        assert math.isfinite(F(shade)) and 0<=lb<=15 and 0<=em<=15 and 0<=flags<=255
        coords=r['offset'] if 'offset'in r else [x['local'][i]-center[i]for i in range(3)]
        rows.append((tuple(coords),(st|(sky<<22)|(bl<<26),lb|(em<<4)|(flags<<8),shade)))
    expected=[(x,y,z)for y in range(-2,3)for z in range(-2,3)for x in range(-2,3)]
    d=dict(rows);assert len(rows)==len(d)==125 and set(d)==set(expected)
    return [d[x]for x in expected]
def context_blob(rows):
    # Data-only independent source raw-context payload. Repeated facts
    # share one exact dictionary entry. Source shader layout negotiated
    # separately; no precomputed AO or final native light stored.
    d=list(dict.fromkeys([(0,0,0)]+rows));assert len(d)<=126
    ix=bytes(d.index(r)for r in rows)
    b=b''.join(syms(a,4)+syms(c,3)+syms(s,5)for a,c,s in d)+ix
    decoded=[(rd(b,12*i,4),rd(b,12*i+4,3),rd(b,12*i+7,5))for i in range(len(d))]
    assert [decoded[i]for i in b[len(d)*12:]]==rows
    return b,len(d)
def raw_qmeta(q,bucket,layer,shade_bits,modelAO,sourceAO,tint,moving):
    face=q.get('face',q.get('direction'))
    assert face in DIRS and (bucket=='unculled' or bucket in DIRS)
    return {'nativeFaceOrdinal':DIRS.index(face),'nativeBucketOrdinal':6 if bucket=='unculled' else DIRS.index(bucket),
      'nativeFace':face,'nativeBucket':bucket,'nativeLayer':layer,'sourceBakedShade':bool(q['shade']),
      'sourceExactDirectionalShadeF32Bits':U(shade_bits),'sourceQuadAO':bool(q.get('quadHasAO',q.get('ambientOcclusion'))),
      'sourceModelAO':bool(modelAO),'sourceGlobalAO':bool(sourceAO),'sourceRawTintIndex':int(q['tintIndex']),
      'sourceRawTintRGB':int(tint),'sourceSableDirectionalShadeAfterAO':moving}
def quad(v,qmat,raw,mat):
    arr=[U(x)for x in raw];assert len(arr)==32
    # Native BakedQuad source 8 words; CIJ1 FullVertexView superset 9.
    # Overlay field slot absent in native terrain, explicit presence mask.
    for i in range(0,32,8):v.append(arr[i:i+6]+[0]+arr[i+6:i+8])
    qmat.extend([mat,mat]);return arr
def source_sprites_from_map(m,receipt,packet):
    inv={x:i for i,x in enumerate(packet)};d=bytes(inv[x]for x in m)
    h=[rd(d,2688+5*i)for i in range(24)]
    assert h[0]==0x43494d56 and h[1]==2 and h[23]==fnv(h[:23]) and h[3]==receipt['quad_count']
    qs=[[rd(d,h[4]+5*(i*48+j))for j in range(48)]for i in range(h[3])]
    mats=[]
    for j in range(h[6]):
        p=h[7]+j*30;slot,w,ht,start,opaque,digest=[rd(d,p+i*5)for i in range(6)]
        pixels=b''.join(struct.pack('<I',rd(d,start+5*i))for i in range(w*ht))
        assert int(sha(pixels)[:8],16)==digest and bool(opaque)==all(x==255 for x in pixels[3::4])
        mats.append((w,ht,pixels))
    out=[]
    for q,r in zip(qs,receipt['source_material_bindings']):
        w,ht,px=mats[q[44]]
        assert (w,ht)==tuple(r['crop'][2:])
        # Prior exact source atlas resolver's original effective crop UV
        # and source sheet hash; actual pixels decoded independently here.
        out.append((r['sampledSprite'],r['sourceSheetSha'],tuple(r['cropAtlasBoundsBits']),(w,ht),px))
    return h,qs,out
def encode_binding(h,scope,state,source_receipt,pos,m,translate,layer,mode,rev,source_life=True):
    w=[0]*40;w[:6]=[0x4349474b,1,h[23],h[26],h[24],h[25]];w[6]=rev
    assert len(scope)==16 and any(scope)
    w[7:11]=struct.unpack('>4I',scope)
    anchor=np.floor(np.array(pos,dtype='f8')).astype('int64');frac=np.array(pos,dtype='f8')-anchor
    assert np.isfinite(m).all() and abs(np.linalg.det(m))>1.e-10 and np.isfinite(translate).all()
    assert all(0<=F(B(f))<1 for f in frac)
    w[11:14]=map(U,anchor);w[14:17]=map(B,frac);w[17:26]=map(B,np.array(m).T.reshape(-1));w[26:29]=map(B,translate)
    # Original native RenderType cull=true and source <= depth test.
    native_layer,cutoff=POLICIES[layer]
    w[29:35]=[1,B(cutoff),1,native_layer,mode,1];w[35]=0x1bf;w[36]=state;w[37]=int(source_receipt[:8],16)
    w[39]=fnv(w[:39]);return w
def affine_source_world(frame,draw,source_plot_origin,local,vertices):
    # Actual original cached F64 source rigid pose. The source JOML
    # quaternion matrix uses raw norm, NOT normalized quaternion.
    pose=draw['actualNativeCachedRenderPose'];q=np.array(pose['quaternionXYZW'],dtype='f8')
    assert abs(np.dot(q,q)-1)<3.e-7 and np.allclose(pose['scale'],[1,1,1],rtol=0,atol=0)
    u=q[:3];w=q[3]
    R=np.array([(w*w-np.dot(u,u))*v+2*u*np.dot(u,v)+2*w*np.cross(u,v)for v in np.eye(3)]).T
    pos=np.array(pose['position']);pivot=np.array(pose['rotationPoint'])-np.array(source_plot_origin,dtype='f8')
    local=np.array(local,dtype='f8');trans=R@(local-pivot)
    # Compare independently with ACTUAL original source GPU uploaded
    # ModelView and ChunkOffset at same native source rendered frame.
    M=np.array([F(x)for x in draw['actualUploadedModelViewF32Bits']],dtype='f4').reshape((4,4)).T
    base=np.array([F(x)for x in draw['actualDrawViewF32Bits']],dtype='f4').reshape((4,4)).T
    co=np.array([F(x)for x in draw['actualUploadedChunkOffsetF32Bits']],dtype='f4')
    cam=np.array(frame['actualCameraXYZ'],dtype='f8')
    p=np.asarray(vertices,dtype='f4')
    source=(np.c_[p+local.astype('f4')+(np.array(source_plot_origin)%16).astype('f4')+co,np.ones(len(p),dtype='f4')]@M.T)[:,:3]
    expected=(np.c_[p@R.T+trans+pos-cam,np.ones(len(p))]@base.T)[:,:3]
    # Shader incoming native CameraBlockPos/CameraOffset math mimics
    # f32 affine and integer-relative source world origin. No huge world
    # absolute f32 subtraction (plot coords >20 million).
    pi=np.floor(pos);ci=np.floor(cam)
    relative=(pi-ci).astype('f4')+(pos-pi).astype('f4')-(cam-ci).astype('f4')+trans.astype('f4')
    wire=(np.c_[p@R.astype('f4').T+relative,np.ones(len(p),dtype='f4')]@base.T)[:,:3]
    err=float(np.max(np.abs(expected-source)));wireerr=float(np.max(np.abs(wire-source)))
    assert err<2e-5 and wireerr<2e-5,(err,wireerr)
    return pos,R,trans,{'sourceOriginalPosition':pos.tolist(),'sourceOriginalQuaternionXYZW':q.tolist(),'sourceOriginalPivot':pose['rotationPoint'],'sourceOriginalScale':pose['scale'],'sourcePlotOrigin':source_plot_origin,'sourceNativeLocalCell':local.tolist(),'sourceOriginalNativeFrameIndex':frame['frameIndex'],'sourceExactNativeDrawMatrixCornerControls':len(p),'maxF64SourceVsActualUploadedError':err,'maxNativeF32AffineVsActualUploadedError':wireerr,'sourceNativeActualDrawReceipt':draw}
def encode_program(args,encoder,helper,out,key,raw_quads,metas,sprite_per_quad,generation,source_r,raw_state,scope,rev,position,matrix,translation,mode,reasons,context,extra):
    assert raw_quads and len(raw_quads)==len(metas)==len(sprite_per_quad)
    results=[]
    def part(start,end):
        vv=[];ii=[];ms=[];sprites=[];orig=[]
        for q,s in zip(raw_quads[start:end],sprite_per_quad[start:end]):
            if s not in sprites:sprites.append(s)
            a=len(vv)
            orig.extend(quad(vv,ms,q,sprites.index(s)))
            # Original source native GL quad mode ordered triangles.
            ii.extend([[a,a+1,a+2],[a+2,a+3,a]])
            pts=np.array([F(src)for src in q]).reshape(4,8)[:,:3]
            assert np.isfinite(pts).all()
            for a0 in range(0,32,8):
                x,y=map(F,q[a0+4:a0+6]);x0,y0,x1,y1=map(F,s[2]);assert x0<=x<=x1 and y0<=y<=y1,(key,x,y,s[:4])
        V=np.array(vv,dtype='<u4');IX=np.array(ii,dtype='<u4')
        mh=sha(np.array(orig,dtype='<u4').tobytes());ih=sha(IX.tobytes());cap=sha(canon({'geometrySHA':mh,'indicesSHA':ih,'sourceNativeAttributes':metas[start:end],'resourceGeneration':generation,'sourceMaterialDigests':[(s[0],s[1],s[2],sha(s[4]))for s in sprites]}))
        raw,rec=encoder.encoded_page(V,IX,sprites,ms,generation,mh,ih,cap)
        if len(IX)>128 or len(raw)>FOOTER:
            assert end-start>1
            mid=(start+end)//2;return part(start,mid)+part(mid,end)
        h,va,ix,mat,sp=helper.decode_bank(raw)
        assert np.array_equal(va,V)and np.array_equal(ix,IX)and mat==ms
        assert va[:,[0,1,2,3,4,5,7,8]].reshape(-1).tolist()==orig
        assert all(r[1]==s[4] and r[0][3:7]==list(s[2])for r,s in zip(sp,sprites))
        return [(start,end,raw,rec,h,cap,mh,ih,orig,sprites)]
    parts=part(0,len(raw_quads))
    # Never present a source layer split across unordered carriers as a
    # complete depth-tied original layer. Emit immutable data banks only.
    if len(parts)>1:
        mode=0;reasons=list(reasons)+['native cross-carrier source primitive order not proven']
    for i,(start,end,raw,rec,h,cap,mh,ih,orig,sprites) in enumerate(parts):
        if POLICIES[metas[start]['nativeLayer']][0]==1 and any(x!=255 for s in sprites for x in s[4][3::4]):
            # Only actual sampled opaque material region is qualified.
            mode=0;reasons=list(reasons)+['solid source texture contains nonopaque texels; source coverage proof required']
        w=encode_binding(h,scope,raw_state,source_r,position,matrix,translation,metas[start]['nativeLayer'],mode,rev)
        native=bytearray(16384);native[:len(raw)]=raw;native[FOOTER:FOOTER+200]=words(w)
        packet=bytes(args.palette_bytes[x]for x in native)
        decoded=bytes(args.inverse[x]for x in packet)
        assert decoded==bytes(native) and [rd(decoded,FOOTER+5*j)for j in range(40)]==w
        assert rd(decoded,FOOTER+195)==fnv(w[:39])
        stem=f'{key}-part{i:02d}';name=stem+'.map';(out/name).write_bytes(packet)
        ctx,n= context_blob(context['rows']);(out/(stem+'.raw-optical.bin')).write_bytes(ctx)
        side={'schema':'cim.gik.original-source-raw-context.v1','scope':'Private exact original source witness only; source final shade/light values never uploaded','sourceReceiptSHA256':source_r,'sourceRawStatePlusOne':raw_state,'sourceGeneration':generation,'sourceScopeHex':scope.hex(),'sourceContextOpticalStateBits':22,'sourceContextOpticalTupleSymbols':12,'sourceContextOpticalDictionaryCount':n,'sourceContextOpticalRawSymbolsSHA256':sha(ctx),'sourceContextCenter':context['center'],'sourceQuadRawMetadata':metas[start:end],'sourceRawLightEnvironment':context.get('sourceRawLightEnvironment'),'sourceRawLightEnvironmentAuthority':context.get('sourceRawLightEnvironmentAuthority'),'sourceRawVisibilityWitness':context.get('sourceRawVisibilityWitness'),'sourceOriginalRawPoseAuthority':extra}
        sidefile=stem+'.source-context.json';(out/sidefile).write_text(json.dumps(side,indent=2))
        rec.update({'file':name,'sha256':sha(packet),'nativeGIKFooterOffset':FOOTER,'nativeImmutableBankSHA256':sha(raw),'sourceRegistryGeneration':generation,'sourceCapabilitySHA256':cap,'sourceRawBakedQuadSHA256':mh,'sourceCanonicalTriangleSHA256':ih,'sourceNativeStatePlusOne':raw_state,'sourceNativeScopeHex':scope.hex(),'nativeOriginalQuadCount':end-start,'sourceOriginalQuadOrdinalRange':[start,end],'sourceOriginalVertexWords':len(orig),'sourceRawContextFile':sidefile,'sourceRawContextSHA256':sha((out/sidefile).read_bytes()),'sourceOpticalTupleFile':stem+'.raw-optical.bin','sourceOpticalTupleSHA256':sha(ctx),'sourceRawOriginalScopeReceiptSHA256':source_r,'nativeRawMaterialGeometryQA':mode==1,'productionVisualAdmission':False,'sourceAdmissionLimits':reasons,'nativeGIKFooterWords':w,'sourceMaterialPixelSHA256s':[sha(s[4])for s in sprites]})
        results.append(rec)
    return results

def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--static-source',type=P,required=True);p.add_argument('--static-pages',type=P,required=True);p.add_argument('--static-phase',default='day');p.add_argument('--moving-source',type=P,required=True);p.add_argument('--moving-bank',type=P,required=True);p.add_argument('--palette',type=P,required=True);p.add_argument('--helper',type=P,required=True);p.add_argument('--encoder',type=P,required=True);p.add_argument('--original-client',type=P,required=True);p.add_argument('--out',type=P,required=True);a=p.parse_args()
    import zipfile
    with zipfile.ZipFile(a.original_client) as z:
        shader_receipts={}
        for layer,(code,cutoff)in POLICIES.items():
            raw=z.read('assets/minecraft/shaders/core/rendertype_'+layer+'.fsh')
            assert (b'discard'not in raw)if code==1 else ('if (color.a < '+str(cutoff)+')').encode()in raw
            shader_receipts[layer]=sha(raw)
    pal=read_json(a.palette);a.palette_bytes=bytes(pal['packetBytes']);a.inverse={v:k for k,v in enumerate(a.palette_bytes)}
    assert pal['actualStockMapPatchCodec'] and len(a.inverse)==192
    encoder=load_m(a.encoder);helper=load_m(a.helper);a.out.mkdir(parents=True,exist_ok=False)
    # Actual original fresh static source capture input. Source scope old
    # fixture omitted actual lifetime UUID: immutable QA capture identity
    # stays separate from a real live source scene lifetime.
    complete=read_json(a.static_source/'complete.json');assert complete['actualNativeSource']and complete['sourceRegistryVerified']and not complete['ownerWorldModified']
    staticp=read_json(a.static_pages/'visible-map-page-receipt.json');static_context_file=a.static_source/(a.static_phase+'-native-context.json');static_source_receipt=sha(static_context_file.read_bytes());cap=read_json(static_context_file)
    static_native_lifetime=cap.get('sourceFixtureLifetime');static_scope=uuid.UUID(static_native_lifetime).bytes if static_native_lifetime else bytes.fromhex(static_source_receipt[:32]);static_gen=sha(canon({'sourceNativeRegistrySHA256':cap['sourceRegistrySha256'],'actualImmutableSourceBankReceiptSHA256':sha((a.static_pages/'visible-map-page-receipt.json').read_bytes())}))
    static=[];moving=[];gaps=[]
    for r in staticp['page_receipts']:
        if r['capture']!=a.static_phase:continue
        i=r['sample'];s=cap['samples'][i];assert r['raw_native_context_SHA']==static_source_receipt and r['source_state']==s['sourceState'] and r['source_position']==s['sourcePosition']
        b=(a.static_pages/f'{a.static_phase}-sample{i}.map').read_bytes();assert sha(b)==r['page_sha256']
        hh,qws,sprites=source_sprites_from_map(b,r,a.palette_bytes);assert hh[11]==s['sourceNativeId'] and len(s['sourceLayers'])==1
        layer=s['sourceLayers'][0];lname=layer['layer'].split('[',1)[1].split(':',1)[0];assert lname in POLICIES and 'cull[true]'in layer['layer'] and 'depth_test[<=]'in layer['layer']
        qs=layer['sourceBakedQuads'];assert len(qs)==len(qws)
        meta=[];raw=[]
        for q,w in zip(qs,qws):
            rv=list(map(U,q['rawPackedVertices']));assert len(rv)==32
            assert [v for k in range(4)for v in rv[k*8:k*8+4]]==w[4:20] and [rv[k*8+6]for k in range(4)]==w[20:24] and [rv[k*8+7]for k in range(4)]==w[40:44]
            face=DIRS.index(q['face']);shade=s['sourceDimensionShade']['shadedF32Bits'if q['shade']else'unshadedF32Bits'][face]
            meta.append(raw_qmeta(q,q['bucket'],lname,shade,bool(w[3]&1),layer['sourceGlobalAO'],q['tintRGB'],False));raw.append(rv)
        context={'rows':raw_rows(s['sourceOpticalContext'],s['sourcePosition'],77600),'center':s['sourcePosition'],'sourceRawLightEnvironmentAuthority':'UNBOUND exact same-frame raw recipe absent in this older capture','sourceRawVisibilityWitness':{'actualSourceContextSHA256':static_source_receipt,'nativeOriginalSourceMeshSHA256':layer['meshSha256']}}
        assert context['rows'][62][0]&0x3fffff==s['sourceNativeId']+1
        # GIK1 mode 1 needs actual native source scene lifetime; these
        # older static captures omit it. Data-only strict, not invented UUID.
        reasons=['source native lighting/tint/visibility updates are not active in GIK1']
        mode=1 if static_native_lifetime and all(q['sourceRawTintIndex']==-1 for q in meta)else 0
        if not static_native_lifetime:reasons.append('source static capture lacks native fixture lifetime UUID; capture scope is namespace only')
        if any(q['sourceRawTintIndex']!=-1 for q in meta):reasons.append('original source tint/overlaid material requires separate source runtime operation')
        static.extend(encode_program(a,encoder,helper,a.out,f'static-{a.static_phase}-sample{i}',raw,meta,sprites,static_gen,static_source_receipt,s['sourceNativeId']+1,static_scope,int(s['sourceEpoch']),s['sourcePosition'],np.eye(3),np.zeros(3),mode,reasons,context,{'sourceScopeKind':'actual native private source fixture lifetime UUID' if static_native_lifetime else 'immutable actual source capture hash, not native live UUID','sourceSourcePosition':s['sourcePosition'],'sourceSceneTransform':'identity exact static world source grid'}))
    # Actual source moving original BakedQuad. No data alias between the
    # two installed source generations.
    mb=read_json(a.moving_bank/'receipt.json');geo=read_json(a.moving_bank/'original-native-quad-geometry.json')
    vr=(a.moving_source/'native-visual-source.jsonl').read_bytes();assert sha(vr)==mb['sourceRawContextAndGeometryReceiptSHA256']==geo['sourceOriginalVisualReceiptSHA256']
    rr=[json.loads(l)for l in vr.splitlines()];rev=next(x for x in rr if x.get('visualEvent')=='native-source-model-revision');assert rev['geometrySha256']==mb['sourceNativeModelRevision']
    frame=next(x for x in rr if x.get('visualEvent')=='actual-source-rendered-frame' and x['frameIndex']==mb['sourceNativeFrame']);assert frame['sceneUUID']==rev['sceneUUID']and not frame['sourceRemoved']and frame['actualSourceClientGeometrySha256']==rev['geometrySha256']
    cells={tuple(x['local']):x for x in rev['cells']};origin=cells[(0,0,0)]['sourcePlotPosition'];scope=uuid.UUID(rev['sceneUUID']).bytes
    env=read_json(a.moving_source/frame['actualLightmapRecipeFile']);assert env['sourceActualDrawFrameIndex']==frame['frameIndex'] and env['actualNativePaletteReadbackEqualsCPU'] and env['sourceSameActualFramePaletteCapturedAfterDraw'] and env['actualGPUReadbackRGBAHash']==frame['actualLightmapRawSHA256']
    options=(a.moving_source.parent/'source-private-game/options.txt').read_text();assert 'mipmapLevels:0' in options.splitlines()
    sky=mb['sourceNativeFrame'];sprite_records={r['sprite']:r for r in rr if r.get('visualEvent')=='native-source-sprite'};sprite_cache={}
    context_rows={r['contextId']:r for r in geo['nativeRawOpticalContexts']};qrows={}
    for q in geo['actualRawOriginalQuadOccurrences']:qrows.setdefault(q['context'],[]).append(q)
    for rec in mb['nativeSourceLayerReceipts']:
        cid=rec['context'];center=rec['sourcePosition'];qs=qrows[cid];assert len(qs)==rec['sourceActualSubmittedQuads'];lname=rec['sourceNativeLayer']
        context0=context_rows[cid]['actualRendererRegionHalo'];assert context0['opticalCellsSha256']==rec['sourceNativeRawContextSha256']
        context={'rows':raw_rows(context0['cells'],center,65593),'center':center,'sourceRawLightEnvironment':env,'sourceRawLightEnvironmentAuthority':'original same-frame native LightTexture method input, GPU readback matched actual source frame; raw inputs only','sourceRawVisibilityWitness':{'originalNativeModelRevisionSHA256':rev['geometrySha256'],'actualSourceContextSHA256':rec['sourceNativeRawContextSha256'],'sourceCapturedOriginalDrawCount':len(qs)}}
        assert (context['rows'][62][0]&0x3fffff)==rec['sourceStatePlusOne']
        if lname not in POLICIES:
            gaps.append({'context':cid,'reason':'original specialized native layer unsupported in compact source material geometry QA','quads':len(qs)});continue
        draws=[d for d in frame['nativeSourceDrawReceipts']if d['actualNativeRenderLayer']==lname];assert draws and len(draws)==1
        draw=draws[0];assert draw['actualShader']=='rendertype_'+lname and draw['actualUploadedSkyScaleF32Bits']==[B(1.)]
        orig=[];meta=[];textures=[]
        for q in qs:
            n=q['originalNativeOrdinal'];assert n==len(orig)+sum(1 for g in gaps if g.get('context')==cid and 'quad' in g)
            if n in rec['materialUnboundOrdinals']:
                gaps.append({'context':cid,'quad':n,'reason':'original effective atlas relocation/native crop unknown; excluded not reconstructed'});continue
            u=q['rawOriginalGeometry'];r=sprite_records[u['sprite']]
            if u['sprite']not in sprite_cache:
                px=(a.moving_source/r['file']).read_bytes();assert sha(px)==r['sha256'] and r['rawImageWidth']==r['spriteFrameWidth'] and r['rawImageHeight']==r['spriteFrameHeight'] and r['actualUniqueFrames']==[1]
                sprite_cache[u['sprite']]=px
            s=(u['sprite'],r['sha256'],tuple(map(U,u['atlasUVF32Bits'])),(r['rawImageWidth'],r['rawImageHeight']),sprite_cache[u['sprite']]);assert len(s[4])==4*s[3][0]*s[3][1]
            v=list(map(U,u['rawVertexWords']));orig.append(v);textures.append(s)
            # Original source source light kernel proved this model's exact
            # raw directional-neutral AO and actual raw emission mode;
            # final native brightness/UV2 not included in this bank.
            em=context0['cells'][62]['lightEmission']
            meta.append(raw_qmeta(u,q['originalNativeBucket'],lname,B(1.),em==0,True,0xffffff,True)|{'sourceOriginalQuadOrdinal':n})
        if not orig:continue
        ps=np.array([F(x)for q in orig for i in range(4)for x in q[i*8:i*8+3]],dtype='f4').reshape(-1,3)
        pos,R,tr,pose=affine_source_world(frame,draw,origin,center,ps)
        reasons=['only captured source native raw material/geometry diagnostic; original dynamic AO/light/tint/fog not active in GIK1','original BE, actor and procedural content distinct']
        mode=1 if rec['nativeSourceCompleteBaseLayerAdmitted']else 0
        if mode==0:reasons.append('incomplete original source base layer')
        moving.extend(encode_program(a,encoder,helper,a.out,f'moving-source-context{cid:02d}',orig,meta,textures,mb['sourceRegistryGeneration'],sha(canon({'nativeModelRevision':rev['geometrySha256'],'rawSourceContext':rec['sourceNativeRawContextSha256'],'actualSourceVisualReceiptSHA256':sha(vr),'exactSourceFrame':frame['frameIndex']})),rec['sourceStatePlusOne'],scope,1,pos,R,tr,mode,reasons,context,pose))
    result={'schema':'cim.gik.original-terrain-adapter.v1','scope':__doc__,'sourceNativePaletteSHA256':sha(a.palette.read_bytes()),'sourceOriginalTerrainShaderSHA256':shader_receipts,'staticNativeRegistrySHA256':cap['sourceRegistrySha256'],'staticCaptureSourceNamespaceSHA256':static_gen,'movingFullNativeRegistrySHA256':mb['sourceNativeRegistrySHA256'],'movingSourceGenerationSHA256':mb['sourceRegistryGeneration'],'sourceNativeStaticBankCount':len(static),'sourceNativeMovingBankCount':len(moving),'sourceNativeStaticQuadCount':sum(x['nativeOriginalQuadCount']for x in static),'sourceNativeMovingQuadCount':sum(x['nativeOriginalQuadCount']for x in moving),'sourceNativeRawMaterialQAEligibleCount':sum(x['nativeRawMaterialGeometryQA']for x in static+moving),'sourceRawOriginalNativePoseCrosscheckCorners':sum(4*x['nativeOriginalQuadCount']for x in moving),'sourceNativeMaterialPixels':sum(x['exactNativeSourceMaterialPixelWords']for x in static+moving),'sourceNativeRawStaticGeometryBanks':static,'sourceNativeRawMovingGeometryBanks':moving,'explicitRefusals':gaps+read_json(a.moving_bank/'refused-original-material-or-context.json')['sourceUnobservedWorkerContexts'],'sourceFullVisualRuntimeAdmission':False}
    (a.out/'receipt.json').write_text(json.dumps(result,indent=2));print(json.dumps({k:v for k,v in result.items()if k not in ('scope','sourceNativeRawStaticGeometryBanks','sourceNativeRawMovingGeometryBanks','explicitRefusals')},indent=2))
if __name__=='__main__':main()
