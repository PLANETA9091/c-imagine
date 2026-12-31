#!/usr/bin/env python3
"""Actual installed-source registry inventory; no claim of behavior or rendering parity.
Mod asset declarations are distinguished from actual loaded native registries.
"""
import argparse,json,pathlib,collections,zipfile,io,tomllib,hashlib
P=pathlib.Path
p=argparse.ArgumentParser(description=__doc__);p.add_argument('registry',type=P);p.add_argument('states',type=P);p.add_argument('items',type=P);p.add_argument('entity',type=P);p.add_argument('particle',type=P);p.add_argument('aero_mods',type=P);p.add_argument('out',type=P);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
m=json.loads(a.registry.read_text());blocks={k:v for k,v in m['blockCounts'].items()if k.startswith('create:')};models=collections.defaultdict(list)
for l in a.states.open():
 j=json.loads(l)
 if j.get('type')=='state' and j['canonical'].startswith('create:'):models[j['canonical'].split('[',1)[0]].append(j)
assert set(models)==set(blocks) and all(len(models[k])==v for k,v in blocks.items())
items=[j for l in a.items.open()if(j:=json.loads(l)).get('type')=='item' and j['item'].startswith('create:')]
e=json.loads(a.entity.read_text());entities={k:{'rendererClass':v['rendererClass'],'completeTargetBehaviorVerified':False}for k,v in e['registered'].items()if k.startswith('create:')}
pr=json.loads(a.particle.read_text());particles={v['sourceParticleType']:{'actualNativeProvider':v['hasActualNativeProvider'],'actualNativeSpriteSet':v['hasActualNativeSpriteSet'],'completeTargetVisualVerified':False}for v in pr['nativeRegistryTypes']if v['sourceParticleType'].startswith('create:')}
rows=[]
for k,rs in sorted(models.items()):
 rows.append({'block':k,'actualNativeRawStates':len(rs),'nativeModelClasses':dict(collections.Counter(j.get('modelClass','NO_BASE')for j in rs)),'statesWithBlockEntity':sum(j.get('blockEntity') is True for j in rs),'statesWithFluid':sum(j.get('fluid') is True for j in rs),'completeTargetFeatureVerified':False})
report={'scope':'actual original loaded Create 6.0.10 native block/item/entity/particle registry census. Rendering/behavior completeness remains unverified, no fabricated passes.','blocks':len(rows),'rawStates':sum(blocks.values()),'items':len(items),'nativeEntities':len(entities),'nativeParticles':len(particles),'nativeModelFamilyCounts':dict(collections.Counter(j.get('modelClass','NO_BASE')for rs in models.values()for j in rs)),'blockRows':rows,'itemRows':[{'item':j['item'],'actualOriginalModel':j.get('resolvedModelClass',j.get('modelClass')),'nativeCustomRenderer':j.get('customRenderer'),'completeTargetFeatureVerified':False}for j in items],'nativeEntityRows':entities,'nativeParticleRows':particles}
(a.out/'actual-create-feature-ledger.json').write_text(json.dumps(report,indent=2))
# Exact local authorized bundled mod identity and source asset/recipe declaration inventory, not runtime registry.
files=['create-1.21.1-6.0.10.jar','create-aeronautics-bundled-1.21.1-1.3.2.jar','sable-neoforge-1.21.1-2.0.5.jar']
def inspect(raw,name,depth=0):
 with zipfile.ZipFile(io.BytesIO(raw))as z:
  m=tomllib.loads(z.read('META-INF/neoforge.mods.toml').decode()) if 'META-INF/neoforge.mods.toml' in z.namelist()else {}
  ns=z.namelist();rr={'jar':name,'sha256':hashlib.sha256(raw).hexdigest(),'bytes':len(raw),'declaredMods':[{'id':x['modId'],'version':x.get('version')}for x in m.get('mods',[])],'actualDeclaredDependencies':m.get('dependencies',{}),'assetBlockstateJSON':sum(n.startswith('assets/')and '/blockstates/'in n and n.endswith('.json')for n in ns),'assetItemModelJSON':sum(n.startswith('assets/')and '/models/item/'in n and n.endswith('.json')for n in ns),'assetNativeRecipeJSON':sum(n.startswith('data/')and ('/recipe/'in n or '/recipes/'in n)and n.endswith('.json')for n in ns),'nested':[]}
  if depth<1:
   for n in ns:
    if n.startswith('META-INF/jarjar/')and n.endswith('.jar'):
     child=z.read(n)
     try:rr['nested'].append(inspect(child,n.split('/')[-1],depth+1))
     except(zipfile.BadZipFile,ValueError):pass
  return rr
aero=[inspect((a.aero_mods/f).read_bytes(),f)for f in files]
(a.out/'installed-aeronautics-source-manifest.json').write_text(json.dumps({'scope':'Local authorized actual installed Aeronautics/Sable original jars and declared resources/dependencies; not a loaded source registry or proof every feature works.','sourceRuntimeLoaded':False,'originalMods':aero},indent=2))
print({k:v for k,v in report.items()if k not in ('blockRows','itemRows','nativeEntityRows','nativeParticleRows','scope')})
