#!/usr/bin/env python3
"""CIM Render IR front end: original resource-dependency inventory only.

This pass turns the existing native-resource census into a content-addressed
dependency graph and a versioned append-only slot lock. It does NOT implement
a renderer, infer source geometry, treat resource completeness as draw parity,
or compile arbitrary Java code. All model programs remain pending proven
native draw/event lowering. No source/world files are mutated.
"""
import argparse,collections,hashlib,json,pathlib
SCHEMA='cim.render-ir.resources.v1'
def canon(o):return json.dumps(o,sort_keys=True,separators=(',',':'),ensure_ascii=False).encode()
def digest(o):return hashlib.sha256(canon(o)).hexdigest()
def load(p):return json.loads(p.read_bytes())
def file_sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def write(p,x):p.write_text(json.dumps(x,sort_keys=True,separators=(',',':'),ensure_ascii=False)+'\n')
def slot_lock(ids,previous):
    old=dict(previous or {})
    assert all(type(v) is int and v>=0 for v in old.values())
    assert len(set(old.values()))==len(old)
    assert set(old.values())==set(range(len(old))), 'noncontiguous previous slot lock'
    out=dict(old)
    for k in sorted(set(ids)-set(old)):out[k]=len(out)
    # Historical slot IDs remain reserved even if assets are not present in the new generation.
    assert all(out[k]==v for k,v in old.items())
    return out
def texture_descriptor(rid,row):
    relevant={k:row[k] for k in ('sha256','width','height','bit_depth','png_color_type','metadata')}
    assert len(relevant['sha256'])==64 and relevant['width']>0 and relevant['height']>0
    return {'resource':rid,'content':digest(relevant),'source':relevant,'animated':bool(row.get('metadata',{}).get('animation'))}
def resource_descriptor(rid,row,tex):
    roles={k:sorted(set(row.get(k,[]))) for k in ('surface_faces','item_layers')}
    roles['particle']=[row['particle']] if row.get('particle') else []
    issues=sorted(set(row.get('issues',[]))); deps=sorted(set(v for l in roles.values() for v in l))
    missing=[v for v in deps if v not in tex]
    linked={v:tex[v]['content'] for v in deps if v in tex}
    if missing or any(x.startswith('missing_parent:') for x in issues):gate='unresolved_dependency'
    elif any(x.startswith('runtime_special:') for x in issues):gate='runtime_special_lowering_required'
    elif issues:gate='unresolved_source_issue'
    elif not deps:gate='runtime_capture_required'
    else:gate='resource_dependency_resolved'
    # Resource completeness is not an executable visual program. In
    # particular static-looking blocks may still have contextual ModelData.
    desc={'resource':rid,'roles':roles,'texture_content':linked,'unresolved_textures':missing,'issues':issues,'resource_gate':gate,'time_dependent_texture':any(tex[v]['animated'] for v in linked),'program_gate':'pending_native_render_lowering','visual_parity':'unverified'}
    desc['input_digest']=digest(desc)
    return desc
def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);p.add_argument('--previous-lock',type=pathlib.Path);a=p.parse_args()
    assert a.out.resolve()!=a.source.resolve()
    model_path=a.source/'model-texture-relations.json';tex_path=a.source/'texture-manifest.json'
    atlas=a.source/'atlas-directives.json';models=load(model_path);textures=load(tex_path);atlas_entries=load(atlas)
    assert isinstance(models,dict) and isinstance(textures,dict) and isinstance(atlas_entries,list)
    prev=load(a.previous_lock) if a.previous_lock else {};assert not prev or prev['schema']==SCHEMA
    tex={k:texture_descriptor(k,v) for k,v in sorted(textures.items())}
    md={k:resource_descriptor(k,v,tex) for k,v in sorted(models.items())}
    # Immutable input digest binds resource receipt and atlas directive
    # contents; runtime atlas application still needs genuine resolver receipts.
    lock={'schema':SCHEMA,'textures':slot_lock({v['content'] for v in tex.values()},prev.get('textures')),'models':slot_lock(md,prev.get('models'))}
    source_receipt={'models':file_sha(model_path),'textures':file_sha(tex_path),'atlas_directives':file_sha(atlas)}
    generation=digest({'schema':SCHEMA,'source_receipt':source_receipt,'lock':lock})
    manifest={'schema':SCHEMA,'generation':generation,'source_receipt':source_receipt,'textures':tex,'models':md,'atlas_directives':atlas_entries}
    g=collections.Counter(v['resource_gate'] for v in md.values())
    summary={'schema':SCHEMA,'generation':generation,'models':len(md),'texture_resources':len(tex),'immutable_texture_payloads':len({v['content']for v in tex.values()}),'animated_textures':sum(v['animated'] for v in tex.values()),'atlas_directives':len(atlas_entries),'model_resource_gates':dict(g),'native_visual_programs_proven_by_this_pass':0,'unresolved_source_assets':sum(bool(v['unresolved_textures'] or v['issues']) for v in md.values()),'meaning':'Dependency graph and stable IDs only; every runtime draw requires native lowering and actual stock visual proof.'}
    a.out.mkdir(parents=True,exist_ok=False);write(a.out/'resource-ir.json',manifest);write(a.out/'slot-lock.json',lock);write(a.out/'summary.json',summary);print(json.dumps(summary,indent=2))
if __name__=='__main__':main()
