// Original native entity source light once per client carrier vertex.
// Local source geometry has actual axis-aligned original native normals;
// source transformed signed-byte normal and native source diffuse exactly
// evaluated for every possible original face. No final light uploaded.
bool cimGikOriginalActorLight(uvec4 ref,mat3 sourceNormal,out uint rgb,out float diffuse[6]){
    rgb=0u;uint w[15],e[22],hash=0x811c9dc5u;
    for(uint i=0u;i<15u;i++){if(!cimOpticalWord(Sampler0,ivec2(0),ref.x+5u*i,5u,w[i]))return false;if(i<14u)hash=(hash^w[i])*0x01000193u;}
    if(w[0]!=0x43494c44u||w[1]!=1u||w[14]!=hash||w[12]==0u||w[13]==0u)return false;
    vec3 ld0=uintBitsToFloat(uvec3(w[6],w[7],w[8])),ld1=uintBitsToFloat(uvec3(w[9],w[10],w[11]));
    if(any(isnan(ld0))||any(isnan(ld1))||any(isinf(ld0))||any(isinf(ld1))||abs(length(ld0)-1.)>.0001||abs(length(ld1)-1.)>.0001)return false;
    hash=0x811c9dc5u;for(uint i=0u;i<22u;i++){if(!cimOpticalWord(Sampler0,ivec2(0),ref.y+5u*i,5u,e[i]))return false;if(i<21u)hash=(hash^e[i])*0x01000193u;}
    if(e[0]!=0x43494c4du||e[1]!=1u||e[2]!=1u||e[21]!=hash||e[4]>2147483647u||e[6]>1u||e[11]>1u||e[14]>1u||e[17]>1u||e[18]>1u||e[19]==0u||e[20]==0u||w[13]!=e[19])return false;
    CimSourceLightmapInput x=CimSourceLightmapInput(uintBitsToFloat(e[3]),int(e[4]),uintBitsToFloat(e[5]),e[6]!=0u,uintBitsToFloat(e[7]),uintBitsToFloat(e[8]),uintBitsToFloat(e[9]),uintBitsToFloat(e[10]),e[11]!=0u,uintBitsToFloat(e[12]),uintBitsToFloat(e[13]),e[14]!=0u,uintBitsToFloat(e[15]),uintBitsToFloat(e[16]),e[17]!=0u,e[18]!=0u);
    uvec4 texel;uint lightBits=ref.z;if(lightBits>0x00f000f0u||(lightBits&0xff0fff0fu)!=0u||!cimSourceLightmapTexel(ivec2(int((lightBits>>4u)&15u),int((lightBits>>20u)&15u)),x,texel)||texel.a!=255u)return false;
    rgb=texel.r|(texel.g<<8u)|(texel.b<<16u);
    for(int axis=0;axis<3;axis++){
       vec3 n=sourceNormal[axis];if(any(isnan(n))||any(isinf(n)))return false;
       vec3 nativeN=vec3(ivec3(clamp(n,vec3(-1.),vec3(1.))*127.))/127.;
       diffuse[axis*2]=min(1.,(max(0.,dot(ld0,nativeN))+max(0.,dot(ld1,nativeN)))*.6+.4);
       diffuse[axis*2+1]=min(1.,(max(0.,dot(ld0,-nativeN))+max(0.,dot(ld1,-nativeN)))*.6+.4);
    }
    float fog=uintBitsToFloat(ref.w);return !isnan(fog)&&!isinf(fog)&&fog>0.;
}
