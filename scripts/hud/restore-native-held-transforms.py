#!/usr/bin/env python3
"""Restore source 1.21.1 non-GUI transforms to native model-space item meshes.

Only original registered item roots whose served numeric mesh has GUI-only
display state qualify. Preserve baked geometry, textures and proven GUI pose.
Never guess transforms for missing/custom-loader/override model chains.
"""
import argparse,collections,copy,hashlib,json,math,re,zipfile
from pathlib import Path
POSES=('firstperson_righthand','firstperson_lefthand','thirdperson_righthand','thirdperson_lefthand','ground','head','fixed')
DEFAULT={'rotation':[0,0,0],'translation':[0,0,0],'scale':[1,1,1]}
def path(ref):
    ns,name=ref.split(':',1) if ':'in ref else ('minecraft',ref)
    return f'assets/{ns}/models/{name}.json'
def pose(obj):
    if not isinstance(obj,dict) or set(obj)-{'rotation','translation','scale','right_rotation'}:raise ValueError('unsupported transform fields')
    if any(v!=0 for v in obj.get('right_rotation',[0,0,0])):raise ValueError('nonidentity NeoForge right_rotation')
    out={}
    for k,default in DEFAULT.items():
        v=obj.get(k,default)
        if not isinstance(v,list) or len(v)!=3 or any(not isinstance(x,(int,float)) or not math.isfinite(x) for x in v):raise ValueError('invalid native transform')
        lo,hi={'rotation':(-math.inf,math.inf),'translation':(-80,80),'scale':(-4,4)}[k]
        out[k]=[min(hi,max(lo,x)) for x in v]
    return out

