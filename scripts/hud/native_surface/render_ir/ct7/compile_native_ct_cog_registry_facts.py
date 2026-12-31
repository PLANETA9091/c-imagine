#!/usr/bin/env python3
"""Actual original source runtime cog class dispatch + source registry
constructor-backed size identities, and raw axis facts. No visual selections."""
import argparse,pathlib,json,zipfile,subprocess,re,hashlib,struct,collections
P=argparse.ArgumentParser(description=__doc__)
for n in ('create','class-facts','native-live-cache','native-state-metadata','out'):P.add_argument('--'+n,type=pathlib.Path,required=True)
a=P.parse_args();a.out.mkdir(exist_ok=False);load=lambda p:json.load(open(p))
def javap(cls,verbose=False):return subprocess.check_output(['javap','-p','-v'if verbose else '-c','-classpath',str(a.create),cls],text=True)
allb=javap('com.simibubi.create.AllBlocks');verbose=javap('com.simibubi.create.AllBlocks',True);base='com.simibubi.create.content.kinetics.simpleRelays.'
cog=javap(base+'CogWheelBlock');enc=javap(base+'encased.EncasedCogwheelBlock');beh=javap(base+'encased.EncasedCogCTBehaviour');builder=javap('com.simibubi.create.foundation.data.BuilderTransformers')
assert len(re.findall(r'putfield.*Field isLarge:Z',cog))==1 and len(re.findall(r'putfield.*Field isLarge:Z',enc))==1
assert 'iconst_0' in re.search(r'CogWheelBlock small\(.*?\n(.*?)\n  public',cog,re.S).group(1)
assert 'iconst_1' in re.search(r'CogWheelBlock large\(.*?\n(.*?)\n  public',cog,re.S).group(1)
assert re.search(r'ifnonnull.*?iconst_1.*?iconst_0.*?putfield.*Field large:Z',beh,re.S)
assert re.search(r'lambda\$encasedLargeCogwheel\$35\(.*?EncasedCogCTBehaviour."<init>":\(Lcom/simibubi/create/foundation/block/connected/CTSpriteShiftEntry;\)V',builder,re.S)
# Resolve each registered constructor source bootstrap index directly, not a
# substring guess of block ID. The actual original state registry class+ID is
# independently bound below.
rows={}
for name,large,lambdaId in [('cogwheel',0,None),('large_cogwheel',1,None),('andesite_encased_cogwheel',0,19),('brass_encased_cogwheel',0,23),('andesite_encased_large_cogwheel',1,27),('brass_encased_large_cogwheel',1,30)]:
 b=re.search(r'String '+re.escape(name)+r'\n(.*?)putstatic.*?Field '+name.upper()+r':',allb,re.S).group(1);bootstrap=int(re.search(r'InvokeDynamic #(\d+):apply:',b).group(1));v=re.search(r'(?m)^\s*'+str(bootstrap)+r':\s+#.*?\n(.*?)(?=\n\s*\d+:|\Z)',verbose.split('BootstrapMethods:')[-1],re.S).group(1)
 if lambdaId is None:assert 'CogWheelBlock.'+('large'if large else 'small')+':'in v
 else:
  assert 'lambda$static$'+str(lambdaId)+':'in v and ('BuilderTransformers.encasedLargeCogwheel:'if large else 'BuilderTransformers.encasedCogwheel:')in b
  method=re.search(r'lambda\$static\$'+str(lambdaId)+r'\(.*?\n(.*?)\n  private',allb,re.S).group(1);assert 'iconst_'+str(large)in method and 'EncasedCogwheelBlock."<init>"'in method
  if not large:assert 'CreateRegistrate.connectedTextures:'in b
 rows['create:'+name]=large
classes={x['sourceRuntimeBlockClassId']:x for x in load(a.class_facts)};cache={x['sourceNativeStatePlusOne']:x for l in (a.native_live_cache/'native-live-face-cache-states.jsonl').open()if(x:=json.loads(l))};meta=load(a.native_state_metadata)
out=bytearray();counts=collections.Counter()
for r in meta['states']:
 raw=r['nativeId']+1;c=classes[cache[raw]['sourceRuntimeBlockClassId']];kind=c['sourceOriginalCogKind'];name=r['canonical'].split('[')[0];value=0
 if kind==1:value=1
 elif kind in (2,3):
  large=kind==2 or bool(rows[name]);
  if not large:value=1
  elif c['sourceOriginalRotationAxisRawProperty']:
   d=dict(x.split('=')for x in r['canonical'].split('[')[1][:-1].split(','));value=3|({'x':0,'y':1,'z':2}[d['axis']]<<2)
 out.append(value);counts['known']+=bool(value);counts['large']+=bool(value&2)
(a.out/'source-raw-original-cog-size-axis.u8').write_bytes(out)
with zipfile.ZipFile(a.create)as z:hashes={v:hashlib.sha256(z.read(v.replace('.','/')+'.class')).hexdigest()for v in ('com.simibubi.create.AllBlocks',base+'CogWheelBlock',base+'encased.EncasedCogwheelBlock',base+'encased.EncasedCogCTBehaviour','com.simibubi.create.foundation.data.BuilderTransformers')}
proof={'sourceRegistrySHA256':meta['registrySha256'],'sourceClassSHA256':hashes,'sourceOriginalRegisteredConstructorSizeByBlock':rows,'sourceRawCogFactRows':len(out),'sourceKnownRawCogFacts':counts['known'],'sourceActualRegisteredLargeCogRawStates':counts['large'],'sourceRawCogFactsSHA256':hashlib.sha256(out).hexdigest(),'sourceRawSimulationFactsOnly':True}
(a.out/'proof.json').write_text(json.dumps(proof,indent=2));print(proof)
