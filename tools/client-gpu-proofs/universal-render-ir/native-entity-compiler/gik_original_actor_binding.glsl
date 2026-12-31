// CIGA original native actor binding: one original CIJ1 local rigid part per
// native raw map. Held original partial, not guessed target clock. Original
// setupAnim scalar/pose VM computes source pose on the CLIENT vertex stage.
// This mode is material-only QA; original source light contract separate.
bool cimGenericActorTransform(uint foot[40],uint immutableEnd,out mat3 m,out vec3 origin){
    m=mat3(1.);origin=vec3(0.);
    if(foot[1]!=3u||foot[33]!=3u||foot[34]!=1u||foot[38]!=10000u||immutableEnd>foot[38])return false;
    for(uint i=11u;i<29u;i++)if(foot[i]!=0u)return false;
    uint a[32],hash=0x811c9dc5u;
    for(uint i=0u;i<32u;i++){if(!cimOpticalWord(Sampler0,ivec2(0),foot[38]+5u*i,5u,a[i]))return false;if(i<31u)hash=(hash^a[i])*0x01000193u;}
    if(a[0]!=0x43494741u||a[1]!=1u||a[31]!=hash||a[3]==0u||a[3]>8u||a[2]>=a[3]||a[4]!=foot[38]+160u||a[5]!=a[4]+a[3]*45u||a[6]==0u||a[6]>128u||a[8]>=a[6]||a[9]!=a[5]+a[6]*20u||a[10]==0u||a[10]>128u||a[12]!=a[9]+a[10]*20u||a[13]!=a[12]+405u||a[14]!=a[13]+75u||a[15]!=a[14]+110u||a[15]>15000u)return false;
    if(any(notEqual(uvec4(a[16],a[17],a[18],a[19]),uvec4(foot[7],foot[8],foot[9],foot[10])))||all(equal(uvec4(a[20],a[21],a[22],a[23]),uvec4(0u)))||a[24]!=foot[36]||a[26]!=foot[6]||a[27]!=foot[4]||a[28]==0u||a[29]==0u||a[30]!=foot[37])return false;
    CimNativeEntityPage h=CimNativeEntityPage(a[3],a[4],a[9],a[10],a[11],a[5],a[6],a[7],a[8],a[12],uvec4(a[16],a[17],a[18],a[19]));
    uint rawState[81];if(!cimNativeEntityRawState(Sampler0,h,rawState)||any(notEqual(uvec4(rawState[9],rawState[10],rawState[11],rawState[12]),uvec4(a[20],a[21],a[22],a[23])))||rawState[5]==1u)return false;
    // Raw same-frame original source entity light references are carried only;
    // no final palette/color, no terrain AO replacement. Original source
    // directions and recipe checksums are bound to actor lifetime.
    uint lh=0x811c9dc5u,eh=0x811c9dc5u,word,frameBinding=0u,envBinding=0u;
    for(uint i=0u;i<15u;i++){
       if(!cimOpticalWord(Sampler0,ivec2(0),a[13]+i*5u,5u,word))return false;
       if(i==0u&&word!=0x43494c44u||i==1u&&word!=1u||i>=2u&&i<6u&&word!=a[14u+i])return false;
       if(i==12u)frameBinding=word;if(i==13u)envBinding=word;
       if(i<14u)lh=(lh^word)*0x01000193u;else if(word!=lh)return false;
    }
    for(uint i=0u;i<22u;i++){
       if(!cimOpticalWord(Sampler0,ivec2(0),a[14]+i*5u,5u,word))return false;
       if(i==0u&&word!=0x43494c4du||i==1u&&word!=1u||i==2u&&word!=1u||i==19u&&word!=envBinding)return false;
       if(i<21u)eh=(eh^word)*0x01000193u;else if(word!=eh)return false;
    }
    if(frameBinding==0u||envBinding==0u)return false;
    // Exact original source VM, validated runtime-zero barrier. Client computes
    // source pose; no source solved transform or matrix is transmitted.
    uint pose[144];vec3 pos;float yaw,scale;uint light;bool baby;
    if(!cimNativeEntityEvaluateRawPose(foot[17],Sampler0,h,CameraBlockPos,CameraOffset,rawState,pose,pos,yaw,scale,light,baby)||baby||scale!=1.)return false;
    uint restHash=0x811c9dc5u;
    for(uint i=0u;i<h.parts*9u;i++){
       if(!cimOpticalWord(Sampler0,ivec2(0),h.rest+i*5u,5u,word))return false;
       restHash=(restHash^word)*0x01000193u;
       if((i%9u<3u||i%9u>=6u)&&word!=pose[int(i)])return false;
    }
    if(restHash!=a[25])return false;
    uint j=a[2]*9u;mat4 root,local,combined;mat3 rn,ln,nn;
    if(!cimEntityNativeWrapperPose(foot[17],pos,yaw,scale,true,root,rn)||!cimEntityNativeLocalTransform(foot[17],uintBitsToFloat(uvec3(pose[int(j)],pose[int(j+1u)],pose[int(j+2u)])),uintBitsToFloat(uvec3(pose[int(j+3u)],pose[int(j+4u)],pose[int(j+5u)])),uintBitsToFloat(uvec3(pose[int(j+6u)],pose[int(j+7u)],pose[int(j+8u)])),local,ln)||!cimEntityNativeConcatPart(foot[17],root,rn,local,ln,combined,nn))return false;
    m=mat3(combined);origin=combined[3].xyz;
    return !any(isnan(origin))&&!any(isinf(origin))&&abs(determinant(m))>=1.e-10;
}
