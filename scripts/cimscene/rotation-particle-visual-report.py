#!/usr/bin/env python3
"""Actual native dual-stack event liveness in a physical ROI, not exact frame parity."""
import argparse, hashlib,json,re,subprocess
from pathlib import Path
import numpy as np
from PIL import Image

def sha(path):
    h=hashlib.sha256()
    with path.open('rb') as f:
        for chunk in iter(lambda:f.read(1024*1024),b''):h.update(chunk)
    return h.hexdigest()
def measure(folder):
    receipt=json.loads((folder/'event-receipt.json').read_text())
    out={}
    control=None
    for c in receipt['clips']:
        path=folder/c['file']
        if sha(path)!=c['sha256']:raise ValueError('native clip identity mismatch')
        raw=subprocess.check_output(['ffmpeg','-v','error','-i',str(path),'-vf','crop=500:340:380:180','-pix_fmt','rgb24','-f','rawvideo','-'])
        a=np.frombuffer(raw,np.uint8).reshape((-1,340,500,3)); f=a.astype(np.int16)
        m=(f[:,:,:,1]>f[:,:,:,0]+30)&(f[:,:,:,1]>f[:,:,:,2]+30)&(f[:,:,:,1]>100)
        k=m.sum(axis=(1,2))
        if len(k)<100:raise ValueError('incomplete native recording')
        if c['condition']=='without-goggles':control=float(np.max(k))
        if control is None:raise ValueError('negative control must precede positive capture')
        baseline=control
        peak=int(k.argmax());above=np.where(k>baseline+30)[0]
        Image.fromarray(a[peak]).save(folder/(c['condition']+'-peak.png'))
        out[c['condition']]=dict(frames=len(k),peak_green_pixels=int(k[peak]),negative_control_max_green_pixels=baseline,
            max_excess=float(k[peak]-baseline),peak_frame=peak,above_baseline_frames=len(above),
            first_excess_frame=int(above[0]) if len(above) else None,last_excess_frame=int(above[-1]) if len(above) else None)
    if set(out)!= {'without-goggles','with-goggles'}:raise ValueError('missing negative/positive control')
    return out,receipt
def run(truth,target,log,out):
    t,tr=measure(truth);v,vr=measure(target)
    if (tr['camera'],tr['yaw'],tr['pitch'])!=(vr['camera'],vr['yaw'],vr['pitch']):raise ValueError('camera mismatch')
    text=log.read_text(errors='replace');events=re.findall(r'native-rotation-visual event count=(\d+) eligible=(true|false) clock=(\d+)',text)
    if [x[:2] for x in events[-2:]]!=[('20','false'),('20','true')]:raise ValueError('native packet/goggles consumer evidence absent')
    if 'native-rotation-visual spawned=20 active=20' not in text:raise ValueError('no target display spawn')
    expiry=[int(x) for x in re.findall(r'native-rotation-visual expired=(\d+) active=\d+',text)]
    if sum(expiry)!=20 or 'native-rotation-visual expired=' not in text or not re.search(r'native-rotation-visual expired=\d+ active=0',text):
        raise ValueError('native target particle expiry not observed')
    for c in vr['clips']:
        if c['before_native']['incomplete_ticks']!=0 or c['after_native']['incomplete_ticks']!=0:raise ValueError('native ticker error')
    passed=all(x['with-goggles']['max_excess']>30 for x in (t,v))
    result=dict(scope='native visual liveness plus negative goggles control; not pixel/phase parity; target motor model absent; wall-clock launch offsets are not synchronized',
        roi=[380,180,500,340],truth=t,target=v,actual_events=events[-2:],target_expired=sum(expiry),visual_liveness=passed)
    out.write_text(json.dumps(result,indent=2)+'\n');print(json.dumps(result))
    if not passed:raise RuntimeError('visual liveness gate failed; do not claim client render')
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--truth',required=True,type=Path);p.add_argument('--target',required=True,type=Path);p.add_argument('--log',required=True,type=Path);p.add_argument('--out',required=True,type=Path);a=p.parse_args();run(a.truth,a.target,a.log,a.out)
