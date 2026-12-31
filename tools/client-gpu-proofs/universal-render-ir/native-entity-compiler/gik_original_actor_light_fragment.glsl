// Shared generic nearest hit, typed original entity source vertex light.
// Each canonical original source face must have the same exact axis normal
// on all three original vertices. Six diffuse f32 and native LightTexture
// RGB8 are computed by original source client vertex program, not raw server.
bool cimGikOriginalActorLightHit(CimIndexedMesh h,CimIndexedHit hit,inout vec4 color){
    uint w,other;if(!cimIndexedAttribute(Sampler0,ivec2(0),h,hit.ids.x,8u,w)||!cimIndexedAttribute(Sampler0,ivec2(0),h,hit.ids.y,8u,other)||w!=other||!cimIndexedAttribute(Sampler0,ivec2(0),h,hit.ids.z,8u,other)||w!=other||(w&0xff000000u)!=0u)return false;
    int axis=-1;bool neg=false;
    for(int i=0;i<3;i++){uint v=(w>>(uint(i)*8u))&255u;if(v==0u)continue;if(axis>=0||(v!=127u&&v!=129u))return false;axis=i;neg=v==129u;}
    if(axis<0)return false;int slot=axis*2+(neg?1:0);uint d0=gk6.w,d1=gk7.w,d2=gk8.w,d3=gk2.z,d4=gk4.w,d5=(gk5.w>>2u)|(((gk3.w>>2u)&3u)<<30u);
    uint bits=slot==0?d0:slot==1?d1:slot==2?d2:slot==3?d3:slot==4?d4:d5;float diffuse=uintBitsToFloat(bits);if(isnan(diffuse)||diffuse<.39||diffuse>1.)return false;
    uint raw=gk3.w>>8u;vec3 light=vec3(raw&255u,(raw>>8u)&255u,(raw>>16u)&255u)/255.;color.rgb*=diffuse;color.rgb*=light;return true;
}
