#!/usr/bin/env python3
"""Generic original fixed-branch opaque geometry compiler with native physical stock item route.
No actor/mod-name rendering dispatch; source model resource adapter has certified immutable operations.
"""
import argparse,pathlib,json,hashlib,struct,io,zipfile,math,subprocess,re
from PIL import Image
import numpy as np
D=pathlib.Path(__file__).parent
def sha(x):return hashlib.sha256(x).hexdigest()
def f(v):return np.array(v,dtype='<i4').view('<f4')
def F(v):return struct.unpack('<f',struct.pack('<I',v&0xffffffff))[0]
def u(v):return v&0xffffffff
def check(b,why):
 if not b:raise ValueError(why)
def packed(img,x,y,p):
 p+=b'\0'*((-len(p))%3)
 for i in range(0,len(p),3):img.putpixel((x+i//3,y),(*p[i:i+3],255))
def pose_generic(local,j):
 yaw=np.float32(F(j['actualNativeRendererYawBits']));half=np.float32(np.float32(np.float32(180)-yaw)*np.float32(.017453292)*np.float32(.5))
 s=np.sin(half,dtype=np.float32);c=np.cos(half,dtype=np.float32);a=np.float32(c*c-s*s);b=np.float32(2*(s*c))
 r=np.array([[a,0,b],[0,1,0],[-b,0,a]],np.float32)
 p=f(local['positionsF32Bits']);n=f(local['normalsF32Bits']);nv=(n@r.T)
 dp=f(j['actualNativeDispatcherInputPoseBits']).reshape((4,4)).T
 return (p@r.T+np.array([0,.375,0],np.float32)+dp[:3,3]).astype(np.float32),np.trunc(np.clip(nv,-1,1)*127).astype(np.int8)
def raw_state(j,raw):
 check(j['actualNativeSingleSourceRendererInvocation'] and j['sourceCurrentPosition']==j['sourcePreviousPosition']==j['sourceInterpolatedPosition'] and j['sourceVelocity']==[0,0,0] and not j['sourceInWater'] and not j['sourceInvisible'],'original held source actor state')
 # Read actual typed source input program supplied by already-qualified source compiler.
 st=raw['sourceNativeRawModelInputs']
 check(st['net.minecraft.world.entity.vehicle.Boat.DATA_ID_PADDLE_LEFT']==st['net.minecraft.world.entity.vehicle.Boat.DATA_ID_PADDLE_RIGHT']==False and st['net.minecraft.world.entity.vehicle.Boat.paddlePositions']==[0,0] and st['sourceRawHurtTime']==0 and F(st['sourceRawDamageF32Bits'])==F(st['sourceRawBubbleCurrentF32Bits'])==F(st['sourceRawBubbleOldF32Bits'])==0 and st['sourceRawNativeBoatStatus']['sourceEnumName']=='ON_LAND','original source branch not held dry')
 yaw=F(j['actualNativeRendererYawBits']);code=int(round((yaw%360)*65536/360))&65535;decoded=code*(360/65536);decoded=decoded-360 if code>=32768 else decoded
 check(decoded==yaw,'source raw yaw cannot be encoded exactly')
 light=raw['sourceRawOriginalLightmapRecipe'];check(raw['sourceNativePackedLightUV2']==15728640 and light['nativeDimensionHookNoop'] and not light['nativeJomlFma'] and not light['forceBrightMap'] and light['skyFlashTicks']==0 and F(light['skyDarken'])==1 and F(light['gamma'])==.5 and F(light['dimensionAmbient'])==0 and not light['hasNightVision'] and not light['conduitPower'] and all(F(light[k])==0 for k in ('darknessGammaRaw','darknessPulseBeforeOption','nightVisionScale','waterVision','worldDarken')),'unsupported original source light recipe')
 check(raw['sourceRawOriginalFog']['shape']=='CYLINDER' and F(raw['sourceRawOriginalFog']['startBits'])>0,'source fog raw')
 return code
def main():
 p=argparse.ArgumentParser();p.add_argument('source',type=pathlib.Path);p.add_argument('typed_raw_bank',type=pathlib.Path);p.add_argument('native_body_asset',type=pathlib.Path);p.add_argument('stock',type=pathlib.Path);p.add_argument('base',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
 source={(j['sourceUUID'],j['sourceFrame']):j for j in json.load(open(a.source/'actual-source-entity-frames.json'))}
 rawreceipt=json.load(open(a.typed_raw_bank/'receipt.json'));rows={(x['sourceUUID'],x['sourceFrame']):x for x in rawreceipt['rows']}
 native=json.load(open(a.native_body_asset));assets=native['nativeHeldBranchLocalAssets'];controls=native['nativeSourceControls'];groups={};sourcecontrols=[]
 for c in controls:
  key=(c['sourceUUID'],c['sourceFrame']);j=source[key];r=rows[key];rawdata=(a.typed_raw_bank/r['sourceRawFields']['file']).read_bytes();check(sha(rawdata)==r['sourceRawFields']['sha256'],'actual source raw authority')
  raw=json.loads(rawdata);code=raw_state(j,raw)
  body=next(o for o in j['actualNativeSourceRendererOracles'] if o['sourceRawVertexStride']==36 and 'entity_cutout_no_cull' in o['sourceRenderType']);data=(a.source/body['sourceActualRendererOracleMeshFile']).read_bytes();check(sha(data)==body['sourceActualRendererOracleMeshSha256'],'actual original source body mesh')
  check(body['sourceRawVertexCount']==len(data)//36 and body['sourcePrimitiveMode']=='QUADS' and 'writeColor=true, writeDepth=true' in body['sourceRenderType'],'source native opaque contract')
  pos=np.array([struct.unpack_from('<fff',data,i)for i in range(0,len(data),36)],dtype=np.float32);uv=np.array([struct.unpack_from('<ff',data,i+16)for i in range(0,len(data),36)],dtype=np.float32);normal=np.array([struct.unpack_from('<bbb',data,i+32)for i in range(0,len(data),36)],dtype=np.int8)
  actual=c['actualOriginalPosedAttributes'];check(np.array_equal(pos,f(actual['positionsF32Bits'])) and np.array_equal(uv,f(actual['uvF32Bits'])) and np.array_equal(normal,np.trunc(np.clip(f(actual['normalsF32Bits']),-1,1)*127).astype(np.int8)),'original actual source native body attributes mismatch')
  local=assets[c['originalNativeModelClass']];gp,gn=pose_generic(local,j);err=float(np.max(abs(gp-pos)));check(err<=1.e-6 and np.array_equal(gn,normal) and np.array_equal(uv,f(local['uvF32Bits'])),'generic source held branch geometry/normals')
  tex=body['sourceNativeTextureResource'];src=(a.source/'textures'/(tex['sourceTextureSha256']+'.bin')).read_bytes();check(sha(src)==tex['sourceTextureSha256'],'source body texture')
  im=Image.open(io.BytesIO(src)).convert('RGBA');check(set(im.getchannel('A').getdata())<={0,255},'source mask requires original binary alpha')
  # Actual paired source native light recipe source texture sample oracle; never upload final RGB.
  lr=raw['sourceRawOriginalLightmapRecipe'];lp=(a.source/lr['sourcePaletteFile']).read_bytes();check(sha(lp)==lr['sourcePaletteSha256'],'actual native original source lightmap digest')
  check(Image.open(io.BytesIO(lp)).convert('RGBA').getpixel((0,15))==(251,251,251,255),'source raw invariant light sample mismatch')
  # Exact source raw recipe specialization at (0,15); original block level is 0 and
  # ambient=0 -> flicker disappears. Client computes formula from input, not final color.
  x=np.float32(F(lr['skyDarken']));x=np.float32(x*np.float32(.95)+np.float32(.05));x=np.float32(x+np.float32(np.float32(.75)-x)*np.float32(.04));rr=np.float32(1-x);pw=np.float32(rr*rr);pw=np.float32(pw*rr);pw=np.float32(pw*rr);x=np.float32(x+np.float32(np.float32(1-pw)-x)*np.float32(F(lr['gamma'])));x=np.float32(x+np.float32(np.float32(.75)-x)*np.float32(.04));check(int(np.float32(x*255))==251,'client raw light formula')
  mat={'textureSHA256':tex['sourceTextureSha256'],'rawLightDirections':raw['sourceRawOriginalLightDirections'],'rawSkyDarken':lr['skyDarken'],'rawGamma':lr['gamma'],'rawAmbient':lr['dimensionAmbient'],'rawFogStart':raw['sourceRawOriginalFog']['startBits'],'rawLightUV2':raw['sourceNativePackedLightUV2']}
  gkey=sha(json.dumps({'local':local,'immutableTypedMaterial':mat},sort_keys=True).encode())
  groups.setdefault(gkey,{'local':local,'mat':mat,'img':im,'rows':[]})
  d={'sourceUUID':key[0],'sourceFrame':key[1],'sourceTypeProvenanceOnly':j['sourceTypeId'],'sourceLifetime':j['sourceLifetime'],'sourceRawPosition':j['sourceCurrentPosition'],'sourceRawYawToken16':code,'nativeCustomModelDataColorRGB':(177<<16)|code,'sourceOriginalTextureSHA256':tex['sourceTextureSha256'],'sourceOriginalRawGeometrySHA256':sha(data),'immutableAssetKey':gkey,'maxPositionError':err,'sourceNativePackedNormalsExact':len(normal),'sourceNativeUVExact':len(uv),'sourceNativeMaterialPhase':'opaque-before-depth-mask','sourceOriginalModelClass':c['originalNativeModelClass'],'productionAdmission':False}
  groups[gkey]['rows'].append(d);sourcecontrols.append(d)
 check(len(groups)==2 and len(sourcecontrols)==12,'actual source coverage')
 srczip=zipfile.ZipFile(a.base);new={};assets_out=[]
 for key,g in groups.items():
  local=g['local'];mat=g['mat'];im=g['img'];count=len(local['positionsF32Bits'])//4
  # Two opposite source-winding records for exact two-sided source cull=false.
  # Native proxy item physical quads are all SOUTH; shader reconstructs source
  # original local positions preserving ordered UVs and original normals.
  n=count*2;width=1024;height=1<<(max(128,math.ceil(n/8)*8)-1).bit_length()
  atlas=Image.new('RGBA',(width,height),(0,0,0,255));sx=sy=16
  padded=np.pad(np.asarray(im),((16,16),(16,16),(0,0)),mode='edge');atlas.paste(Image.fromarray(padded),(0,0));check(atlas.crop((sx,sy,sx+im.width,sy+im.height)).tobytes()==im.tobytes(),'exact source original sprite')
  elements=[];records=[]
  for k in range(n):
    q=k//2;order=[0,1,2,3] if k%2==0 else [0,3,2,1]
    x=512+(k%8)*64+1;y=(k//8)*8+1;corners=[(x,y),(x,y+4),(x+32,y+4),(x+32,y)]
    for j,(mx,my) in enumerate(corners):
      i=q*4+order[j];p=[u(v)for v in local['positionsF32Bits'][i]];normal=[u(v)for v in local['normalsF32Bits'][i]];uv=[F(v)for v in local['uvF32Bits'][i]]
      duv=[sx+uv[0]*im.width-mx,sy+uv[1]*im.height-my]
      payload=struct.pack('<3I2f3I6I5I',*p,*duv,*normal,*[u(v)for v in sum(mat['rawLightDirections'],[])],u(mat['rawSkyDarken']),u(mat['rawGamma']),u(mat['rawAmbient']),u(mat['rawFogStart']),u(mat['rawLightUV2']))+bytes((j,1,0,0))
      check(len(payload)==80,'metadata size')
      packed(atlas,mx,my,b'\xf9\x39\xcf'+payload)
      atlas.putpixel((mx+28,my),(62,184,23,255));records.append({'proxyFace':k,'nativeOriginalQuad':q,'sourceOriginalVertex':i,'metadataXY':[mx,my],'carrierCorner':j})
    elements.append({'from':[0,0,0],'to':[16,16,16],'faces':{'south':{'uv':[(x+.5)*16/width,(y+.5)*16/height,(x+32+.5)*16/width,(y+4+.5)*16/height],'texture':'#data','tintindex':0}}})
  name='cim_opaque_actor/'+key[:24];ref='c-imagine:'+name;sprite='c-imagine:block/'+name
  model={'parent':'minecraft:block/block','textures':{'data':sprite,'particle':sprite},'elements':elements}
  item={'model':{'type':'minecraft:model','model':ref,'tints':[{'type':'minecraft:custom_model_data','index':0,'default':0xffffff}]}}
  png=io.BytesIO();atlas.save(png,format='PNG');new[f'assets/c-imagine/models/{name}.json']=json.dumps(model,separators=(',',':')).encode();new[f'assets/c-imagine/items/{name}.json']=json.dumps(item,separators=(',',':')).encode();new[f'assets/c-imagine/textures/block/{name}.png']=png.getvalue()
  assets_out.append({'immutableAssetKey':key,'model':ref,'texture':sprite,'originalSourceTextureSHA256':mat['textureSHA256'],'atlasSize':[width,height],'nativeOriginalQuads':count,'nativePhysicalProxyQuads':n,'nativeProxyVertexRecords':records,'textureSHA256':sha(png.getvalue()),'itemModelRef':ref})
  for r in g['rows']:r['itemModelRef']=ref;r['nativeDisplayPose']={'entityYaw':180.0,'entityPitch':0.0,'billboard':'fixed','itemContext':'none','transformation':'identity','shadowRadius':0,'sourceRawPosition':r['sourceRawPosition'],'displayCullingWidth':4,'displayCullingHeight':4}
 # Exact common item shader branch; preserve other item/direct lanes.
 vsname='assets/minecraft/shaders/core/item.vsh';fsname='assets/minecraft/shaders/core/item.fsh';vs=srczip.read(vsname).decode();fs=srczip.read(fsname).decode()
 check(vs.count('    cimCrackStage =')==1 and 'cimDirectCutout' in vs and 'layout(location=11)' in fs and '249,57,207' not in vs,'exact legacy item integration markers')
 # use existing direct cutoff varying; add fog raw varying at location12
 vs=vs.replace('void main() {','layout(location=12) flat out float cimOpaqueActorFog;\nvoid main() {',1)
 vs=vs.replace('    cimCrackStage =',(D/'opaque_actor_vertex.glsl').read_text()+'\n    cimOpaqueActorFog=cimOpaqueActorFogStart;\n    cimCrackStage =',1)
 # existing cimSurface multiplies by native target palette; our source route overrides.
 vs=vs.replace('if(cimSurface) vertexColor=cimColor*sample_lightmap(Sampler2,cimLight);','if(cimSurface && !cimOpaqueActor) vertexColor=cimColor*sample_lightmap(Sampler2,cimLight);')
 anchor='lightMapColor = cimSurface ? vec4(1.0) :'
 check(vs.count(anchor)==1,'native lightmap assignment')
 vs=vs.replace(anchor,'lightMapColor = cimOpaqueActor ? vec4(cimOpaqueActorLight,1.0) : cimSurface ? vec4(1.0) :')
 fs=fs.replace('void main() {','layout(location=12) flat in float cimOpaqueActorFog;\nvoid main() {',1)
 hook='''    if(cimDirectCutout==259){
#if defined(OIT) || defined(OIT_ALPHA_ONLY) || defined(GLINT)
        discard;
#else
        if(vertexColor.a==0.||cimOpaqueActorFog<=0.||cylindricalVertexDistance>cimOpaqueActorFog)discard;
        ivec2 extent=textureSize(Sampler0,0);
        vec4 original=texelFetch(Sampler0,ivec2(floor(texCoord0*vec2(extent))),0);
        if(original.a<.1)discard;
        fragColor=original*vertexColor*lightMapColor*ColorModulator;return;
#endif
    }
'''
 fs=fs.replace('    vec4 color = texture(Sampler0, texCoord0);',hook+'    vec4 color = texture(Sampler0, texCoord0);',1);new[vsname]=vs.encode();new[fsname]=fs.encode()
 outzip=a.out/'CIM-NATIVE-GENERIC-OPAQUE-PHASE-QA.zip';meta=json.loads(srczip.read('pack.mcmeta'))
 with zipfile.ZipFile(outzip,'w',zipfile.ZIP_DEFLATED)as z:
  z.writestr('pack.mcmeta',json.dumps({'pack':meta['pack']}))
  for k,v in sorted(new.items()):z.writestr(k,v)
 stock=zipfile.ZipFile(a.stock)
 def expand(src):
   return re.sub(r'^\s*#include\s+<minecraft:([^>]+)>\s*$',lambda m:expand(srczip.read('assets/minecraft/shaders/include/'+m.group(1)).decode() if 'assets/minecraft/shaders/include/'+m.group(1) in srczip.namelist()else stock.read('assets/minecraft/shaders/include/'+m.group(1)).decode()),src,flags=re.M)
 variants=[['ALPHA_CUTOUT .1'],['ALPHA_CUTOUT .1','GLINT'],['ALPHA_CUTOUT .1','GLINT','GLINT_SPECIAL'],['OIT','OIT_ALPHA_ONLY','OIT_DEPTH_BOUNDS','OIT_WAVELET_RANK 2','OIT_COEFF_COUNT 8','OIT_COEFF_ATTACHMENT_COUNT 2'],['OIT','OIT_ALPHA_ONLY','OIT_TRANSMITTANCE','OIT_WAVELET_RANK 2','OIT_COEFF_COUNT 8','OIT_COEFF_ATTACHMENT_COUNT 2'],['OIT','OIT_ACCUMULATE','OIT_WAVELET_RANK 2','OIT_COEFF_COUNT 8','OIT_COEFF_ATTACHMENT_COUNT 2']]
 for idx,defs in enumerate(variants):
  files=[]
  for txt,stage in [(vs,'vert'),(fs,'frag')]:
   txt=expand(txt).replace('#version 330','#version 330\n'+'\n'.join('#define '+x for x in defs),1);f0=a.out/f'link{idx}.{stage}';f0.write_text(txt);files.append(f0)
  r=subprocess.run(['glslangValidator','-l',*map(str,files)],capture_output=True,text=True,timeout=60);(a.out/f'link{idx}.log').write_text(r.stdout+r.stderr);check(r.returncode==0,(idx,r.stdout,r.stderr))
 receipt={'schema':'cim.native-generic-opaque-phase.v1','sourceNativeBodies':len(groups),'sourceNativeFrames':len(sourcecontrols),'sourceOriginalNativeVertices':sum(x['sourceNativeUVExact']for x in sourcecontrols),'originalSourceNormalAndUVExact':True,'maxSourceHeldBranchPositionError':max(x['maxPositionError']for x in sourcecontrols),'actualNativeOpaquePhysicalProxyQuads':sum(x['nativePhysicalProxyQuads']for x in assets_out),'sourceAssetStaticOnly':True,'sourceRawYawTokenNoFinalPoseTransport':True,'lightComputedFromOriginalRawInputSpecializationNotFinalRGB':True,'sourceOriginalDynamicStateUnrepresentableRefused':True,'actualGLSLNativeInterfaceVariants':len(variants),'baseSHA1':hashlib.sha1(a.base.read_bytes()).hexdigest(),'overlaySHA1':hashlib.sha1(outzip.read_bytes()).hexdigest(),'assets':assets_out,'rows':sourcecontrols,'actualNativeGraphics':False,'productionAdmission':False}
 (a.out/'receipt.json').write_text(json.dumps(receipt,indent=2));print({k:v for k,v in receipt.items()if k not in ('assets','rows')})
if __name__=='__main__':main()
