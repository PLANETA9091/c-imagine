#!/usr/bin/env python3
"""Actual native source raw-state/CID2 GPU diagnostic, original source outputs
only in independent expected readback file, never uploaded to GPU."""
import json,struct,random,sys,hashlib
from pathlib import Path
from compile_context_dag_payload import evaluate
def main():
 run,receipt,payloadpath,glsl,out=map(Path,sys.argv[1:]);out.mkdir(parents=True,exist_ok=True)
 r=json.loads(receipt.read_text());w=json.loads(payloadpath.read_text())
 # Derive center position from exact source stable primary registry state.
 first=json.loads((run/'baseline-native-context.json').read_text());center=w[3];matches=[s for s in first['samples']if s['sourceNativeId']+1==center];assert len(matches)==1;pos=tuple(matches[0]['sourcePosition'])
 keys=w[w[9]:w[9]+w[5]];vis=w[w[12]:w[12]+w[13]];old=w[:w[12]];old[1]=1;old[2]=len(old);old[12]=old[13]=0
 offsets=[(x,y,z)for y in range(-2,3)for z in range(-2,3)for x in range(-2,3)]
 rows=[];expected=[];cases=[]
 def cpu(raw,face):
  if raw.get((0,0,0))!=center:return (0,0,0,0)
  code=vis[2+face];off=((code&3)-1,((code>>2)&3)-1,((code>>4)&3)-1);opp=(code>>6)&7
  nn=raw.get(off)
  if nn not in keys:return (0,0,0,0)
  f=vis[8+keys.index(nn)]
  if not(f&1 and f&2):return (0,0,0,0)
  if f&4:
   if not(f&8):return (0,0,0,0)
   if (f>>4)&(1<<opp):return (1,0,0,0)
  v,k,m=evaluate(old,raw,pos,face)
  return (0,1,0,0)if v is None else (1,1,v,0)
 def add(name,raw,native=None):
  rows.extend(raw.get(p,0)for p in offsets);cases.append(name)
  for face in range(6):
   q=cpu(raw,face)
   if native is not None:
    exp=native[face];assert q==(1,0,0,0)if exp==-1 else q==(1,1,exp,0)
   expected.extend(q)
 for stage,actual in zip(('baseline','state-edit','neighbor-edit','diagonal-edit','restore'),r['perStage']):
  x=json.loads((run/(stage+'-native-context.json')).read_text());s=next(s for s in x['samples']if tuple(s['sourcePosition'])==pos);raw={tuple(c['offset']):c['facts']['nativeStatePlusOne']for c in s['sourceOpticalContext']}
  add('native:'+stage,raw,actual['clientComputedOriginalCallerResult'])
 rng=random.Random(0x55a87)
 for i in range(128):
  raw={p:rng.choice(keys)for p in offsets};raw[0,0,0]=center;add('random:'+str(i),raw)
  q=rng.choice([p for p in offsets if p!=(0,0,0)]);raw.pop(q);add('missing:'+str(i),raw)
 for i in range(16):
  raw={p:rng.choice(keys)for p in offsets};raw[0,0,0]=center;q=rng.choice([p for p in offsets if p!=(0,0,0)]);raw[q]=77601;add('unsupported:'+str(i),raw)
 for name,vals in [('raw-state.u32',rows),('payload.u32',w),('expected.u32',expected)]:
  (out/name).write_bytes(struct.pack('<'+'I'*len(vals),*vals))
 (out/'counts.txt').write_text(f'{len(cases)} {len(w)}\n')
 (out/'cases.json').write_text(json.dumps({'cases':cases,'sourceCenter':pos,'nativeOriginalFaces':30,'expectedNeverUploaded':True},indent=2)+'\n')
 v='#version 330 core\nstruct CimCluster {int row;};\nuniform usampler2D RawStates;uniform usampler2D DagPayload;uniform int CaseCount;uniform int WordCount;flat out uvec4 result;\n'+glsl.read_text()
 v+=f'''CimCtxVal cimCtxReadState(CimCluster h,ivec3 c){{ivec3 p=c-ivec3({pos[0]},{pos[1]},{pos[2]});if(any(lessThan(p,ivec3(-2)))||any(greaterThan(p,ivec3(2))))return cimCtxUnknown();int id=(p.y+2)*25+(p.z+2)*5+(p.x+2);uint s=texelFetch(RawStates,ivec2(id,h.row),0).r;return CimCtxVal(int(s),s!=0u);}}
bool cimCtxDagReadSymbol(CimCluster h,uint i,out uint word){{word=0u;if(i>=uint(WordCount))return false;word=texelFetch(DagPayload,ivec2(int(i),0),0).r;return true;}}
void main(){{int row=gl_VertexID/6,face=gl_VertexID-row*6;bool visible;uint ix;bool ok=cimContextDagVisibleFace(CimCluster(row),ivec3({pos[0]},{pos[1]},{pos[2]}),face,0u,uint(WordCount),visible,ix);result=uvec4(ok?1u:0u,visible?1u:0u,ix,0u);gl_Position=vec4((float(face)+0.5)/3.0-1.0,(float(row)+0.5)*2.0/float(CaseCount)-1.0,0.0,1.0);gl_PointSize=1.0;}}
'''
 (out/'context.vert').write_text(v);(out/'context.frag').write_text('#version 330 core\nflat in uvec4 result;layout(location=0)out uvec4 outv;void main(){outv=result;}\n')
 print('staged',len(cases),'rows',len(cases)*6,'actual/synthetic face vertices',len(w),'payload words')
if __name__=='__main__':main()
