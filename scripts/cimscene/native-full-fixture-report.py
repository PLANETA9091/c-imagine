#!/usr/bin/env python3
"""Actual same-pose native motor housing and two connected-shaft measurements.
Independent moving phases prohibit exact whole-frame claims. No image alignment.
"""
import argparse, importlib.util,json
from pathlib import Path
import numpy as np
from PIL import Image
spec=importlib.util.spec_from_file_location('mask',Path(__file__).with_name('native-model-mask-report.py'))
m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)

def meshes(file,cell):
    result=[]
    for line in file.read_text().splitlines():
        p=line.split('\t');q=np.array([float(v) for v in p[3:23]]).reshape(4,5)
        if p[39]!='solid':raise ValueError('unsupported alpha material in motor fixture')
        result.append((tuple(cell),q[:,:3]/16+cell,q[:,3:]/16,np.ones((4,4),np.uint8)*255,'solid'))
    return result
def load(root,path,sha):
    if m.oj.ow.sha(root/path)!=sha:raise ValueError('actual native screenshot changed')
    return np.asarray(Image.open(root/path).convert('RGB')).astype(np.int16)
def purple(im):return (im[...,0]>im[...,1]+12)&(im[...,2]>im[...,1]+12)&((im[...,0]+im[...,2])>65)
def report(truth,target,raw,out):
    t=json.loads((truth/'motion-receipt.json').read_text());o=json.loads((target/'motion-receipt.json').read_text())
    if not o['full_fixture'] or not all(o[k]==t[k] for k in ('camera','yaw','pitch','shaft','axis')):raise ValueError('actual fixture pose mismatch')
    receipt=json.loads((raw/'fixture-model-receipt.json').read_text())
    housing=meshes(raw/'quads'/(receipt['housing_hash']+'.tsv'),np.array([31,-57,9]))
    shaft=meshes(raw/'quads'/(receipt['shaft_hash']+'.tsv'),np.array([32,-57,9]))
    neighbor=meshes(raw/'quads'/(receipt['shaft_hash']+'.tsv'),np.array([33,-57,9]))
    if (len(housing),len(shaft),len(neighbor))!=(70,6,6):raise ValueError('source shape mismatch')
    views=[]
    def cmp(a,b,scene,view,cell,name):
        mask,rect=m.source_mask(scene,dict(view,cell=cell));x0,y0,x1,y1=rect
        A=a[y0:y1,x0:x1];B=b[y0:y1,x0:x1]
        return dict(part=name,roi=rect,**m.metrics(abs(A-B),mask),
                    source_purple_pixels=int(np.count_nonzero(purple(A)&mask)),target_purple_pixels=int(np.count_nonzero(purple(B)&mask)))
    for a,b in zip(t['clips'],o['clips']):
        if a['condition']!=b['condition'] or a['speed_before']!=b['source_speed']:raise ValueError('native state mismatch')
        if b['before_native']['incomplete_ticks']!=0 or b['after_native']['incomplete_ticks']!=0:raise ValueError('native incomplete tick')
        fixture=b['full_fixture'];powered=a['condition']=='powered'
        if powered and (fixture['center'],fixture['neighbor'],fixture['motor'],fixture['visible_parts'])!=(16.,16.,16.,4):raise ValueError('native fixture not powered')
        if not powered and (fixture['center'],fixture['neighbor'],fixture['motor'],fixture['visible_parts'])!=(0.,0.,None,2):raise ValueError('native state not stopped')
        A=load(truth,a['condition']+'.png',a['preview_sha256']);B=load(target,b['condition']+'.png',b['preview_sha256'])
        if powered:
            rows=[cmp(A,B,housing,t,[31,-57,9],'motor-housing')]
        else:
            rows=[cmp(A,B,shaft+neighbor,t,[32,-57,9],'middle-shaft'),cmp(A,B,shaft+neighbor,t,[33,-57,9],'neighbor-shaft')]
        views.append(dict(condition=a['condition'],yaw=t['yaw'],pitch=t['pitch'],parts=rows,fixture=fixture))
    if len(t['powered_orbit'])!=4 or len(o['powered_orbit'])!=4:raise ValueError('missing orbit angles')
    for a,b in zip(t['powered_orbit'],o['powered_orbit']):
        if any(a[k]!=b[k] for k in ('yaw','pitch','camera','file')):raise ValueError('orbit pose mismatch')
        f=b['full_fixture']
        if (f['center'],f['neighbor'],f['motor'],f['visible_parts'])!=(16.,16.,16.,4):raise ValueError('actual motor orbit stopped')
        A=load(truth,a['file'],a['sha256']);B=load(target,b['file'],b['sha256'])
        views.append(dict(condition='powered-orbit',yaw=a['yaw'],pitch=a['pitch'],parts=[cmp(A,B,housing,a,[31,-57,9],'motor-housing')],fixture=f))
    visible=all(r['source_purple_pixels']>10 and r['target_purple_pixels']>10 for v in views for r in v['parts'] if r['part']=='motor-housing')
    result={'scope':'native geometry-derived raw housing masks; rest shaft masks; independent motion phase, no exact scene parity',
            'motor_visible_all_five_views':visible,'views':views}
    out.write_text(json.dumps(result,indent=2)+'\n');print(json.dumps(result))
    if not visible:raise RuntimeError('motor visual presence gate failed')
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--truth',required=True,type=Path);p.add_argument('--target',required=True,type=Path);p.add_argument('--raw',required=True,type=Path);p.add_argument('--out',required=True,type=Path);a=p.parse_args();report(a.truth,a.target,a.raw,a.out)
