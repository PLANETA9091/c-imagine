#!/usr/bin/env python3
"""Verify one actual original native state-only flat-light callback binding.
Uses authorized original installed class resources and actual raw source
capture as an independent oracle. No source disassembly/assets embedded in
the output, and no per-mod runtime renderer. This is a source qualification
certificate, not a proof of arbitrary modded virtual methods.
"""
import argparse,hashlib,io,json,pathlib,re,struct,subprocess,sys,zipfile
P=pathlib.Path
sha=lambda b:hashlib.sha256(b).hexdigest()
F=lambda n:struct.unpack('<f',struct.pack('<I',int(n)&0xffffffff))[0]
def need(x,m):
 if not x:raise ValueError(m)
def javap(cp,cls,verbose=False):
 return subprocess.check_output(['javap','-p','-c']+(['-v']if verbose else [])+['-classpath',cp,cls],text=True)
def method(t,pattern):
 m=re.search(r'^  [^\n]*'+pattern+r'[^\n]*;\n',t,re.M)
 need(m is not None,'source method missing: '+pattern);end=re.search(r'^  (?:private|public|protected|static) [^\n]*;\n',t[m.end():],re.M)
 return t[m.start():m.end()+end.start()]if end else t[m.start():]
def cls_hash(cp,cls):
 name=cls.replace('.','/')+'.class'
 for p in cp.split(':'):
  f=P(p)
  if not f.is_file():continue
  try:
   with zipfile.ZipFile(f)as z:
    if name in z.namelist():return sha(z.read(name))
  except zipfile.BadZipFile:pass
 raise ValueError('original source class resource absent '+cls)
