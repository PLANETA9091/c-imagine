#!/usr/bin/env python3
"""Read only source asset catalog: no synthetic sprites, no runtime coverage claim."""
import collections, hashlib, json, struct, zipfile
from pathlib import Path
import argparse, os
arg=argparse.ArgumentParser();arg.add_argument('--base-jar',type=Path,required=True);arg.add_argument('--mod-dir',type=Path,required=True);arg.add_argument('--output',type=Path,required=True);a=arg.parse_args()
src=a.mod_dir.resolve();base=a.base_jar.resolve();a.output.mkdir(parents=True,exist_ok=True);os.chdir(a.output)
archives=[base,*sorted(src.glob('*.jar'))]
textures={}; models={}; states={}; atlas=[]; duplicate=[]; errors=[]; counts={}
def rid(ref, namespace='minecraft'):
    return ref if ':' in ref else namespace+':'+ref
def location(n, category, suffix):
    a=n.split('/',3)
    if len(a)==4 and a[0]=='assets' and a[2]==category and a[3].endswith(suffix):
        return a[1]+':'+a[3][:-len(suffix)]
def add(table,key,value):
    if key in table: duplicate.append((key,table[key]['jar'],value['jar']))
    table[key]=value
for p in archives:
    with zipfile.ZipFile(p) as z:
        ns=set(z.namelist()); c=collections.Counter()
        for n in sorted(ns):
            key=location(n,'textures','.png')
            mod=location(n,'models','.json')
            st=location(n,'blockstates','.json')
            at=location(n,'atlases','.json')
            if not any((key,mod,st,at)): continue
            try:
                raw=z.read(n)
                if key:
                    if raw[:8]!=b'\x89PNG\r\n\x1a\n' or raw[12:16]!=b'IHDR': raise ValueError('invalid PNG')
                    w,h,depth,col=struct.unpack('>IIBB',raw[16:26])
                    meta=json.loads(z.read(n+'.mcmeta')) if n+'.mcmeta' in ns else {}
                    anim=meta.get('animation')
                    if anim is not None: c['animated_png']+=1
                    add(textures,key,dict(jar=p.name,entry=n,sha256=hashlib.sha256(raw).hexdigest(),width=w,height=h,bit_depth=depth,png_color_type=col,metadata=meta,byte_count=len(raw)))
                    c['png']+=1
                elif mod:
                    j=json.loads(raw)
                    add(models,mod,dict(jar=p.name,entry=n,model=j))
                    c['models']+=1
                elif st:
                    j=json.loads(raw)
                    add(states,st,dict(jar=p.name,entry=n,model=j))
                    c['states']+=1
                elif at:
                    atlas.append(dict(jar=p.name,resource=at,entry=n,sources=json.loads(raw).get('sources',[])))
                    c['atlases']+=1
            except Exception as e:
                errors.append(dict(jar=p.name,entry=n,error=str(e)))
        counts[p.name]=dict(c)
# Model graph: default namespace of references is Minecraft, not file namespace.
def inherit(key,stack=()):
    if key in stack: return {},None,['cycle:'+key]
    if key not in models:
        if key in ('minecraft:builtin/generated','minecraft:builtin/entity'): return {},None,['runtime_special:'+key]
        return {},None,['missing_parent:'+key]
    j=models[key]['model']; p=j.get('parent')
    inherited,elem,issues=inherit(rid(p),stack+(key,)) if isinstance(p,str) else ({},None,[])
    inherited={**inherited,**(j.get('textures') or {})}
    return inherited,j.get('elements',elem),issues
def tex(ref,vars):
    seen=set()
    while isinstance(ref,str) and ref.startswith('#'):
        k=ref[1:]
        if k in seen: return None
        seen.add(k);ref=vars.get(k)
    return rid(ref) if isinstance(ref,str) and ref else None
links={}; surfaces=set(); items=set(); particles=set(); missing=collections.Counter(); special=collections.Counter()
for k,x in models.items():
    variables,elements,issues=inherit(k)
    face=[]; item=[]; part=tex(variables.get('particle'),variables)
    for el in elements or []:
        if not isinstance(el,dict):continue
        for f in (el.get('faces') or {}).values():
            if isinstance(f,dict) and 'texture' in f:
                t=tex(f['texture'],variables)
                if t is not None:face.append(t)
    for name,value in variables.items():
        if name.startswith('layer') and name[5:].isdigit():
            t=tex(value,variables)
            if t:item.append(t)
    face=sorted(set(face)); item=sorted(set(item))
    surfaces.update(face);items.update(item)
    if part:particles.add(part)
    for t in face+item+([part] if part else []):
        if t not in textures:missing[t]+=1
    for issue in issues:special[issue]+=1
    links[k]=dict(surface_faces=face,item_layers=item,particle=part,issues=issues)
summary=dict(source_archives=counts,unique_pngs=len(textures),unique_models=len(models),unique_blockstate_json=len(states),animated_pngs=sum('animation' in v['metadata'] for v in textures.values()),texture_face_ids=len(surfaces),texture_face_files_found=len(surfaces&textures.keys()),item_layer_ids=len(items),item_layer_files_found=len(items&textures.keys()),particle_ids=len(particles),particle_files_found=len(particles&textures.keys()),particle_only_ids=len(particles-surfaces-items),unique_overrides=len(duplicate),unresolved_texture_refs=dict(missing),model_parent_issues=dict(special),errors=errors,limitation='Static original resource archive evidence. Atlas directives, custom loaders, runtime generated/baked models, runtime shader rules, and pack priority require native verification; no rendered coverage claimed.')
Path('texture-manifest.json').write_text(json.dumps(textures,separators=(',',':'),sort_keys=True))
Path('model-texture-relations.json').write_text(json.dumps(links,separators=(',',':'),sort_keys=True))
Path('atlas-directives.json').write_text(json.dumps(atlas,separators=(',',':'),sort_keys=True))
Path('duplicate-resources.json').write_text(json.dumps(duplicate,separators=(',',':')))
Path('summary.json').write_text(json.dumps(summary,indent=2,sort_keys=True)+'\n')
print(json.dumps({k:v for k,v in summary.items() if isinstance(v,int)},indent=2))
