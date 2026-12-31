#!/usr/bin/env python3
"""Prepare private original source raw item-clock and vertex GPU diagnostic.
Actual original final native vertices are independent expected outputs only.
"""
import argparse,pathlib,json,struct,hashlib
import numpy as np
F=np.float32
f=lambda b:struct.unpack('<f',struct.pack('<I',int(b)&0xffffffff))[0]
sha=lambda x:hashlib.sha256(x).hexdigest()
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=pathlib.Path);p.add_argument('ir',type=pathlib.Path);p.add_argument('resource',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 s=json.loads((a.source/'actual-source-item-frames.json').read_text());rr=json.loads((a.ir/'item-raw-entities.json').read_text());programs=json.loads((a.ir/'item-programs.json').read_text());offsets=json.loads((a.ir/'item-static-copy-offsets.json').read_text());res=json.loads((a.resource/'proof.json').read_text());queries=[];expected=[];modes=[]
 for r,src in zip(rr,s):
  p=programs[r['sourceProgram']];scale=f(p['sourceGroundScaleF32Bits'][1]);raw=[float(r['sourceClientAge']),f(r['sourcePartialTickBits']),f(r['sourceClientBobOffsBits']),scale];flag=float(r['sourceShouldBob']);old=r['sourcePreviousPosition'];new=r['sourceCurrentPosition'];
  # Mode0 original source bob/spin/Y, position independently read back.
  queries.append([raw,[*old,flag],[*new,0],[0,0,0,0],[0,0,0,0]]);expected.append([f(src['actualNativeFinalYBits']),f(src['actualNativeSpinBits']),src['actualNativeInterpolatedPos'][0],src['actualNativeInterpolatedPos'][2]]);modes.append(0)
  # Mode1 all actual source rendered native vertices. Source geometry and copy
  # offsets decoded independently. No final pose, matrix or position input.
  local=[list(map(f,q[1:4]))for q in p['sourceOriginalVertexAttributes']];ofs=[list(map(f,x))for x in offsets[r['staticCopyOffsetKey']]];m=src['actualNativeFullLocalMesh'][0];b=(a.source/m['meshFile']).read_bytes();assert sha(b)==m['sha256'] and len(b)==m['vertexCount']*36;target=np.frombuffer(b,dtype='<u4').reshape(-1,9)[:,:3].copy().view('<f4');assert len(target)==len(local)*len(ofs)
  for i,oo in enumerate(ofs):
   for j,v in enumerate(local):
    queries.append([raw,[0,0,0,flag],[0,0,0,1],[*v,0],[*oo,0]]);expected.append([*map(float,target[i*len(local)+j]),1]);modes.append(1)
 q=np.array(queries,dtype='<f4');exp=np.array(expected,dtype='<f4');w=128;h=(len(q)+w-1)//w;pad=np.zeros((h*w,5,4),dtype='<f4');pad[:len(q)]=q;(a.out/'queries.f32').write_bytes(pad.tobytes());(a.out/'expected.f32').write_bytes(exp.tobytes());(a.out/'modes.json').write_text(json.dumps(modes));(a.out/'count.txt').write_text(str(len(q)));(a.out/'quarter-lut-r32ui.bin').write_bytes((a.resource/'quarter-lut-r32ui.bin').read_bytes());(a.out/'seam.txt').write_text(str(res['seamSourceWord']));(a.out/'original-full-lut.bin').write_bytes((a.ir/'native-mth-sine-table.f32le').read_bytes());
 helper=(pathlib.Path(__file__).parent/'native_item_pose.glsl').read_text();glsl='''#version 330 core\n'''+helper+'''\nuniform usampler2D Lut;uniform sampler2D Queries;uniform uint Seam;uniform int Count;out uvec4 Out;void main(){ivec2 p=ivec2(gl_FragCoord.xy);int i=p.y*256+p.x;if(i<65536){Out=uvec4(floatBitsToUint(cimSourceNativeSin(Lut,Seam,uint(i))),0,0,0);return;}int q=i-65536;if(q>=Count){Out=uvec4(0);return;}ivec2 b=ivec2((q%128)*5,q/128);vec4 a=texelFetch(Queries,b,0),old=texelFetch(Queries,b+ivec2(1,0),0),cur=texelFetch(Queries,b+ivec2(2,0),0),v=texelFetch(Queries,b+ivec2(3,0),0),off=texelFetch(Queries,b+ivec2(4,0),0);CimRawItemPose pose;if(!cimEvaluateRawItemPose(Lut,Seam,int(a.x),a.y,a.z,old.w>0.5,a.w,old.xyz,cur.xyz,pose)){Out=uvec4(0xffffffffu);return;}Out=floatBitsToUint(cur.w==0.?vec4(pose.y,pose.spin,pose.worldPosition.xz):vec4(cimRawItemWorldVertex(pose,v.xyz,off.xyz),1.));}\n''';(a.out/'item-pose.frag').write_text(glsl);print({'source_clock_rows':len(s),'source_vertex_controls':len(queries)-len(s),'query_count':len(q)})
if __name__=='__main__':main()
