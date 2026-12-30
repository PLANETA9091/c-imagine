#!/usr/bin/env python3
"""Add optional native-verified, exact-center 80-carrier election to the pinned palette-index shader."""
import argparse, hashlib, math
from pathlib import Path
INPUT=('ea26bd634411a3da9932d82b3339ef1aabe7b0363a5209de871cbc52367aa8f2', 'df24e7cac9e3d8f6171b5155c4afdf83d93b278c73f82479c8f5d590aabd46f9')
OUTPUT=('12db5b659774eee8cbfd73de64073b2a87918d2955b0ec222a18aa8170e3434a', 'df24e7cac9e3d8f6171b5155c4afdf83d93b278c73f82479c8f5d590aabd46f9')
def certify(s):
    a = []
    g = math.pi * (3 - math.sqrt(5))
    for i in range(80):
        y = 1 - 2 * (i + 0.5) / 80
        r = math.sqrt(1 - y * y)
        aa = i * g
        x, y, z = [math.floor(18 * v) + 24 for v in (math.cos(aa) * r, y, math.sin(aa) * r)]
        a.append(x | y << 6 | z << 12)
    arr = ','.join(('uvec4(' + ','.join((str(v) + 'u' for v in a[k:k + 4])) + ')' for k in range(0, 80, 4)))
    func = 'const uvec4 omegaAnchorWords[20]=uvec4[20](' + arr + ');\n' + '\n// PRIVATE PROFILE: only 80 SOUTH fixed maps, radius 18, certified at most\n// 2 units of camera displacement. Other profiles must use the unrestricted shader.\nbool omegaRejectOtherAnchor(vec3 currentView){\n mat3 m=mat3(ModelViewMat);mat4 p=ProjMat;\n if(abs(dot(m[0],m[0])-1.)+abs(dot(m[1],m[1])-1.)+abs(dot(m[2],m[2])-1.)+\n abs(dot(m[0],m[1]))+abs(dot(m[0],m[2]))+abs(dot(m[1],m[2]))>.0001)return false;\n if(abs(p[0][1])+abs(p[1][0])+abs(p[2][0])+abs(p[2][1])+abs(p[3][0])+abs(p[3][1])+abs(p[2][3]+1.)+abs(p[3][3])>.0001||p[0][0]<=0.||p[1][1]<=0.)return false;\n vec3 forward=vec3(-m[0].z,-m[1].z,-m[2].z),winner=vec3(0);float best=-2.;\n for(int i=0;i<textureSize(Sampler0,0).x-48;i++){\n  uint q=omegaAnchorWords[i>>2][i&3];vec3 a=vec3(ivec3(q&63u,(q>>6u)&63u,(q>>12u)&63u)-ivec3(24))+vec3(.5,.5,.03125);\n  float score=dot(forward,a)*inversesqrt(dot(a,a));if(score>best){best=score;winner=a;}\n }\n vec3 target=m*winner;float d=-target.z;const float B=3.25;\n if(d*.3746065934-length(target.xy)*.9271838546<=B+.002)return false;\n if(d-abs(target.x)*p[0][0]<=B*length(vec2(1.,p[0][0]))+.002||d-abs(target.y)*p[1][1]<=B*length(vec2(1.,p[1][1]))+.002)return false;\n vec3 delta=currentView-target;return dot(delta,delta)>B*B+.01;\n}\n'
    s = s.replace('vec4 cimTileScreenBounds(vec3 origin){', func + '\nvec4 cimTileScreenBounds(vec3 origin){')
    s = s.replace('if(rawAnchorDot<0.8191520){', 'if(rawAnchorDot<0.8191520 || omegaRejectOtherAnchor(rawAnchorView)){')
    q = 'mat3 m=mat3(ModelViewMat);mat4 p=ProjMat;'
    assert q in s
    s = s.replace(q, '// New optional carrier-profile envelope; an ordinary page always falls back.\n const int footer=16104;\n if(cvRead(124,2)+cvRead(138,2)>footer||cvRead(126,2)!=16128||\n cvRead(footer,3)!=6463350||cvRead(footer+3,3)!=4129362)return false;\n ivec3 anchorCenter=ivec3(cimCoordinate(footer+6),cimCoordinate(footer+10),cimCoordinate(footer+14));\n if(any(equal(anchorCenter,ivec3(-2147483647))))return false;\n mat3 m=mat3(ModelViewMat);mat4 p=ProjMat;\n vec3 rebased=vec3(anchorCenter-CameraBlockPos)+CameraOffset;\n vec3 centroidView=(ModelViewMat*vec4(rebased,1.)).xyz;\n // Unusual cameras/drifts retain the old behavior unchanged.\n if(dot(centroidView,centroidView)>9.)return false;')
    s = s.replace('vec3 forward=vec3(-m[0].z,-m[1].z,-m[2].z),winner=vec3(0);', 'vec3 winner=vec3(0);')
    s = s.replace('float score=dot(forward,a)*inversesqrt(dot(a,a));if(score>best){best=score;winner=a;}', 'vec3 dest=m*a+centroidView;float score=-dest.z*inversesqrt(dot(dest,dest));if(score>best){best=score;winner=dest;}')
    s = s.replace('vec3 target=m*winner;float d=-target.z;const float B=3.25;', 'vec3 target=winner;float d=-target.z;const float B=1.30;')
    s = s.replace('vec3 winner=vec3(0);float best=-2.;', '// Exact SOUTH, rotation-zero Minecraft 26.3 invisible map. The original\n // submit/render callback gives (U, 1-V, .007890625) plus integer block position.\n vec3 local=transpose(m)*(currentView-centroidView)-vec3(UV0.x,1.-UV0.y,.007890625);\n ivec3 cell=ivec3(round(local));if(any(greaterThan(abs(local-vec3(cell)),vec3(.04)))||any(greaterThan(abs(cell),ivec3(20))))return false;\n uvec3 enc=uvec3(cell+ivec3(24));uint me=enc.x|(enc.y<<6u)|(enc.z<<12u);bool listed=false;\n vec3 winner=vec3(0);float best=-2.;')
    s = s.replace('uint q=omegaAnchorWords[i>>2][i&3];', 'uint q=omegaAnchorWords[i>>2][i&3];listed=listed||(me==q);')
    s = s.replace('vec3 target=winner;', 'if(!listed)return false;vec3 target=winner;')
    return s
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('vertex',type=Path);p.add_argument('fragment',type=Path);p.add_argument('output',type=Path);a=p.parse_args()
 sha=lambda xs: tuple(hashlib.sha256(v).hexdigest() for v in xs)
 xs=(a.vertex.read_bytes(),a.fragment.read_bytes())
 if sha(xs)!=INPUT:p.error("input bytes do not match palette-index")
 if a.output.exists():p.error("output already exists")
 xs=(certify(xs[0].decode("utf-8")).encode("utf-8"),xs[1])
 if sha(xs)!=OUTPUT:p.error("output bytes do not match validated target")
 a.output.mkdir(parents=True,exist_ok=False)
 for n,data,h in zip(("text.vsh","text.fsh"),xs,sha(xs)):(a.output/n).write_bytes(data);print(h,n)
if __name__=="__main__":main()
