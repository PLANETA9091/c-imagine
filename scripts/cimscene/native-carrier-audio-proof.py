#!/usr/bin/env python3
"""Compare real isolated vanilla sink captures with actual original hit sounds.
A short-window normalized waveform correlation tolerates overlap/truncated
tails; it proves sample identity, not sample-perfect network timing."""
import argparse,hashlib,json,subprocess,wave
from pathlib import Path
import numpy as np

def corr(x,y):
    y=y-y.mean();n=len(y)
    if n>len(x):return 0.
    size=1<<(len(x)+n-2).bit_length()
    dots=np.fft.irfft(np.fft.rfft(x,size)*np.fft.rfft(y[::-1],size),size)[n-1:len(x)]
    sq=np.cumsum(np.pad(x*x,(1,0)));s=np.cumsum(np.pad(x,(1,0)))
    energy=np.maximum(0,(sq[n:]-sq[:-n])-(s[n:]-s[:-n])**2/n)
    den=np.sqrt(energy*np.dot(y,y));valid=den>1e-5
    return float(np.max(np.abs(dots[valid]/den[valid]),initial=0))

def main():
    p=argparse.ArgumentParser();p.add_argument('assets',type=Path);p.add_argument('index',type=Path);p.add_argument('captures',type=Path);p.add_argument('report',type=Path);a=p.parse_args()
    idx=json.loads(a.index.read_text())['objects']
    def asset(name):
        h=idx[name]['hash'];path=a.assets/'objects'/h[:2]/h
        if hashlib.sha1(path.read_bytes()).hexdigest()!=h:raise ValueError(f'asset hash mismatch {name}')
        return path
    sounds=json.loads(asset('minecraft/sounds.json').read_text())
    captures={}
    for name in ['custom-table','stock-sculk','explicit-sculk']:
        with wave.open(str(a.captures/(name+'.wav'))) as w:
            if (w.getframerate(),w.getnchannels(),w.getsampwidth())!=(48000,1,2):raise ValueError('capture format')
            x=np.frombuffer(w.readframes(w.getnframes()),dtype='<i2').astype(float)/32768.
        if np.max(np.abs(x))<.001:raise ValueError('capture silent')
        captures[name]=x
    results={}
    for event in ['block.sculk_vein.hit','block.wood.hit']:
        per={}
        for sample in sounds[event]['sounds']:
            name=sample if isinstance(sample,str) else sample['name']
            sound=asset('minecraft/sounds/'+name.removeprefix('minecraft:')+'.ogg')
            raw=subprocess.check_output(['ffmpeg','-hide_banner','-loglevel','error','-i',str(sound),'-f','f32le','-ac','1','-ar','24000','-'])
            y=np.frombuffer(raw,dtype='<f4').astype(float)
            # Native hit pitch .5: source 24k decode -> 48k capture x4.
            z=np.interp(np.arange(len(y)*4)/4,np.arange(len(y)),y)
            n=min(4800,len(z));wins=sorted(((np.dot(z[i:i+n],z[i:i+n]),i) for i in range(0,min(len(z)-n+1,48000),2400)),reverse=True)[:3]
            if not wins:raise ValueError('empty source sample')
            per[name]={k:round(max(corr(x,z[i:i+n]) for _,i in wins),6) for k,x in captures.items()}
        results[event]=per
    maxima={e:{k:max(v[k] for v in rows.values()) for k in captures} for e,rows in results.items()}
    a.report.write_text(json.dumps({'sample_correlations':results,'maxima':maxima},indent=2))
    print(json.dumps(maxima,indent=2))
    assert maxima['block.wood.hit']['custom-table']>.9
    assert maxima['block.sculk_vein.hit']['custom-table']<.6
    assert maxima['block.sculk_vein.hit']['stock-sculk']>.9
    assert maxima['block.sculk_vein.hit']['explicit-sculk']>.9
if __name__=='__main__':main()
