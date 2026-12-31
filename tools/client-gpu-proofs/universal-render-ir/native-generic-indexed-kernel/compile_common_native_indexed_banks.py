#!/usr/bin/env python3
"""Lossless original native terrain/actor/instance geometry in one CIJ1 kernel ABI.

No source world-selected geometry, light/color output, contextual rule or
per-frame pose selected by this compiler. Source original raw fields and
missing attribute/material/visibility/lighting gates remain distinct. All
emitted runtime footers are DATA ONLY, not qualified visual bindings.
"""
import argparse,hashlib,importlib.util,io,json,math,pathlib,struct,sys
import numpy as np
from PIL import Image
P=pathlib.Path
sha=lambda b:hashlib.sha256(b).hexdigest()
F=lambda v:struct.unpack('<f',struct.pack('<I',v&0xffffffff))[0]
B=lambda v:struct.unpack('<I',struct.pack('<f',v))[0]
U=lambda v:v&0xffffffff
BASE=192;FOOTER=15600
def need(b,why):
    if not b:raise ValueError(why)
def load(p):return json.loads(p.read_text())
def canon(d):return json.dumps(d,sort_keys=True,separators=(',',':')).encode()
def fnv(w):
    h=0x811c9dc5
    for v in w:h=((h^v)*0x01000193)&0xffffffff
    return h
def digits(v,n=5):
    out=[0]*n
    for i in range(n-1,-1,-1):out[i]=v%BASE;v//=BASE
    need(v==0,'native symbol width');return bytes(out)
def rd(d,off,n=5):
    v=0
    need(0<=off<=len(d)-n,'native page range')
    for x in d[off:off+n]:
        need(x<BASE,'native raw digit');v=v*BASE+x
    need(v<=0xffffffff,'native word range');return v
def words(p,n=4):
    b=p.read_bytes();need(len(b)%n==0,'source word length')
    return np.frombuffer(b,dtype='<u4')
def decode_bank(raw):
    h=[rd(raw,i*5)for i in range(34)]
    need(h[0]==0x43494a31 and h[1]==1 and h[33]==fnv(h[:33]),'native CIJ1 original header')
    need(h[22]<=FOOTER,'source immutable geometry page overlaps new footer; partition required')
    d=[rd(raw,h[13]+5*i)for i in range(h[5])]
    vv=np.array([d[rd(raw,h[14]+h[6]*i,h[6])]for i in range(h[2]*9)],dtype='<u4').reshape(-1,9)
    ii=np.array([rd(raw,h[15]+h[7]*i,h[7])for i in range(h[3]*3)],dtype='<u4').reshape(-1,3)
    mats=[rd(raw,h[16]+i*h[8],h[8])for i in range(h[3])]
    colors=[rd(raw,h[18]+5*i)for i in range(h[10])]
    sprites=[]
    for slot in range(h[4]):
        m=[rd(raw,h[17]+40*slot+5*i)for i in range(8)]
        pixels=[colors[rd(raw,h[19]+(m[2]+p)*h[9],h[9])]for p in range(m[0]*m[1])]
        sprites.append((m,np.array(pixels,dtype='<u4').tobytes()))
    return h,vv,ii,mats,sprites
def make_footer(h,attrs,source_state,receipt):
    # All source scene lifetime/revision/position/transform/alpha/light values
    # unbound; zero is *absence*, not an actual source pose. Native shader
    # never presents these QA data-only source pages.
    w=[0]*40;w[:6]=[0x4349474b,1,h[23],h[26],h[24],h[25]]
    w[35]=attrs;w[36]=source_state;w[37]=int(receipt[:8],16)
    w[39]=fnv(w[:39]);data=b''.join(digits(x)for x in w)
    need(len(data)==200,'native generic footer size');return data
