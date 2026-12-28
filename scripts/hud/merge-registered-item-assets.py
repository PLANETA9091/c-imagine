#!/usr/bin/env python3
"""Merge only traceable original item assets into a working native HUD pack.
This is asset-closure verification, not a visual or gameplay parity claim."""
import argparse,collections,json,re,zipfile
from pathlib import Path
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('seed',type=Path);p.add_argument('base',type=Path);p.add_argument('vanilla',type=Path);p.add_argument('out',type=Path);p.add_argument('report',type=Path);p.add_argument('namespaces',nargs='+')
a=p.parse_args()
with zipfile.ZipFile(a.seed) as seed,zipfile.ZipFile(a.base) as base,zipfile.ZipFile(a.vanilla) as vanilla:
    S=set(seed.namelist());B=set(base.namelist());V=set(vanilla.namelist())
    roots=sorted(k for k in S if k.endswith('.json') and any(k.startswith(f'assets/c-imagine/items/{ns}/') for ns in a.namespaces))
    accepted=[]; rejected={};added=set();cache={};conflicts=set()
    def asset(ref,kind):
        if ref.startswith('#'):return None
        ns,path=ref.split(':',1) if ':' in ref else ('minecraft',ref)
        if 'missing' in path.lower() or 'placeholder' in path.lower():raise ValueError('explicit placeholder '+ref)
        return f'assets/{ns}/{kind}/{path}'+('.png' if kind=='textures' else '.json')
    def closure(k,seen):
        if k in seen:return set()
        seen.add(k)
        if k in B and k in S and (seed.getinfo(k).CRC!=base.getinfo(k).CRC or seed.getinfo(k).file_size!=base.getinfo(k).file_size):
            raise ValueError('conflict with verified preview '+k)
        if k in V and k not in S and k not in B:return set()
        if k not in S and k not in B:raise ValueError('missing resource '+k)
        z=seed if k in S else base
        out={k} if k in S and k not in B else set()
        if not k.endswith('.json'):return out
        obj=json.loads(z.read(k))
        refs=[]
        def walk(v):
            if isinstance(v,dict):
                for key,val in v.items():
                    if key in ('model','parent') and isinstance(val,str):refs.append(asset(val,'models'))
                    elif key=='textures' and isinstance(val,dict):
                        for t in val.values():
                            if isinstance(t,str):refs.append(asset(t,'textures'))
                    else:walk(val)
            elif isinstance(v,list):
                for x in v:walk(x)
        walk(obj)
        # Builtin models are supplied by the actual vanilla item renderer.
        for ref in refs:
            if ref and not ref.startswith('assets/minecraft/models/builtin/'):
                out|=closure(ref,seen)
        if '/items/' in k and isinstance(obj.get('model'),dict) and obj['model'].get('type') in ('minecraft:empty','empty'):
            raise ValueError('empty item model')
        return out
    for root in roots:
        if root in B:continue # preserve validated fixture aliases
        try:
            deps=closure(root,set());added|=deps;accepted.append(root)
        except (ValueError,KeyError,json.JSONDecodeError) as e:rejected[root]=str(e)
    with zipfile.ZipFile(a.out,'w',zipfile.ZIP_DEFLATED)as out:
        for i in base.infolist():out.writestr(i,base.read(i.filename))
        for k in sorted(added):out.writestr(k,seed.read(k))
    summary={'roots':len(roots),'acceptedAdditional':len(accepted),'preservedPreviewRoots':sum(k in B for k in roots),'rejected':len(rejected),'additionalFiles':len(added),'accepted':accepted,'rejectionReasons':rejected,'proof':'asset dependency closure only; runtime live registry gate still required'}
    a.report.write_text(json.dumps(summary,indent=2));print({k:v for k,v in summary.items() if not isinstance(v,(list,dict))})
