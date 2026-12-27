#!/usr/bin/env python3
"""Real source motor start with and without Create goggles, on private Xvfb."""
import argparse, importlib.util, json, os, re, subprocess, time
from pathlib import Path
spec=importlib.util.spec_from_file_location('shaft',Path(__file__).with_name('native-shaft-motion-capture.py'))
s=importlib.util.module_from_spec(spec);spec.loader.exec_module(s)
def run(transport,out):
    if os.environ.get('DISPLAY')!=':77':raise ValueError('private display required')
    _,host,port,pw=transport.split(':',3)
    if host not in ('127.0.0.1','localhost') or int(port)!=25595:raise ValueError('isolated source required')
    send=lambda cmd:s.ow.rcon_cmd(host,int(port),pw,cmd)
    out.mkdir(parents=True,exist_ok=False)
    owns=[]; records=[]
    def place(p,state):
        if 'Changed the block' not in send(f'setblock {s.pos(p)} {state}'):raise RuntimeError('fixture placement failed')
        owns.append(p)
    def speed():
        v=re.findall(r'(-?\d+(?:\.\d+)?)f\b',send(f'data get block {s.pos(s.SHAFT)} Speed'))
        if not v:raise RuntimeError('actual native speed absent')
        return float(v[-1])
    try:
        # Keep identical previous orbit camera.
        eye=s.ow.camera_position(s.CENTER,s.YAW,s.PITCH,s.RADIUS)
        tp,eye=s.ow.teleport_pose(eye,s.YAW,s.PITCH)
        send('gamemode spectator cimviewer')
        if 'Teleported' not in send('tp cimviewer %.2f %.2f %.2f %.1f %.1f'%tp):raise RuntimeError('camera refused')
        for p in (s.MOTOR,s.SHAFT,s.NEIGHBOR):
            if 'Test passed' not in send(f'execute if block {s.pos(p)} minecraft:air'):raise RuntimeError('occupied fixture')
        for p in (s.SHAFT,s.NEIGHBOR):place(p,'create:shaft[axis=x,waterlogged=false]')
        time.sleep(4)
        for label,head in (('without-goggles','minecraft:air'),('with-goggles','create:goggles')):
            answer=send(f'item replace entity cimviewer armor.head with {head}')
            worn=send('data get entity cimviewer Inventory')
            if head=='create:goggles' and 'create:goggles' not in worn:raise RuntimeError('goggles not actually equipped')
            if head=='minecraft:air' and 'create:goggles' in worn:raise RuntimeError('goggles still equipped')
            time.sleep(2)
            if speed()!=0:raise RuntimeError('native shaft must start stopped')
            path=out/(label+'.mkv')
            recorder=subprocess.Popen(['ffmpeg','-v','error','-nostdin','-f','x11grab','-video_size','1280x720',
                '-framerate','30','-i',':77','-t','5','-an','-threads','2','-c:v','ffv1',str(path)])
            try:
                time.sleep(1.0)
                if recorder.poll() is not None:raise RuntimeError('recorder exited before native event')
                event_start=time.monotonic_ns()
                place(s.MOTOR,'create:creative_motor[facing=east]')
                event_end=time.monotonic_ns()
                if recorder.wait(timeout=15)!=0:raise RuntimeError('capture failed')
                if speed()!=16:raise RuntimeError('real motor did not drive shaft')
            finally:
                if recorder.poll() is None:recorder.terminate();recorder.wait()
            records.append(dict(condition=label,head=head,head_receipt=worn,command_receipt=answer,
                monotonic_start_ns=event_start,monotonic_end_ns=event_end,file=path.name,sha256=s.ow.sha(path)))
            send(f'setblock {s.pos(s.MOTOR)} minecraft:air');owns.remove(s.MOTOR)
            time.sleep(3)
            if speed()!=0:raise RuntimeError('native shaft did not stop')
        (out/'event-receipt.json').write_text(json.dumps(dict(schema='native-create-rotation-event-v1',camera=eye,
            yaw=s.YAW,pitch=s.PITCH,clips=records),indent=2)+'\n')
        print('NATIVE_ROTATION_EVENT_CAPTURE_COMPLETE',len(records))
    finally:
        send('item replace entity cimviewer armor.head with minecraft:air')
        for p in reversed(owns):send(f'setblock {s.pos(p)} minecraft:air')
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--transport',required=True);p.add_argument('--out',type=Path,required=True)
    a=p.parse_args();run(a.transport,a.out)
