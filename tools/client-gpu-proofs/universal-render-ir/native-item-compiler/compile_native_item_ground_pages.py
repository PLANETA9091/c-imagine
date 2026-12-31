#!/usr/bin/env python3
"""Fixed random 20 source item audit, generic known native ground program admission.
No per-ID special rendering or replacement. Unsupported source rows are explicit fail-closed marker pages.
Original native static geometry/texture/pose inputs only; no source final transformed frame mesh/color upload.
"""
import argparse,json,pathlib,struct,hashlib,uuid,math,sys,re,collections,os
from PIL import Image
import numpy as np
P=pathlib.Path(__file__).parent;IR=P.parent
sys.path.insert(0,str(IR));from compile_native_context_quad_programs import local_uv,f,bits
from compile_native_material_compression import compress
LP=pathlib.Path(os.environ.get('CIM_SOURCE_LIGHT_RECIPE_DIR',str(IR.parent/'astra-cim-omega-shader/universal-native-light-lowering')));sys.path.insert(0,str(LP));from source_lightmap_recipe import LightmapInput,native_lightmap_texel
J=lambda p:json.loads(p.read_text());sha=lambda x:hashlib.sha256(x).hexdigest();U=lambda x:x&0xffffffff;fb=lambda x:struct.unpack('<I',struct.pack('<f',x))[0];F=lambda x:struct.unpack('<f',struct.pack('<I',U(x)))[0]
ap=argparse.ArgumentParser();ap.add_argument('source',type=pathlib.Path);ap.add_argument('out',type=pathlib.Path);ap.add_argument('--manifest',type=pathlib.Path,required=True);ap.add_argument('--manifest-sha256',required=True);ap.add_argument('--native-palette-receipt',type=pathlib.Path,required=True);a=ap.parse_args();a.out.mkdir(exist_ok=False)
manifest=a.manifest;assert sha(manifest.read_bytes())==a.manifest_sha256;ids=J(manifest)['items'];assert 0<len(ids)<=65535 and len(set(ids))==len(ids)
palette=J(a.native_palette_receipt)['packetBytes'];BASE=len(palette);assert BASE==192 and len(set(palette))==192
def enc(words):
 out=[]
 for v in words:
  x=U(v);q=[0]*5
  for i in range(4,-1,-1):x,q[i]=divmod(x,BASE)
  assert x==0;out+=list(palette[k]for k in q)
 return bytes(out)
def checksum(words):
 h=0x811c9dc5
 for x in words:h=U((h^U(x))*0x01000193)
 return h
def checked(w):return w+[checksum(w)]
def uintuuid(s):return list(struct.unpack('>4I',uuid.UUID(s).bytes))
def hashword(x):return int(x[:8],16)
def splitpos(v):
 assert math.isfinite(v) and abs(v)<=30_000_000
 i=math.floor(v);b=fb(v-i)
 if F(b)==1.:i+=1;b=0
 return U(i),b
rows=J(a.source/'actual-source-item-frames.json');frames=J(a.source/'actual-source-presented-frame-receipts.json')
assert len(rows)==len(ids) and len(frames)==(len(ids)+3)//4
rowBy={r['sourceRandomSampleIndex']:r for r in rows};assert sorted(rowBy)==list(range(len(ids)))
frameBy={r['frame']:r for r in frames};assert sorted(frameBy)==list(range(len(frames)))
life=J(a.source/'complete.json')['sourceLifetime'];assert len(uuid.UUID(life).bytes)==16
recipeFields=('skyDarken','skyFlashTicks','dimensionAmbient','forceBrightMap','blockFlicker','darknessOption','darknessGammaRaw','darknessPulseBeforeOption','hasNightVision','nightVisionScale','waterVision','conduitPower','worldDarken','gamma','nativeJomlFma','nativeDimensionHookNoop')
boolFields={'forceBrightMap','hasNightVision','conduitPower','nativeJomlFma','nativeDimensionHookNoop'}
def need(v,why):
 if not v:raise ValueError(why)
def lightword(frame):
 e=frame['actualSourceSameFrameLightRecipe'];need(e['nativeDimensionHookNoop'] and not e['nativeJomlFma'],'source lightmap hook/precision unsupported')
 lp=a.source/e['sourcePaletteFile'];need(sha(lp.read_bytes())==e['sourcePaletteSha256'],'actual source native palette digest')
 light=LightmapInput(**{k:e[k]if k in boolFields or k=='skyFlashTicks' else F(e[k])for k in recipeFields})
 source=Image.open(lp).convert('RGBA');actual=tuple(source.getpixel((0,15)));expected=tuple(native_lightmap_texel(0,15,light));need(actual==expected and actual[0]==actual[1]==actual[2] and actual[3]==255,'actual source relevant col0 sky15 recipe not exact gray')
 proofhash=sha(json.dumps(e,sort_keys=True,separators=(',',':')).encode());w=[0x43494c4d,1,1,*[int(e[k])for k in recipeFields],int(proofhash[:8],16),int(proofhash[8:16],16)];return checked(w),actual,proofhash,light,source
