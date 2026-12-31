#!/usr/bin/env python3
"""Actual installed-source f32 quaternion wire controls, explicit operation semantics."""
import pathlib,argparse,json,struct,hashlib
from scene_pose_ir import *
from compile_resource_ir import write
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('rows',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 n=0;pointErr=0;matrixErr=0;maxnorm=0
 for line in a.rows.open():
  row=json.loads(line);v=row['decoded']
  pose=Pose(tuple(v['position']),tuple(v['rotation']),tuple(v['scale']),tuple(v['pivot']),SOURCE_F32_WIDENED)
  assert pose.scale==(1,1,1) and Pose.decoded(pose.encoded(),SOURCE_F32_WIDENED)==pose
  data=bytes.fromhex(row['bytes']);assert len(data)==64
  orig=struct.unpack('>3d4f3d',data);assert tuple(orig[:3])==pose.position and tuple(orig[3:7])==pose.rotation and tuple(orig[7:])==pose.pivot
  node=Node(n,ROOT,1,0,1,NLERP,(0,0,0),pose,pose);assert Node.decode(node.encode())==node
  # Operations intentionally distinct: logical point transform compensates
  # quaternion norm, renderer baked matrix retains raw norm magnitude.
  got=transform(pose,row['local'],NORMALIZED_POINT);pointErr=max(pointErr,max(abs(x-y) for x,y in zip(got,row['world_source'])))
  q=normalize(pose.rotation);norm=sum(x*x for x in pose.rotation);basis=[]
  for j in range(3):basis.extend(x*norm for x in rotate(q,tuple(1.0 if i==j else 0. for i in range(3))))
  matrixErr=max(matrixErr,max(abs(x-y) for x,y in zip(basis,row['native_baked_basis_f64'])));maxnorm=max(maxnorm,abs(norm-1))
  n+=1
 assert n==256 and pointErr<1e-10 and matrixErr<1e-12
 rec={'scope':'Actual installed source native wire codec control rows from synthetic poses; source-exact binary64 widened f32 values, explicit distinct logical point/baked basis. No actual renderer GPU execution.',
 'source_control_sha256':hashlib.sha256(a.rows.read_bytes()).hexdigest(),'source_wire_rows':n,'exact_source_wire_bytes':n*64,'exact_root_node_wire_rows':n,
 'max_norm_squared_drift':maxnorm,'logical_normalized_point_max_error':pointErr,'raw_baked_basis_max_error':matrixErr,'raw_renderer_f32_activation':'UNBOUND'}
 a.out.mkdir(parents=True,exist_ok=False);write(a.out/'native-scene-wire-comparison.json',rec);print(json.dumps(rec,indent=2))
if __name__=='__main__':main()
