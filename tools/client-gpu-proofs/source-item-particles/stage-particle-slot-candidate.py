#!/usr/bin/env python3
"""Stage only original native source-backed, non-context-flagged particle slots.
Byte literal insertion preserves every target model byte outside new slot."""
import json,re,zipfile,hashlib,collections,io,copy,sys
from pathlib import Path
from PIL import Image
A=Path(sys.argv[1]).resolve()
base=Path(sys.argv[2]).resolve()
atlasProof=Path(sys.argv[3]).resolve()
report=json.load(Path(sys.argv[4]).open())
out=Path(sys.argv[5]).resolve();out.mkdir(exist_ok=False)
assert hashlib.sha1(base.read_bytes()).hexdigest()=='924740397d6753c0cf98a0bfe691b3ec1a108eac'
z=zipfile.ZipFile(base);names=set(z.namelist());patches={};added={};bindings={};conditional={};nativeAssets={};originalHashes={}
def sha(b):return hashlib.sha256(b).hexdigest()
def modelpath(m):
 ns,path=m.split(':',1);return f'assets/{ns}/models/{path}.json'
def texturepath(t):
 ns,path=t.split(':',1);return f'assets/{ns}/textures/{path}.png'
def exact_pixels(a,b):
 p=Image.open(io.BytesIO(a)).convert('RGBA');q=Image.open(io.BytesIO(b)).convert('RGBA');return p.size==q.size and p.tobytes()==q.tobytes()
def insert_particle(raw,value):
 d=json.loads(raw);assert 'textures' in d and isinstance(d['textures'],dict) and 'particle' not in d['textures']
 text=raw.decode('utf-8');starts=list(re.finditer(r'"textures"\s*:\s*\{',text));assert len(starts)==1
 start=starts[0].end()-1;obj,end=json.JSONDecoder().raw_decode(text,start)
 assert obj==d['textures'] and text[end-1]=='}'
 insertion=(',' if obj else '')+'"particle":'+json.dumps(value,separators=(',',':'))
 changed=(text[:end-1]+insertion+text[end-1:]).encode()
 # Strict byte restoration: exactly the inserted string removed, no serialization of existing JSON.
 assert (text[:end-1]+text[end-1:]).encode()==raw
 restored=json.loads(changed);assert restored['textures'].pop('particle')==value and restored==d
 assert changed[:end-1]+changed[end-1+len(insertion):]==raw
 return changed
for m,e in report['missingSlots'].items():
 if not e['singleCertifiedDefaultSprite']:continue
 obs=e['observations'];assert obs and all(x['original']['status']=='captured' for x in obs)
 if any(x['original'].get('possibleContextSensitive') or x['original'].get('observedDifferentSpriteContext') for x in obs):conditional[m]=e;continue
 src=obs[0]['original'];h=src['sourceImageSha256'];png=(A/'sprites'/f'{h}.png').read_bytes();assert sha(png)==h
 assert src.get('animation') is None or len(src['animation'].get('explicitFrames',[]))<=1
 # Use content-addressed alias in the existing native item particle atlas family. All selected source sprites are static.
 alias='c-imagine:item_particle/'+h;path=texturepath(alias)
 if path in names and not exact_pixels(z.read(path),png):
  alias='c-imagine:item_particle/native_'+h;path=texturepath(alias)
 if path in names:
  actual=z.read(path);assert exact_pixels(actual,png);assert path+'.mcmeta' not in names
 else:
  actual=png;added[path]=actual
 asset=nativeAssets.setdefault(alias,{'atlas':'items','sha256':sha(actual),'originalNativePngSha256':h,'sourceSprite':src['sprite'],'sourceFrame':src['frame'],'sourceSheet':src['sheet'],'animation':src.get('animation'),'sourceImage':str(A/'sprites'/f'{h}.png'),'assetReused':path in names,'dependencies':[]})
 assert asset['sha256']==sha(actual)
 pathmodel=modelpath(m);raw=z.read(pathmodel);changed=insert_particle(raw,alias);originalHashes[pathmodel]=sha(raw);patches[pathmodel]=changed
 asset['dependencies'].append({'model':pathmodel,'slot':'particle'})
 bindings[m]={'sourceIds':e['sourceIds'],'sourceSprite':src['sprite'],'sourceImageSha256':h,'alias':alias,'originalModelSha256':sha(raw),'newModelSha256':sha(changed),'literalRestorationProven':True}
