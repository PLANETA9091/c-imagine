#!/usr/bin/env python3
"""Compare independently written scene IR to actual installed-source pose controls.
Source Java outputs were generated from synthetic inputs, not game scene captures.
Do not claim running mod parity; explicit unsupported/future branch tracked.
"""
import argparse,json,pathlib,math,hashlib
from scene_pose_ir import *
from compile_resource_ir import write
def sourcepose(d):return Pose(tuple(d['position']),tuple(d['rotation']),tuple(d['scale']),tuple(d['pivot']))
def maxerr(a,b):return max(abs(x-y) for x,y in zip(a,b))
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('rows',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 poses={};maxpoint=0;maxrelative=0;maxpose=0;npoint=0;nnetwork=0;future=0;stopped=0;maxmatrix=0;counts={}
 for line in a.rows.open():
  row=json.loads(line);kind=row['kind']
  if kind=='affine':
   pose=sourcepose(row['pose']);assert Pose.decoded(pose.encoded()).encoded()==pose.encoded()
   origin=tuple(int(x) for x in row['local_origin']);assert all(float(i)==x for i,x in zip(origin,row['local_origin']))
   poses[row['id']]=(pose,origin)
   # Independent transform basis columns and origin are equivalent to affine.
   axes=[rotate(pose.rotation,tuple(pose.scale[j] if j==i else 0 for j in range(3))) for i in range(3)]
   matrix=tuple(x for col in axes for x in col)+transform(pose,(0,0,0))
   maxmatrix=max(maxmatrix,maxerr(matrix,row['native_matrix_12_column_major']))
  elif kind=='point':
   pose,origin=poses[row['pose_id']];src=row['source_local'];actual=row['source_world']
   maxpoint=max(maxpoint,maxerr(transform(pose,src),actual));npoint+=1
   # Known camera near source world origin. Compare the candidate float-packed
   # camera-relative result to actual source binary64 world point, not images.
   camI=tuple(math.floor(x) for x in pose.position);camF=(.125,.25,.5)
   relative=root_camera_relative(pose,origin,camI,camF,tuple(x-o for x,o in zip(src,origin)))
   expected=tuple(x-i-f for x,i,f in zip(actual,camI,camF));maxrelative=max(maxrelative,maxerr(relative,expected))
  elif kind=='network':
   if row['fraction']>1:future+=1
   if row['stopped']:stopped+=1
   prev=sourcepose(row['previous']);curr=sourcepose(row['current']);actual=sourcepose(row['actual'])
   out,fraction=sample_bounded_network_pose(prev,curr,row['source_tick0'],row['source_tick1'],row['query_tick'],1.,row['stopped'])
   assert abs(fraction-row['fraction'])<1e-14
   # Quaternions are an orientation equivalence class; source sign retained
   # in binary64 wire, candidate sign may differ while rotation identical.
   qerr=min(maxerr(out.rotation,actual.rotation),maxerr(out.rotation,tuple(-x for x in actual.rotation)))
   maxpose=max(maxpose,maxerr(out.position,actual.position),maxerr(out.scale,actual.scale),maxerr(out.pivot,actual.pivot),qerr);nnetwork+=1
  else:raise AssertionError(kind)
 assert len(poses)==96 and npoint==2304 and nnetwork==19
 assert maxpoint<1e-6 and maxmatrix<1e-6 and maxpose<1e-8 and maxrelative<1e-3
 receipt={'scope':'Independent generic scene math against actual installed source methods on explicitly synthetic input poses; no in-game Sable runtime, shader execution, lighting or transport claim.',
 'source_control_sha256':hashlib.sha256(a.rows.read_bytes()).hexdigest(),'source_pose_controls':len(poses),'source_points':npoint,
 'source_network_samples_admitted':nnetwork,'source_future_samples_admitted_under_explicit_one_tick_horizon':future,'source_stopped_samples_admitted_at_current_pose':stopped,
 'double_matrix_max_abs':maxmatrix,'double_point_max_abs':maxpoint,'candidate_floatpacked_camera_relative_max_abs':maxrelative,'source_network_nlerp_max_abs':maxpose}
 a.out.mkdir(parents=True,exist_ok=False);write(a.out/'native-scene-comparison.json',receipt);print(json.dumps(receipt,indent=2))
if __name__=='__main__':main()
