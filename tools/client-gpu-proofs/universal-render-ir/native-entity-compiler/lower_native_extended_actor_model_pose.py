#!/usr/bin/env python3
"""Lower original loaded entity model method source contracts into typed raw pose commands.
Actual original raw SynchedEntityData wire, structured Rotations, paddle array;
no original output poses used as input. Source body program proof, equipment and
native water depth-only render commands separate. Unknown original methods refuse.
"""
import argparse,pathlib,json,hashlib,struct,subprocess,re,functools
p=argparse.ArgumentParser();p.add_argument('source',type=pathlib.Path);p.add_argument('sine',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
def sha(b):return hashlib.sha256(b).hexdigest()
def U(x):return x&0xffffffff
def F(x):return struct.unpack('<f',struct.pack('<I',U(x)))[0]
def B(x):return struct.unpack('<I',struct.pack('<f',x))[0]
def f(x):return F(B(x))
rows=json.loads((a.source/'actual-source-entity-frames.json').read_bytes());lut=a.sine.read_bytes();assert len(lut)==65536*4;sine=struct.unpack('<65536f',lut)
classes={}
for r in rows:
 for x in r['sourceOriginalEntityClassResources']+r['sourceOriginalRendererClassResources']+[v for m in r['actualSourceModelPrograms'] for v in m['sourceOriginalModelClassResources']]:
  if 'sourceClassResourceSha256'in x:classes[x['sourceClass']]=x['sourceClassResourceSha256']
@functools.lru_cache(None)
def disasm(n):
 h=classes[n];p=a.source/'classes'/(h+'.class');assert sha(p.read_bytes())==h;return subprocess.check_output(['javap','-p','-c',str(p)],text=True)
def method(n,head):
 s=disasm(n);parts=[l for l in s.splitlines() if l.startswith('  ')and not l.startswith('    ')and head in l and l.endswith(';')];assert len(parts)==1,(n,head,parts);i=s.index(parts[0]);j=re.search(r'\n  \S[^\n]*;\n',s[i+len(parts[0]):]);return s[i:i+len(parts[0])+j.start()]if j else s[i:]
def fields(s,kind='Lnet/minecraft/client/model/geom/ModelPart;'):
 return re.findall(r'// Field (?:[\w/]+\.)?(\w+):'+re.escape(kind),s)
def data_schema(r):
 ids=[]
 for x in reversed(r['sourceOriginalEntityClassResources']):
  n=x['sourceClass'];t=disasm(n);names=re.findall(r'SynchedEntityData\.defineId:[^\n]*\n[^\n]*putstatic[^\n]*// Field (\w+):Lnet/minecraft/network/syncher/EntityDataAccessor;',t)
  ids += [(n,k)for k in names]
 vs=r['sourceNativeSyncedData']['sourceNativeDataValues'];assert [x['sourceAccessorId']for x in vs]==list(range(len(ids))),(r['sourceTypeId'],len(ids),len(vs));out={}
 for i,(owner,k)in enumerate(ids):
  v=bytes.fromhex(vs[i]['sourceSourceWireHex']);assert v[0]==i and v[1]<128;out[(owner,k)]=(i,v[1],v[2:])
 # Native source wire list and actual aggregate source packet match.
 assert b''.join(bytes.fromhex(x['sourceSourceWireHex'])for x in vs)+b'\xff'==bytes.fromhex(r['sourceNativeSyncedData']['actualNativeEntityDataWireHex']);return out
def varint(v):
 x=0
 for i,b in enumerate(v):x|=(b&127)<<(7*i)
 assert v[-1]<128;return x-2**32 if x>=2**31 else x
def get(r,schema,owner,name,typ):
 i,ser,v=schema[(owner,name)];assert ser=={'byte':0,'int':1,'float':3,'boolean':8,'rotations':9}[typ]
 if typ=='byte':assert len(v)==1;return v[0]
 if typ=='boolean':assert v in (b'\x00',b'\x01');return bool(v[0])
 if typ=='int':return varint(v)
 if typ=='float':assert len(v)==4;return struct.unpack('>I',v)[0]
 if typ=='rotations':assert len(v)==12;return list(struct.unpack('>3I',v))
def rot(x):return f(x*f(.017453292))
def sin(x):return sine[int(f(x*f(10430.378)))&65535]
def lerp(t,a,b):return f(a+f(t*f(b-a)))
def clamp_lerp(a,b,t):return a if t<0 else b if t>1 else lerp(t,a,b)
armor='net.minecraft.world.entity.decoration.ArmorStand';armorbase='net.minecraft.client.model.ArmorStandArmorModel';armormodel='net.minecraft.client.model.ArmorStandModel';human='net.minecraft.client.model.HumanoidModel';boat='net.minecraft.world.entity.vehicle.Boat';boatmodel='net.minecraft.client.model.BoatModel';vehicle='net.minecraft.world.entity.vehicle.VehicleEntity';boatRenderer='biomesoplenty.client.renderer.BoatRendererBOP'
programs={};results=[];poseRows=[];commands=0
for r in rows:
 m=next((x for x in r['actualSourceModelPrograms']if 'actualSourceModelAnimationIdentity'in x),None)
 if not m or m['nativeModelClass'] not in (armormodel,boatmodel,'net.minecraft.client.model.ChestBoatModel'):continue
 model=m['nativeModelClass'];gpath=a.source/'model-programs'/(m['sourceImmutableGeometryProgramSha256']+'.json');assert sha(gpath.read_bytes())==m['sourceImmutableGeometryProgramSha256'];g=json.loads(gpath.read_bytes());parts=g['nativeStaticPartGeometry'];pose={x['path']:[*map(U,x['initialSourcePartPoseF32Bits']),B(1.),B(1.),B(1.)]for x in parts};vis={x['path']:True for x in parts};initialVisibility=vis.copy();schema=data_schema(r);raw={};ops=[];depth=None
 if model==armormodel:
  # Actual Humanoid native part list and subclass concatenation preserve source order.
  hb=fields(method(human,'headParts()'));bb=fields(method(human,'bodyParts()'));extra=fields(method(armormodel,'bodyParts()'));assert hb and bb and extra
  bindings={**{k:'headParts/'+str(i)for i,k in enumerate(hb)},**{k:'bodyParts/'+str(i)for i,k in enumerate(bb+extra)}};assert list(pose)==list(bindings.values())
  # Original source constructor suppresses hat; original copyFrom writes pose only.
  ctor=method(armormodel,'ArmorStandModel(net.minecraft.client.model.geom.ModelPart)');assert re.search(r'Field hat:Lnet/minecraft/client/model/geom/ModelPart;[\s\S]{0,80}iconst_0[\s\S]{0,100}Field net/minecraft/client/model/geom/ModelPart.visible:Z',ctor);vis[bindings['hat']]=False;initialVisibility[bindings['hat']]=False
  # Exact original prepareMobModel base plate yaw from raw previous/current entity yaw.
  prep=method(armormodel,'prepareMobModel(net.minecraft.world.entity.decoration.ArmorStand,');assert all(x in prep for x in ('Field basePlate:','ArmorStand.yRotO:F','ArmorStand.getYRot:','Mth.rotLerp:','fneg','0.017453292f'))
  rawYaw=[U(r['sourceYawPitchF32Bits'][j])for j in (2,0)];raw['originalEntityYawOldCurrent']=rawYaw;partial=F(r['sourcePartialBits']);delta=f(F(rawYaw[1])-F(rawYaw[0]));delta=f(delta-int(delta/360.)*360.);delta=f(delta-360.)if delta>=180. else f(delta+360.)if delta< -180. else delta;yaw=f(F(rawYaw[0])+f(partial*delta));pose[bindings['basePlate']][3:6]=[B(0),B(f(-yaw*f(.017453292))),B(0)];ops.append({'op':'sourcePrepareBasePlateInverseYaw','part':bindings['basePlate'],'rawField':'originalEntityYawOldCurrent','factorF32Bits':B(.017453292)})
  for owner in (armorbase,armormodel):
   code=method(owner,'setupAnim(net.minecraft.world.entity.decoration.ArmorStand,');pattern=r'// Field (\w+):Lnet/minecraft/client/model/geom/ModelPart;\s*\n[^\n]*// float ([^f]+)f\s*\n[^\n]*aload_1\s*\n[^\n]*// Method net/minecraft/world/entity/decoration/ArmorStand\.(get\w+Pose):\(\)Lnet/minecraft/core/Rotations;\s*\n[^\n]*// Method net/minecraft/core/Rotations\.get([XYZ]):\(\)F\s*\n[^\n]*fmul\s*\n[^\n]*// Field net/minecraft/client/model/geom/ModelPart\.([xyz])Rot:F'
   matches=re.findall(pattern,code);assert matches
   assert len(matches)==len(re.findall(r'putfield[^\n]*ModelPart\.[xyz]Rot:F',code))
   for field,literal,getter,axis,dest in matches:
    assert axis.lower()==dest;sourcegetter=method(armor,getter+'()');fm=re.search(r'getfield[^\n]*// Field (\w+):Lnet/minecraft/core/Rotations;',sourcegetter);assert fm;rawField=fm.group(1);v=r['sourceNativeEntityStructuredRawInputs'][armor+'.'+rawField];assert v['sourceDeclaredType']=='net.minecraft.core.Rotations' and v['sourceDeclaringClassSHA256']==classes[armor]
    rawvals=[U(v['rawValues'][k])for k in 'xyz'];syncName='DATA_'+re.sub(r'([a-z])([A-Z])',r'\1_\2',rawField).upper();assert get(r,schema,armor,syncName,'rotations')==rawvals
    key=armor+'.'+rawField;raw[key]=rawvals;index='xyz'.index(dest);factor=B(float(literal));pose[bindings[field]][3+index]=B(F(rawvals[index])*F(factor));ops.append({'op':'sourceRawRotationMulAndStore','sourceMethodOwner':owner,'part':bindings[field],'field':3+index,'rawField':key,'rawComponent':index,'factorF32Bits':factor,'sourceAccessorId':schema[(armor,syncName)][0]})
   if 'ModelPart.copyFrom:'in code:
    cm=re.search(r'// Field (\w+):Lnet/minecraft/client/model/geom/ModelPart;\s*\n[^\n]*aload_0\s*\n[^\n]*// Field (\w+):Lnet/minecraft/client/model/geom/ModelPart;\s*\n[^\n]*// Method net/minecraft/client/model/geom/ModelPart.copyFrom:',code);assert cm;dst,src=cm.groups();pose[bindings[dst]]=pose[bindings[src]].copy();ops.append({'op':'copyOriginalPartPose','from':bindings[src],'to':bindings[dst]})
   for field,getter in re.findall(r'// Field (\w+):Lnet/minecraft/client/model/geom/ModelPart;\s*\n[^\n]*aload_1\s*\n[^\n]*// Method net/minecraft/world/entity/decoration/ArmorStand\.(isShowArms|isNoBasePlate):\(\)Z',code):
    methodcode=method(armor,getter+'()');assert 'Field DATA_CLIENT_FLAGS:'in methodcode;bitsExpr=re.search(r'(?:iconst_(\d)|bipush\s+(\d+))\s*\n[^\n]*iand',methodcode);assert bitsExpr;mask=int(next(x for x in bitsExpr.groups()if x));flags=get(r,schema,armor,'DATA_CLIENT_FLAGS','byte');raw[armor+'.DATA_CLIENT_FLAGS']=flags;invert=getter=='isNoBasePlate';vis[bindings[field]]=bool(flags&mask)^invert;ops.append({'op':'sourceVisibilityFlag','part':bindings[field],'rawField':armor+'.DATA_CLIENT_FLAGS','mask':mask,'invert':invert,'sourceAccessorId':schema[(armor,'DATA_CLIENT_FLAGS')][0]})
  # Original native armor stand wrapper time-since-last-hit branch proof.
  last=r['sourceNativeEntityPrimitiveStateFields'][armor+'.lastHit'];elapsed=f(float(r['sourceClientGameTime']-last)+F(r['sourcePartialBits']));assert elapsed>=5.;raw['originalWrapperLastHit']=last;raw['originalWrapperGameTime']=r['sourceClientGameTime'];root='living-ordinary-no-hit-wobble'
 else:
  # Original source constructor/native parts builder provides each exact paddle index.
  code=method(boatmodel,'createPartsBuilder(net.minecraft.client.model.geom.ModelPart)');idx={}
  for n,k in re.findall(r'(?:iconst_|bipush\s+)(\d)\s*\n[^\n]*aload_0\s*\n[^\n]*// Field (leftPaddle|rightPaddle):Lnet/minecraft/client/model/geom/ModelPart;',code):idx[k]=int(n)
  assert set(idx)=={'leftPaddle','rightPaddle'};setup=method(boatmodel,'setupAnim(net.minecraft.world.entity.vehicle.Boat,');assert setup.count('animatePaddle:')==2
  anima=method(boatmodel,'animatePaddle(net.minecraft.world.entity.vehicle.Boat,');assert anima.count('Mth.sin:')==2 and anima.count('Mth.clampedLerp:')==2 and 'Boat.getRowingTime:'in anima
  literals=[B(float(x))for x in re.findall(r'// float (-?[\d.]+)f',anima)];assert literals==[B(-1.0471976),B(-.2617994),B(-.7853982),B(.7853982),B(3.1415927)]
  split=method(boat,'getRowingTime(int, float)');assert 'getPaddleState:(I)Z'in split and 'paddlePositions:[F'in split and '0.3926991f'in split;getter=method(boat,'getPaddleState(int)');assert 'DATA_ID_PADDLE_LEFT:'in getter and 'DATA_ID_PADDLE_RIGHT:'in getter and 'getControllingPassenger:'in getter
  paddles=r['sourceNativeEntityStructuredRawInputs'][boat+'.paddlePositions'];assert paddles['componentType']=='float' and paddles['sourceDeclaringClassSHA256']==classes[boat];raw[boat+'.paddlePositions']=[U(x)for x in paddles['rawValues']];partial=F(r['sourcePartialBits'])
  for i,name in enumerate(('leftPaddle','rightPaddle')):
   flagname='DATA_ID_PADDLE_'+('LEFT'if i==0 else 'RIGHT');flag=get(r,schema,boat,flagname,'boolean');raw[boat+'.'+flagname]=flag
   # Actual native false flag short-circuits controller getter; true needs
   # source native passenger authority, intentionally not inferred from pose.
   assert not flag,'native active paddle controller state not admitted';t=0.
   pth='nativePart/'+str(idx[name]);pose[pth][3]=B(clamp_lerp(F(literals[0]),F(literals[1]),f(f(sin(-t)+1.)/2.)));yaw=clamp_lerp(F(literals[2]),F(literals[3]),f(f(sin(f(-t+1.))+1.)/2.));pose[pth][4]=B(f(F(literals[4])-yaw)if i==1 else yaw)
   ops.append({'op':'sourceNativePaddleRotation','sourceOriginalMethod':'BoatModel.animatePaddle','part':pth,'sourcePaddleIndex':i,'rawPaddlePositions':boat+'.paddlePositions','rawPaddleFlag':boat+'.'+flagname,'sourcePaddleAccessorId':schema[(boat,flagname)][0],'sourceInactiveControllerRequired':True,'nativeFloatConstants':literals})
  hurt=get(r,schema,vehicle,'DATA_ID_HURT','int');damage=get(r,schema,vehicle,'DATA_ID_DAMAGE','float');dir=get(r,schema,vehicle,'DATA_ID_HURTDIR','int');bubble0=U(r['sourceNativeEntityPrimitiveStateFields'][boat+'.bubbleAngleO']);bubble1=U(r['sourceNativeEntityPrimitiveStateFields'][boat+'.bubbleAngle']);status=r['sourceNativeEntityEnumResourceStateFields'][boat+'.status'];assert f(hurt-partial)<=0 and f(lerp(partial,F(bubble0),F(bubble1)))==0 and status['sourceEnumName']=='ON_LAND'
  raw.update({'sourceRawHurtTime':hurt,'sourceRawDamageF32Bits':damage,'sourceRawHurtDirection':dir,'sourceRawBubbleOldF32Bits':bubble0,'sourceRawBubbleCurrentF32Bits':bubble1,'sourceRawNativeBoatStatus':status});root='original-vehicle-root-translate-y375-yaw-scale-rotateY90-inactive-hurt-bubble';
  rc=method(boatRenderer,'render(net.minecraft.world.entity.vehicle.Boat,');assert all(v in rc for v in ('0.375f','180.0f','-1.0f','90.0f','Boat.getHurtTime:','Boat.getBubbleAngle:','Boat.isUnderWater:','RenderType.waterMask:'))
  wcode=method(boatmodel,'createChildren(net.minecraft.client.model.geom.builders.PartDefinition)');j=wcode.rindex('String water_patch');sub=wcode[j:];assert 'float -3.0f' in sub and 'float 1.5707964f' in sub and 'PartPose.offsetAndRotation:'in sub;water=[x for x in r['actualSourceCubeDrawCommands'] if x.get('sourceOracleBufferOrdinal')==1];assert len(water)==1;wd=water[0]['sourceCubeProgramSha256'];assert sha((a.source/'cube-programs'/(wd+'.json')).read_bytes())==wd;depth={'sourceTypedDepthOnlyCubeProgramSHA256':wd,'originalImmutableLocalRestF32Bits':[B(0),B(-3),B(1),B(1.5707964),B(0),B(0),B(1),B(1),B(1)],'sourceStatusRaw':status,'sourceNativeWaterMaskCommandPresent':True,'depthCarrierVisibleAdmission':False}
 post=next(x for x in r['actualOriginalSourceModelAnimationCalls']if x['originalNativeMethod']=='setupAnim')['actualSourcePostMethodNativeModelState']['sourceActualPartPoseState'];expected={x['path']:list(map(U,x['poseBits']))for x in post};ev={x['path']:x['visible']for x in post};assert pose==expected,[(k,pose[k],expected[k])for k in pose if pose[k]!=expected[k]];assert vis==ev,(model,vis,ev)
 key=model;program={'sourceNativeModel':model,'sourceNativeModelClassSHA256':classes[model],'sourceRawOperations':ops,'sourceRootProgram':root,'sourceStaticPartPaths':list(pose),'sourceOriginalInitialVisibility':initialVisibility}
 if key not in programs:programs[key]=program
 else:assert programs[key]==program
 # Actual immutable original cube membership/order independently proven.
 draws=[x for x in r['actualSourceCubeDrawCommands']if x.get('sourceOracleBufferOrdinal')==0];index=0
 for q in parts:
  if not vis[q['path']]:continue
  for cube in q['nativeSourceCubes']:
   c=draws[index];cp=a.source/'cube-programs'/(c['sourceCubeProgramSha256']+'.json');assert sha(cp.read_bytes())==c['sourceCubeProgramSha256'] and json.loads(cp.read_bytes())==cube;index+=1
 assert index==len(draws);commands+=index
 results.append({'sourceUUID':r['sourceUUID'],'sourceFrame':r['sourceFrame'],'sourceTypeId':r['sourceTypeId'],'sourceNativeModel':model,'sourceOriginalStaticModelSHA256':m['sourceImmutableGeometryProgramSha256'],'sourceRawPoseInputs':raw,'sourceOriginalPoseBitsAndVisibilityExact':True,'nativeSourceVisiblePartCount':sum(vis.values()),'nativeSourceBodyCubeCommands':index,'sourceNativeDepthOnlyProgram':depth,'sourceEquipmentSubpassesRequireOriginalItems':model==armormodel,'runtimeVisibleAdmission':False})
 poseRows.append({'sourceUUID':r['sourceUUID'],'sourceFrame':r['sourceFrame'],'sourceNativeModel':model,'sourceRootProgram':root,'sourceRawPoseInputs':raw,'sourceCalculatedPoseOracleOnly':pose,'sourceCalculatedVisibility':vis,'sourceDepthOnlyProgram':depth})
assert len(results)==18;out={'scope':'Original loaded source bytecode pose operations and actual native raw source entity fields; original source body part pose/visibility and static cube order exact. No source output pose transported; equipment/depth target passes not admitted.','sourceOriginalBodyRows':len(results),'nativeSourceOriginalCubeCommandsExact':commands,'programs':programs,'observations':results};(a.out/'extended-source-model-pose-proof.json').write_text(json.dumps(out,indent=2));(a.out/'extended-source-computed-body-pose-oracles.json').write_text(json.dumps(poseRows,indent=2));print({'rows':len(results),'commands':commands,'programs':len(programs)})
