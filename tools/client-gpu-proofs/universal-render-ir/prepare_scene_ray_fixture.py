#!/usr/bin/env python3
"""Move captured source-ray controls through actual installed-source pose outputs.
Synthetic placement/rays only, not Sable gameplay scene or rendered image.
"""
import argparse,pathlib,json,array,math,hashlib,struct
from scene_pose_ir import Pose,rotate,transform
from compile_resource_ir import write
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('rays',type=pathlib.Path);p.add_argument('pose_rows',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 src=array.array('f');src.frombytes((a.rays/'rays.f32').read_bytes());expected=(a.rays/'expected.f32').read_bytes();assert len(src)%8==0 and len(expected)*2==len(src)*4
 rows=[]
 for line in a.pose_rows.open():
  row=json.loads(line)
  if row['kind']=='affine':
   q=row['pose'];p=Pose(tuple(q['position']),tuple(q['rotation']),tuple(q['scale']),tuple(q['pivot']))
   rows.append((p,tuple(row['local_origin'])))
 assert len(rows)==96
 data=array.array('f')
 for i in range(len(src)//8):
  p,local=rows[i%len(rows)];o=tuple(src[8*i:8*i+3]);d=tuple(src[8*i+4:8*i+7]);model=src[8*i+3]
  camI=tuple(math.floor(x) for x in p.position);camF=(.125,.25,.5)
  translation=tuple(x-z-f for x,z,f in zip(p.position,camI,camF));pivot=tuple(x-z for x,z in zip(p.pivot,local))
  world=transform(p,tuple(x+z for x,z in zip(o,local)));worldRel=tuple(x-z-f for x,z,f in zip(world,camI,camF))
  worldDir=rotate(p.rotation,tuple(x*s for x,s in zip(d,p.scale)))
  data.extend((*worldRel,model,*worldDir,0.,*translation,0.,*p.rotation,*p.scale,0.,*pivot,0.))
 assert len(data)==len(src)//8*24
 a.out.mkdir(parents=True,exist_ok=False);(a.out/'rays.f32').write_bytes(data.tobytes());(a.out/'expected.f32').write_bytes(expected);(a.out/'ray-count.txt').write_text(str(len(src)//8)+'\n')
 write(a.out/'scene-ray-input-receipt.json',{'scope':'Actual source pose-method controls and captured original quad ray fixture transformed into synthetic moving local frames; no Sable gameplay scene.',
  'source_pose_rows_sha':hashlib.sha256(a.pose_rows.read_bytes()).hexdigest(),'source_rays_sha':hashlib.sha256((a.rays/'rays.f32').read_bytes()).hexdigest(),'poses':len(rows),'rays':len(src)//8,'float_texels_per_ray':6})
if __name__=='__main__':main()