def write_bank(o,key,raw,attrs,source_state,source_receipt,palette,detail,expectv=None,expecti=None,expected_sprites=None,expected_mats=None):
    h,v,ix,mat,sprites=decode_bank(raw)
    if expectv is not None:need(np.array_equal(v,expectv),'exact canonical source vertex words')
    if expecti is not None:need(np.array_equal(ix,expecti),'exact source triangle order')
    if expected_mats is not None:need(list(expected_mats)==mat,'exact native material assignments')
    if expected_sprites is not None:
        need(len(sprites)==len(expected_sprites),'exact original material count')
        for (row,pixels),(_,digest,bounds,dim,data)in zip(sprites,expected_sprites):
            need(pixels==data and row[:2]==list(dim)and row[3:7]==list(bounds) and row[7]==int(digest[:8],16),'actual original source texture crop bytes and atlas bounds')
    q=bytearray(16384);q[:len(raw[:h[22]])]=raw[:h[22]];extra=make_footer(h,attrs,source_state,source_receipt);q[FOOTER:FOOTER+len(extra)]=extra
    pp=bytes(palette[x]for x in q)
    inv={p:i for i,p in enumerate(palette)};roundtrip=bytes(inv[x]for x in pp)
    need(roundtrip==bytes(q) and roundtrip[:h[22]]==raw[:h[22]],'exact immutable native bank preserved under actual raw Map palette')
    name=key+'.map';(o/name).write_bytes(pp)
    rec={'nativeMapFile':name,'nativeMapSHA256':sha(pp),'originalImmutableBankSHA256':sha(raw[:h[22]]),
        'nativeBankNamespacePrefix':h[23],'nativeCapabilityPrefix':h[26],'actualSourceVertices':len(v),
        'actualSourceTriangleIndices':ix.size,'exactSourceMaterialPixels':sum(len(z[1])//4 for z in sprites),
        'sourceImmutableGeometryEnd':h[22],'runtimeFooterAt':FOOTER,'rawSourceAttributePresenceMask':attrs,
        'runtimeVisualAdmission':False,'sourceSceneBinding':'UNBOUND data-only','sourceDetail':detail}
    return rec
def atlas_rows(root):
    c=load(root/'complete.json');need(c['gaps']==0,'complete original atlas capture')
    return {r['id']:r for l in (root/'atlas.jsonl').open()if (r:=json.loads(l)).get('type')=='sprite'and r.get('atlas')=='minecraft:textures/atlas/blocks.png'}
def img_bytes(path,hash0):
    raw=path.read_bytes();need(sha(raw)==hash0,'original texture source SHA')
    with Image.open(io.BytesIO(raw))as im:im=im.convert('RGBA');return im.size,im.tobytes()
def encode_terrain(m,leaves,atlas_dir,ids,o,palette):
    rows=atlas_rows(atlas_dir);leaf_rows=[]
    with leaves.open()as f:
        for l in f:
            q=json.loads(l)
            if q['sourceChildId']in ids:leaf_rows.append(q)
    need(set(x['sourceChildId']for x in leaf_rows)==set(ids),'actual requested source leaves missing')
    out=[];refused=[]
    for leaf in leaf_rows:
        try:
            need(leaf['sourceNeutralLeafComplete'] and not leaf['sourceWorldVisibilityApplied'] and not leaf['sourceWorldLightingComputed'],'neutral original source BakedModel leaf only')
            quads=[q for b in leaf['sourceNeutralBuckets']for q in b['quads']]
            need(len(quads)==leaf['sourceNeutralQuadCount'] and quads,'original source quad count')
            verts=[];indices=[];sprites=[];tri_mats=[];raw_words=[];metadata=[]
            for q in quads:
                native=rows[q['sprite']];bounds=tuple(q['atlasBoundsBits'])
                need(tuple(B(x)for x in native['bounds'])==bounds and len(native['uniqueNativeFrames'])==1 and
                    native['frameWidth']==native['sheetWidth'] and native['frameHeight']==native['sheetHeight'],'exact original static source sprite')
                digest=native['sheetSha256'];dim,pixels=img_bytes(atlas_dir/'sprites'/(digest+'.png'),digest)
                need(sha(pixels)in q['sourceNativeFrameRGBAHashes'].values(),'same-generation native decoded source actual sprite hash')
                tex=(q['sprite'],digest,bounds,dim,pixels)
                if tex not in sprites:sprites.append(tex)
                mat=sprites.index(tex);raw=list(map(U,q['rawPackedVertices']));need(len(raw)==32,'original BakedQuad 4×8 raw words')
                for i in range(4):
                    old=raw[i*8:i*8+8];u,v=F(old[4]),F(old[5])
                    need(F(bounds[0])<=u<=F(bounds[2])and F(bounds[1])<=v<=F(bounds[3]),'source UV relocation needs original effective atlas binding')
                    # CIJ1 source-neutral superset layout: overlay absent in
                    # native 32-byte terrain BakedQuad, explicit slot zero +
                    # presence mask; all eight actual source words exact.
                    verts.append(old[:6]+[0]+old[6:]);raw_words.extend(old)
                a=len(verts)-4;indices.extend([[a,a+1,a+2],[a+2,a+3,a]]);tri_mats.extend([mat,mat])
                metadata.append({k:q[k]for k in ('sourceQuadResourceIdentity','bucket','face','shade','quadHasAO','tintIndex','sprite','atlasBoundsBits')})
            V=np.array(verts,dtype='<u4');IX=np.array(indices,dtype='<u4')
            # Verify actual raw native eight words survive canonical superset.
            need(V[:,[0,1,2,3,4,5,7,8]].reshape(-1).tolist()==raw_words,'terrain exact original eight words')
            src=sha(np.array(raw_words,dtype='<u4').tobytes());ixsha=sha(IX.tobytes())
            source=sha(canon({'geometry':src,'neutralLeaf':leaf['sourceChildId'],'nativeClass':leaf['sourceModelClassSha256'],'nativeMetadata':metadata}))
            raw,rec=m.encoded_page(V,IX,sprites,tri_mats,leaf['sourceGeneration'],src,ixsha,source)
            need(len(raw)<=FOOTER,'source immutable terrain geometry partition required')
            detail={'family':'original-neutral-BakedQuad','originalLeafResourceId':leaf['sourceChildId'],
               'sourceRepresentativeStatePlusOne':leaf['representativeNativeStatePlusOne'],'sourceOriginalRawVertexWords':len(raw_words),
               'sourceOriginalRawVertexSHA256':src,'sourceOriginalQuadMetadata':metadata,'sourceOriginalRenderLayerPolicy':leaf['sourceRenderLayerPolicy'],'sourceRegistryGeneration':leaf['sourceGeneration'],
               'noEntityOverlaySourceAttribute':True,'exactSourceQuadCanonicalTriangulation':True,
               'visibilityOrDynamicWrapperSelection':'UNBOUND, original raw source rule required','sourceNativeAOAndTintAuthority':'UNBOUND'}
            out.append(write_bank(o,'terrain-leaf-'+str(leaf['sourceChildId']),raw,0x1bf,0,source,palette,detail,V,IX,sprites,tri_mats))
        except (ValueError,AssertionError,KeyError,FileNotFoundError)as e:refused.append({'sourceLeafId':leaf['sourceChildId'],'reason':str(e)})
    return out,refused
def encode_entity(m,root,fixture,o,palette):
    receipt=load(root/'receipt.json');out=[]
    for asset in receipt['assets']:
        ref=asset['sourceNeutralQuadWords'];p=root/ref['file'];raw=p.read_bytes();need(sha(raw)==ref['sha256'],'exact original common normalized source quad receipt')
        Q=np.frombuffer(raw,dtype='<u4').reshape(-1,24);need(len(Q)==asset['quadCount'],'actual source quad count')
        tex_sha=asset['originalTextureSHA256'];dim,pixels=img_bytes(fixture/'textures'/(tex_sha+'.bin'),tex_sha)
        need(list(dim)==asset['textureWH'],'original native entity texture dimensions')
        sprite=(tex_sha,tex_sha,(B(0.),B(0.),B(1.),B(1.)),dim,pixels)
        for part in range(asset['parts']):
            qs=Q[Q[:,0]==part]
            if not len(qs):continue
            verts=[];indices=[];normalWords=[]
            for row in qs:
                ni=[F(int(x))for x in row[1:4]]
                need(all(x in(-1.,0.,1.)for x in ni),'original local entity axis normal requires explicit packing')
                normal=sum((int(x*127)&255)<<(8*k)for k,x in enumerate(ni))
                # Actual source only position, normalized UV and local normal
                # were provided; absent color/overlay/light are not fabricated
                # source data. Source raw native normal float words preserved
                # in authoritative separate source geometry evidence.
                normalWords.extend(map(int,row[1:4]))
                for i in range(4):
                    q=list(map(int,row[4+5*i:9+5*i]));verts.append(q[:3]+[0]+q[3:]+[0,0,normal])
                a=len(verts)-4;indices.extend([[a,a+1,a+2],[a+2,a+3,a]])
            V=np.array(verts,dtype='<u4');IX=np.array(indices,dtype='<u4')
            want=qs[:,4:].reshape(-1,5);need(np.array_equal(V[:,[0,1,2,4,5]],want),'exact source original normalized native entity geometry bits')
            src=sha(qs.astype('<u4').tobytes());ixsha=sha(IX.tobytes())
            source=sha(canon({'geometry':src,'nativeModel':asset['originalModelSHA256'],'nativeTexture':tex_sha,'originalPart':part}))
            namespace=sha(canon({'domain':'data-only-unbound-cime','nativeSourceAssetBank':asset['sourceStaticBankSHA256']}))
            raw,rr=m.encoded_page(V,IX,[sprite],[0]*len(IX),namespace,src,ixsha,source)
            detail={'family':'original-entity-local-rigid-part','sourceOriginalModelSHA256':asset['originalModelSHA256'],'actualSourcePartId':part,
                'nativeSourceOriginalLocalQuadCount':len(qs),'nativeSourceOriginalNormalizedGeometrySHA256':src,
                'nativeSourceOriginalFloatNormalBits':normalWords,'sourceOriginalTextureSHA256':tex_sha,
                'originalSourceRawPoseProgramSHA256':asset['sourcePoseSSA']['sha256'],
                'originalSourceRawScalarProgramSHA256':asset['sourceScalarSSA']['sha256'],
                'sourcePartRawSceneTransformAndLighting':'UNBOUND, actual source raw VM/lighting separate',
                'sourceAbsentVertexColorOverlayLight':True,'sourceRegistryGeneration':'UNBOUND; data-only namespace hash, never a live source generation','nativeDataOnlyNamespaceSHA256':namespace}
            out.append(write_bank(o,'entity-'+asset['sourceStaticBankSHA256'][:16]+'-part-'+str(part),raw,0x137,0,source,palette,detail,V,IX,[sprite],[0]*len(IX)))
    return out
def encode_aero(bank,fixture,o,palette):
    receipt=load(bank/'receipt.json');inv={p:i for i,p in enumerate(palette)};out=[]
    for key,source in receipt['nativeGeometryResources'].items():
        if 'pages'not in source:continue
        mh=source['originalMeshSHA256'];ih=source['originalIndicesSHA256'];orig=(fixture/'instance-blobs'/(mh+'.bin')).read_bytes();ind=(fixture/'instance-blobs'/(ih+'.bin')).read_bytes()
        need(sha(orig)==mh and sha(ind)==ih,'actual original native instance mesh/index SHA')
        fullV=np.frombuffer(orig,dtype='<u4').reshape(-1,9);fullI=np.frombuffer(ind,dtype='<u4').reshape(-1,3)
        for n,page in enumerate(source['pages']):
            p=bank/page['rawNativeMapFile'];pkt=p.read_bytes();need(sha(pkt)==page['rawNativeMapSHA256']and len(pkt)==16384,'actual original CIJ1 bank page SHA')
            raw=bytes(inv[x]for x in pkt);h,v,ix,mat,sprites=decode_bank(raw)
            ordinals=page['originalVertexOrdinals'];need(np.array_equal(v,fullV[ordinals]),'actual source original native instance vertex words')
            need(np.array_equal(np.array(ordinals)[ix],fullI[page['sourceTriangleStart']:page['sourceTriangleEndExclusive']]),'actual source original native instance triangle topology')
            original_sprites=[]
            for (row,pixels),r in zip(sprites,page['sourceMaterialResources']):
                dim,rgba=img_bytes(fixture/'instance-textures'/(r['sourceImageSha256']+'.bin'),r['sourceImageSha256'])
                need(list(dim)==r['nativeSheetDimensions'] and pixels==rgba and list(row[3:7])==r['sourceAtlasBoundsF32Bits'],'actual source original native instance sprite RGBA')
                original_sprites.append((r['sprite'],r['sourceImageSha256'],tuple(r['sourceAtlasBoundsF32Bits']),dim,rgba))
            detail={'family':'original-engine-indexed-instance','actualSourceOriginalMeshSHA256':mh,'actualSourceOriginalIndicesSHA256':ih,
                'sourceProgramCapabilitySHA256':source['sourceCapabilitySHA256'],'sourceTriangleStart':page['sourceTriangleStart'],
                'sourceTriangleEndExclusive':page['sourceTriangleEndExclusive'],
                'sourceNativeSemanticRawInstanceInputs':'UNBOUND, actual writer source layout separate','sourceRegistryGeneration':receipt['sourceRegistryResourceGeneration']}
            out.append(write_bank(o,'instance-'+key[:16]+'-'+str(n),raw,0x1ff,0,source['sourceCapabilitySHA256'],palette,detail,v,ix,original_sprites,mat))
    return out
def main():
    a=argparse.ArgumentParser(description=__doc__)
    for k in ('indexedCompiler','palette','leaves','atlas','entity','entityFixture','aero','aeroFixture','out'):a.add_argument(k,type=P)
    a.add_argument('--leaf-ids',type=int,nargs='+',required=True);a=a.parse_args();a.out.mkdir(parents=True,exist_ok=True)
    spec=importlib.util.spec_from_file_location('sourceIndexedCompiler',a.indexedCompiler);m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
    pal=load(a.palette);palette=pal['packetBytes'];need(pal['actualStockMapPatchCodec'] and len(set(palette))==192,'actual native packet palette')
    t,refused=encode_terrain(m,a.leaves,a.atlas,a.leaf_ids,a.out,palette)
    e=encode_entity(m,a.entity,a.entityFixture,a.out,palette);i=encode_aero(a.aero,a.aeroFixture,a.out,palette)
    need(t and e and i,'three independent actual original source geometry domains required')
    allrows=t+e+i
    result={'schema':'cim.native-generic-indexed-bank-data-proof.v1','actualSourceGeometryFamilies':3,
        'sourceOriginalTerrainNeutralPages':len(t),'sourceOriginalEntityPartPages':len(e),'sourceOriginalEngineInstancePages':len(i),
        'actualNativePageCount':len(allrows),'exactSourceCanonicalVertices':sum(r['actualSourceVertices']for r in allrows),
        'exactNativeTriangleIndexWords':sum(r['actualSourceTriangleIndices']for r in allrows),
        'exactOriginalSourceMaterialPixelWords':sum(r['exactSourceMaterialPixels']for r in allrows),
        'exactMapBytesRoundtrip':16384*len(allrows),'genericSourceRuntimeFooter':'CIGK v1 at15600, DATA ONLY source scene binding unbound',
        'sourceGeometryCompilerNoWorldSelection':True,'sourceOriginalContextualSelectionAndLightingAdmitted':False,'sourceNativeOitOriginalOrderAdmitted':False,
        'sourceOriginalActorOrInstanceRawTransformSemanticsAdmitted':False,'actualGraphics':False,
        'terrainSourceRefusals':refused,'pageReceipts':allrows}
    (a.out/'receipt.json').write_text(json.dumps(result,indent=2)+'\n');print(json.dumps({k:v for k,v in result.items()if k!='pageReceipts'},indent=2))
if __name__=='__main__':main()