assert len(bindings)==29 and len(conditional)==9
# Derive declarations by scanning ENTIRE resulting packed model graph and actual native atlas inventory.
known_proof=json.load(atlasProof.open());known=set(known_proof['blocks']['oldAtlasIds'])|set(known_proof['items']['oldAtlasIds'])|set(known_proof['decodedExactSprites'])
graph=collections.defaultdict(list);modelCount=0;unknown=[]
for n in sorted(names):
 if not n.endswith('.json') or '/models/' not in n:continue
 modelCount+=1;model=json.loads(patches[n] if n in patches else z.read(n))
 for slot,v in model.get('textures',{}).items():
  if isinstance(v,dict):v=v.get('sprite')
  if not isinstance(v,str) or v.startswith('#'):continue
  if ':' not in v:v='minecraft:'+v
  graph[v].append({'model':n,'slot':slot})
for alias,e in nativeAssets.items():
 ds=graph[alias];assert ds==sorted(e['dependencies'],key=lambda x:x['model']) or sorted(ds,key=lambda x:x['model'])==sorted(e['dependencies'],key=lambda x:x['model'])
 assert all(x['slot']=='particle' and '/models/items/' in x['model'] for x in ds)
# Preserve atlas existing declarations exactly, append only needed item particle resources.
atlasName='assets/minecraft/atlases/items.json';oldAtlas=json.loads(z.read(atlasName));atlas=json.loads(z.read(atlasName))
oldDeclared={s.get('sprite',s.get('resource')) for s in atlas['sources']}
newDeclared=[]
for alias in sorted(nativeAssets):
 if alias not in known and alias not in oldDeclared:
  atlas['sources'].append({'type':'minecraft:single','resource':alias});newDeclared.append(alias)
assert atlas['sources'][:len(oldAtlas['sources'])]==oldAtlas['sources']
patches[atlasName]=json.dumps(atlas,separators=(',',':')).encode()
candidate=out/'pack.zip'
with zipfile.ZipFile(candidate,'w',zipfile.ZIP_DEFLATED) as dst:
 for i in z.infolist():dst.writestr(copy.copy(i),patches[i.filename] if i.filename in patches else z.read(i.filename))
 for n,b in sorted(added.items()):assert n not in names;dst.writestr(n,b)
# Full pack invariants, not just changed model list.
with zipfile.ZipFile(candidate) as q:
 assert set(q.namelist())==names|set(added);assert q.testzip() is None
 changed={n for n in names if z.read(n)!=q.read(n)}
 assert changed==set(patches)
 assert all(q.read(n)==b for n,b in added.items())
 for m,b in bindings.items():
  n=modelpath(m);old=z.read(n);new=q.read(n);data=json.loads(new);assert data['textures'].pop('particle')==b['alias'];assert data==json.loads(old)
  assert sha(old)==b['originalModelSha256'];assert sha(new)==b['newModelSha256']
 for n in names-changed:assert z.read(n)==q.read(n)
# Native verifier accepts new exact resources list; external source binding report includes native identities.
nativeProof={'sourceAssets':{a:nativeAssets[a] for a in newDeclared},'modelBindings':bindings}
(out/'native-assets-to-prove.json').write_text(json.dumps(nativeProof,indent=2))
summary={'baseSHA1':hashlib.sha1(base.read_bytes()).hexdigest(),'candidateSHA1':hashlib.sha1(candidate.read_bytes()).hexdigest(),'candidateSHA256':sha(candidate.read_bytes()),'bytes':candidate.stat().st_size,'modelGraphCount':modelCount,'changedModels':29,'literalModelRestorationChecks':29,'changedExistingEntries':sorted(changed),'unchangedEntries':len(names-changed),'addedTextureAssets':len(added),'uniqueSourceSprites':len(nativeAssets),'addedAtlasDeclarations':len(newDeclared),'conditionalDefaultOnlyNotChanged':9,'sourceMissingnoNotChanged':114,'syntheticNonItemNotChanged':9,'unmappedGalleryNotChanged':1,'remainingUnresolved162Minus29':133,'sourceBindings':bindings,'sourceAssets':nativeAssets,'conditionalDefaultOnlyReceipts':conditional,'actualNativeDecoderProof':False,'deployed':False,'fiveFoodComparison':report['fiveFoodComparison']}
(out/'candidate-proof.json').write_text(json.dumps(summary,indent=2))
print({k:v for k,v in summary.items() if not isinstance(v,(dict,list))})
