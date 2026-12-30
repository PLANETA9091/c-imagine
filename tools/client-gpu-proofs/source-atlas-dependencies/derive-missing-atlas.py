#!/usr/bin/env python3
"""Derive additive stock atlas declarations from every actual packed model
and the native stock atlas source inventory, not from hardcoded item names.
Never synthesize absent texture bytes or missing particle slots.
"""
import argparse,collections,hashlib,json,pathlib,zipfile
p=argparse.ArgumentParser()
p.add_argument('pack',type=pathlib.Path)
p.add_argument('native_inventory',type=pathlib.Path)
p.add_argument('output',type=pathlib.Path)
a=p.parse_args()
a.output.mkdir(exist_ok=False)
r=json.loads(a.native_inventory.read_text())
known=set(r['blocks']['oldAtlasIds']) | set(r['items']['oldAtlasIds'])
groups={'blocks':[],'items':[]}; found={}; missing={}; model_count=0
with zipfile.ZipFile(a.pack) as z:
 names=set(z.namelist())
 refs=collections.defaultdict(list)
 for n in sorted(names):
  if not n.endswith('.json') or '/models/' not in n:continue
  model_count+=1;m=json.loads(z.read(n))
  for slot,v in m.get('textures',{}).items():
   if isinstance(v,dict):v=v.get('sprite')
   if not isinstance(v,str) or v.startswith('#'):continue
   if ':' not in v:v='minecraft:'+v
   if v in known:continue
   refs[v].append({'model':n,'slot':slot})
 for v,dependencies in sorted(refs.items()):
  ns,path=v.split(':',1);name=f'assets/{ns}/textures/{path}.png'
  if name not in names:
   missing[v]=dependencies;continue
  # Particle-only item model resources belong on item atlas; shared/face
  # textures remain on block atlas so they do not steal item-first lookup.
  item_particle=all(d['slot']=='particle' and '/models/items/' in d['model'] for d in dependencies)
  atlas='items' if item_particle else 'blocks'
  groups[atlas].append({'type':'minecraft:single','resource':v})
  found[v]={'atlas':atlas,'sha256':hashlib.sha256(z.read(name)).hexdigest(),'metadata':name+'.mcmeta' in names,'dependencies':dependencies}
with zipfile.ZipFile(a.output/'atlas-overlay.zip','w',zipfile.ZIP_DEFLATED) as z:
 z.writestr('pack.mcmeta',json.dumps({'pack':{'description':'CIM native missing atlas source proof','min_format':[97,1],'max_format':[97,1]}}))
 for k,v in groups.items():
  if v:z.writestr(f'assets/minecraft/atlases/{k}.json',json.dumps({'sources':v},separators=(',',':')))
report={'packSha1':hashlib.sha1(a.pack.read_bytes()).hexdigest(),'modelCount':model_count,'oldAtlasIds':len(known),'sourceAssets':found,'noLocalAsset':missing,'deployed':False}
(a.output/'observed-missing-atlas.json').write_text(json.dumps(report,indent=2)+'\n')
print(f'{model_count} packed models, {len(found)} exact missing atlas resources, {len(missing)} absent local texture assets; '+str({k:len(v)for k,v in groups.items()}))