def main():
    p=argparse.ArgumentParser();p.add_argument('base',type=Path);p.add_argument('out',type=Path);p.add_argument('report',type=Path);p.add_argument('sources',nargs='+',type=Path);a=p.parse_args()
    if a.base.resolve()==a.out.resolve():raise ValueError('separate output required')
    source={};ambig=set();zips=[zipfile.ZipFile(s) for s in a.sources]
    for z in zips:
        for i in z.infolist():
            if not (i.filename.startswith('assets/') and '/models/'in i.filename and i.filename.endswith('.json')):continue
            if i.filename in source:
                old=source[i.filename]
                if old.getinfo(i.filename).CRC!=i.CRC or old.getinfo(i.filename).file_size!=i.file_size:ambig.add(i.filename)
            else:source[i.filename]=z
    def transforms(ref,seen=()):
        key=path(ref)
        if key in seen:raise ValueError('cyclic source transform parents')
        if ref.removeprefix('minecraft:')=='builtin/generated':return {},[]
        if key in ambig:raise ValueError('ambiguous source model')
        if key not in source:raise ValueError('missing source model')
        raw=source[key].read(key);m=json.loads(raw)
        if 'loader'in m or m.get('overrides'):raise ValueError('dynamic/custom source model')
        old,chain=transforms(m['parent'],seen+(key,)) if 'parent'in m else ({},[])
        direct={k:pose(v)for k,v in m.get('display',{}).items()if k in POSES}
        # Native ItemTransforms.Deserializer copies a present right transform
        # to absent left on that model, BEFORE BlockModel parent fallback.
        for mode in ('firstperson','thirdperson'):
            l,r=mode+'_lefthand',mode+'_righthand'
            if l not in direct and r in direct:direct[l]=copy.deepcopy(direct[r])
        old.update(direct);return old,chain+[{'asset':key,'sha256':hashlib.sha256(raw).hexdigest()}]
    with zipfile.ZipFile(a.base) as z:
        names=set(z.namelist());changed={};plans=collections.defaultdict(list);rejected={};preserved=0
        for key in sorted(names):
            m=re.fullmatch(r'assets/c-imagine/items/([a-z0-9_.-]+)/(.+)\.json',key)
            if not m or m.group(1).startswith('_'):continue
            ns,item=m.groups();rid=f'{ns}:{item}'
            if ns=='minecraft':continue
            try:
                root=json.loads(z.read(key));data=root.get('model',{})
                if not isinstance(data,dict) or data.get('type')!='minecraft:model':raise ValueError('nonstatic target item')
                ref=data.get('model','')
                if not re.fullmatch(r'c-imagine:items/i\d+',ref):preserved+=1;continue
                modelkey=path(ref);target=json.loads(z.read(modelkey))
                if not target.get('elements') or target.get('parent')!='minecraft:block/block' or set(target.get('display',{}))-{'gui'}:
                    preserved+=1;continue
                t,chain=transforms(f'{ns}:item/{item}')
                # Explicit identity for absent modes: target parent block/block
                # otherwise contributes incorrect cube transforms.
                modes={k:copy.deepcopy(t.get(k,DEFAULT)) for k in POSES}
                plans[modelkey].append((rid,key,root,target,modes,chain))
            except (ValueError,TypeError,KeyError,json.JSONDecodeError) as ex:rejected[rid]=str(ex)
        # Detect composite, alternate, vanilla, or model-parent references
        # which are NOT part of the accepted direct item roots. Do not change
        # their shared model; clone only the accepted root's mesh instead.
        references=collections.defaultdict(set)
        for key in names:
            if not key.endswith('.json') or not ('/items/' in key or '/models/' in key):continue
            def walk(v):
                if isinstance(v,dict):
                    for k,x in v.items():
                        if k in ('model','parent') and isinstance(x,str):
                            candidate=path(x)
                            if candidate in plans:references[candidate].add(key)
                        else:walk(x)
                elif isinstance(v,list):
                    for x in v:walk(x)
            try:walk(json.loads(z.read(key)))
            except (ValueError,TypeError):continue
        accepted={}
        for modelkey,rows in plans.items():
            modes0=rows[0][4]
            foreign=bool(references[modelkey]-{r[1] for r in rows})
            for rid,key,root,target,modes,chain in rows:
                # Model aliases with different source poses must never share a
                # modified mesh. Give each conflicting pose its own model ref.
                newkey=modelkey
                if foreign or modes!=modes0:
                    tag=hashlib.sha256(json.dumps(modes,sort_keys=True).encode()).hexdigest()[:16]
                    newkey=modelkey.removesuffix('.json')+'_held_'+tag+'.json'
                    if newkey in names:raise ValueError('held alias collision')
                    root['model']['model']='c-imagine:'+newkey.split('/models/',1)[1].removesuffix('.json')
                    changed[key]=json.dumps(root,separators=(',',':')).encode()
                old=copy.deepcopy(target);target['display']={**old.get('display',{}),**modes}
                assert {k:v for k,v in old.items()if k!='display'}=={k:v for k,v in target.items()if k!='display'}
                assert old.get('display',{}).get('gui')==target['display'].get('gui')
                changed[newkey]=json.dumps(target,separators=(',',':')).encode()
                accepted[rid]={'target':newkey,'source':chain,'transforms':modes}
        with zipfile.ZipFile(a.out,'w',compression=zipfile.ZIP_DEFLATED)as out:
            for i in z.infolist():
                out.writestr(i,changed.get(i.filename,z.read(i.filename)))
            for k,v in changed.items():
                if k not in names:out.writestr(k,v)
    for z in zips:z.close()
    report={'accepted':len(accepted),'preserved_non_gui_or_native_models':preserved,'rejected':len(rejected),'changed_assets':len(changed),'items':accepted,'gaps':rejected,
            'proof':'source transforms and unchanged baked geometry/GUI only; actual held render verification required'}
    a.report.write_text(json.dumps(report,indent=2)); print({k:v for k,v in report.items()if k not in ('items','gaps')});print(collections.Counter(rejected.values()).most_common(10))
if __name__=='__main__':main()
