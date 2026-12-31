// Shared original geometry ray helper. Requires generated vertex_ir.glsl and
// geometry-bvh.glsl. Local source coordinates, two-sided geometry proof only.
// Caller supplies certified native visibility and source context, material,
// alpha/layer/cull/depth/lighting policy. Never guess a missing world program.
struct CimOriginalRayHit {
    float distance;uint ordinal;uint triangle;vec2 uv;vec3 barycentric;uint sprite;uint layer;uint bucket;uint direction;uint shade;int tint;
};
bool cimTriangleRay(vec3 o,vec3 d,vec3 a,vec3 b,vec3 c,float nearT,float farT,out vec3 tuv){
    vec3 e1=b-a,e2=c-a,p=cross(d,e2);float det=dot(e1,p);
    if(abs(det)<0.000000000001)return false;
    float inv=1.0/det;vec3 s=o-a;float u=dot(s,p)*inv;
    if(u<0.0||u>1.0)return false;
    vec3 q=cross(s,e1);float v=dot(d,q)*inv;
    if(v<0.0||u+v>1.0)return false;
    float t=dot(e2,q)*inv;
    if(t<nearT||t>farT)return false;
    tuv=vec3(t,u,v);return true;
}
bool cimOriginalQuadRay(sampler2D geometry,ivec2 gOrigin,uint model,uint ordinal,uint visibleFaces,
    vec3 rayOrigin,vec3 rayDir,float nearT,float farT,out CimOriginalRayHit hit){
    if(model>=CIM_IR_MODELS||visibleFaces>63u)return false;
    uint mp=CIM_IR_MODEL_OFFSET+3u*model;
    uint begin=cimIRTexel(geometry,gOrigin,mp),a=cimIRTexel(geometry,gOrigin,mp+1u),b=cimIRTexel(geometry,gOrigin,mp+2u);
    uvec4 counts=uvec4(a&511u,(a>>9u)&511u,b&511u,(b>>9u)&511u);
    uint total=counts.x+counts.y+counts.z+counts.w;
    if(ordinal>=total||begin>=CIM_IR_REFERENCES||ordinal>=CIM_IR_REFERENCES-begin)return false;
    uint quad=cimIRTexel(geometry,gOrigin,CIM_IR_REFERENCE_OFFSET+begin+ordinal);
    if(quad>=CIM_IR_QUADS)return false;
    uint qp=CIM_IR_QUAD_OFFSET+9u*quad;
    uint h=cimIRTexel(geometry,gOrigin,qp);
    hit.sprite=h&4095u;hit.bucket=(h>>12u)&7u;hit.direction=(h>>15u)&7u;hit.layer=(h>>18u)&3u;hit.shade=(h>>20u)&1u;hit.tint=int((h>>21u)&7u)-1;
    if(hit.sprite>=CIM_IR_SPRITES||hit.bucket>=7u||hit.direction>=6u)return false;
    if(hit.bucket!=0u&&(visibleFaces&(1u<<(hit.bucket-1u)))==0u)return false;
    vec3 pos[4];
    for(uint i=0u;i<4u;i++){
        uint z=cimIRTexel(geometry,gOrigin,qp+1u+2u*i);uint pi=z&65535u;
        if(pi>=CIM_IR_POSITIONS)return false;
        pos[i]=uintBitsToFloat(cimIRWords3(geometry,gOrigin,CIM_IR_POSITION_OFFSET+4u*pi));
    }
    vec3 t0,t1;bool a0=cimTriangleRay(rayOrigin,rayDir,pos[0],pos[1],pos[2],nearT,farT,t0);
    bool a1=cimTriangleRay(rayOrigin,rayDir,pos[2],pos[3],pos[0],nearT,farT,t1);
    if(!a0&&!a1)return false;
    uint tri=(!a0||(a1&&t1.x<t0.x))?1u:0u;vec3 tuv=tri==0u?t0:t1;
    uvec3 corners=tri==0u?uvec3(0,1,2):uvec3(2,3,0);
    vec2 uv[3];
    for(uint k=0u;k<3u;k++){
        uint z=cimIRTexel(geometry,gOrigin,qp+2u+2u*corners[k]);uint ui=z&65535u;
        if(ui>=CIM_IR_UVS)return false;
        uv[k]=uintBitsToFloat(cimIRWords2(geometry,gOrigin,CIM_IR_UV_OFFSET+3u*ui));
    }
    hit.distance=tuv.x;hit.ordinal=ordinal;hit.triangle=tri;
    hit.barycentric=vec3(1.0-tuv.y-tuv.z,tuv.y,tuv.z);hit.uv=uv[0]*hit.barycentric.x+uv[1]*hit.barycentric.y+uv[2]*hit.barycentric.z;return true;
}
bool cimRayBetter(CimOriginalRayHit a,CimOriginalRayHit b){return a.distance<b.distance||(a.distance==b.distance&&a.ordinal<b.ordinal);}
bool cimNearestOriginalGeometry(sampler2D geometry,ivec2 gOrigin,sampler2D bvh,ivec2 bOrigin,uint model,uint visibleFaces,
    vec3 rayOrigin,vec3 rayDir,float nearT,float farT,out CimOriginalRayHit hit){
    if(!cimIRPageInAtlas(geometry,gOrigin))return false;
    CimBvhCursor c;if(!cimBvhBegin(bvh,bOrigin,model,c))return false;
    bool found=false;uint first=0u,count=0u;CimOriginalRayHit next;
    if(c.direct){
        uint p=CIM_IR_MODEL_OFFSET+3u*model;uint a=cimIRTexel(geometry,gOrigin,p+1u),b=cimIRTexel(geometry,gOrigin,p+2u);
        uint total=(a&511u)+((a>>9u)&511u)+(b&511u)+((b>>9u)&511u);
        if(total>8u)return false;
        for(uint i=0u;i<total;i++)if(cimOriginalQuadRay(geometry,gOrigin,model,i,visibleFaces,rayOrigin,rayDir,nearT,farT,next)&&(!found||cimRayBetter(next,hit))){hit=next;found=true;}
    }else{
        while(cimBvhNextLeaf(bvh,bOrigin,rayOrigin,rayDir,nearT,found?hit.distance:farT,c,first,count)){
            for(uint i=0u;i<count;i++){
                uint ordinal=cimBvhOrdinal(bvh,bOrigin,first+i);
                if(cimOriginalQuadRay(geometry,gOrigin,model,ordinal,visibleFaces,rayOrigin,rayDir,nearT,found?hit.distance:farT,next)&&(!found||cimRayBetter(next,hit))){hit=next;found=true;}
            }
        }
        if(!c.valid)return false;
    }
    return found;
}