def meshrows(m):
 b=(a.source/m['meshFile']).read_bytes();need(sha(b)==m['sha256'] and m['stride']==36 and len(b)==m['vertexCount']*36,'unsupported actual native vertex format/source digest')
 return b,[struct.unpack('<9I',b[i:i+36])for i in range(0,len(b),36)]
def meaningfulEqual(r):
 x=r['actualNativeFullLocalMesh'];y=r['actualNativeRecomposedMesh'];need(len(x)==len(y),'native full/recomposed layer counts differ')
 for u,v in zip(x,y):
  need(u['renderType']==v['renderType'] and u['vertexCount']==v['vertexCount'],'native full/recomposed layer identity differs')
  a0,_=meshrows(u);b0,_=meshrows(v);need(all(a0[i:i+35]==b0[i:i+35]for i in range(0,len(a0),36)),'source raw item bob/pose recipe not exact meaningful vertex attrs')
def sourceTex(quad):
 name=quad['sourceSprite'];key=quad['sourceOriginalNativeImageSha256'];fn=sha(name.encode())+'.png';file=a.source/'sprites'/fn;need(sha(file.read_bytes())==key,'native source sprite bytes digest')
 meta=J(file.with_suffix('.json'));need(meta['sourceSprite']==name and meta['sourceOriginalNativeImageSha256']==key,'actual source native sprite binding')
 need(meta['sourceSpriteFrameWidth']==meta['sourceOriginalSheetWidth'] and meta['sourceSpriteFrameHeight']==meta['sourceOriginalSheetHeight'] and len(meta['sourceUniqueFrameIndices'])<=1,'animated native source sprite requires animated-item lane')
 im=Image.open(file).convert('RGBA');need(im.size==(meta['sourceOriginalSheetWidth'],meta['sourceOriginalSheetHeight']),'source native sheet size')
 return key,{'name':name,'width':im.width,'height':im.height,'nativePNGOriginalSha':key,'nativeDecodedRGBAHash':sha(im.tobytes()),'nativePNGFile':fn},im
def splitLayer(m):
 a,b=m['renderType'].split(':CompositeState',1);return a.split('[',1)[-1],b