def main():
 a=argparse.ArgumentParser(description=__doc__)
 for name in ('fixture','aero','simulated','registrate','native_cp','ao_module','out'):a.add_argument(name,type=P)
 a=a.parse_args();mods=a.fixture/'source-private-game/mods';create=mods/'create-1.21.1-6.0.10.jar';bundle=mods/'create-aeronautics-bundled-1.21.1-1.3.2.jar'
 with zipfile.ZipFile(bundle)as z:
  need(sha(z.read('META-INF/jarjar/'+a.aero.name))==sha(a.aero.read_bytes()) and sha(z.read('META-INF/jarjar/'+a.simulated.name))==sha(a.simulated.read_bytes()),'actual original nested source resource mismatch')
 with zipfile.ZipFile(create)as z:need(sha(z.read('META-INF/jarjar/Registrate-MC1.21-1.3.0+67.jar'))==sha(a.registrate.read_bytes()),'actual nested Registrate source mismatch')
 cp=':'.join(map(str,[a.aero,a.simulated,a.registrate,create]))+':'+a.native_cp.read_text().strip()
 A='dev.eriksonn.aeronautics.content.blocks.hot_air.hot_air_burner.HotAirBurnerBlock'
 R='dev.eriksonn.aeronautics.index.AeroBlocks'
 C='com.simibubi.create.foundation.data.SharedProperties'
 P0='net.minecraft.world.level.block.state.BlockBehaviour$Properties'
 B='net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase'
 E='net.neoforged.neoforge.common.extensions.IBlockExtension'
 S='net.neoforged.neoforge.common.extensions.IBlockStateExtension'
 RB='com.tterrag.registrate.builders.BlockBuilder'
 classes=[A,R,C,P0,B,E,S,RB,'net.minecraft.world.level.block.Block','net.minecraft.world.level.block.state.BlockBehaviour','net.minecraft.world.level.block.Blocks','com.simibubi.create.foundation.block.IBE','com.simibubi.create.content.equipment.wrench.IWrenchable']
 data={x:javap(cp,x)for x in classes};hashes={x:cls_hash(cp,x)for x in classes}
 # Ordinary source inherited virtual emission path, no custom view/position.
 for c in (A,classes[8],classes[9],classes[11],classes[12]):
  need(not re.search(r'^  [^\n]*\bgetLightEmission\(',data[c],re.M),'custom source emission override '+c)
 need('extends net.minecraft.world.level.block.Block' in data[A],'source registration class hierarchy changed')
 need('InterfaceMethod self:'in method(data[S],r'int getLightEmission\(') and 'Block.getLightEmission:'in method(data[S],r'int getLightEmission\('),'source state view dispatch changed')
 d=method(data[E],r'int getLightEmission\(');need('BlockState.getLightEmission:()I' in d and 'aload_2'not in d and 'aload_3'not in d,'source default emission reads context')
 d=method(data[B],r'int getLightEmission\(\)');need('Field lightEmission:I'in d and 'ireturn'in d,'source immutable state emission field')
 d=method(data[B],r'boolean emissiveRendering\(');need('Field emissiveRendering:'in d and 'StatePredicate.test:'in d,'source emissive predicate dispatch changed')
 # Actual original registration and native copied constant-false state predicate.
 d=method(data[P0],r'lambda\$new\$7\(');need('iconst_0' in d and 'ireturn'in d and 'aload_'not in d,'native source default emissive predicate is not constant false')
 detail=javap(cp,P0,True);need('REF_invokeStatic net/minecraft/world/level/block/state/BlockBehaviour$Properties.lambda$new$7:'in detail,'source default emissive bootstrap changed')
 d=method(data[P0],r'ofLegacyCopy\(');need(d.count('Field emissiveRendering:')==2,'source copied emissive predicate changed')
 d=method(data[P0],r'ofFullCopy\(');need('ofLegacyCopy:'in d and 'Field emissiveRendering:'not in d,'source full-copy predicate overwrite')
 d=method(data[C],r'Block stone\(');need('Blocks.ANDESITE:'in d,'source initial properties changed')
 d=data[classes[10]];region=d[d.index('String andesite\n'):d.index('Field ANDESITE:') if d.index('Field ANDESITE:')>d.index('String andesite\n') else d.index('String andesite\n')+1800]
 need('Properties.of:'in region and 'emissiveRendering'not in region,'source default initial source block predicate changed')
 d=method(data[RB],r'lambda\$initialProperties\$1\(');need('Properties.ofFullCopy:'in d,'source Registrate copy changed')
 d=method(data[A],r'HotAirBurnerBlock\(net.minecraft.world.level.block.state.BlockBehaviour\$Properties\)');need('Block."<init>":'in d and 'Properties.emissiveRendering:'not in d,'source constructor mutates default predicate')
 d=data[R];region=d[d.index('String adjustable_burner'):d.index('Field HOT_AIR_BURNER:') if d.index('Field HOT_AIR_BURNER:')>d.index('String adjustable_burner') else d.index('String adjustable_burner')+7000]
 need(region.count('BlockBuilder.properties:')==3 and 'BlockBuilder.initialProperties:'in region,'source registration builder changed')
 rv=javap(cp,R,True)
 for anchor in ('REF_invokeStatic com/simibubi/create/foundation/data/SharedProperties.stone:', 'REF_invokeStatic dev/eriksonn/aeronautics/index/AeroBlocks.lambda$static$29:', 'REF_invokeStatic dev/eriksonn/aeronautics/index/AeroBlocks.lambda$static$30:', 'REF_invokeStatic dev/eriksonn/aeronautics/content/blocks/hot_air/hot_air_burner/HotAirBurnerBlock.getLightPower:', 'REF_invokeVirtual net/minecraft/world/level/block/state/BlockBehaviour$Properties.noOcclusion:'):need(anchor in rv,'source registration callback changed '+anchor)
 need('Properties.sound:'in method(d,r'lambda\$static\$29\(') and 'Properties.lightLevel:'in method(d,r'lambda\$static\$30\('),'source properties callback drift')
 light=method(data[A],r'int getLightPower\(');need('Field POWERED:'in light and 'bipush        15'in light and 'iconst_0'in light and 'BlockGetter'not in light,'source state-only light rule drift')
 # Actual source fixture mods + nested mixin resources audit. Record hashes
 # only; independent original current source bulk submission will validate.
 refs=[]
 def scan(z,stem,depth=0):
  for n in z.namelist():
   if n.endswith('.jar')and depth<3:
    try:
     with zipfile.ZipFile(io.BytesIO(z.read(n)))as child:scan(child,stem+'!'+n,depth+1)
    except zipfile.BadZipFile:pass
   if n.endswith('.class')and ('mixin' in n.lower()or 'mixinterface'in n.lower()):
    b=z.read(n)
    if any(x in b for x in (b'getLightEmission',b'emissiveRendering')):
     need(b'BlockBehaviour$BlockStateBase'not in b and b'net/minecraft/world/level/block/Block'not in b,'source mixin modifies/queries state class: '+n)
     refs.append({'sourceJar':stem,'classResource':n,'sha256':sha(b)})
 for p in mods.glob('*.jar'):
  with zipfile.ZipFile(p)as z:scan(z,p.name)
 # Original source raw chunk-compilation optics + actual native original
 # center-state-at-sample source bulk inputs. No output used to derive payload.
 sys.path.insert(0,str(a.ao_module.parent));import native_light_lowering as ao
 events=[json.loads(l)for l in (a.fixture/'evidence-client/native-visual-source.jsonl').open()]
 contexts=[q for q in events if q.get('visualEvent')=='native-source-model-render-context' and q.get('state')=='Block{aeronautics:adjustable_burner}[powered=true,variant=fire]']
 need(len(contexts)==1,'actual source context unique');c=contexts[0];center=tuple(c['local'])
 cells={tuple(x['local']):x for x in c['actualRendererRegionHalo']['cells']};cf=cells[center]
 need(cf['lightEmission']==15 and not cf['flags']&8,'actual source immutable emission center raw fact differs')
 visible=[];exact=0;offsetCount=0;nonunit=0
 for q in events:
  if q.get('visualEvent')!='native-source-vertex-bulk-submission'or q['contextId']!=c['contextId']:continue
  b=q['actualBakedQuad'];v=b['rawVertexWords'];face=b['direction'];pts=[[F(v[i*8+j])for j in range(3)]for i in range(4)]
  _,off,_=ao.quad_shape(pts,face,bool(cf['flags']&4))
  sample=tuple(x+int(off)*y for x,y in zip(center,ao.N[face]));s=cells[sample]
  expected=(s['sky']<<20)|(max(s['block'],cf['lightEmission'])<<4)
  need(q['actualPackedLight']==[expected]*4 and q['actualBrightnessF32Bits']==[1065353216]*4,'actual source native flat light oracle differs')
  exact+=4;offsetCount+=off;nonunit+=int(any(not 0<=z<=1 for p in pts for z in p))
  visible.append({'sourceQuadNativeSHA256':b['quadNativeSha256'],'actualSampleLocal':sample,'sourceRawSky':s['sky'],'sourceRawBlock':s['block'],'sourceExpectedPackedLightEqualsNative':True})
 need(len(visible)==47 and exact==188,'actual complete source flat quad controls required')
 result={'schema':'cim.native-source-flat-invariance-certificate.v1','scope':__doc__,
  'sourceActualNativeContextId':c['contextId'],'sourceActualRawStatePlusOne':cf['nativeStatePlusOne'],'sourceSceneUUID':c['sceneUUID'],
  'sourceOriginalRawContextSHA256':sha(json.dumps(c,sort_keys=True,separators=(',',':')).encode()),
  'sourceActualOriginalNativeFixtureVisualSourceSHA256':sha((a.fixture/'evidence-client/native-visual-source.jsonl').read_bytes()),
  'sourceClassResourceSHA256':hashes,'sourceOriginalFixtureModJarSHA256':{p.name:sha(p.read_bytes())for p in mods.glob('*.jar')},
  'sourceInstalledDefaultEmissionVirtualPathStateOnly':True,'sourceOriginalStateEmissionImmutableField':True,
  'sourceOriginalCopiedEmissivePredicateConstantFalse':True,'sourceOriginalStatePropertyLightRuleStateOnly':True,
  'sourceOriginalMixinsEmissionReferences':refs,'sourceActualCenterEmission':cf['lightEmission'],'sourceActualCenterEmissive':False,
  'sourceFlatCenterEmissionPositionInvariant':True,'sourceActualNativeFlatQuads':len(visible),'sourceActualNativeFlatPackedLightAndBrightnessExact':exact,
  'sourceActualSourceFlatAdjacentSamples':offsetCount,'sourceActualNonunitFlatQuads':nonunit,'sourceOutputUsedAsOracleOnly':True,'quadControls':visible}
 a.out.write_text(json.dumps(result,indent=2)+'\n');print({k:v for k,v in result.items()if k not in ('quadControls','sourceClassResourceSHA256','sourceOriginalFixtureModJarSHA256')})
if __name__=='__main__':main()
