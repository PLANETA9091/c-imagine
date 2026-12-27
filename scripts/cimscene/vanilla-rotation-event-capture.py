#!/usr/bin/env python3
"""Actual embedded event driving vanilla display pilot; goggles test marker only."""
import argparse, importlib.util,json,os,subprocess,time
from pathlib import Path
spec=importlib.util.spec_from_file_location('layer',Path(__file__).with_name('native-layer-shaft-motion-capture.py'))
s=importlib.util.module_from_spec(spec);spec.loader.exec_module(s)
def run(transport,source,out):
    if os.environ.get('DISPLAY')!=':77':raise ValueError('private display required')
    _,host,port,pw=transport.split(':',3)
    if host not in ('127.0.0.1','localhost') or int(port)!=25597:raise ValueError('isolated embedded target required')
    send=lambda cmd:s.ow.rcon_cmd(host,int(port),pw,cmd)
    cmd='cim-gallery:cim gallerykinetic-layer '
    truth=json.loads(source.read_text())
    for c in truth['clips']:
        if s.ow.sha(source.parent/c['file'])!=c['sha256']:raise ValueError('actual native source clip hash mismatch')
    out.mkdir(parents=True,exist_ok=False)
    clips=[]
    try:
        send('gamemode spectator cimviewer')
        tp,_=s.ow.teleport_pose(truth['camera'],truth['yaw'],truth['pitch'])
        if 'Teleported' not in send('tp cimviewer %.2f %.2f %.2f %.1f %.1f'%tp):raise RuntimeError('camera refused')
        time.sleep(4)
        spawn=send(cmd+' spawn')
        model,modelcmd=s.v.spawned_model(spawn,'create:shaft[axis=x,waterlogged=false]#qf3e51eb8e85d2c31')
        for label,head in (('without-goggles','minecraft:air'),('with-goggles','minecraft:paper[minecraft:item_model="c-imagine:rotation_goggles_marker"]')):
            eq=send(f'item replace entity cimviewer armor.head with {head}')
            # The target's newer command result does not reliably print a predicate
            # receipt. Actual Java event consumer independently checks equipped meta.
            worn=send('data get entity cimviewer Inventory')+"\n"+send('data get entity cimviewer equipment')
            if label=='with-goggles' and 'Replaced 1 slot' not in eq:raise RuntimeError('equipment command refused: '+eq)
            time.sleep(2)
            before=s.status(send(cmd+'status'))
            if before['rpm']!=0 or before['incomplete_ticks']!=0:raise RuntimeError('native source not stopped/clean')
            path=out/(label+'.mkv')
            recorder=subprocess.Popen(['ffmpeg','-v','error','-nostdin','-f','x11grab','-video_size','1280x720',
                '-framerate','30','-i',':77','-t','5','-an','-threads','2','-c:v','ffv1',str(path)])
            try:
                time.sleep(1)
                if recorder.poll() is not None:raise RuntimeError('recorder exited before native event')
                event_start=time.monotonic_ns();event=send(cmd+'motor-on');event_end=time.monotonic_ns()
                if recorder.wait(timeout=15)!=0:raise RuntimeError('capture failed')
                after=s.status(send(cmd+'status'))
                if after['rpm']!=16 or after['incomplete_ticks']!=0:raise RuntimeError('native powered shaft/tick failed')
            finally:
                if recorder.poll() is None:recorder.terminate();recorder.wait()
            clips.append(dict(condition=label,head=head,head_receipt=worn,before_native=before,after_native=after,
                event_receipt=event,monotonic_start_ns=event_start,monotonic_end_ns=event_end,file=path.name,sha256=s.ow.sha(path)))
            send(cmd+'motor-off');time.sleep(3)
            if s.status(send(cmd+'status'))['rpm']!=0:raise RuntimeError('native shaft did not stop')
        (out/'event-receipt.json').write_text(json.dumps(dict(schema='vanilla-create-rotation-event-v1',camera=truth['camera'],
            yaw=truth['yaw'],pitch=truth['pitch'],model=model,cmd=modelcmd,clips=clips),indent=2)+'\n')
        print('VANILLA_ROTATION_EVENT_CAPTURE_COMPLETE',len(clips))
    finally:
        send('item replace entity cimviewer armor.head with minecraft:air')
        send(cmd+'stop')
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--transport',required=True);p.add_argument('--source',type=Path,required=True);p.add_argument('--out',type=Path,required=True)
    a=p.parse_args();run(a.transport,a.source,a.out)
