#!/usr/bin/env python3
"""Generic original default item particle icons; source-authenticated immutable sprite aliases.
Never derive particles from arbitrary face textures or patch a context-sensitive item.
Pack is separate candidate, not deployed. Unknown source/model/atlas authority refused.
"""
import argparse,collections,hashlib,io,json,pathlib,re,zipfile
from PIL import Image
P=argparse.ArgumentParser();P.add_argument('source',type=pathlib.Path);P.add_argument('pack',type=pathlib.Path);P.add_argument('expectedSHA1');P.add_argument('stockClient',type=pathlib.Path);P.add_argument('out',type=pathlib.Path);A=P.parse_args();A.out.mkdir(exist_ok=False)
sha=lambda b:hashlib.sha256(b).hexdigest();J=lambda x:json.dumps(x,sort_keys=True,separators=(',',':')).encode();assert hashlib.sha1(A.pack.read_bytes()).hexdigest()==A.expectedSHA1
z=zipfile.ZipFile(A.pack);files={n:z.read(n)for n in z.namelist()};report=json.loads((A.source/'verified-item-particle-coverage.json').read_text());assert not report['sourceAtlasGaps'] and report['sourceAtlasVerification']['originalAtlasPngExact']==2059
rows={r['item']:r for l in (A.source/'items.jsonl').open()if(r:=json.loads(l)).get('type')=='item'};stock=zipfile.ZipFile(A.stockClient)
atlasPath='assets/minecraft/atlases/items.json';atlas=json.loads(files[atlasPath] if atlasPath in files else stock.read(atlasPath));assert any(s['type']=='minecraft:directory' and s['source']=='item' and s['prefix']=='item/'for s in atlas['sources'])
changes={};new={};receipts=[]
# All actual item-model aliases in current pack, including a context select fallback.
def collect(x):
 if isinstance(x,dict):
  if x.get('type')=='minecraft:model' and isinstance(x.get('model'),str):yield x['model']
  for v in x.values():yield from collect(v)
 elif isinstance(x,list):
  for v in x:yield from collect(v)
# Match any currently allocated alias, not only older reported missing slot names.
aliases=collections.defaultdict(set)
for n,b in files.items():
 if not n.startswith('assets/c-imagine/items/') or not n.endswith('.json'):continue
 a=n[len('assets/c-imagine/items/'):-5];parts=a.split('/',1)
 if len(parts)!=2 or parts[0].startswith('_'):continue
 sourceId=':'.join(parts)
 if sourceId not in rows:continue
 for model in collect(json.loads(b).get('model')):aliases[model].add(sourceId)
def native_model_texture_chain(m):
 seen=set();merged={};p=m
 while p:
  if ':' not in p:p='minecraft:'+p
  if p in seen:return 'unknown'
  if p.startswith('minecraft:builtin/'):
   # Native generated model supplies particle from layer0; don't replace it.
   return 'inherited' if 'layer0' in merged else 'unknown'
  seen.add(p);ns,path=p.split(':',1);n=f'assets/{ns}/models/{path}.json'
  b=files.get(n)
  if b is None:
   try:b=stock.read(n)
   except KeyError:return 'unknown'
  d=json.loads(b);merged={**d.get('textures',{}),**merged};p=d.get('parent')
 return 'inherited' if 'particle'in merged else 'missing'
for m,ids in sorted(aliases.items()):
 ns,path=m.split(':',1);n=f'assets/{ns}/models/{path}.json';row={'model':m,'sourceIds':sorted(ids)}
 reason=None
 if n not in files:reason='native model resource not in current pack'
 else:
  old=files[n];doc=json.loads(old);t=doc.get('textures')
  if not isinstance(t,dict):reason='no native model texture dictionary'
  elif 'particle'in t:reason='existing explicit particle preserved'
  elif native_model_texture_chain(m)!='missing':reason='native inherited particle slot exists or ancestry unresolved'
 if reason:receipts.append({**row,'changed':False,'reason':reason});continue
 src=[rows[id]for id in sorted(ids)]
 if any(x.get('status')!='captured'or x.get('possibleContextSensitive')or x.get('observedDifferentSpriteContext')or x.get('contextProbeGap')or x.get('animation') is not None or x['frame']!=x['sheet']for x in src):receipts.append({**row,'changed':False,'reason':'unresolved, animated or context-sensitive original particle'});continue
 if len({x['sourceImageSha256']for x in src})!=1:receipts.append({**row,'changed':False,'reason':'shared stock model maps to different source default particles'});continue
 p=src[0];h=p['sourceImageSha256'];b=(A.source/'sprites'/(h+'.png')).read_bytes();assert sha(b)==h
 alias='cim-context:item/particle/'+h;tex='assets/cim-context/textures/item/particle/'+h+'.png';assert tex not in files or files[tex]==b
 if tex not in files:new[tex]=b
 text=old.decode();starts=list(re.finditer(r'"textures"\s*:\s*\{',text));assert len(starts)==1;obj,end=json.JSONDecoder().raw_decode(text,starts[0].end()-1);assert obj==t
 ins=(',' if t else '')+'"particle":'+json.dumps(alias);patch=(text[:end-1]+ins+text[end-1:]).encode();assert patch[:end-1]+patch[end-1+len(ins):]==old
 d=json.loads(patch);assert d['textures'].pop('particle')==alias and d==doc;changes[n]=patch;receipts.append({**row,'changed':True,'sourceParticleSprite':p['sprite'],'sourceOriginalImageSHA256':h,'alias':alias,'unchangedExceptLiteralParticle':True})
files.update(changes);files.update(new);out=A.out/'CIM-NATIVE-CONTEXT-PARTICLES-QA.zip'
with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED)as o:
 for n,b in files.items():o.writestr(n,b)
summary={'schema':'cim.native-context-existing-particle-bindings.v1','baseSHA1':A.expectedSHA1,'candidateSHA1':hashlib.sha1(out.read_bytes()).hexdigest(),'sourceNativeItemParticleCensusSHA256':sha((A.source/'items.jsonl').read_bytes()),'currentMappedModelCount':len(aliases),'changedModels':len(changes),'sourceIconsAdded':len(new),'existingModelBytesUnchangedExceptParticle':True,'allShaderBytesUnchanged':True,'actualNativeTargetLaunched':False,'deployed':False,'receipts':receipts};(A.out/'particle-binding-receipt.json').write_bytes(J(summary));print({k:v for k,v in summary.items()if k!='receipts'});print(collections.Counter(r.get('reason')for r in receipts if not r['changed']))
