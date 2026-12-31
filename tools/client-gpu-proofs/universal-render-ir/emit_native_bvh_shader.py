#!/usr/bin/env python3
"""Emit GLSL330 bounded conservative BVH cursor for generic scene ray traversal.
Four RGB24 node fetches, no coord LUT. Caller performs exact quad intersection
and source layer/material/visibility/occlusion semantics. No world activation.
"""
import argparse,pathlib,hashlib
from compile_resource_ir import load
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('bank',type=pathlib.Path);a=p.parse_args()
 r=load(a.bank/'geometry-bvh-fixed-receipt.json');raw=(a.bank/'geometry-bvh-fixed.u24').read_bytes();assert hashlib.sha256(raw).hexdigest()==r['payload_sha256']
 def word(i):return int.from_bytes(raw[i*3:i*3+3],'little')
 magic,abi,nmodel,nquad,ro,no,lo,nnode,nleaf,end,bits,scale=[word(i) for i in range(12)]
 assert (magic,abi,bits,scale)==(0xc14957,3,12,1024) and end*3==len(raw)
 width,height=r['texture_dimensions'];assert width==1024
 glsl=f"""// Generated scene source-quad conservative acceleration data; ABI v3.
const uint CIM_BVH_MODELS={nmodel}u,CIM_BVH_ROOT={ro}u,CIM_BVH_NODE={no}u,CIM_BVH_LEAF={lo}u;
const uint CIM_BVH_NODES={nnode}u,CIM_BVH_ORDINALS={nleaf}u;
const ivec2 CIM_BVH_SIZE=ivec2({width},{height});
const int CIM_BVH_STACK=16,CIM_BVH_MAX_VISITS=512;
uint cimBvhWord(sampler2D data,ivec2 o,uint p){{
    uvec3 b=uvec3(round(texelFetch(data,o+ivec2(int(p&1023u),int(p>>10u)),0).rgb*255.0));return b.x|(b.y<<8u)|(b.z<<16u);
}}
struct CimBvhNode {{vec3 lo;vec3 hi;uint meta;}};
bool cimBvhNode(sampler2D data,ivec2 o,uint i,out CimBvhNode n){{
    if(i>=CIM_BVH_NODES)return false;
    uint p=CIM_BVH_NODE+4u*i;
    uvec3 w=uvec3(cimBvhWord(data,o,p),cimBvhWord(data,o,p+1u),cimBvhWord(data,o,p+2u));
    uvec3 low=uvec3(w.x&4095u,w.x>>12u,w.y&4095u),high=uvec3(w.y>>12u,w.z&4095u,w.z>>12u);
    n.lo=vec3(low)/1024.0-1.0; n.hi=vec3(high)/1024.0-1.0;n.meta=cimBvhWord(data,o,p+3u);
    return all(lessThanEqual(low,high));
}}
bool cimBvhAabb(CimBvhNode n,vec3 origin,vec3 direction,float tMin,float tMax){{
    // Further modest numerical padding for GPU arithmetic; only broad phase.
    vec3 mn=n.lo-vec3(0.000001),mx=n.hi+vec3(0.000001);
    for(int a=0;a<3;a++){{
        if(direction[a]==0.0){{if(origin[a]<mn[a]||origin[a]>mx[a])return false;}}
        else{{float p=(mn[a]-origin[a])/direction[a],q=(mx[a]-origin[a])/direction[a];tMin=max(tMin,min(p,q));tMax=min(tMax,max(p,q));if(tMax<tMin)return false;}}
    }}
    return true;
}}
struct CimBvhCursor {{uint stack[16];int size;int visits;bool valid;bool direct;}};
bool cimBvhBegin(sampler2D data,ivec2 o,uint model,out CimBvhCursor c){{
    c.size=0;c.visits=0;c.valid=false;c.direct=false;
    if(model>=CIM_BVH_MODELS||any(lessThan(o,ivec2(0)))||any(greaterThan(o+CIM_BVH_SIZE,textureSize(data,0))))return false;
    uint root=cimBvhWord(data,o,CIM_BVH_ROOT+model);
    c.valid=true;
    if(root==0xffffffu){{c.direct=true;return true;}}
    if(root>=CIM_BVH_NODES){{c.valid=false;return false;}}
    c.stack[0]=root;c.size=1;return true;
}}
// Return next leaf range of original model-local quad ordinals; direct models
// use original ordered references. Invalid cursor must cause fail-closed.
bool cimBvhNextLeaf(sampler2D data,ivec2 o,vec3 rayOrigin,vec3 rayDir,float tMin,float tMax,inout CimBvhCursor c,out uint first,out uint count){{
    if(!c.valid||c.direct)return false;
    while(c.size>0){{
        if(c.visits>=CIM_BVH_MAX_VISITS){{c.valid=false;return false;}}c.visits++;
        uint i=c.stack[--c.size];CimBvhNode n;
        if(!cimBvhNode(data,o,i,n)){{c.valid=false;return false;}}
        if(!cimBvhAabb(n,rayOrigin,rayDir,tMin,tMax))continue;
        if((n.meta&0x800000u)!=0u){{
           first=n.meta&0x7ffffu;count=((n.meta>>19u)&3u)+1u;
           if(first>=CIM_BVH_ORDINALS||count>CIM_BVH_ORDINALS-first){{c.valid=false;return false;}}
           return true;
        }}
        uint right=n.meta;
        if(right<=i||right>=CIM_BVH_NODES||i+1u>=CIM_BVH_NODES||c.size+2>CIM_BVH_STACK){{c.valid=false;return false;}}
        c.stack[c.size++]=right;c.stack[c.size++]=i+1u;
    }}
    return false;
}}
uint cimBvhOrdinal(sampler2D data,ivec2 o,uint i){{
    if(i>=CIM_BVH_ORDINALS)return 0xffffffffu;
    return (cimBvhWord(data,o,CIM_BVH_LEAF+(i>>1u))>>((i&1u)*9u))&511u;
}}
"""
 (a.bank/'geometry-bvh.glsl').write_text(glsl)
if __name__=='__main__':main()
