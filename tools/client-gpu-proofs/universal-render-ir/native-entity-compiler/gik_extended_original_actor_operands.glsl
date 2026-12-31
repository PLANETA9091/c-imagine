// Original typed native model/attachment operands ABI6/mode6. Same CIJ1
// local rigid geometry and generic fragment ray as ordinary source objects.
// This source-only material QA domain refuses active vehicle branches,
// unsupported nonuniform/nonidentity item transforms and unknown source ops.
bool cimGikExtRead(uint off,out uint w){return cimOpticalWord(Sampler0,ivec2(0),off,5u,w);}
float cimGikExtSin(uint z,float x){float q=cimSourceRoundStock(z,x*10430.378);return uintBitsToFloat(cimStockItemSineBits(uint(int(q))&65535u));}
float cimGikExtLerp(uint z,float a,float b,float t){if(t<0.)return a;if(t>1.)return b;return cimLivingSourceLerp(z,t,a,b);}
bool cimGikExtCompose(uint z,inout mat4 p,inout mat3 n,mat3 local,mat3 normal,vec3 t){mat4 pp;mat3 nn;if(!cimEntityNativeConcatPart(z,p,n,mat4(vec4(local[0],0),vec4(local[1],0),vec4(local[2],0),vec4(t,1.)),normal,pp,nn))return false;p=pp;n=nn;return true;}
bool cimGikExtTranslation(uint z,inout mat4 p,inout mat3 n,vec3 x){return cimGikExtCompose(z,p,n,mat3(1.),mat3(1.),x);}
bool cimGikExtAxis(uint z,inout mat4 p,inout mat3 n,uint axis,float degrees){
    if(axis>1u||!cimSourceEntityFinite(degrees))return false;
    vec3 b=cimStockItemNativeBasis(cimSourceRoundStock(z,degrees*.017453292),z);
    mat3 m=axis==0u?mat3(b.z,0.,0.,0.,b.x,b.y,0.,-b.y,b.x):mat3(b.x,0.,-b.y,0.,b.z,0.,b.y,0.,b.x);
    return cimGikExtCompose(z,p,n,m,m,vec3(0.));
}
bool cimGikExtScale(uint z,inout mat4 p,inout mat3 n,vec3 s){
    if(any(isnan(s))||any(isinf(s))||any(lessThanEqual(abs(s),vec3(0)))||any(notEqual(abs(s),vec3(abs(s.x)))))return false;
    mat3 m=mat3(s.x,0.,0.,0.,s.y,0.,0.,0.,s.z),nn=mat3(sign(s.x),0.,0.,0.,sign(s.y),0.,0.,0.,sign(s.z));
    return cimGikExtCompose(z,p,n,m,nn,vec3(0.));
}
bool cimGenericExtendedActorTransform(uint foot[40],uint immutableEnd,out mat3 m,out vec3 origin){
    m=mat3(1.);origin=vec3(0.);
    if(foot[1]!=6u||foot[33]!=6u||foot[34]!=1u||foot[38]!=10000u||immutableEnd>10000u)return false;
    for(uint i=11u;i<29u;i++)if(foot[i]!=0u)return false;
    uint h[32],hash=0x811c9dc5u;for(uint i=0u;i<32u;i++){if(!cimGikExtRead(10000u+i*5u,h[i]))return false;if(i<31u)hash=(hash^h[i])*0x01000193u;}
    if(h[0]!=0x43494758u||h[1]!=1u||h[31]!=hash||h[3]==0u||h[3]>16u||h[2]>=h[3]||h[4]!=10160u||h[5]!=h[4]+h[3]*45u||h[6]==0u||h[6]>64u||h[14]!=h[5]+h[6]*60u||h[8]!=h[14]+120u||h[9]!=96u||h[10]!=h[8]+480u||h[11]!=h[10]+75u||h[12]!=h[11]+110u||h[12]>15000u||h[13]>1u||h[15]>2u)return false;
    if(any(notEqual(uvec4(h[16],h[17],h[18],h[19]),uvec4(foot[7],foot[8],foot[9],foot[10])))||all(equal(uvec4(h[20],h[21],h[22],h[23]),uvec4(0u)))||h[24]!=foot[36]||h[26]!=foot[6]||h[27]!=foot[4]||h[28]==0u||h[29]==0u||h[30]!=foot[37])return false;
    uint st[96];hash=0x811c9dc5u;for(uint i=0u;i<96u;i++){if(!cimGikExtRead(h[8]+i*5u,st[i]))return false;if(i<95u)hash=(hash^st[i])*0x01000193u;}
    if(st[95]!=hash||st[0]>0x7fffffffu||st[1]==0u||st[2]==0u||st[4]>0x00f000f0u||(st[4]&0xff0fff0fu)!=0u||st[5]!=655360u||st[8]!=0x3f800000u||st[31]>1u||st[32]==0u||st[32]>32u||st[65]!=0u||st[74]!=h[30]||any(notEqual(uvec4(st[66],st[67],st[68],st[69]),uvec4(h[20],h[21],h[22],h[23])))||any(notEqual(uvec4(st[70],st[71],st[72],st[73]),uvec4(h[16],h[17],h[18],h[19]))))return false;
    for(uint i=33u+st[32];i<65u;i++)if(st[i]!=0u)return false;for(uint i=75u;i<95u;i++)if(st[i]!=0u)return false;
    uint z=foot[17];float partial=uintBitsToFloat(st[3]);if(!cimSourceEntityFinite(partial)||partial<0.||partial>1.)return false;
    uint pose[144];hash=0x811c9dc5u;for(uint i=0u;i<h[3]*9u;i++){if(!cimGikExtRead(h[4]+5u*i,pose[int(i)]))return false;hash=(hash^pose[int(i)])*0x01000193u;}
    if(hash!=h[25])return false;uint visible=(1u<<h[3])-1u;hash=0x811c9dc5u;
    for(uint i=0u;i<h[6];i++){
       uint op[12];for(uint k=0u;k<12u;k++){if(!cimGikExtRead(h[5]+(i*12u+k)*5u,op[k]))return false;hash=(hash^op[k])*0x01000193u;}
       if(op[0]==1u){if(op[1]>=h[3]*9u||op[1]%9u<3u||op[1]%9u>5u||op[2]>=st[32])return false;float x=cimSourceRoundStock(z,uintBitsToFloat(st[33u+op[2]])*uintBitsToFloat(op[3]));if(!cimSourceEntityFinite(x))return false;pose[int(op[1])]=floatBitsToUint(x);}
       else if(op[0]==2u){if(op[1]>=h[3]*9u||op[1]%9u!=0u||op[2]>=st[32]||op[3]>=st[32])return false;float y=cimLivingSourceRotLerp(z,partial,uintBitsToFloat(st[33u+op[2]]),uintBitsToFloat(st[33u+op[3]]));float a=cimSourceRoundStock(z,-y*uintBitsToFloat(op[4]));if(!cimSourceEntityFinite(a))return false;pose[int(op[1]+3u)]=floatBitsToUint(0.);pose[int(op[1]+4u)]=floatBitsToUint(a);pose[int(op[1]+5u)]=floatBitsToUint(0.);}
       else if(op[0]==3u){if(op[1]>=h[3]||op[2]>=h[3])return false;for(uint j=0u;j<9u;j++)pose[int(op[1]*9u+j)]=pose[int(op[2]*9u+j)];}
       else if(op[0]==4u){if(op[1]>=h[3]||op[2]>=st[32]||op[3]==0u||op[4]>1u)return false;bool on=((st[33u+op[2]]&op[3])!=0u)!=(op[4]!=0u);if(on)visible|=1u<<op[1];else visible&=~(1u<<op[1]);}
       else if(op[0]==5u){if(op[1]>=h[3]||op[2]>=st[32]||op[3]>=st[32]||op[4]>1u||st[33u+op[2]]!=0u)return false; // original inactive paddle source branch, active controller authority separate
          float t=0.;float x=cimGikExtLerp(z,uintBitsToFloat(op[5]),uintBitsToFloat(op[6]),cimSourceRoundStock(z,cimSourceRoundStock(z,cimGikExtSin(z,-t)+1.)*.5));
          float y=cimGikExtLerp(z,uintBitsToFloat(op[7]),uintBitsToFloat(op[8]),cimSourceRoundStock(z,cimSourceRoundStock(z,cimGikExtSin(z,cimSourceRoundStock(z,-t+1.))+1.)*.5));if(op[4]==1u)y=cimSourceRoundStock(z,uintBitsToFloat(op[9])-y);if(!cimSourceEntityFinite(x)||!cimSourceEntityFinite(y))return false;pose[int(op[1]*9u+3u)]=floatBitsToUint(x);pose[int(op[1]*9u+4u)]=floatBitsToUint(y);}
       else if(op[0]==6u){if(op[1]>=h[3])return false;visible&=~(1u<<op[1]);}
       else return false;
    }
    if(hash!=h[7])return false;
    uint att[24];hash=0x811c9dc5u;for(uint i=0u;i<24u;i++){if(!cimGikExtRead(h[14]+i*5u,att[i]))return false;if(i<23u)hash=(hash^att[i])*0x01000193u;}
    if(att[23]!=hash||att[0]!=0x43494749u||att[1]!=1u||att[2]!=h[15]||att[3]>1u||att[4]>1u||att[17]>1u||att[21]>1u||att[22]!=0u)return false;
    if(h[15]==0u){if((visible&(1u<<h[2]))==0u||foot[29]!=0u)return false;for(uint i=3u;i<23u;i++)if(att[i]!=0u)return false;}
    else{if(foot[29]!=1u||att[18]==0u||att[19]==0u||att[17]!=0u&&att[20]==0u)return false;for(uint i=5u;i<8u;i++)if(att[i]!=0u)return false;for(uint i=14u;i<17u;i++)if(att[i]!=0u)return false;if(att[11]!=att[12]||att[11]!=att[13]||uintBitsToFloat(att[11])<=0.)return false;if(h[15]==2u&&att[3]!=0u)return false;}
    // Same-frame original raw native light direction + LightTexture recipe
    // source authority, validated here but never final color transport.
    uint lh=0x811c9dc5u,eh=0x811c9dc5u,v,env=0u;
    for(uint i=0u;i<15u;i++){if(!cimGikExtRead(h[10]+5u*i,v))return false;if(i==0u&&v!=0x43494c44u||i==1u&&v!=1u||i>=2u&&i<6u&&v!=h[i+14u])return false;if(i==13u)env=v;if(i<14u)lh=(lh^v)*0x01000193u;else if(v!=lh)return false;}
    for(uint i=0u;i<22u;i++){if(!cimGikExtRead(h[11]+5u*i,v))return false;if(i==0u&&v!=0x43494c4du||i==1u&&v!=1u||i==2u&&v!=1u||i==19u&&v!=env)return false;if(i<21u)eh=(eh^v)*0x01000193u;else if(v!=eh)return false;}if(env==0u)return false;
    ivec3 pi=ivec3(st[9],st[10],st[11])-CameraBlockPos,ci=ivec3(st[15],st[16],st[17])-CameraBlockPos;vec3 pf=uintBitsToFloat(uvec3(st[12],st[13],st[14])),cf=uintBitsToFloat(uvec3(st[18],st[19],st[20]));
    if(any(greaterThan(abs(pi),ivec3(32768)))||any(greaterThan(abs(ci),ivec3(32768)))||any(isnan(pf))||any(isnan(cf))||any(lessThan(pf,vec3(0)))||any(greaterThanEqual(pf,vec3(1)))||any(lessThan(cf,vec3(0)))||any(greaterThanEqual(cf,vec3(1))))return false;
    vec3 pos=mix(vec3(pi)+pf+CameraOffset,vec3(ci)+cf+CameraOffset,partial);mat4 p,local;mat3 n,ln;
    if(h[13]==0u){if(st[1]<st[23]||float(st[1]-st[23])+partial<5.)return false;float yaw=cimLivingSourceRotLerp(z,partial,uintBitsToFloat(st[7]),uintBitsToFloat(st[6]));if(!cimEntityNativeWrapperPose(z,pos,yaw,1.,true,p,n))return false;}
    else{if(float(int(st[24]))-partial>0.||abs(cimLivingSourceLerp(z,partial,uintBitsToFloat(st[27]),uintBitsToFloat(st[28])))>=1.e-5||st[29]!=3u)return false;float yaw=cimLivingSourceRotLerp(z,partial,uintBitsToFloat(st[22]),uintBitsToFloat(st[21]));// Preserve source-authoritative translation independently of the mutable
       // native orientation chain. Actual stock native map shader readback
       // proved the indexed dynamic p[3] initializer was discarded for this
       // root mode by the full game driver path, despite exact isolated GL.
       // Source operations after root translation are rotations and scale
       // only; all local translation is composed separately below.
       p=mat4(1.);n=mat3(1.);
       if(!cimGikExtAxis(z,p,n,1u,180.-yaw)||!cimGikExtScale(z,p,n,vec3(-1,-1,1))||!cimGikExtAxis(z,p,n,1u,90.))return false;}
    uint j=h[2]*9u;if(!cimEntityNativeLocalTransform(z,uintBitsToFloat(uvec3(pose[int(j)],pose[int(j+1u)],pose[int(j+2u)])),uintBitsToFloat(uvec3(pose[int(j+3u)],pose[int(j+4u)],pose[int(j+5u)])),uintBitsToFloat(uvec3(pose[int(j+6u)],pose[int(j+7u)],pose[int(j+8u)])),local,ln))return false;
    mat4 combined;mat3 nn;if(!cimEntityNativeConcatPart(z,p,n,local,ln,combined,nn))return false;
    if(h[13]==1u){
        // Native source parent/local operation order: root authoritative
        // position + original identity-local .375 translation first, then
        // original rotated local part translation + that parent translation.
        // Do not store camera-relative position in an indexed mutable
        // matrix before the orientation operations. No source output matrix.
        if(h[15]!=0u)return false; // no admitted vehicle equipment-layer source operation yet
        m=mat3(combined);
        origin=cimEntityNativeMulDirection(z,mat3(p),local[3].xyz)+(pos+vec3(0,.375,0));
        return !any(isnan(origin))&&!any(isinf(origin))&&abs(determinant(m))>=1.e-10;
    }
    p=combined;n=nn;
    if(h[15]==1u){if(!cimGikExtAxis(z,p,n,0u,-90.)||!cimGikExtAxis(z,p,n,1u,180.)||!cimGikExtTranslation(z,p,n,vec3(att[3]==1u?-.0625:.0625,.125,-.625)))return false;}
    else if(h[15]==2u){if(!cimGikExtTranslation(z,p,n,vec3(0,-.25,0))||!cimGikExtAxis(z,p,n,1u,180.)||!cimGikExtScale(z,p,n,vec3(.625,-.625,-.625)))return false;}
    if(h[15]!=0u){if(att[4]==0u){vec3 t=uintBitsToFloat(uvec3(att[8],att[9],att[10]));if(att[3]!=0u)t.x=-t.x;if(!cimGikExtTranslation(z,p,n,t)||!cimGikExtScale(z,p,n,vec3(uintBitsToFloat(att[11]))))return false;}else if(any(notEqual(uvec3(att[8],att[9],att[10]),uvec3(0u)))||att[11]!=0x3f800000u)return false;if(!cimGikExtTranslation(z,p,n,vec3(-.5)))return false;}
    m=mat3(p);origin=p[3].xyz;return !any(isnan(origin))&&!any(isinf(origin))&&abs(determinant(m))>=1.e-10;
}
