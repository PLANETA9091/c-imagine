// Source-declared generic moving scene light operation: original native
// source local AO/flat values, then raw world directional curve and source
// outer sky scale. No source shader or texture bytes, no per-mod runtime ID.
bool cimGklMovingUniforms(uint env,out float normalEnable,out float skyScale){
    uint a,b;
    if(!cimGklWord(env+85u,5u,a)||!cimGklWord(env+90u,5u,b))return false;
    normalEnable=uintBitsToFloat(a);skyScale=uintBitsToFloat(b);
    // Current native resource proof is specifically source dynamic shading
    // enabled; no inferred transition between source local compiler modes.
    return normalEnable==1.&&skyScale>=0.&&skyScale<=1.;
}
int cimGklSignedByte(uint v){int x=int(v&255u);return x>=128?x-256:x;}
vec3 cimGklOriginalNormal(uint w){
    return clamp(vec3(cimGklSignedByte(w),cimGklSignedByte(w>>8u),cimGklSignedByte(w>>16u))/127.,-1.,1.);
}
float cimGklDirectionPower(vec3 n,float shade[6]){
    // Generic exact source-declared six-axis operation order; coefficients
    // provided by source native dimension shade inputs.
    float down=pow(clamp(-n.y,0.,1.),3.)*shade[0];
    float up=pow(clamp(n.y,0.,1.),3.)*shade[1];
    float north=pow(clamp(-n.z,0.,1.),2.)*shade[2];
    float south=pow(clamp(n.z,0.,1.),2.)*shade[3];
    float west=pow(clamp(-n.x,0.,1.),2.)*shade[4];
    float east=pow(clamp(n.x,0.,1.),2.)*shade[5];
    float v=down+up;v=v+north;v=v+south;v=v+west;v=v+east;return v;
}
uint cimGklApplySourceSkyScale(uint uv2,float skyScale){
    // Source ordinary scene terrain uses packed UV-coordinate scaling, not
    // entity/source nibble scaling. Apply after original local AO/baked merge.
    uint sky=uint(int(float(uv2>>16u)*skyScale));
    return (uv2&65535u)|(sky<<16u);
}
