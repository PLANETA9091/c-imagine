#!/usr/bin/env python3
"""Restore the original registered item's particle sprite for statically
resolvable source models (including the original ItemModelGenerator layer0
fallback). Never select a guessed first face or mutate an original vanilla
model. Runtime custom loaders/overrides and ambiguous item-model sharing are
explicit gaps for the original client particle-icon observer.
"""
import argparse,collections,functools,hashlib,io,json,re,zipfile
from pathlib import Path
from PIL import Image

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('base',type=Path);p.add_argument('output',type=Path);p.add_argument('report',type=Path);p.add_argument('sources',type=Path,nargs='+');a=p.parse_args();build(a.base,a.output,a.report,a.sources)

def build(base,output,report,sources):
 if base.resolve()==output.resolve():raise ValueError('independent candidate pack required')
 z=zipfile.ZipFile(base);entries=set(z.namelist());zs=[zipfile.ZipFile(p)for p in sources];owners={}
 for j in zs:
  for n in j.namelist():
   if n.startswith('assets/') and not n.endswith('/'):owners.setdefault(n,j)
 def split(ref):return tuple(ref.split(':',1)) if ':'in ref else ('minecraft',ref)
 def resource(ref,kind):
  ns,path=split(ref);return f'assets/{ns}/{kind}/{path}'+('.png' if kind=='textures' else '.json')
 @functools.lru_cache(maxsize=4096)
 def source_particle(item):
  ns,path=split(item);ref=f'{ns}:item/{path}';hierarchy=[];seen=set();generated=False
  while ref:
   nm,pa=split(ref)
   if nm=='minecraft' and pa in ('item/generated','builtin/generated'):
    generated=True;break
   if nm=='minecraft' and pa.startswith('builtin/'):
    raise ValueError('custom builtin source model')
   k=resource(ref,'models')
   if k in seen:raise ValueError('source model parent cycle')
   seen.add(k)
   if k not in owners:raise ValueError('source item model missing')
   model=json.loads(owners[k].read(k))
   if 'loader'in model or 'overrides'in model and model['overrides'] or model.get('custom_renderer'):
    raise ValueError('native source custom model/override needs runtime capture')
   hierarchy.append(model);ref=model.get('parent')
  tex={}
  for m in reversed(hierarchy):tex.update(m.get('textures',{}))
  key='particle' if 'particle'in tex else 'layer0' if generated and 'layer0'in tex else None
  if key is None:raise ValueError('no original particle binding')
  aliases=set()
  while True:
   if key in aliases or key not in tex:raise ValueError('source particle alias unresolved')
   aliases.add(key);ref=tex[key]
   if not isinstance(ref,str):raise ValueError('source particle material is not a resource ID')
   if ref.startswith('#'):key=ref[1:];continue
   break
  k=resource(ref,'textures')
  if k not in owners:raise ValueError('original particle texture missing')
  raw=owners[k].read(k);meta=owners[k+'.mcmeta'].read(k+'.mcmeta') if k+'.mcmeta'in owners else None
  if not raw.startswith(b'\x89PNG\r\n\x1a\n'):raise ValueError('source particle not PNG')
  return ref,raw,meta,'original generated model layer0' if generated and 'particle'not in tex else 'original explicit particle texture'
 def refs_of(o):
  if isinstance(o,dict):
   if o.get('type')=='minecraft:model' and isinstance(o.get('model'),str):yield o['model']
   for v in o.values():yield from refs_of(v)
  elif isinstance(o,list):
   for v in o:yield from refs_of(v)
 model_owners=collections.defaultdict(list);target_models={}
 for n in sorted(entries):
  m=re.fullmatch(r'assets/c-imagine/items/([^/]+)/(.+)\.json',n)
  if not m:continue
  item=f'{m[1]}:{m[2]}';d=json.loads(z.read(n));node=d.get('model',{});simple=isinstance(node,dict) and node.get('type')=='minecraft:model'
  for ref in set(refs_of(d)):
   f=resource(ref,'models')
   if f.startswith('assets/c-imagine/models/items/') and f in entries:model_owners[f].append((item,simple))
 @functools.lru_cache(maxsize=512)
 def rgba(data):
  with Image.open(io.BytesIO(data)) as i:
   im=i.convert('RGBA');return im.size,im.tobytes()
 changes={};new_textures={};gaps=collections.Counter();proof=[];missing=0
 for f,items in sorted(model_owners.items()):
  model=json.loads(z.read(f));tex=model.get('textures',{})
  if 'particle'in tex:continue
  missing+=1
  try:
   rs=[]
   for item,simple in items:
    if not simple:raise ValueError('nontrivial target item definition needs runtime capture')
    rs.append((item,*source_particle(item)))
   ids={(r[2],r[3]) for r in rs}
   if len(ids)!=1:raise ValueError('shared target model has differing original source particle textures')
   item,ref,original,meta,why=rs[0];binding=None;original_pixels=rgba(original)
   # Prefer the same existing exact source pixels and same animated metadata.
   for k,v in sorted(tex.items()):
    if not isinstance(v,str) or v.startswith('#'):continue
    path=resource(v,'textures')
    if path not in entries:continue
    b=z.read(path);tm=z.read(path+'.mcmeta')if path+'.mcmeta'in entries else None
    if rgba(b)==original_pixels and ((tm is None and meta is None) or (tm is not None and meta is not None and json.loads(tm)==json.loads(meta))):
     binding='#'+k;break
   if binding is None:
    h=hashlib.sha256(original+b'\x00'+(meta or b'')).hexdigest();binding=f'c-imagine:item_particle/{h}';png=resource(binding,'textures')
    if png in entries and z.read(png)!=original:raise ValueError('particle resource identity collision')
    new_textures[png]=original
    if meta is not None:new_textures[png+'.mcmeta']=meta
   tex['particle']=binding;model['textures']=tex;changes[f]=json.dumps(model,separators=(',',':'),ensure_ascii=False).encode()
   proof.append({'model':f,'items':[r[0]for r in rs],'sourceParticle':ref,'sourceTextureSha256':hashlib.sha256(original).hexdigest(),'sourceBindingProof':why,'targetBinding':binding,'originalPixelsMatched':True})
  except (ValueError,KeyError,OSError)as e:gaps[str(e)]+=1
 if not changes:raise ValueError('no resolvable original particle bindings')
 with zipfile.ZipFile(output,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=3)as o:
  for n in z.namelist():o.writestr(n,changes[n] if n in changes else z.read(n))
  for n,r in sorted(new_textures.items()):
   if n not in entries:o.writestr(n,r)
 with zipfile.ZipFile(output)as patched:
  for f in entries:
   if f in changes:
    a=json.loads(z.read(f));b=json.loads(patched.read(f));a.setdefault('textures',{})['particle']=b['textures']['particle'];assert a==b
   else:assert z.read(f)==patched.read(f)
  for q in proof:
   m=json.loads(patched.read(q['model']));v=m['textures']['particle'];v=m['textures'][v[1:]]if v.startswith('#')else v;assert resource(v,'textures')in patched.namelist()
 result={'modelsMissingParticle':missing,'resolvedOriginalParticleModels':len(changes),'resolvedItems':sum(len(q['items'])for q in proof),'newTextures':len(new_textures),'gaps':dict(gaps),'targetParticleRuntimeMeasured':False,'originalModelGeometryUnchanged':True,'proof':proof}
 report.write_text(json.dumps(result,indent=2));print({k:v for k,v in result.items() if k!='proof'});return result
if __name__=='__main__':main()
