#!/usr/bin/env python3
"""Generic source native post graph admission by immutable shader/resource
identity and observed raw graph edges/actual uniforms. No screen-specific
blur logic, final framebuffer transmission, or custom unknown shader guess."""
import sys,pathlib,json,hashlib,collections,struct
P=pathlib.Path; E=P(sys.argv[1]); authority=json.loads(P(sys.argv[2]).read_text());out=P(sys.argv[3])
sha=lambda b:hashlib.sha256(b).hexdigest();F=lambda x:struct.unpack('<f',struct.pack('<I',x&0xffffffff))[0]
rows=[json.loads(l)for l in (E/'source-api.jsonl').open()];frames=collections.defaultdict(list);resources={}
for r in rows:
 if 'order'in r:frames[r['frame']].append(r)
 if r['type']=='SOURCE_RESOURCE':
  a=r['args'];resources[a['id']]=a['rawSHA256']
for key,h in authority['sourceResourceSHAs'].items():
 assert resources[key]==h and sha((E/'raw'/(h+'.bin')).read_bytes())==h
admitted=[];refused=[];passCount=0
for frame,events in frames.items():
 chains=[i for i,r in enumerate(events)if r['type']=='NATIVE_POST_CHAIN']
 for ix,s in enumerate(chains):
  event=events[s];end=chains[ix+1]if ix+1<len(chains)else len(events);span=events[s:end];key=event['args']['name'];pp=[r for r in span if r['type']=='NATIVE_POST_PASS'];ss=[r for r in span if r['type']=='NATIVE_POST_SHADER_APPLIED']
  if key!='minecraft:shaders/post/blur.json':
   refused.append({'sourceFrame':frame,'sourceChain':key,'reason':'No immutable verified stock equivalent for actual original source native shader'});continue
  # The source observed original installed native shader, not intended JSON
  # uniform values, defines this native reusable generic operation graph.
  assert len(pp)==len(ss)==6
  main=pp[0]['args']['input'];swap=pp[0]['args']['output'];assert main['nativeFbo']!=swap['nativeFbo']
  roles={main['nativeFbo']:0,swap['nativeFbo']:1};passes=[]
  for i,(p,sr)in enumerate(zip(pp,ss)):
   a,b=p['args'],sr['args'];assert a['name']==b['name']=='box_blur' and p['order']<sr['order'];u={x['name']:x['rawWords'] for x in b['rawUniforms']}
   inp,outp=a['input'],a['output'];assert roles[inp['nativeFbo']]==i%2 and roles[outp['nativeFbo']]==1-i%2
   assert inp['width']==outp['width'] and inp['height']==outp['height'] and inp['filter']==outp['filter']==a['filter']==9729
   assert list(map(F,u['InSize']))==[inp['width'],inp['height']] and list(map(F,u['OutSize']))==[outp['width'],outp['height']]
   assert list(map(F,u['BlurDir']))==[float(1-i%2),float(i%2)] and F(u['Radius'][0])==5 and F(u['RadiusMultiplier'][0])==1
   assert len(b['actualSamplerUnits'])==1 and b['actualSamplerUnits'][0]['name']=='DiffuseSampler' and b['actualSamplerUnits'][0]['nativeUnit']==0
   # Only symbolic render graph roles, actual source raw kernel operands.
   # GL process-local framebuffer names and output pixels are not transported.
   passes.append(dict(originalPassOrdinal=p['order'],originalShaderOrdinal=sr['order'],operation='BOX_BLUR',inputRole=roles[inp['nativeFbo']],outputRole=roles[outp['nativeFbo']],filter='LINEAR',rawDirectionF32=u['BlurDir'],rawRadiusF32=u['Radius'][0],rawRadiusMultiplierF32=u['RadiusMultiplier'][0]))
  admitted.append(dict(sourceFrame=frame,nativeChainOrder=event['order'],exactSourceResource=key,sourceResourceSHA256=resources[key],extent=[main['width'],main['height']],logicalTargets=['MAIN','SCRATCH'],passes=passes,stockBuiltinMenuBlurRadius=5,stockEffectAuthority=authority['stockResources']))
  passCount+=len(passes)
assert len(admitted)==authority['actualOriginalNativeFrameCount'] and passCount==authority['actualOriginalNativePostPassCount']
result=dict(admittedActualNativePostGraphs=len(admitted),admittedActualNativePasses=passCount,sourceGraphRows=admitted,refused=refused,sourceFramebufferPixelsTransported=False,sourceTargetNativeRuntimeProven=False)
out.write_text(json.dumps(result,indent=2));print({k:v for k,v in result.items()if k!='sourceGraphRows'})
