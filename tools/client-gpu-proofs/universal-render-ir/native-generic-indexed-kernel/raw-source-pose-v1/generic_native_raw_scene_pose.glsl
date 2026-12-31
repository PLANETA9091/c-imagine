// GKP1 exact native source binary64 logical endpoint wire. GLSL330 converts
// raw IEEE754 limbs without requiring shader fp64; integer block/plot
// subtraction happens before float interpolation. Source native render
// partial is actual captured clock input, not a guessed target GameTime.
// Clock mode1 = captured native source frame QA; mode2 live adaptive source
// clock is explicitly unadmitted until native source clock authority exists.
uint cimGkpMsb32(uint x){
    uint n=0u;
    if(x>=65536u){x>>=16u;n+=16u;}
    if(x>=256u){x>>=8u;n+=8u;}
    if(x>=16u){x>>=4u;n+=4u;}
    if(x>=4u){x>>=2u;n+=2u;}
    if(x>=2u)n++;
    return n;
}
uint cimGkpLowMask(uint n){return n==0u?0u:n>=32u?0xffffffffu:(1u<<n)-1u;}
uint cimGkpRight(uvec2 x,uint k){
    if(k==0u)return x.x;
    if(k<32u)return (x.x>>k)|(x.y<<(32u-k));
    if(k<64u)return x.y>>(k-32u);
    return 0u;
}
uint cimGkpRoundRight(uvec2 x,uint k){
    if(k==0u)return x.x;
    if(k>64u)return 0u;
    uint top=cimGkpRight(x,k),halfBit;bool sticky;
    if(k<=32u){
        halfBit=(x.x>>(k-1u))&1u;sticky=(x.x&cimGkpLowMask(k-1u))!=0u;
    }else{
        halfBit=(x.y>>(k-33u))&1u;
        sticky=x.x!=0u||(x.y&cimGkpLowMask(k-33u))!=0u;
    }
    return top+uint(halfBit!=0u&&(sticky||(top&1u)!=0u));
}
bool cimGkpMagnitudeFloat(uvec2 sig,int power,out float f){
    if((sig.x|sig.y)==0u){f=0.;return true;}
    int msb=sig.y!=0u?32+int(cimGkpMsb32(sig.y)):int(cimGkpMsb32(sig.x));
    int e=msb+power;
    if(e>127)return false;
    if(e< -150){f=0.;return true;}
    uint top;
    if(e< -126){
        int shift=-149-power;
        if(shift>0)top=cimGkpRoundRight(sig,uint(shift));
        else top=sig.x<<uint(-shift);
        f=uintBitsToFloat(top);return true;
    }
    if(msb>23)top=cimGkpRoundRight(sig,uint(msb-23));
    else top=sig.x<<uint(23-msb);
    if(top==16777216u){top>>=1u;e++;}
    if(e>127)return false;
    f=uintBitsToFloat((uint(e+127)<<23u)|(top&8388607u));return true;
}
bool cimGkpDoubleParts(uvec2 word,out uvec2 sig,out int power,out bool neg){
    uint e=(word.y>>20u)&2047u;neg=(word.y>>31u)!=0u;
    if(e==2047u)return false;
    sig=uvec2(word.x,word.y&1048575u);
    if(e==0u){power=-1074;return true;}
    sig.y|=1048576u;power=int(e)-1023-52;return true;
}
bool cimGkpFloat(uvec2 word,out float f){
    uvec2 sig;int power;bool neg;
    if(!cimGkpDoubleParts(word,sig,power,neg)||!cimGkpMagnitudeFloat(sig,power,f))return false;
    if(neg)f=uintBitsToFloat(floatBitsToUint(f)|0x80000000u);
    return true;
}
bool cimGkpSplit(uvec2 word,out int anchor,out float fraction){
    uvec2 sig;int power;bool neg;
    if(!cimGkpDoubleParts(word,sig,power,neg))return false;
    anchor=0;fraction=0.;
    if((sig.x|sig.y)==0u)return true;
    int msb=sig.y!=0u?32+int(cimGkpMsb32(sig.y)):int(cimGkpMsb32(sig.x));
    int e=msb+power;
    // Explicit source world/plot coordinate domain. No signed overflow.
    if(e>24||power>=0)return false;
    uint n=uint(-power);
    uint integerPart=n<64u?cimGkpRight(sig,n):0u;
    uvec2 rem;
    if(n>=64u)rem=sig;
    else if(n>=32u)rem=uvec2(sig.x,sig.y&cimGkpLowMask(n-32u));
    else rem=uvec2(sig.x&cimGkpLowMask(n),0u);
    if(integerPart>30000000u)return false;
    anchor=neg?-int(integerPart):int(integerPart);
    if((rem.x|rem.y)==0u)return true;
    if(!neg)return cimGkpMagnitudeFloat(rem,power,fraction);
    // Negative fractional source coordinate: floor(-m) is -whole-1.
    // Form the exact complementary numerator BEFORE float rounding.
    anchor--;
    if(n<64u){
        uvec2 den=n<32u?uvec2(1u<<n,0u):uvec2(0u,1u<<(n-32u));
        uint borrow=uint(den.x<rem.x);
        uvec2 diff=uvec2(den.x-rem.x,den.y-rem.y-borrow);
        return cimGkpMagnitudeFloat(diff,power,fraction);
    }
    // Here |m|<2^-11. 1-|m| is in the top binary32 binade; exact
    // rounding of the decrement measured in 2^-24 units avoids double
    // rounding and supports arbitrarily tiny source f64 values.
    if(e< -25){fraction=1.;return true;}
    int shift=-power-24;
    uint steps=shift>0?cimGkpRoundRight(rem,uint(shift)):rem.x<<uint(-shift);
    fraction=1.-float(steps)*(1./16777216.);
    return true;
}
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
bool cimGkpEndpoint(uint source[77],uint at,ivec3 plotOrigin,
    out vec3 translation,out vec4 q,out vec3 scale,out vec3 pivot){
    ivec3 pos,piv;vec3 frac,pivFrac;
    for(uint i=0u;i<3u;i++){
        uint k=at+2u*i;
        if(!cimGkpSplit(uvec2(source[k],source[k+1u]),pos[i],frac[i]))return false;
        k=at+20u+2u*i;
        if(!cimGkpSplit(uvec2(source[k],source[k+1u]),piv[i],pivFrac[i]))return false;
        k=at+14u+2u*i;
        if(!cimGkpFloat(uvec2(source[k],source[k+1u]),scale[i]))return false;
    }
    for(uint i=0u;i<4u;i++){
        uint k=at+6u+2u*i;
        if(!cimGkpFloat(uvec2(source[k],source[k+1u]),q[i]))return false;
    }
    ivec3 cam=pos-CameraBlockPos,local=piv-plotOrigin;
    if(any(greaterThan(abs(cam),ivec3(32768)))||any(greaterThan(abs(local),ivec3(32768))))return false;
    translation=vec3(cam)+frac+CameraOffset;pivot=vec3(local)+pivFrac;
    // Current admitted original moving light path only supports unit-scale
    // raw source normal operation. Other original scale semantics refuse.
    return all(equal(scale,vec3(1.)))&&abs(dot(q,q)-1.)<5.e-7&&
       all(greaterThanEqual(frac,vec3(0.)))&&all(lessThanEqual(frac,vec3(1.)))&&
       all(greaterThanEqual(pivFrac,vec3(0.)))&&all(lessThanEqual(pivFrac,vec3(1.)));
}
bool cimGkpReadOriginalPose(uint at,uint binding[40],out vec3 origin,out mat3 m){
    uint w[77];uint hash=0x811c9dc5u;
    for(uint i=0u;i<77u;i++){
        if(!cimGklWord(at+5u*i,5u,w[i]))return false;
        if(i<76u)hash=(hash^w[i])*0x01000193u;
    }
    if(w[0]!=0x43494750u||w[1]!=1u||w[2]!=binding[2]||w[3]!=binding[6]||
       w[4]!=binding[37]||w[5]!=binding[4]||any(notEqual(uvec4(w[6],w[7],w[8],w[9]),uvec4(binding[7],binding[8],binding[9],binding[10])))||
       (w[11]==0xffffffffu&&w[12]==0u)||w[12]!=w[10]+1u||w[13]!=(w[12]==0u?w[11]+1u:w[11])||
       w[15]!=1u||w[16]!=1u||w[17]==0u||w[76]!=hash)return false;
    float t=uintBitsToFloat(w[14]);if(!(t>=0.&&t<=1.))return false;
    ivec3 plot=ivec3(w[18],w[19],w[20]),cell=ivec3(w[21],w[22],w[23]);
    if(any(lessThan(plot,ivec3(-30000000)))||any(greaterThan(plot,ivec3(30000000)))||any(lessThan(cell,ivec3(-32768)))||any(greaterThan(cell,ivec3(32768))))return false;
    // Affine server-solved fields explicitly absent on raw source mode.
    for(uint i=11u;i<=28u;i++)if(binding[i]!=0u)return false;
    vec3 a,b,sa,sb,pa,pb;vec4 qa,qb;
    if(!cimGkpEndpoint(w,24u,plot,a,qa,sa,pa)||!cimGkpEndpoint(w,50u,plot,b,qb,sb,pb))return false;
    vec4 q=cimGkpNativeSlerp(qa,qb,t);
    if(any(isnan(q))||any(isinf(q))||abs(dot(q,q)-1.)>1.e-6)return false;
    // Source original position lerp uses endpoints; no interpolated
    // matrix, transformed vertex, or source-selected pose sent.
    vec3 translation=a+(b-a)*t,pivot=pa+(pb-pa)*t;
    m=mat3(cimGkpRawMatrixBasis(q,vec3(1,0,0)),cimGkpRawMatrixBasis(q,vec3(0,1,0)),cimGkpRawMatrixBasis(q,vec3(0,0,1)));
    origin=translation+m*(vec3(cell)-pivot);
    return !any(isnan(origin))&&!any(isinf(origin))&&abs(determinant(m))>1.e-10;
}
