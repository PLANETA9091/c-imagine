#!/usr/bin/env python3
"""CIGX ABI6/mode6 original source typed actor pose/root/attachment raw operand page.
Geometry original CIJ1 immutable, source native operation graph only; no source
pose output, selected matrix, posed vertices, source palette or final tint.
Current target source-only until actual mode6 native validation.
"""
import argparse,pathlib,json,hashlib,struct,math,uuid,sys,zipfile
from PIL import Image
p=argparse.ArgumentParser();p.add_argument('source',type=pathlib.Path);p.add_argument('body',type=pathlib.Path);p.add_argument('equipment',type=pathlib.Path);p.add_argument('palette',type=pathlib.Path);p.add_argument('lightModule',type=pathlib.Path);p.add_argument('originalClientResourceJar',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
sys.path.insert(0,str(a.lightModule));from source_lightmap_recipe import LightmapInput,native_lightmap_texel
U=lambda x:x&0xffffffff;F=lambda x:struct.unpack('<f',struct.pack('<I',U(x)))[0];B=lambda x:struct.unpack('<I',struct.pack('<f',x))[0];sha=lambda x:hashlib.sha256(x).hexdigest();canon=lambda x:json.dumps(x,sort_keys=True,separators=(',',':')).encode();pal=json.loads(a.palette.read_bytes())['packetBytes'];inv={b:i for i,b in enumerate(pal)}
def fnv(w):
 h=0x811c9dc5
 for x in w:h=((h^U(x))*0x1000193)&0xffffffff
 return h
def checked(w):return list(map(U,w))+[fnv(w)]
def read(b,o,n):
 vv=[]
 for i in range(n):
  x=0
  for d in b[o+i*5:o+i*5+5]:x=x*192+inv[d]
  assert x<2**32;vv.append(x)
 return vv
def enc(w):
 o=[]
 for x in w:
  x=U(x);ds=[]
  for _ in range(5):x,d=divmod(x,192);ds.append(pal[d])
  assert not x;o.extend(ds[::-1])
 return bytes(o)
def uuidwords(s):return list(struct.unpack('>4I',uuid.UUID(s).bytes))
def split(v):i=math.floor(v);return U(i),B(v-i)
body=json.loads((a.body/'receipt.json').read_bytes());eq=json.loads((a.equipment/'receipt.json').read_bytes());source=json.loads((a.source/'actual-source-entity-frames.json').read_bytes());src={(x['sourceUUID'],x['sourceFrame']):x for x in source};frames=json.loads((a.source/'actual-source-presented-frame-receipts.json').read_bytes());fr={x['sourceFrame']:x for x in frames};assets={x['sourceStaticAssetKey']:x for x in body['originalActorAssets']};eassets={x['sourceStaticAssetKey']:x for x in eq['assets']};equipBy={}
for x in eq['rows']:equipBy.setdefault((x['sourceOriginalActorUUID'],x['sourceOriginalFrame']),[]).append(x)
recipeFields=('skyDarken','skyFlashTicks','dimensionAmbient','forceBrightMap','blockFlicker','darknessOption','darknessGammaRaw','darknessPulseBeforeOption','hasNightVision','nightVisionScale','waterVision','conduitPower','worldDarken','gamma','nativeJomlFma','nativeDimensionHookNoop');boolFields={'forceBrightMap','hasNightVision','conduitPower','nativeJomlFma','nativeDimensionHookNoop'}
with zipfile.ZipFile(a.originalClientResourceJar)as z:transShader=z.read('assets/minecraft/shaders/core/rendertype_entity_translucent_cull.fsh');assert b'if (color.a < 0.1)'in transShader and b'discard;'in transShader
rows=[];programReceipts={};cohorts={}
for r in body['rows']:
 owner,frame=r['sourceUUID'],r['sourceFrame'];o=src[(owner,frame)];asset=assets[r['sourceStaticAssetKey']];rawfile=a.body/r['sourceRawFields']['file'];raw=json.loads(rawfile.read_bytes());assert sha(rawfile.read_bytes())==r['sourceRawFields']['sha256'];programfile=a.body/asset['sourceRawPoseProgram']['file'];pr=json.loads(programfile.read_bytes());assert sha(programfile.read_bytes())==asset['sourceRawPoseProgram']['sha256'];restfile=a.body/asset['sourceRestPoseWords']['file'];rest=list(struct.unpack('<%dI'%(restfile.stat().st_size//4),restfile.read_bytes()));assert len(rest)==9*len(pr['sourceStaticPartPaths']);paths={k:i for i,k in enumerate(pr['sourceStaticPartPaths'])};values=raw['sourceNativeRawModelInputs'];args=[];argIndex={};op=[]
 def arg(key,index=None):
  k=(key,index);old=argIndex.get(k)
  if old is not None:return old
  v=values[key];v=v if index is None else v[index];assert isinstance(v,(bool,int));i=len(args);argIndex[k]=i;args.append(U(int(v)));return i
 def emit(xs):assert len(xs)<=12;op.extend(map(U,xs+[0]*(12-len(xs))))
 # Original source constructor default vis and exact raw source model ops.
 # Hat suppression is a class-source ctor write already independently proven.
 assert set(pr['sourceOriginalInitialVisibility'])==set(paths)
 for path,initial in pr['sourceOriginalInitialVisibility'].items():
  if not initial:emit([6,paths[path]])
 for z in pr['sourceRawOperations']:
  k=z['op']
  if k=='sourceRawRotationMulAndStore':emit([1,paths[z['part']]*9+z['field'],arg(z['rawField'],z['rawComponent']),z['factorF32Bits']])
  elif k=='sourcePrepareBasePlateInverseYaw':emit([2,paths[z['part']]*9,arg(z['rawField'],0),arg(z['rawField'],1),z['factorF32Bits']])
  elif k=='copyOriginalPartPose':emit([3,paths[z['to']],paths[z['from']]])
  elif k=='sourceVisibilityFlag':emit([4,paths[z['part']],arg(z['rawField']),z['mask'],int(z['invert'])])
  elif k=='sourceNativePaddleRotation':emit([5,paths[z['part']],arg(z['rawPaddleFlag']),arg(z['rawPaddlePositions'],z['sourcePaddleIndex']),z['sourcePaddleIndex'],*z['nativeFloatConstants']])
  else:raise ValueError(k)
 assert len(args)<=32 and len(op)//12<=64
 key=r['sourceStaticAssetKey'];programReceipt={'typedSourceRawOperandSchema':[{'qualifiedSourceRawField':k[0],'arrayIndex':k[1],'argumentSlot':v}for k,v in sorted(argIndex.items(),key=lambda x:x[1])],'originalSourceProgramSHA256':asset['sourceRawPoseProgram']['sha256'],'originalSourceTypedPoseOps':len(op)//12,'originalSourceTypedPoseFNV':fnv(op),'originalSourceRestFNV':fnv(rest),'originalSourceRootProgram':pr['sourceRootProgram']}
 if key not in programReceipts:programReceipts[key]=programReceipt
 else:assert programReceipts[key]==programReceipt
 rootMode=0 if pr['sourceRootProgram']=='living-ordinary-no-hit-wobble' else 1;assert rootMode==0 or pr['sourceRootProgram']=='original-vehicle-root-translate-y375-yaw-scale-rotateY90-inactive-hurt-bubble';prev=[split(v)for v in raw['sourceOriginalPreviousPosition']];curr=[split(v)for v in raw['sourceOriginalCurrentPosition']];yaw=raw['sourceRawYawPitchBits'];bodyYaw=raw['sourceRawBodyHeadYawBits']or [yaw[0],yaw[2],0,0];assert raw['sourceNativeGameTime']<2**31;last=values.get('originalWrapperLastHit',0);assert 0<=last<2**31;status=values.get('sourceRawNativeBoatStatus',{}).get('sourceEnumOrdinal',0);assert not rootMode or status==3;life=uuidwords(raw['sourceLifetime']);entity=uuidwords(owner);recipe=raw['sourceRawOriginalLightmapRecipe'];rv=fr[frame];assert rv['sourceLifetime']==raw['sourceLifetime'] and rv['actualSourceSameFrameLightRecipe']==recipe and rv['actualSourceClientGameTime']==raw['sourceNativeGameTime'];assert recipe['nativeDimensionHookNoop'] and not recipe['nativeJomlFma'];envHash=sha(canon(recipe));frHash=sha(canon(rv));directions=raw['sourceRawOriginalLightDirections'];assert len(directions)==2 and all(abs(sum(F(x)**2 for x in v)-1)<.0002 for v in directions);dirs=checked([0x43494c44,1,*life,*[x for v in directions for x in v],int(frHash[:8],16),int(envHash[:8],16)]);env=checked([0x43494c4d,1,1,*[int(recipe[k])for k in recipeFields],int(envHash[:8],16),int(envHash[8:16],16)]);lm=LightmapInput(**{k:recipe[k]if k in boolFields or k=='skyFlashTicks'else F(recipe[k]) for k in recipeFields});lp=a.source/recipe['sourcePaletteFile'];assert sha(lp.read_bytes())==recipe['sourcePaletteSha256'];palette=Image.open(lp).convert('RGBA')
 items=[]
 for v in asset['nativePartBanks']:items.append((v,a.body,0,v['sourceDetail']['sourcePartIndex'],None))
 for v in equipBy.get((owner,frame),[]):
  e=eassets[v['sourceStaticItemAsset']];es=json.loads((a.equipment/e['sourceOriginalProgramFile']).read_bytes());assert es['sourceParentPart'] in paths;er=json.loads((a.equipment/v['sourceRawItemFieldsFile']).read_bytes());assert sha((a.equipment/v['sourceRawItemFieldsFile']).read_bytes())==v['sourceRawItemFieldsSHA256'];kind=1 if es['sourceAttachmentLayerProgram']=='original-native-armed-model-attachment' else 2;assert kind==1 or es['sourceAttachmentLayerProgram']=='original-native-headed-model-attachment';items.append((e['nativeBank'],a.equipment,kind,paths[es['sourceParentPart']],(es,er,e)))
 for bank,folder,kind,part,equipment in items:
  b=(folder/bank['nativeMapFile']).read_bytes();assert sha(b)==bank['nativeMapSHA256'];foot=read(b,15600,40);assert foot[33]==0 and bank['sourceImmutableGeometryEnd']<=10000;light=equipment[1]['sourcePackedLightUV2']if equipment else raw['sourceNativePackedLightUV2'];overlay=equipment[1]['sourcePackedOverlay']if equipment else 655360;assert overlay==655360 and tuple(palette.getpixel(((light>>4)&15,(light>>20)&15)))==tuple(native_lightmap_texel((light>>4)&15,(light>>20)&15,lm));fog=raw['sourceRawOriginalFog'];assert fog['shape']in ('SPHERE','CYLINDER');argWords=args+[0]*(32-len(args))
  st=[raw['sourceNativeActorAge'],raw['sourceNativeGameTime'],raw['actualSourceLocalPlayerTick'],raw['originalPartialBits'],light,overlay,bodyYaw[0],bodyYaw[1],B(1),*(i for i,f in prev),*(f for i,f in prev),*(i for i,f in curr),*(f for i,f in curr),yaw[0],yaw[2],last,values.get('sourceRawHurtTime',0),values.get('sourceRawDamageF32Bits',0),values.get('sourceRawHurtDirection',0),values.get('sourceRawBubbleOldF32Bits',0),values.get('sourceRawBubbleCurrentF32Bits',0),status,fog['startBits'],1 if fog['shape']=='CYLINDER'else 0,len(args),*argWords,0,*entity,*life,int(r['sourceRawFields']['sha256'][:8],16)]
  assert len(st)==75;st=checked(st+[0]*(95-len(st)));assert len(st)==96
  # Attachment source program is original native layer/ItemTransform raw fields.
  # Binary-alpha original translucent source is a material-only scoped lane:
  # exact original shader alpha discard and original opaque source vertex oracle,
  # never a claim of generic original sorted-transparency semantics.
  if equipment:
   es,er,e=equipment;t=es['originalRawItemTransformFields'];rot=list(map(U,t['rotation']));tra=list(map(U,t['translation']));sca=list(map(U,t['scale']));right=list(map(U,t['rightRotation']));assert all(v==0 for v in rot+right)and sca[0]==sca[1]==sca[2]and F(sca[0])>0.;binary=1 if 'translucent_transparency'in es['originalTypedRenderStates']else 0;assert not binary or e['sourcePotentialBinaryAlphaSource'] and e['sourceObservedWhiteVertexColorOracleOnly'];attach=checked([0x43494749,1,kind,int(es['sourceOriginalLeftHand']),int(es['sourceOriginalNoTransformBranchWitness']),*rot,*tra,*sca,*right,binary,er['sourceNativeItemId']+1,int(e['sourceStaticAssetKey'][:8],16),int(sha(transShader)[:8],16)if binary else 0,1 if e['sourceRuntimeTintOperationAdmission']else 0,0]);cull=1
  else:attach=checked([0x43494749,1,0,0,0]+[0]*12+[0,0,0,0,0,0]);cull=0
  assert len(attach)==24
  q=bytearray(b);cursor=10160
  def emit(w):
   global cursor
   start=cursor;z=enc(w);q[start:start+len(z)]=z;cursor+=len(z);return start
  restAt=emit(rest);opAt=emit(op);at=emit(attach);stateAt=emit(st);dirAt=emit(dirs);envAt=emit(env);assert cursor<=15000
  h=checked([0x43494758,1,part,len(paths),restAt,opAt,len(op)//12,fnv(op),stateAt,96,dirAt,envAt,cursor,rootMode,at,kind,*life,*entity,o['sourceNativeTypeId']+1,fnv(rest),frame+1,foot[4],int(asset['sourceOriginalStaticModelSHA256'][:8],16),int((sha(canon(equipment[0]['originalSpriteBindings']))if equipment else asset['sourceOriginalTextureSHA256'])[:8],16),int(r['sourceRawFields']['sha256'][:8],16)]);assert len(h)==32;q[10000:10160]=enc(h)
  foot[1]=6;foot[6]=frame+1;foot[7:11]=life;foot[11:29]=[0]*18;foot[29:35]=[cull,B(.1),1,2,6,1];foot[36]=o['sourceNativeTypeId']+1;foot[37]=h[30];foot[38]=10000;foot[39]=fnv(foot[:39]);q[15600:15800]=enc(foot);assert q[:bank['sourceImmutableGeometryEnd']]==b[:bank['sourceImmutableGeometryEnd']] and read(q,10000,32)==h and read(q,stateAt,96)==st
  n=f'{owner}-{frame:02}-'+('body-part%02d'%part if kind==0 else 'attached-'+equipment[1]['sourceOriginalItemId'].split(':')[-1])+'.map';(a.out/n).write_bytes(q);key=(owner,kind,part,bank['nativeMapFile']);imm=sha(q[restAt:stateAt]);old=cohorts.setdefault(key,imm);assert old==imm;rows.append({'sourceOriginalActorUUID':owner,'sourceOriginalFrame':frame,'sourceOriginalActorType':r['sourceTypeId'],'sourceGeometryPartIndex':part,'sourceAttachmentKind':kind,'sourceOriginalVisibleItem':equipment[1]['sourceOriginalItemId']if equipment else None,'nativeMapFile':n,'nativeMapSHA256':sha(q),'sourceOriginalNeutralBankSHA256':bank['nativeMapSHA256'],'sourceStaticGeometryEnd':bank['sourceImmutableGeometryEnd'],'sourceStaticOriginalTypedProgramSHA256':imm,'sourceRawMutableRange':[stateAt,cursor],'targetOriginalTintQualification':bool(equipment[2]['sourceRuntimeTintOperationAdmission'])if equipment else True,'targetRuntimeVisibleAdmission':False})
assert len(rows)==186 and len(cohorts)==31
out={'schema':'cim.gik-original-extended-actor-operands.v1','originalSourceFrameCount':18,'sourceExtendedBodyPartAndEquipmentBanks':31,'sourceRawMode6Pages':len(rows),'sourceOriginalLightRecipeTexelAllExact':True,'sourceOriginalRawGeometryAndProgramImmutable':True,'targetMode6SourceOnly':True,'originalSourceDepthOnlyNativeCarrierStillSeparate':True,'originalSourceItemTintProviderIdentitySeparate':True,'sourceTypedPrograms':programReceipts,'rows':rows};(a.out/'receipt.json').write_text(json.dumps(out,indent=2));print(json.dumps({k:v for k,v in out.items()if k not in ('sourceTypedPrograms','rows')},indent=2))
