#!/usr/bin/env python3
"""Private live source->native vanilla state proof. Only authenticated current
native renderer snapshots, matched source mesh and exact static instance
contract. No continuous matrices; one RCON item state mutation per actual
source state transition. This fixture intentionally does not claim exact
clock phase synchronization between its independently staged worlds.
"""
import argparse,hashlib,importlib.util,json,pathlib,struct,time
spec=importlib.util.spec_from_file_location('rcon',pathlib.Path(__file__).parents[1]/'cimscene/rcon.py');rcon=importlib.util.module_from_spec(spec);spec.loader.exec_module(rcon)
def sha(b):return hashlib.sha256(b).hexdigest()
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('latest',type=pathlib.Path);p.add_argument('pack_manifest',type=pathlib.Path);p.add_argument('baseline_source',type=pathlib.Path);p.add_argument('properties',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);p.add_argument('--seconds',type=int,default=200);a=p.parse_args()
 assert not a.latest.exists(),'reject preexisting source replay';report=json.loads(a.pack_manifest.read_text());baseline=(a.baseline_source/'instance-blobs'/(report['sourceBytes']+'.bin')).read_bytes();assert sha(baseline)==report['sourceBytes'];assert len(baseline)==52
 props=dict(l.split('=',1) for l in a.properties.read_text().splitlines() if '=' in l and not l.startswith('#'));assert props['server-port']=='25587' and props['rcon.port']=='25597';s=rcon.connect_auth('127.0.0.1',25597,props['rcon.password'])
 def command(c):s.sendall(rcon.pkt(2,2,c));return rcon.read_pkt(s)[2]
 start=time.time();session=None;seq=-1;last=None;states=0;frames=0;gaps=0
 try:
  with a.out.open('x') as out:
   while time.time()-start<a.seconds:
    if not a.latest.exists():time.sleep(.03);continue
    snap=json.loads(a.latest.read_text());now=time.time()
    if not 0<=now-snap['wallMillis']/1000<2.5 or snap['wallMillis']/1000<start:time.sleep(.03);continue
    if session is not None and session!=snap['session']:raise RuntimeError('source session changed')
    session=snap['session'];cur=snap['frame'];
    if cur<=seq:time.sleep(.03);continue
    seq=cur;assert snap['dimension']=='minecraft:overworld';frames+=1;rows=[]
    for row in snap['rows']:
     for inst in row.get('nativeOwnedInstances',[]):
      if not inst.get('submitted') or inst.get('vertexShader')!=report['sourceShader']:continue
      if not any(m['vertices']==report['sourceMesh'] and m['indices']==report['sourceIndexHash'] for m in inst['meshes']):continue
      b=(a.latest.parent/'instance-blobs'/(inst['instanceBytes']+'.bin')).read_bytes();assert sha(b)==inst['instanceBytes'] and len(b)==52
      # Source position is represented by the native Display anchor. All
      # fields baked into atlas (rotation, light, tint, axis) must match.
      if b[:28]!=baseline[:28] or b[48:]!=baseline[48:]:raise RuntimeError('source static shader input differs; CPU fallback required')
      if 'renderOriginXYZ' not in row:raise RuntimeError('native source origin missing')
      pos=struct.unpack_from('<3f',b,28);world=tuple(p+o for p,o in zip(pos,row['renderOriginXYZ']));assert world==tuple(row['pos'])
      speed,phase=struct.unpack_from('<2f',b,40);sc=round(speed*2)+128;pc=round((phase%360)*256/360)%256
      if not (0<=sc<=255 and speed==(sc-128)*.5 and phase%360==pc*360/256 and (speed*1200)%360==0):raise RuntimeError('original speed/phase cannot be represented exactly by current target codec')
      rows.append((row,inst,speed,phase,(173<<16)|(sc<<8)|pc))
    if not rows:time.sleep(.02);continue
    assert len(rows)==1,'bounded fixture requires exactly one witnessed source instance'
    row,inst,speed,phase,col=rows[0];changed=col!=last;receipt={'session':session,'sequence':seq,'sourceWorldTick':row['time'],'sourceRendererTick':snap['sourceFrameContext']['sourceRendererTicks'],'originalStateBytes':inst['instanceBytes'],'speed':speed,'phase':phase,'targetTint':col,'sourcePos':row['pos'],'stateChanged':changed,'sourceAgeMillis':int(now*1000)-snap['wallMillis']}
    if changed:
     ans=command(f'data merge entity @e[type=item_display,tag=clock_live,limit=1] {{item:{{id:"minecraft:paper",count:1,components:{{"minecraft:item_model":"c-imagine:cim_client_exact/geometry","minecraft:custom_model_data":{{colors:[{col}]}}}}}}}}');assert 'Modified entity data' in ans or 'Nothing changed' in ans,ans
     receipt['realTargetUpdateReceipt']=ans;states+=1;last=col;print('LIVE original speed state',speed,'phase',phase,'native target update',ans,flush=True)
    out.write(json.dumps(receipt)+'\n');out.flush();time.sleep(.01)
 finally:s.close();print(f'source frames={frames}, native state changes={states}, gaps={gaps}',flush=True)
if __name__=='__main__':main()
