// Original source ModelPart local translateAndRotate lowering. Exact JOML
// Quaternionf.rotationZYX order measured from original native class resource.
// Source CPU fixture native JOML original matrices are exact; GLSL device trig
// remains a separate qualification. Unit-scale original native parts admitted.
float cimEntityJomlCosFromSin(uint z,float s,float angle){
 float c=sqrt(cimSourceRoundStock(z,1.-cimSourceRoundStock(z,s*s)));
 float a=cimSourceRoundStock(z,angle+1.5707964);
 float d=cimSourceRoundStock(z,a/6.2831855);
 float t=cimSourceRoundStock(z,float(int(d))*6.2831855);
 float b=cimSourceRoundStock(z,a-t);if(b<0.)b=cimSourceRoundStock(z,6.2831855+b);
 return b>=3.1415927?-c:c;
}
vec4 cimEntityNativeQuaternionZYX(uint z,vec3 e){
 vec3 h=vec3(cimSourceRoundStock(z,e.x*.5),cimSourceRoundStock(z,e.y*.5),cimSourceRoundStock(z,e.z*.5));
 vec3 s=sin(h),c=vec3(cimEntityJomlCosFromSin(z,s.x,h.x),cimEntityJomlCosFromSin(z,s.y,h.y),cimEntityJomlCosFromSin(z,s.z,h.z));
 float cycz=cimSourceRoundStock(z,c.y*c.z),sysz=cimSourceRoundStock(z,s.y*s.z),sycz=cimSourceRoundStock(z,s.y*c.z),cysz=cimSourceRoundStock(z,c.y*s.z);
 return vec4(cimSourceRoundStock(z,cimSourceRoundStock(z,s.x*cycz)-cimSourceRoundStock(z,c.x*sysz)),
             cimSourceRoundStock(z,cimSourceRoundStock(z,c.x*sycz)+cimSourceRoundStock(z,s.x*cysz)),
             cimSourceRoundStock(z,cimSourceRoundStock(z,c.x*cysz)-cimSourceRoundStock(z,s.x*sycz)),
             cimSourceRoundStock(z,cimSourceRoundStock(z,c.x*cycz)+cimSourceRoundStock(z,s.x*sysz)));
}
bool cimEntityNativeLocalTransform(uint runtimeZero,vec3 pivot16,vec3 angles,vec3 scale,out mat4 localPose,out mat3 localNormal){
 if(runtimeZero!=0u||any(isnan(pivot16))||any(isinf(pivot16))||any(isnan(angles))||any(isinf(angles))||any(greaterThan(abs(angles),vec3(100000.)))||any(notEqual(scale,vec3(1))))return false;
 vec3 t=pivot16*.0625;localNormal=mat3(1.);
 if(any(notEqual(angles,vec3(0)))){
  vec4 q=cimEntityNativeQuaternionZYX(runtimeZero,angles);
  float ww=cimSourceRoundStock(runtimeZero,q.w*q.w),xx=cimSourceRoundStock(runtimeZero,q.x*q.x),yy=cimSourceRoundStock(runtimeZero,q.y*q.y),zz=cimSourceRoundStock(runtimeZero,q.z*q.z);
  float xy=cimSourceRoundStock(runtimeZero,q.x*q.y),xz=cimSourceRoundStock(runtimeZero,q.x*q.z),yz=cimSourceRoundStock(runtimeZero,q.y*q.z),xw=cimSourceRoundStock(runtimeZero,q.x*q.w),yw=cimSourceRoundStock(runtimeZero,q.y*q.w),zw=cimSourceRoundStock(runtimeZero,q.z*q.w);
  float m00=cimSourceRoundStock(runtimeZero,cimSourceRoundStock(runtimeZero,cimSourceRoundStock(runtimeZero,ww+xx)-yy)-zz);
  float m11=cimSourceRoundStock(runtimeZero,cimSourceRoundStock(runtimeZero,cimSourceRoundStock(runtimeZero,ww-xx)+yy)-zz);
  float m22=cimSourceRoundStock(runtimeZero,cimSourceRoundStock(runtimeZero,cimSourceRoundStock(runtimeZero,ww-xx)-yy)+zz);
  localNormal=mat3(m00,2.*cimSourceRoundStock(runtimeZero,xy+zw),2.*cimSourceRoundStock(runtimeZero,xz-yw),
                   2.*cimSourceRoundStock(runtimeZero,xy-zw),m11,2.*cimSourceRoundStock(runtimeZero,yz+xw),
                   2.*cimSourceRoundStock(runtimeZero,xz+yw),2.*cimSourceRoundStock(runtimeZero,yz-xw),m22);
 }
 localPose=mat4(vec4(localNormal[0],0),vec4(localNormal[1],0),vec4(localNormal[2],0),vec4(t,1));return true;
}