nativeCutoutStates={splitLayer(m)[1] for r in rows for m in r.get('actualNativeSingleGroundMesh',[]) if splitLayer(m)[0]=='entity_cutout'}
programs={};textures={};offsets={};instances=[];results=[]
for i,id in enumerate(ids):
 r=rowBy[i];status={'index':i,'sourceItemId':id,'sourceGroup':i//4,'sourceUUID':r.get('nativeEntityUuid'),'sourceOriginalGroundCapture':not bool(r.get('sourceOriginalCaptureRefusal'))}
 try:
  need(not r.get('sourceOriginalCaptureRefusal'),'actual source native item capture refused: '+str(r.get('sourceOriginalCaptureRefusal')))
  need(r['sourceItemId']==id and r['sourceRandomGroup']==i//4,'fixed source random item identity mismatch')
  need(not r['nativeCustomModelRenderer'],'actual original source custom item renderer needs non-BakedModel lowering')
  need(bool(r['actualNativeGroundModelClass']),'actual native effective ground model identity missing')
  passes=r['actualSourceBakedModelPasses'];single=r['actualNativeSingleGroundMesh'];need(len(passes)==len(single)==1,'native multi-pass item model not admitted')
  need(r['nativeRenderedCopies']==1 and r['actualClientStackCount']==1,'source default stack copy count differs')
  m=single[0];layer,state=splitLayer(m)
  if state in nativeCutoutStates:layerCode=1
  elif layer=='entity_translucent_cull':
   need(all(x in state for x in ('translucent_transparency','depth_test[<=]','cull[true]','lightmap[true]','overlay[true]','main_target','writeColor=true, writeDepth=true')),'source native translucent render state unsupported');layerCode=2
  else:raise ValueError('source native render layer unsupported: '+layer)
  meaningfulEqual(r);_,v=meshrows(m);q=passes[0]['sourceQuads'];need(len(q)*4==len(v)>0 and len(v)<=512,'source original baked q count/vertex capacity')
  tex={};ims={};geom=[]
  for j,quad in enumerate(q):
   key,z,img=sourceTex(quad);tex.setdefault(key,z);ims.setdefault(key,img);bounds=quad['sourceAtlasBoundsBits'];need(layerCode!=2 or set(img.getchannel('A').getdata())<={0,255},'source translucent texture alpha requires true blending')
   for k in range(4):
    row=v[j*4+k];need(layerCode!=2 or row[3]>>24==255,'source translucent vertex alpha requires true blending');need(r['actualClientPackedLight']==0x00f00000 and row[7]&0xffffff0f==0x00f00000,'source native item light unsupported (requires sky15)');need(row[6]==0x000a0000,'source native overlay unsupported')
    uv=local_uv(row[4],row[5],bounds);need(all(0<=f(x)<=1 for x in uv),'source UV outside exact original sprite');geom.append((key,*row[:4],*uv,(row[8]&0xffffff)|((row[7]>>4&15)<<24)))
  key=sha(json.dumps(geom,separators=(',',':')).encode());binding=(id,r['nativeModelClass'],r['nativeModelGui3d'],r['nativeModelUsesBlockLight'],tuple(r['actualNativeGroundMatrixF32Bits']),tuple(r['actualNativeGroundNormalF32Bits']));program=sha(json.dumps([key,binding],separators=(',',':')).encode());offkey=sha(json.dumps(r['nativeStaticCopyOffsetBits'],separators=(',',':')).encode());p={'geometryHash':key,'sourceItemId':id,'nativeModelClass':r['nativeModelClass'],'nativeRenderLayer':layer,'sourceNormalizedMaterialLayer':layerCode,'sourceEffectiveNativeGroundModelClass':r['actualNativeGroundModelClass'],'nativeModelGui3d':r['nativeModelGui3d'],'nativeModelUsesBlockLight':r['nativeModelUsesBlockLight'],'sourceGroundMatrixF32Bits':r['actualNativeGroundMatrixF32Bits'],'sourceGroundNormalF32Bits':r['actualNativeGroundNormalF32Bits'],'sourceGroundScaleF32Bits':r['nativeGroundTransform']['scaleBits'],'sourceOriginalVertexAttributes':geom}
  instance={'sourceLifetime':r['sourceLifetime'],'sourceEntityUUID':r['nativeEntityUuid'],'sourceItemKey':id,'originalStackNbt':r['sourceStackNbt'],'sourceNativeModelSeed':r['nativeSeed'],'sourceProgram':program,'staticCopyOffsetKey':offkey,'sourceNativeCopyCount':1,'sourceStackCount':1,'sourceClientAge':r['actualClientAge'],'sourceClientGameTime':r['sourceClientGameTime'],'sourcePartialTickBits':r['actualNativePartialBits'],'sourceClientBobOffsBits':r['actualNativeBobOffsBits'],'sourceCurrentPosition':r['actualClientPos'],'sourcePreviousPosition':r['actualClientOldPos'],'sourcePackedLight':r['actualClientPackedLight'],'sourceShouldBob':r['nativeShouldBobAsEntity'],'sourceShouldSpread':r['nativeShouldSpreadAsEntity']}
  # One original source immutable item program per native map, generic source geometry+material; no final frame mesh.
  page=bytearray([palette[0]]*16384);PROG=2048;TEX=PROG+90;COPY=TEX+40*len(tex);cursor=COPY+30
  def emit(at,w):
   b=enc(w);need(at+len(b)<=15872,'native item page immutable payload exceeds 15,872-symbol capacity');page[at:at+len(b)]=b;return at+len(b)
  texids={k:j for j,k in enumerate(sorted(tex))};vp=cursor;cursor=emit(cursor,[z for x in geom for z in [texids[x[0]],*map(U,x[1:])]])
  flags=int(p['nativeModelGui3d'])|(int(p['nativeModelUsesBlockLight'])<<1);pts=[[f(x[j])for j in range(1,4)]for x in geom];lo=[min(x[j]for x in pts)for j in range(3)];hi=[max(x[j]for x in pts)for j in range(3)]
  emit(PROG,checked([0,len(geom),vp,p['sourceGroundScaleF32Bits'][1],flags,layerCode,hashword(program),hashword(key),hashword(sha(id.encode())),8,0,*map(fb,lo+hi)]))
  for tk,j in texids.items():
   im=ims[tk];w,h=im.size;pixels=struct.unpack(f'<{w*h}I',im.tobytes());off=cursor
   af={v>>24 for v in pixels};tf=int(af=={255})|int(af<={0,255})*4;data,proof=compress(np.asarray(im,dtype=np.uint8))
   if len(data)<w*h*5:
    need(cursor+len(data)<=15872,'native item page immutable payload exceeds 15,872-symbol capacity');page[cursor:cursor+len(data)]=bytes(palette[s] for s in data);cursor+=len(data);tf|=2
   else:cursor=emit(cursor,pixels)
   tex[tk]['nativeTransportCompression']=proof if tf&2 else {'codec':'raw','rawSymbols':w*h*5}
   emit(TEX+40*j,checked([j,w,h,off,tf,hashword(tk),hashword(tex[tk]['nativeDecodedRGBAHash'])]))
  co=cursor;cursor=emit(cursor,[U(x)for w in r['nativeStaticCopyOffsetBits']for x in w]);emit(COPY,checked([0,1,co,hashword(offkey),0]));END=cursor
  frame=frameBy[i//4];need(frame['sourceLifetime']==life==r['sourceLifetime'],'source lifetime association');wEnv,gray,envHash,lightRecipe,actualPalette=lightword(frame);levels={x[-1]>>24 for x in geom};need(all(tuple(actualPalette.getpixel((level,15)))==tuple(native_lightmap_texel(level,15,lightRecipe)) for level in levels),'actual source per-vertex light recipe mismatch')
  d=frame['actualSourceShaderLightDirectionBits'];need(len(d)==2 and all(len(v)==3 for v in d),'actual source shader light directions')
  wd=checked([0x43494c44,1,*uintuuid(life),*(U(x)for v in d for x in v),hashword(sha(json.dumps(frame,sort_keys=True).encode())),hashword(envHash)]);need(len(wd)==15,'source direction row width');page[15872:15947]=enc(wd);page[16000:16110]=enc(wEnv)
  bank=sha(page[2048:]);header=checked([0x43494d49,1,i+1,1,128,40,2048,PROG,1,18,TEX,len(tex),8,COPY,1,6,END,hashword(bank),*uintuuid(life),hashword(sha(json.dumps(status,sort_keys=True).encode())),0]);page[:125]=enc(header)
  prev=[splitpos(v)for v in r['actualClientOldPos']];pos=[splitpos(v)for v in r['actualClientPos']];flags=int(r['nativeShouldBobAsEntity'])|(int(r['nativeShouldSpreadAsEntity'])<<1)
  row=checked([i+1,0,0,1,1,flags,r['actualClientAge'],r['actualNativePartialBits'],r['actualNativeBobOffsBits'],r['actualClientPackedLight'],r['sourceClientGameTime'],r['sourceNativeRenderTick'],r['nativeSeed'],*uintuuid(r['nativeEntityUuid']),*uintuuid(life),*(x[0]for x in prev),*(x[1]for x in prev),*(x[0]for x in pos),*(x[1]for x in pos),0,0,0,0,0,0]);need(len(row)==40,'source raw item row width');page[128:328]=enc(row)
  programs[program]=p;textures.update(tex);offsets[offkey]=r['nativeStaticCopyOffsetBits'];instances.append(instance)
  status.update({'admitted':True,'sourceNativeProgram':program,'sourceOriginalVertexCount':len(geom),'sourceOriginalSpriteCount':len(tex),'sourceNativeRawEnvironmentReceiptSHA':envHash,'sourceActualNativeCol0Sky15RGBA':gray,'nativePageUsedSymbolsBeforeFooter':END,'immutableBankSHA256':bank})
 except Exception as e:
  # Source sample kept. Native text marker with deliberately refused header draws no fake fallback.
  page=bytearray([palette[0]]*16384);page[:5]=enc([0x43494d49]);status.update({'admitted':False,'refusal':str(e)})
 fn=f'item-{i:02}.map';(a.out/fn).write_bytes(page);status.update({'file':fn,'sha256':sha(page)});results.append(status)
 print(f'{i:02} {id}: '+('ADMITTED' if status['admitted']else 'REFUSED '+status['refusal']),flush=True)
for name,data in [('item-programs.json',programs),('source-textures.json',textures),('item-static-copy-offsets.json',offsets),('item-raw-entities.json',instances)]: (a.out/name).write_text(json.dumps(data,separators=(',',':')))
proof={'scope':'Fixed original random 20 source item default stacks. Generic admitted native equivalent cutout/binary translucent immutable ground programs+actual compact source pose+same-frame original raw LightTexture. Explicit refused pages fail closed, no replacement/resample or final selected frame geometry/color upload.','sourceManifestSHA256':sha(manifest.read_bytes()),'sourceRandomItems':len(ids),'sourceAdmittedPages':sum(x['admitted']for x in results),'sourceRefusedPages':sum(not x['admitted']for x in results),'items':results}
(a.out/'random-item-page-receipt.json').write_text(json.dumps(proof,indent=2));print(json.dumps({k:v for k,v in proof.items()if k!='items'},indent=2))
