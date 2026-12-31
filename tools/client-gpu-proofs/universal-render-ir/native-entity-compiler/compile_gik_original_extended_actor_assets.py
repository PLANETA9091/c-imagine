#!/usr/bin/env python3
"""Original source extended actor neutral per-part geometry and typed raw source state.
No solved pose/matrix or frame mesh. Body texture exact original source resource;
depth-only geometry is separate without invented UV/color/alpha/material.
Current target runtime refuses until original raw program operation support.
"""
import argparse,pathlib,json,hashlib,struct,importlib.util,math,io
import numpy as np
from PIL import Image
p=argparse.ArgumentParser();p.add_argument('source',type=pathlib.Path);p.add_argument('proof',type=pathlib.Path);p.add_argument('indexedCompiler',type=pathlib.Path);p.add_argument('genericCompiler',type=pathlib.Path);p.add_argument('palette',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
def mod(path,name):s=importlib.util.spec_from_file_location(name,path);m=importlib.util.module_from_spec(s);s.loader.exec_module(m);return m
m=mod(a.indexedCompiler,'originalIndexed');g=mod(a.genericCompiler,'genericOriginal');sha=lambda x:hashlib.sha256(x).hexdigest();fb=lambda x:struct.unpack('<I',struct.pack('<f',x))[0];F=lambda x:struct.unpack('<f',struct.pack('<I',x&0xffffffff))[0];U=lambda x:x&0xffffffff
def canon(x):return json.dumps(x,sort_keys=True,separators=(',',':')).encode()
def write(n,b):p=a.out/n;p.write_bytes(b);return {'file':n,'sha256':sha(b),'bytes':len(b)}
def material_crop(image,uv,sourceName,sourceSHA):
 dims=image.size;assert all(d>0 and d&(d-1)==0 for d in dims),'exact source power-of-two sheet required for dyadic crop'
 boxes=[]
 for axis,dim in enumerate(dims):
  # Include source original clamped inclusive UV endpoints and a one-texel
  # margin where available, then smallest aligned power-of-two crop.
  lo=max(0,math.floor(float(np.min(uv[:,axis]))*dim)-1);hi=min(dim-1,math.floor(float(np.max(uv[:,axis]))*dim)+1);span=1
  while lo//span!=hi//span:span*=2
  origin=(lo//span)*span;boxes.append((origin,span))
 (x,w),(y,h)=boxes;crop=image.crop((x,y,x+w,y+h));bounds=(fb(x/dims[0]),fb(y/dims[1]),fb((x+w)/dims[0]),fb((y+h)/dims[1]));rgba=crop.tobytes();digest=sha(canon({'fullSourceImageSHA256':sourceSHA,'crop':(x,y,w,h)})+rgba)
 return (sourceName,digest,bounds,(w,h),rgba),(x,y,w,h)
def verify_crop(image,source_uv,box,crop,rng):
 x,y,w,h=box;W,H=image.size;pix=np.array(image);local=np.frombuffer(crop[4],dtype=np.uint8).reshape(h,w,4);bounds=np.array([F(z)for z in crop[2]],dtype=np.float32);assert np.array_equal(local,pix[y:y+h,x:x+w]);controls=0
 for q in source_uv.reshape(-1,4,2):
  for ids in ((0,1,2),(2,3,0)):
   for b in [np.eye(3,dtype=np.float32)[i]for i in range(3)]+[v.astype(np.float32)for v in rng.dirichlet(np.ones(3),32)]:
    uv=(q[ids[0]]*b[0]+q[ids[1]]*b[1]+q[ids[2]]*b[2]).astype(np.float32);src=np.clip(np.floor(uv*np.array([W,H],dtype=np.float32)),0,np.array([W-1,H-1])).astype(int);dst=np.clip(np.floor((uv-bounds[:2])/(bounds[2:]-bounds[:2])*np.array([w,h],dtype=np.float32)),0,np.array([w-1,h-1])).astype(int);assert np.array_equal(src,dst+[x,y]) and np.array_equal(pix[src[1],src[0]],local[dst[1],dst[0]]),(uv,box,src,dst);controls+=1
 return controls
pal=json.loads(a.palette.read_bytes())['packetBytes'];actual=json.loads((a.source/'actual-source-entity-frames.json').read_bytes());sourceRows={ (r['sourceUUID'],r['sourceFrame']):r for r in actual};proof=json.loads(a.proof.read_bytes());progs=proof['programs'];banks={};frames=[];depthBanks={};sampleRows=json.loads((a.source/'actual-source-presented-frame-receipts.json').read_bytes());sample={r['sourceFrame']:r for r in sampleRows}
for r in proof['observations']:
 o=sourceRows[(r['sourceUUID'],r['sourceFrame'])];gpath=a.source/'model-programs'/(r['sourceOriginalStaticModelSHA256']+'.json');assert sha(gpath.read_bytes())==r['sourceOriginalStaticModelSHA256'];geom=json.loads(gpath.read_bytes());parts=geom['nativeStaticPartGeometry'];program=progs[r['sourceNativeModel']];ops=canon(program);programSHA=sha(ops);originalPass=next(x for x in o['actualNativeSourceRendererOracles']if x['sourceOracleBufferOrdinal']==0);tex=originalPass['sourceNativeTextureResource'];texsha=tex['sourceTextureSha256'];origtex=(a.source/'textures'/(texsha+'.bin')).read_bytes();assert sha(origtex)==texsha;im=Image.open(io.BytesIO(origtex)).convert('RGBA');sprite=(tex['sourceTextureId'],texsha,(fb(0),fb(0),fb(1),fb(1)),im.size,im.tobytes());assetKey=sha(canon({'geometry':r['sourceOriginalStaticModelSHA256'],'nativeOriginalProgram':programSHA,'sourceOriginalTexture':texsha,'sourceNativeTypedState':originalPass['actualNativeRenderStateShards']}));
 if assetKey not in banks:
  rows=[];rest=[];allquad=0
  for part,pr in enumerate(parts):
   assert pr['path']==program['sourceStaticPartPaths'][part];rest+=list(map(U,pr['initialSourcePartPoseF32Bits']))+[fb(1)]*3;verts=[];ix=[];quad=[]
   for cube in pr['nativeSourceCubes']:
    for q in cube['nativePolygons']:
     n=list(map(F,q['sourceNormalF32Bits']));assert all(v in(-1.,0.,1.)for v in n);norm=sum((int(v*127)&255)<<(8*k)for k,v in enumerate(n));assert len(q['sourceVertices'])==4;v0=len(verts);quad+=[part,*map(U,q['sourceNormalF32Bits'])]
     for v in q['sourceVertices']:
      xyz=[fb(F(x)*.0625)for x in v['sourcePositionF32Bits']];assert [fb(F(x)*16.)for x in xyz]==list(map(U,v['sourcePositionF32Bits']));uv=list(map(U,v['sourceUVF32Bits']));verts.append([*xyz,0,*uv,0,0,norm]);quad+=xyz+uv
     ix.extend([[v0,v0+1,v0+2],[v0+2,v0+3,v0]])
   if not ix:continue
   V=np.array(verts,dtype='<u4');IX=np.array(ix,dtype='<u4');qbytes=struct.pack('<%dI'%len(quad),*quad);qsha=sha(qbytes);source=sha(canon({'model':r['sourceOriginalStaticModelSHA256'],'partPath':pr['path'],'rawNeutralGeometry':qsha,'program':programSHA,'texture':texsha}));namespace=sha(('data-only-unbound-extended-actor:'+assetKey).encode());uv=V[:,4:6].view('<f4');needed,box=material_crop(im,uv,tex['sourceTextureId'],texsha);mats=[needed];matindices=[0]*len(IX);controls=verify_crop(im,uv,box,needed,np.random.default_rng(42));cropBoxes=[box];raw,_=m.encoded_page(V,IX,mats,matindices,namespace,qsha,sha(IX.tobytes()),source);
   if len(raw)>=10000:
    mats=[];matindices=[];cropBoxes=[];controls=0;slots={}
    for qi,quv in enumerate(uv.reshape(-1,4,2)):
     crop,box=material_crop(im,quv,tex['sourceTextureId'],texsha);k=slots.get(box)
     if k is None:k=len(mats);slots[box]=k;mats.append(crop);cropBoxes.append(box)
     matindices.extend([k,k]);controls+=verify_crop(im,quv,box,crop,np.random.default_rng(42+qi))
    raw,_=m.encoded_page(V,IX,mats,matindices,namespace,qsha,sha(IX.tobytes()),source)
   assert len(raw)<10000,'original geometry/material bank partition required';detail={'family':'original-model-local-rigid-part','originalNativeSourceModelSHA256':r['sourceOriginalStaticModelSHA256'],'sourcePartPath':pr['path'],'sourcePartIndex':part,'sourceStaticRawPoseProgramSHA256':programSHA,'sourceNativeTypedRenderStates':originalPass['actualNativeRenderStateShards'],'sourceOriginalTextureSHA256':texsha,'sourceOriginalTextureCropBoxes':cropBoxes,'sourceExactOriginalNearestTexelControls':controls,'sourceGeometryFixtureAuthority':o['sourceLifetime'],'runtimeVisualAdmission':False};rr=g.write_bank(a.out,assetKey[:16]+'-part-'+str(part),raw,0x137,0,source,pal,detail,V,IX,mats,matindices);rows.append(rr);allquad+=len(ix)//2
  banks[assetKey]={'sourceStaticAssetKey':assetKey,'sourceOriginalStaticModelSHA256':r['sourceOriginalStaticModelSHA256'],'sourceOriginalTextureSHA256':texsha,'originalTypedNativeRenderStates':originalPass['actualNativeRenderStateShards'],'sourceStaticPartCount':len(parts),'sourceNeutralPotentialQuads':allquad,'sourceRawPoseProgram':write(assetKey[:16]+'-source-program.json',ops),'sourceRestPoseWords':write(assetKey[:16]+'-rest.u32',struct.pack('<%dI'%len(rest),*rest)),'nativePartBanks':rows,'runtimeVisibleAdmission':False}
 # Each source raw frame record is actual entity authority + native source light
 # inputs from the same presented original actor source frame. No computed part
 # poses, visibility decisions, source root matrices, output pixels or vertices.
 fr=sample[r['sourceFrame']];assert fr['sourceLifetime']==o['sourceLifetime'] and fr['actualSourceClientGameTime']==o['sourceClientGameTime'];recipe=fr['actualSourceSameFrameLightRecipe'];assert sha((a.source/recipe['sourcePaletteFile']).read_bytes())==recipe['sourcePaletteSha256'];raw={'sourceUUID':r['sourceUUID'],'sourceLifetime':o['sourceLifetime'],'actualSourceFrame':r['sourceFrame'],'sourceTypeId':r['sourceTypeId'],'sourceNativeTypeId':o['sourceNativeTypeId'],'sourceRuntimeId':o['sourceRuntimeId'],'sourceNativeActorAge':o['sourceClientAge'],'sourceNativeGameTime':o['sourceClientGameTime'],'actualSourceLocalPlayerTick':o['actualSourceLocalPlayerTickCount'],'originalPartialBits':U(o['sourcePartialBits']),'sourceOriginalPreviousPosition':o['sourcePreviousPosition'],'sourceOriginalCurrentPosition':o['sourceCurrentPosition'],'sourceRawYawPitchBits':list(map(U,o['sourceYawPitchF32Bits'])),'sourceRawBodyHeadYawBits':o.get('sourceLivingInputs',{}).get('sourceBodyHeadAnglesF32Bits'),'sourceNativePackedLightUV2':o['actualNativeRendererPackedLight'],'sourceRawOriginalLightDirections':o['actualSourceShaderLightDirectionBits'],'sourceRawOriginalLightmapRecipe':recipe,'sourceRawOriginalFog':o['actualNativeSourceFog'],'sourceNativeRawModelInputs':r['sourceRawPoseInputs'],'sourceRawNativeDataWireHex':o['sourceNativeSyncedData']['actualNativeEntityDataWireHex']};state=write(r['sourceUUID']+'-%02d-raw.json'%r['sourceFrame'],canon(raw));frames.append({'sourceUUID':r['sourceUUID'],'sourceFrame':r['sourceFrame'],'sourceTypeId':r['sourceTypeId'],'sourceStaticAssetKey':assetKey,'sourceRawFields':state,'sourceVisibleBodyCubeCountOracle':r['nativeSourceBodyCubeCommands'],'sourceEquipmentPassAdmission':False,'targetRuntimeVisibleAdmission':False})
 if r['sourceNativeDepthOnlyProgram']:
  dp=r['sourceNativeDepthOnlyProgram'];key=dp['sourceTypedDepthOnlyCubeProgramSHA256'];path=a.source/'cube-programs'/(key+'.json');assert sha(path.read_bytes())==key;c=json.loads(path.read_bytes());positions=[];tri=[]
  for quad in c['nativePolygons']:
   assert len(quad['sourceVertices'])==4;st=len(positions);positions += [[fb(F(v)*.0625)for v in q['sourcePositionF32Bits']]for q in quad['sourceVertices']];tri += [[st,st+1,st+2],[st+2,st+3,st]]
  if key not in depthBanks:depthBanks[key]={'sourceOriginalLocalDepthOnlyCubeProgramSHA256':key,'sourceOriginalRestPoseBits':dp['originalImmutableLocalRestF32Bits'],'nativeSourcePositionOnlyVertices':write(key[:16]+'-depth-position.u32',np.array(positions,dtype='<u4').tobytes()),'nativeSourceTriangleIndices':write(key[:16]+'-depth-index.u32',np.array(tri,dtype='<u4').tobytes()),'sourceNativePrimitiveMode':'QUADS','sourceRawVertexStrideBytes':12,'sourceNativeWriteColor':False,'sourceNativeWriteDepth':True,'sourceNativeBackfaceCull':True,'sourceNoOriginalMaterialOrUV':True,'targetDepthCarrierAdmission':False}
assert len(frames)==18 and len(banks)==3;out={'schema':'cim.gik-original-extended-actor-source-assets.v1','actualSourceOriginalTypeCount':len(banks),'actualSourceFrameCount':len(frames),'originalNeutralPotentialQuads':sum(x['sourceNeutralPotentialQuads']for x in banks.values()),'nativeOriginalPartBanks':sum(len(x['nativePartBanks'])for x in banks.values()),'bodySourceOriginalGeometryAndTextureExact':True,'sourceWaterDepthOnlyStaticBanks':len(depthBanks),'sourceRawPoseNoOutputPoseTransport':True,'runtimeVisualAdmission':False,'originalActorAssets':list(banks.values()),'originalDepthOnlyAssets':list(depthBanks.values()),'rows':frames};(a.out/'receipt.json').write_text(json.dumps(out,indent=2));print(json.dumps({k:v for k,v in out.items()if k not in ('originalActorAssets','originalDepthOnlyAssets','rows')},indent=2))
