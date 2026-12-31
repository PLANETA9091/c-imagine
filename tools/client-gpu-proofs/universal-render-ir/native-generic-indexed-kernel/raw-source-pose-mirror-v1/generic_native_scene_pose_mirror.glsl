// GKP2 compact original source endpoint transport mirror. The exact native
// source binary64 endpoints and actual source clock remain bound externally
// by the source receipt. Fields are correctly rounded position fractions,
// raw quaternion/scale and plot-rebased pivot inputs, never a solved pose or
// matrix. Client renders original native SLERP/lerp, raw quaternion basis.
// Clock mode1 = witnessed captured original source render phase only.
vec4 cimGkpNativeSlerp(vec4 a,vec4 b,float t){
    // Native source JOML raw endpoint dot and sign. No normalization on
    // near-parallel linear branch; original source raw quaternion matrix.
    float c=a.x*b.x+(a.y*b.y+(a.z*b.z+a.w*b.w));
    float ac=abs(c),wa=1.-t,wb=t;
    if(1.-ac>1.e-6){
        float count=1.-ac*ac,inv=inversesqrt(count),angle=atan(count*inv,ac);
        wa=sin((1.-t)*angle)*inv;wb=sin(t*angle)*inv;
    }
    return wa*a+(c<0.?-wb:wb)*b;
}
vec3 cimGkpRawMatrixBasis(vec4 q,vec3 p){
    vec3 u=q.xyz;float w=q.w;
    return (w*w-dot(u,u))*p+2.*u*dot(u,p)+2.*w*cross(u,p);
}
bool cimGkpEndpoint(uint source[57],uint at,
    out vec3 translation,out vec4 q,out vec3 scale,out vec3 pivot){
    ivec3 pos=ivec3(source[at],source[at+1u],source[at+2u]);
    vec3 frac=uintBitsToFloat(uvec3(source[at+3u],source[at+4u],source[at+5u]));
    q=uintBitsToFloat(uvec4(source[at+6u],source[at+7u],source[at+8u],source[at+9u]));
    scale=uintBitsToFloat(uvec3(source[at+10u],source[at+11u],source[at+12u]));
    pivot=uintBitsToFloat(uvec3(source[at+13u],source[at+14u],source[at+15u]));
    if(any(lessThan(pos,ivec3(-30000000)))||any(greaterThan(pos,ivec3(30000000)))||
       any(isnan(frac))||any(isinf(frac))||any(isnan(q))||any(isinf(q))||
       any(isnan(pivot))||any(isinf(pivot)))return false;
    ivec3 cam=pos-CameraBlockPos;
    if(any(greaterThan(abs(cam),ivec3(32768)))||any(greaterThan(abs(pivot),vec3(32768.))))return false;
    translation=vec3(cam)+frac+CameraOffset;
    // Previously exact original moving normal/light operation unit scale.
    return all(equal(scale,vec3(1.)))&&abs(dot(q,q)-1.)<5.e-7&&
       all(greaterThanEqual(frac,vec3(0.)))&&all(lessThanEqual(frac,vec3(1.)));
}
bool cimGkpReadOriginalPose(uint at,uint binding[40],out vec3 origin,out mat3 m){
    uint w[57];uint hash=0x811c9dc5u;
    for(uint i=0u;i<57u;i++){
        if(!cimGklWord(at+5u*i,5u,w[i]))return false;
        if(i<56u)hash=(hash^w[i])*0x01000193u;
    }
    if(w[0]!=0x43494750u||w[1]!=2u||w[2]!=binding[2]||w[3]!=binding[6]||
       w[4]!=binding[37]||w[5]!=binding[4]||any(notEqual(uvec4(w[6],w[7],w[8],w[9]),uvec4(binding[7],binding[8],binding[9],binding[10])))||
       (w[11]==0xffffffffu&&w[12]==0u)||w[12]!=w[10]+1u||w[13]!=(w[12]==0u?w[11]+1u:w[11])||
       w[15]!=1u||w[16]!=1u||w[17]==0u||w[56]!=hash)return false;
    float t=uintBitsToFloat(w[14]);if(!(t>=0.&&t<=1.))return false;
    ivec3 plot=ivec3(w[18],w[19],w[20]),cell=ivec3(w[21],w[22],w[23]);
    if(any(lessThan(plot,ivec3(-30000000)))||any(greaterThan(plot,ivec3(30000000)))||
       any(lessThan(cell,ivec3(-32768)))||any(greaterThan(cell,ivec3(32768))))return false;
    // Explicit no source/server pose matrix fields.
    for(uint i=11u;i<=28u;i++)if(binding[i]!=0u)return false;
    vec3 a,b,sa,sb,pa,pb;vec4 qa,qb;
    if(!cimGkpEndpoint(w,24u,a,qa,sa,pa)||!cimGkpEndpoint(w,40u,b,qb,sb,pb))return false;
    vec4 q=cimGkpNativeSlerp(qa,qb,t);
    if(any(isnan(q))||any(isinf(q))||abs(dot(q,q)-1.)>1.e-6)return false;
    vec3 translation=a+(b-a)*t,pivot=pa+(pb-pa)*t;
    m=mat3(cimGkpRawMatrixBasis(q,vec3(1,0,0)),cimGkpRawMatrixBasis(q,vec3(0,1,0)),cimGkpRawMatrixBasis(q,vec3(0,0,1)));
    origin=translation+m*(vec3(cell)-pivot);
    return !any(isnan(origin))&&!any(isinf(origin))&&abs(determinant(m))>1.e-10;
}
