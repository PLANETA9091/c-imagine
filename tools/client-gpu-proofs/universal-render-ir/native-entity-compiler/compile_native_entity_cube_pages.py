#!/usr/bin/env python3
"""Source-derived original native entity cube geometry and animation program pages.
Known original source model/renderer pure class SSA + native original rest geometry.
Raw previous/current entity state; no per-frame mesh/pose matrices. Source original
lighting environment still missing in this fixture, explicit non-publication gate.
"""
import argparse,pathlib,json,hashlib,struct,math,uuid,sys,ast
import numpy as np
from PIL import Image
P=pathlib.Path(__file__).parent;sys.path.insert(0,str(P.parent));from compile_native_material_compression import compress
p=argparse.ArgumentParser();p.add_argument('source',type=pathlib.Path);p.add_argument('pose_proof',type=pathlib.Path);p.add_argument('pose_bank',type=pathlib.Path);p.add_argument('scalar_proof',type=pathlib.Path);p.add_argument('scalar_bank',type=pathlib.Path);p.add_argument('living_input_proof',type=pathlib.Path);p.add_argument('palette_receipt',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
J=lambda p:json.loads(p.read_text());sha=lambda b:hashlib.sha256(b).hexdigest();U=lambda v:v&0xffffffff;F=lambda x:struct.unpack('<f',struct.pack('<I',U(x)))[0];B=lambda x:struct.unpack('<I',struct.pack('<f',x))[0];palette=J(a.palette_receipt)['packetBytes'];assert len(palette)==192
def need(ok,msg):
 if not ok:raise ValueError(msg)
def enc(words):
 out=[]
 for v in words:
  x=U(v);q=[0]*5
  for i in range(4,-1,-1):x,q[i]=divmod(x,192)
  assert x==0;out+=list(palette[k]for k in q)
 return bytes(out)
def checksum(words):
 h=0x811c9dc5
 for x in words:h=U((h^U(x))*0x1000193)
 return h
def checked(w):return w+[checksum(w)]
def uuidWords(x):return list(struct.unpack('>4I',uuid.UUID(x).bytes))
def split(v):
 i=math.floor(v);b=B(v-i)
 if F(b)==1.:i+=1;b=0
 need(abs(i)<=30000000,'source world position exceeds native domain');return U(i),b
rows=J(a.source/'actual-source-entity-frames.json');poses=J(a.pose_proof);pbank=J(a.pose_bank/'entity-program-bank.json')['programs'];scalars=J(a.scalar_proof);sbank=J(a.scalar_bank/'entity-renderer-scalar-program-bank.json')['programs'];lp=J(a.living_input_proof);inputKnown={(r['sourceUUID'],r['sourceFrame']):r for r in lp['observations']if r['sourceModelInputsMatch']}
nativePoseKnown={(r['sourceUUID'],r['sourceFrame'],r['model']):r for r in poses['observations']if r.get('immutableRestOnlyExact')and r['admitted']}
results=[];sourceBanks={};refusals=[]
for row in rows:
 entity=row['sourceUUID'];frame=row['sourceFrame'];renderer=row['actualNativeRendererClass'];logical=row['sourceTypeId'];status={'sourceTypeId':logical,'sourceUUID':entity,'sourceFrame':frame}
 try:
  sourceInput=inputKnown.get((entity,frame));need(sourceInput is not None,'source original living renderer input branch unqualified')
  model=next((x for x in row['actualSourceModelPrograms']if 'actualSourceModelAnimationIdentity'in x),None);need(model is not None,'original source model identity absent');mc=model['nativeModelClass'];witness=nativePoseKnown.get((entity,frame,mc));need(witness is not None,'original native model pure pose SSA unqualified')
  pk=str((mc,'setupAnim',5));need(pk in pbank and renderer in sbank,'source program bank absent');mp=pbank[pk];sp=sbank[renderer]
  nativeModel=model['sourceImmutableGeometryProgramSha256'];gpath=a.source/'model-programs'/(nativeModel+'.json');need(sha(gpath.read_bytes())==nativeModel,'actual original model program digest');gm=J(gpath)
  pg=(a.pose_bank/mp['file']).read_bytes();sg=(a.scalar_bank/sp['file']).read_bytes();need(sha(pg)==mp['sha256']and sha(sg)==sp['sha256'],'immutable original source method ops digest')
  paths=mp['nativePartPoseSchema'];need(1<=len(paths)<=16,'source part count');parts={x['path']:x for x in gm['nativeStaticPartGeometry']};need(set(paths)==set(parts),'source original model path schema differs')
  tx=row['sourceRendererTextureLocationQuery'];textureHash=tx['sourceTextureSha256'];textureFile=a.source/'textures'/(textureHash+'.bin');need(sha(textureFile.read_bytes())==textureHash,'source renderer texture source bytes')
  image=Image.open(textureFile).convert('RGBA');need(image.width<=256 and image.height<=256,'source texture dimensions')
  comp,compProof=compress(np.asarray(image,dtype=np.uint8));sourceRGBA=sha(image.tobytes());need(len(comp)<=12000,'source texture page capacity')
  layers=row['actualNativeSourceRendererOracles'];need(len(layers)==1 and layers[0]['sourceRenderType'].startswith('RenderType[entity_cutout_no_cull:CompositeState') and layers[0]['sourceNativeTextureResource']['sourceTextureSha256']==textureHash,'original source renderer layer not qualified')
  cmds=row['actualSourceCubeDrawCommands'];need(all(x['sourceActualARGB']==-1 and x['sourceActualPackedOverlay']==655360 and x['sourceActualPackedLight']==row['actualNativeRendererPackedLight'] for x in cmds),'original native renderer per-cube tint/overlay/light differs')
  rawQuads=[];partRows=[]
  for j,path in enumerate(paths):
   part=parts[path];need(len(part['initialSourcePartPoseF32Bits'])==6,'source immutable rest pose schema')
   rest=[U(v)for v in part['initialSourcePartPoseF32Bits']]+[B(1.)]*3;partRows.extend(rest)
  # Rest compact indexing follows SSA path schema; cube order follows original
  # source native head/body traversal, never sorted pose-schema order.
  for part in gm['nativeStaticPartGeometry']:
   j=paths.index(part['path'])
   for cube in part['nativeSourceCubes']:
    for q in cube['nativePolygons']:
     need(len(q['sourceVertices'])==4 and len(q['sourceNormalF32Bits'])==3,'source original cube face layout')
     rawQuads.extend([j,*map(U,q['sourceNormalF32Bits']),*[U(v)for vertex in q['sourceVertices']for v in [*vertex['sourcePositionF32Bits'],*vertex['sourceUVF32Bits']]]])
  qcount=len(rawQuads)//24;need(0<qcount<=128 and len(rawQuads)==qcount*24,'source immutable cube face count')
  need(sum(len(c['nativePolygons'])for part in parts.values()for c in part['nativeSourceCubes'])==qcount,'source original cube face cardinality')
  # Validate original direct actual cube draw order against immutable model source geometry.
  actualCubes=[J(a.source/'cube-programs'/(c['sourceCubeProgramSha256']+'.json'))for c in cmds]
  originalCubes=[c for part in gm['nativeStaticPartGeometry']for c in part['nativeSourceCubes']];need(actualCubes==originalCubes,'source actual renderer cube program order/coverage mismatch')
  page=bytearray([palette[0]]*16384);cursor=2048
  def emit(data):
   global cursor
   off=cursor;need(off+len(data)<=15872,'entity immutable native page capacity');page[off:off+len(data)]=data;cursor+=len(data);return off
  ro=emit(enc(partRows));qo=emit(enc(rawQuads));po=emit(enc(struct.unpack('<%dI'%(len(pg)//4),pg)));so=emit(enc(struct.unpack('<%dI'%(len(sg)//4),sg)));texOff=emit(bytes(palette[x]for x in comp));staticHash=sha(page[2048:15872])
  # Raw current source entity inputs. Native previous/current positions and source
  # primitive body/head/pitch, scalar native source raw field schema. No model poses.
  living=row['sourceLivingInputs'];branch=row['actualOriginalSourceModelAnimationCalls'];setup=next(x for x in branch if x['originalNativeMethod']=='setupAnim')
  raw=row['sourceNativeEntityPrimitiveStateFields'];riding=sourceInput.get('nativeAuthorityVehicleUUID') is not None
  flags=int(riding)|(int(living['sourceBaby'])<<1)|4 # alive standing source branch witnessed
  prev=[split(x)for x in row['sourcePreviousPosition']];curr=[split(x)for x in row['sourceCurrentPosition']]
  yaw,pitch,yawO,pitchO=row['sourceYawPitchF32Bits'];body= living['sourceBodyHeadAnglesF32Bits']
  # Earlier genuine source fixture did not expose old walk speed; source native
  # partial getter proof allowed for geometry development only. Nonliving riders
  # skip walk input entirely, thus complete source raw pose fields already.
  _,wp,_,ws=living['sourceWalkPositionSpeedF32Bits'];walkMode=0 if riding else 1
  scalarRaw=[]
  for path,typ in sp['nativeRawInputSchema']:scalarRaw.append(row['sourcePartialBits']if path=='partial'else U(raw[path]))
  need(len(scalarRaw)<=32,'source scalar inputs capacity')
  rawWords=[row['sourceClientAge'],row['sourceClientGameTime'],row['actualSourceLocalPlayerTickCount'],row['sourcePartialBits'],flags,walkMode,row['actualNativeRendererPackedLight'],655360,0xffffffff,*uuidWords(entity),*uuidWords(row['sourceLifetime']),*(x[0]for x in prev),*(x[1]for x in prev),*(x[0]for x in curr),*(x[1]for x in curr),*map(U,body),U(pitch),U(pitchO),U(raw['net.minecraft.world.entity.LivingEntity.appliedScale']),U(wp),U(ws),len(scalarRaw),*map(U,scalarRaw)]
  need(len(rawWords)<80,'source raw row bounds');rawWords.extend([0]*(80-len(rawWords)));rawWords=checked(rawWords);page[160:160+len(rawWords)*5]=enc(rawWords)
  h=checked([0x43494d45,1,frame+1,1,len(paths),qcount,160,81,2048,ro,qo,po,mp['ops'],mp['wordChecksumFNV1a'],so,sp['ops'],sp['wordChecksumFNV1a'],sp['resultIndex'],texOff,image.width,image.height,cursor,int(staticHash[:8],16),*uuidWords(row['sourceLifetime']),int(nativeModel[:8],16),int(textureHash[:8],16),0,0]);need(len(h)==32,'source native entity page header');page[:160]=enc(h)
  # Original source native same-frame LightTexture recipe was NOT captured by
  # this fixture. Header source environment capability=0 explicitly refuses
  # visible publication, even though source geometry and animation are compiled.
  file=f'{entity}-{frame:02}.map';(a.out/file).write_bytes(page);status.update({'sourceGeometryProgramAdmitted':True,'sourceRawPoseFieldsComplete':riding,'sourceVisiblePublicationAdmitted':False,'sourceVisibleRefusal':'original source same-frame native LightTexture recipe absent','sourceImmutableModelSHA256':nativeModel,'sourceTextureSHA256':textureHash,'sourceStaticBankSHA256':staticHash,'sourceSourcePartCount':len(paths),'sourceCubeQuadCount':qcount,'nativeMapUsedSymbols':cursor,'sourcePoseSSAOperations':mp['ops'],'sourceScalarSSAOperations':sp['ops'],'sourceFile':file,'sourcePageSHA256':sha(page),'walkInputMode':walkMode,'compression':compProof})
  if entity not in sourceBanks:sourceBanks[entity]=staticHash
  need(sourceBanks[entity]==staticHash,'same source native entity immutable resources changed')
 except Exception as e:status.update({'sourceGeometryProgramAdmitted':False,'sourceVisiblePublicationAdmitted':False,'refusal':str(e)})
 results.append(status)
proof={'scope':'Original source actual native entity immutable cube geometry/texture/model pose SSA/renderer scalar program page; raw source state only. Explicit fail closed visible publication until native original source light environment and actual GPU renderer qualify.','sourceRows':len(rows),'sourceGeometryRowsAdmitted':sum(x['sourceGeometryProgramAdmitted']for x in results),'sourceCompleteRawPoseRows':sum(x.get('sourceRawPoseFieldsComplete',False)for x in results),'sourceVisibleRowsAdmitted':0,'items':results}
(a.out/'entity-cube-page-receipt.json').write_text(json.dumps(proof,indent=2));print({k:v for k,v in proof.items()if k!='items'})
