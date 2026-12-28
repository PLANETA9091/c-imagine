#!/usr/bin/env python3
"""Build a display ledger from original standard blockstate/model resources.
All variants of a block must be representable. Custom loaders, UV-lock,
unsupported rotations, missing resources and tint-dependent models fail closed.
No screenshot textures or invented block geometry."""
import argparse,collections,copy,hashlib,json,re,zipfile
from pathlib import Path
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('base',type=Path);p.add_argument('out',type=Path);p.add_argument('ledger',type=Path);p.add_argument('looks',type=Path);p.add_argument('report',type=Path);p.add_argument('sources',nargs='+',type=Path);p.add_argument('--namespace',action='append',default=[],help='optional fixture scope; default is every non-vanilla namespace with actual packed items')
a=p.parse_args()
zips=[zipfile.ZipFile(s) for s in a.sources]
base=zipfile.ZipFile(a.base);B=set(base.namelist());files={};owners={}
for z in zips:
 for k in z.namelist():
  if k.startswith('assets/') and not k.endswith('/'):owners.setdefault(k,z)
def refparts(ref,default='minecraft'):
 ns,path=ref.split(':',1) if ':' in ref else (default,ref)
 return ns,path
def keyref(ref,kind):
 ns,path=refparts(ref);return f'assets/{ns}/{kind}/{path}'+('.png' if kind=='textures' else '.json')
def remap(ref,kind):
 ns,path=refparts(ref)
 return f'cim-native-placed:{"block/" if kind=="textures" else ""}{ns}/{path}'
def read(k):
 if k not in owners:raise ValueError('missing source asset '+k)
 return owners[k].read(k)
def model_geometry(ref):
 # Resolve original model inheritance before admitting a block. Empty JSON
 # frequently means a mod injects its real baked model at runtime (AE2 glass).
 # A texture-complete resource graph with zero geometry is not a render.
 hierarchy=[];seen=set()
 while ref:
  key=keyref(ref,"models")
  if key in seen:raise ValueError("cyclic source geometry")
  seen.add(key)
  model=json.loads(read(key));hierarchy.append(model)
  ref=model.get("parent")
  if ref and ref.startswith("minecraft:builtin/"):raise ValueError("custom builtin model geometry")
 elements=next((m["elements"] for m in hierarchy if "elements" in m),[])
 if not elements:raise ValueError("empty source geometry requires native renderer")
 textures={}
 for m in reversed(hierarchy):textures.update(m.get("textures",{}))
 def resolve(name):
  seen=set()
  while name.startswith("#"):
   if name in seen or name[1:] not in textures:raise ValueError("unresolved inherited face texture")
   seen.add(name);name=textures[name[1:]]
  read(keyref(name,"textures"))
 for e in elements:
  for face in e.get("faces",{}).values():
   if "texture"in face:resolve(face["texture"])
 if "particle"in textures:resolve(textures["particle"])
 return elements
def resource(ref,kind,stage,stack=()):
 if ref.startswith('#'):return ref
 k=keyref(ref,kind)
 if k in stack:raise ValueError('cyclic source model')
 if kind=='models' and ref.startswith('minecraft:builtin/'):return ref
 if 'missing' in ref.lower() or 'placeholder' in ref.lower():raise ValueError('explicit missing texture/model')
 ns,path=refparts(ref);new=f'assets/cim-native-placed/{kind}/{"block/" if kind=="textures" else ""}{ns}/{path}'+('.png' if kind=='textures' else '.json')
 if new in stage or new in files:return remap(ref,kind)
 raw=read(k)
 if kind=='textures':
  stage[new]=raw
  if k+'.mcmeta' in owners:stage[new+'.mcmeta']=read(k+'.mcmeta')
  return remap(ref,kind)
 model=json.loads(raw)
 if 'loader' in model or 'render_type' in model and model['render_type'] not in ('minecraft:solid','minecraft:cutout','minecraft:cutout_mipped','minecraft:translucent'):
  raise ValueError('custom source model loader/render material')
 if any(face.get('tintindex',-1)>=0 for el in model.get('elements',[]) for face in el.get('faces',{}).values()):raise ValueError('state-dependent source tint')
 if any('rotation' in item and abs(item['rotation'].get('angle',0)) not in (0,22.5,45) for item in model.get('elements',[])):raise ValueError('unsupported element rotation')
 if 'parent' in model:model['parent']=resource(model['parent'],'models',stage,stack+(k,))
 for key,t in model.get('textures',{}).items():
  if not t.startswith('#'):model['textures'][key]=resource(t,'textures',stage,stack+(k,))
 # Preserve all original element faces, UVs and vertex geometry. Rewrite only
 # external resource identifiers into a collision-free namespace.
 for el in model.get('elements',[]):
  for face in el.get('faces',{}).values():
   if 'texture'in face and not face['texture'].startswith('#'):face['texture']=resource(face['texture'],'textures',stage,stack+(k,))
 stage[new]=json.dumps(model,separators=(',',':')).encode()
 return remap(ref,kind)
