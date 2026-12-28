#!/usr/bin/env python3
"""Neutralize the second vanilla item diffuse term on source-shaded doors.

Only certified rigid poses whose original source motion leaves world-up
invariant are eligible. Original source colors, all face corners, and UVs
remain unchanged. Real dual-stack visual verification is separate.
"""
import argparse
import collections
import copy
import hashlib
import importlib.util
import json
from pathlib import Path
import zipfile
import numpy as np

HERE=Path(__file__).parent
SPEC=importlib.util.spec_from_file_location('neutral_source',HERE/'neutralize-ponder-carrier-light.py')
NEUTRAL=importlib.util.module_from_spec(SPEC);SPEC.loader.exec_module(NEUTRAL)
ENTRY='assets/c-imagine/native_door/poses.json'
UP=np.array([0.,1.,0.])


def compact(d):return json.dumps(d,separators=(',',':'),allow_nan=False).encode()


def build(base,out,report):
    with zipfile.ZipFile(base) as z:entries={i.filename:z.read(i) for i in z.infolist() if not i.is_dir()}
    baseline=dict(entries); plan=json.loads(entries[ENTRY]);models=set();max_up=0.
    for frames in plan['variants'].values():
        for frame in frames:
            for part in frame['parts']:
                matrix=np.array(part['matrix']).reshape(4,4,order='F')
                delta=float(np.linalg.norm(matrix[:3,:3]@UP-UP));max_up=max(max_up,delta)
                if delta>1e-5:raise ValueError('native pose does not preserve world-up')
                models.add(part['itemModel'].split(':',1)[1])
    faces=layers=0;worst=normal=0.
    for ref in sorted(models):
        item_key='assets/c-imagine/items/'+ref+'.json';model_key='assets/c-imagine/models/'+ref+'.json'
        item=json.loads(entries[item_key]);model=json.loads(entries[model_key]);groups=collections.OrderedDict()
        if item['model']!={'type':'minecraft:model','model':'c-imagine:'+ref}:raise ValueError('unexpected door model')
        for element in model['elements']:
            new,mat,error,nerror,original,baked=NEUTRAL.reparameterize(element,UP)
            group=tuple(np.round(mat,10).ravel());selected,children=groups.setdefault(group,(mat,[]))
            adjusted=baked@selected[:3,:3].T+selected[:3,3]
            fit=float(np.max(np.abs(adjusted-original)));worst=max(worst,error,fit);normal=max(normal,nerror)
            if fit>1e-8:raise ValueError('door geometry changed in merge')
            children.append(new);faces+=1
        nodes=[]
        for mat,children in groups.values():
            child=copy.deepcopy(model);child['elements']=children;data=compact(child);identity=hashlib.sha256(data).hexdigest()
            path='assets/c-imagine/models/native_door_neutral/'+identity+'.json'
            if path in entries and entries[path]!=data:raise ValueError('door neutral child collision')
            entries[path]=data;nodes.append({'type':'minecraft:model','model':'c-imagine:native_door_neutral/'+identity,'transformation':mat.ravel().tolist()});layers+=1
        item['model']={'type':'minecraft:composite','models':nodes};entries[item_key]=compact(item)
    changed=[k for k in baseline if entries[k]!=baseline[k]]
    if len(changed)!=len(models) or any(not k.startswith('assets/c-imagine/items/native_door/') for k in changed):raise ValueError('unscoped door material change')
    with zipfile.ZipFile(out,'w',compression=zipfile.ZIP_DEFLATED) as z:
        for path,data in sorted(entries.items()):z.writestr(path,data)
    result={'variants':len(plan['variants']),'appearance_models':len(models),'native_faces':faces,'composite_layers':layers,'max_corner_error':worst,'max_normal_error':normal,'max_native_up_error':max_up,'texture_changes':0,'target_render_measured':False}
    report.write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))

if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    for n in ('base','out','report'):p.add_argument(n,type=Path)
    a=p.parse_args();build(a.base,a.out,a.report)
