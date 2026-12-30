#!/usr/bin/env python3
"""Reproducibly transform the verified elected-v2 shader, no assets or game files.
All raw and ordinary shader semantics are preserved; input/output hashes bound the transform.
Usage: python3 build_shared_face.py INPUT_DIR OUTPUT_DIR
"""
from pathlib import Path
from hashlib import sha256
import argparse
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument("input",type=Path);parser.add_argument("output",type=Path)
args=parser.parse_args();base=args.input;out=args.output
if out.resolve()==base.resolve():raise SystemExit("Refusing in-place transform")
expected={"text.vsh":"12db5b659774eee8cbfd73de64073b2a87918d2955b0ec222a18aa8170e3434a","text.fsh":"df24e7cac9e3d8f6171b5155c4afdf83d93b278c73f82479c8f5d590aabd46f9"}
for name,h in expected.items():
 if sha256((base/name).read_bytes()).hexdigest()!=h:raise SystemExit("Unverified input: "+name)
s=(base/'text.fsh').read_text()
def replace(s,a,b):
 assert s.count(a)==1,(a,s.count(a));return s.replace(a,b)
old=''' for(int i=0;i<ccDirections/2-1;i++){int corner=i==0?0:i==1?(lower?2:1):3;vec3 p=ccCorner(lo,hi,n,corner)+move;ivec3 l=ccEvaluateAO(n,p,faceValues,faceLights);values[i]=float(l.x)/255.*cimOriginalLight(l.yz);}'''
new=''' ivec2 lastUV=ivec2(-1);vec3 lastLight=vec3(0.);
 for(int i=0;i<ccDirections/2-1;i++){int corner=i==0?0:i==1?(lower?2:1):3;vec3 p=ccCorner(lo,hi,n,corner)+move;ivec3 l=ccEvaluateAO(n,p,faceValues,faceLights);if(any(notEqual(lastUV,l.yz))){lastUV=l.yz;lastLight=cimOriginalLight(l.yz);}values[i]=float(l.x)/255.*lastLight;}'''
s=replace(s,old,new)
# All selected AO corners for full blocks have exact 0/1 UVs. Keep
# weighted original calculation for partial/cropped face corners.
a=''' vec2 uv=ccUV(p,n);float x=uv.x,y=uv.y;vec4 w='''
b=''' vec2 uv=ccUV(p,n);float x=uv.x,y=uv.y;
 if((x==0.||x==1.)&&(y==0.||y==1.)){int i=int(x)+2*int(y);float shade=n.y>0?1.:n.y<0?.5:n.z!=0?.8:.6;return ivec3(int(values[i]*shade*255.),lights[i]&255,(lights[i]>>16)&255);}
 vec4 w='''
s=replace(s,a,b)
# Reuse two current cell reads between all exact face operations.
s=replace(s,'int ccConnection(ivec3 center,int s,ivec3 p,ivec3 n,ivec4 centerRaw,ivec4 forwardRaw){','int ccConnection(ivec3 center,int s,ivec3 p,ivec3 n,ivec4 centerRaw,ivec4 forwardRaw,ivec4 neighborA,ivec4 neighborB){')
s=replace(s,'v[0]=ccFilterCell(center,s,p,ccRaw(p));v[1]=centerRaw;v[2]=ccFilterCell(center,s,p+n,ccRaw(p+n));','v[0]=ccFilterCell(center,s,p,neighborA);v[1]=centerRaw;v[2]=ccFilterCell(center,s,p+n,neighborB);')
s=replace(s,'int ccMask(ivec3 c,int s,ivec3 n){ivec3 right,up;ccBasis(n,right,up);int mask=0;ivec4 centerRaw=ccFilterCell(c,s,c,ccRaw(c)),forwardRaw=ccFilterCell(c,s,c+n,ccRaw(c+n));','''ivec4 omegaSideCells[4],omegaForwardCells[4];bool omegaHaveSides=false;
int ccMask(ivec3 c,int s,ivec3 n,ivec4 center,ivec4 forward){ivec3 right,up;ccBasis(n,right,up);int mask=0;ivec4 centerRaw=ccFilterCell(c,s,c,center),forwardRaw=ccFilterCell(c,s,c+n,forward);''')
s=replace(s,'int a=ccConnection(c,s,c+off,n,centerRaw,forwardRaw);','ivec4 nr=ccRaw(c+off),fr=ccRaw(c+off+n);if(i<4){int j=(i+2)&3;omegaSideCells[j]=nr;omegaForwardCells[j]=fr;}int a=ccConnection(c,s,c+off,n,centerRaw,forwardRaw,nr,fr);')
s=replace(s,' return mask;\n}', ' omegaHaveSides=true;return mask;\n}')
s=replace(s,'bool ccSourceAOFace(ivec3 c,ivec3 n,vec3 p,bool fullCollision,out float values[4],out int lights[4]){','bool ccSourceAOFace(ivec3 c,ivec3 n,vec3 p,bool fullCollision,ivec4 centerRaw,ivec4 neighborRaw,out float values[4],out int lights[4]){')
s=replace(s,' ivec4 centerRaw=ccRaw(c),neighborRaw=ccRaw(neighbor),baseRaw=boundary?neighborRaw:centerRaw;',' ivec4 baseRaw=boundary?neighborRaw:centerRaw;')
s=replace(s,'sides[j]=ccRaw(at);ahead[j]=ccRaw(at+n);','sides[j]=omegaHaveSides?(boundary?omegaForwardCells[j]:omegaSideCells[j]):ccRaw(at);ahead[j]=omegaHaveSides&&!boundary?omegaForwardCells[j]:ccRaw(at+n);')
s=replace(s,'ivec3 diag=(ccOpenAO(aheadA)||ccOpenAO(aheadB))?q+dirs[ai]+dirs[bi]:q+first;ivec4 dr=ccRaw(diag);','bool diagonal=ccOpenAO(aheadA)||ccOpenAO(aheadB);int firstIndex=n.y<0?0:n.y>0?1:n.z<0?2:n.z>0?0:n.x<0?2:3;ivec4 dr=diagonal?ccRaw(q+dirs[ai]+dirs[bi]):sides[firstIndex];')
s=replace(s,'vec3 ccInterpolatedLight(ivec3 cell,ivec3 n,vec3 lo,vec3 hi,vec3 move,vec2 uv,bool fullCollision)','vec3 ccInterpolatedLight(ivec3 cell,ivec3 n,vec3 lo,vec3 hi,vec3 move,vec2 uv,bool fullCollision,ivec4 center,ivec4 forward)')
s=replace(s,'fullCollision,faceValues,faceLights))discard;', 'fullCollision,center,forward,faceValues,faceLights))discard;')
s=replace(s,'vec4 surface;\n if(partial', 'vec4 surface;ivec4 forward=ccRaw(cell+n);\n if(partial')
s=replace(s,'ccMask(cell,s,n);','ccMask(cell,s,n,raw,forward);')
s=replace(s,'weight,!partial),1.);','weight,!partial,raw,forward),1.);')
output=s.encode("utf-8")
if sha256(output).hexdigest()!="00d3d80b7ae721cded5d5f1267bcaca92fab0ccca790f44cf15086602b1f2206":raise SystemExit("Unexpected transformed output")
out.mkdir(parents=True,exist_ok=True)
(out/'text.fsh').write_bytes(output)
(out/'text.vsh').write_bytes((base/'text.vsh').read_bytes())
print("Verified output",sha256(output).hexdigest())