accepted={};rejected={};rows=[];looks=[]
for k in sorted(owners):
 m=re.fullmatch(r'assets/([a-z0-9_.-]+)/blockstates/(.+)\.json',k)
 if not m:continue
 ns,path=m.groups();bid=f'{ns}:{path}'
 if ns=='minecraft' or a.namespace and ns not in a.namespace:continue
 if f'assets/c-imagine/items/{ns}/{path}.json' not in B:
  rejected[bid]='no matching served item definition';continue
 try:
  data=json.loads(read(k));variants=data.get('variants')
  if not isinstance(variants,dict) or not variants or 'multipart'in data:raise ValueError('multipart/custom blockstate')
  stage={};entries=[]
  for key,options in variants.items():
   for v in options if isinstance(options,list) else [options]:
    if not isinstance(v,dict) or set(v)-{'model','x','y','uvlock','weight'} or v.get('uvlock',False):raise ValueError('custom rotation or UV lock')
    x,y=v.get('x',0),v.get('y',0);weight=v.get('weight',1)
    if x not in (0,90,180,270) or y not in (0,90,180,270) or not isinstance(weight,int) or weight<=0:raise ValueError('unsupported native variant transform')
    model_geometry(v['model']);model=resource(v['model'],'models',stage)
    # Exact same source model can be shared across every block/facing.
    rid=hashlib.sha256(model.encode()).hexdigest()[:20]
    item=f'cim-native-placed:look/{rid}'
    idef=f'assets/cim-native-placed/items/look/{rid}.json'
    stage[idef]=json.dumps({'model':{'type':'minecraft:model','model':model}},separators=(',',':')).encode()
    entries.append((key,weight,item,x,y))
  if not entries:raise ValueError('no source variant')
  # Ledger still registers all these blocks as display-backed. Per-state look
  # must match; default entry uses the source default variant, not a stand-in.
  default=entries[0][2]
  root=f'assets/c-imagine/items/_display/{ns}/{path}.json'
  defaultpath='assets/cim-native-placed/items/'+default.split(':',1)[1]+'.json'
  stage[root]=stage.get(defaultpath,files.get(defaultpath))
  assert stage[root] is not None
  files.update(stage);rows.append((bid,'display',0));looks.extend((bid,*v)for v in entries)
  accepted[bid]={'nativeVariants':len(variants),'sourceAlternatives':len(entries),'resource':k,'sourceSha256':hashlib.sha256(read(k)).hexdigest()}
 except (ValueError,KeyError,TypeError,json.JSONDecodeError) as e:rejected[bid]=str(e)
# Table is already empirically validated. Preserve old exact default for any
# pre-existing block display model; actual per-state ledger uses new original
# namespace so no unrelated assets are replaced.
with zipfile.ZipFile(a.out,'w',zipfile.ZIP_DEFLATED)as out:
 for i in base.infolist():out.writestr(i,base.read(i.filename))
 for k,v in sorted(files.items()):
  if k not in B:out.writestr(k,v)
a.ledger.write_text('# source-backed display block placement ledger\n'+''.join('\t'.join(map(str,row))+'\n'for row in rows))
a.looks.write_text('# source-backed variant rotation and original geometry\n'+''.join('\t'.join(map(str,row))+'\n'for row in looks))
summary={'acceptedBlocks':len(accepted),'rejectedBlocks':len(rejected),'sourceVariants':len(looks),'newFiles':len(set(files)-B),'accepted':accepted,'rejected':rejected,'proof':'standard original resource graph and full variant coverage; runtime graphics/placement not yet verified'}
a.report.write_text(json.dumps(summary,indent=2));print({k:v for k,v in summary.items() if not isinstance(v,dict)});print('rejection reasons',collections.Counter(v.split(' ',1)[0]for v in rejected.values()))
