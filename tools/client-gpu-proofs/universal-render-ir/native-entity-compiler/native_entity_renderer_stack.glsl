// Original source ordinary LivingEntityRenderer wrapper, source-qualified
// upright adult unit-scale model and no custom renderer rotation/scale override.
// Source verified 90 original native cube commands / 2,250 matrix words exact
// on CPU original native PoseStack. GPU trig/matrix precision remains a gate.
bool cimEntityNativeWrapperPose(uint z,vec3 sourceEntityRelativePosition,float bodyYaw,float sourceScale,
 bool supportedOrdinarySourceBranch,out mat4 pose,out mat3 normal){
 if(z!=0u||!supportedOrdinarySourceBranch||sourceScale!=1.||any(isnan(sourceEntityRelativePosition))||any(isinf(sourceEntityRelativePosition))||!cimSourceEntityFinite(bodyYaw)||abs(bodyYaw)>100000.)return false;
 float a=cimSourceRoundStock(z,cimSourceRoundStock(z,180.-bodyYaw)*.017453292);
 vec3 b=cimStockItemNativeBasis(a,z);
 normal=mat3(-b.x,-0.,b.y, -0.,-b.z,-0., b.y,0.,b.x);
 vec3 t=sourceEntityRelativePosition+vec3(0.,cimSourceRoundStock(z,b.z*1.501),0.);
 pose=mat4(vec4(normal[0],0),vec4(normal[1],0),vec4(normal[2],0),vec4(t,1.));return true;
}
float cimEntityNativeDot3(uint z,vec3 a,vec3 b){
 return cimSourceRoundStock(z,cimSourceRoundStock(z,a.x*b.x)+cimSourceRoundStock(z,cimSourceRoundStock(z,a.y*b.y)+cimSourceRoundStock(z,a.z*b.z)));
}
vec3 cimEntityNativeMulDirection(uint z,mat3 a,vec3 b){
 return vec3(cimEntityNativeDot3(z,vec3(a[0].x,a[1].x,a[2].x),b),
             cimEntityNativeDot3(z,vec3(a[0].y,a[1].y,a[2].y),b),
             cimEntityNativeDot3(z,vec3(a[0].z,a[1].z,a[2].z),b));
}
bool cimEntityNativeConcatPart(uint z,mat4 parentPose,mat3 parentNormal,mat4 localPose,mat3 localNormal,out mat4 pose,out mat3 normal){
 if(z!=0u)return false;
 mat3 parent3=mat3(parentPose);vec3 t=cimEntityNativeMulDirection(z,parent3,localPose[3].xyz)+parentPose[3].xyz;
 pose=mat4(vec4(cimEntityNativeMulDirection(z,parent3,localPose[0].xyz),0.),
           vec4(cimEntityNativeMulDirection(z,parent3,localPose[1].xyz),0.),
           vec4(cimEntityNativeMulDirection(z,parent3,localPose[2].xyz),0.),vec4(t,1.));
 normal=mat3(cimEntityNativeMulDirection(z,parentNormal,localNormal[0]),cimEntityNativeMulDirection(z,parentNormal,localNormal[1]),cimEntityNativeMulDirection(z,parentNormal,localNormal[2]));return true;
}
