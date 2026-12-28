#!/usr/bin/env python3
"""Measure actual dual-stack crack class agreement on a fixed matched cube
ROI and actual isolated target sound. Nonmatching hand/particle pixels remain
unclassified rather than being silently counted as visual parity."""
import argparse,json,math,re,wave
from pathlib import Path
import numpy as np
from PIL import Image

def report(source,target,guard):
    hits=[json.loads(line) for line in (source/'hits.jsonl').read_text().splitlines()]
    particles=[r for r in hits if r['type']=='particle']
    starts=[r for r in hits if r['type']=='begin'];ends=[r for r in hits if r['type']=='end']
    assert len(particles)==len(starts)==len(ends) and all(r['count']==1 for r in ends)
    assert all(r['face']=='north' and r['boxes']==[[0.,0.,0.,1.,1.,1.]] for r in starts)
    assert all(8.099999<=r['x']<=8.900001 and -58.900001<=r['y']<=-58.099999 and abs(r['z']-8.9)<1e-6 for r in particles)
    assert all(.029999<=r['quadSize']<=.060001 and r['gravity']==1 and abs(r['friction']-.98)<1e-6 for r in particles)
    speeds=[math.sqrt(r['xd']**2+(r['yd']-.1)**2+r['zd']**2) for r in particles]
    assert all(.011999<=s<=.036001 for s in speeds)
    stages=[json.loads(l)['stage'] for l in (source/'stages.jsonl').read_text().splitlines()]
    assert stages==list(range(10))+[-1]
    roi=(760,370,1045,650)
    def image(p):return np.asarray(Image.open(p).convert('RGB').crop(roi),dtype=float)
    s0=image(source/'before.png');t0=image(target/'hold-baseline.png')
    def classify(base,current):
        predicted=np.stack([base,np.rint(base*122/255),np.clip(np.rint(base*310/255),0,255)])
        err=np.max(np.abs(predicted-current),axis=-1)
        return err.argmin(0),err.min(0)<=5
    comparisons={}
    for s,stage in [('hold-1.png',1),('hold-2.png',3)]:
        sc,sv=classify(s0,image(source/s));tc,tv=classify(t0,image(target/s))
        valid=sv&tv
        record={'joint_classifiable_fraction':float(valid.mean()),'joint_class_agreement':float((sc[valid]==tc[valid]).mean())}
        for k,name in [(1,'dark'),(2,'bright')]:
            inter=valid&(sc==k)&(tc==k);union=valid&((sc==k)|(tc==k))
            record[name+'_intersect_over_union']=float(inter.sum()/max(1,union.sum()))
        comparisons[str(stage)]=record
    with wave.open(str(target/'private-mining-audio.wav')) as w:
        x=np.frombuffer(w.readframes(w.getnframes()),dtype='<i2').astype(float)/32768.; rate=w.getframerate()
    peak=float(np.max(np.abs(x)));assert peak>.01
    spans=[x[i*rate:(i+1)*rate] for i in range(len(x)//rate)]
    rms=[float(np.sqrt(np.mean(a*a))) for a in spans]
    assert rms[0]<.0001 and max(rms[-4:])<.0001 and min(rms[2:20])>.001
    g=(guard/'embedded-server.log').read_text(errors='replace')
    for literal in ('FIRST_BROKEN','SECOND_STILL_INTACT','SECOND_FRESH_COMPLETE','STOCK_STONE_COMPLETE'):
        assert '[Rcon] '+literal in g, literal
    assert len(re.findall(r'COMPLETE create:brass_block ticks=19 progress=',g))==2
    assert re.search(r'START create:brass_block.*cooldownTicks=[1-5]',g)
    assert 'ABORT create:brass_block ticks=0 progress=0.0' in g
    assert set(map(int,re.findall(r'\[cim-crack\] stage=(\d+)',g)))==set(range(10))
    return {'native_source_stages':stages,'native_source_hit_instances':len(particles),
       'native_hit_halfsize_range':[min(r['quadSize'] for r in particles),max(r['quadSize'] for r in particles)],
       'source_recipe_origin_velocity_validated':True,
       'target_stock_item_hit_size_and_random_velocity_exact':False,
       'static_baseline_rgb_mae':float(np.abs(s0-t0).mean()),'matched_face_roi':roi,'actual_crack_class_comparison':comparisons,
       'released_target_within_2_rgb_fraction':float(np.mean(np.max(np.abs(t0-image(target/'released.png')),axis=-1)<=2)),
       'isolated_target_audio_peak':peak,'isolated_target_audio_one_second_rms':rms,
       'all_ten_actual_target_stage_packets':True,'actual_rapid_next_block_kept_then_fresh_completion':True,'original_vanilla_stone_control':True,'full_state_or_pixel_parity':False}

if __name__=='__main__':
    a=argparse.ArgumentParser(description=__doc__)
    for n in ('source','target','guard'):a.add_argument(n,type=Path)
    p=a.parse_args();print(json.dumps(report(p.source,p.target,p.guard),indent=2))
