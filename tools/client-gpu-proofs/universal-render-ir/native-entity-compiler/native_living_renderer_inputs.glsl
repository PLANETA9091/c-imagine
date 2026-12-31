// Original LivingEntityRenderer standard non-riding input branch, 1.21.1 source.
// Source virtual getBob scalar independently lowered from original class bytecode.
// All inputs compact raw native source primitive fields. Source rider/sleeping/
// custom renderer branches require their own original source admission.
float cimLivingSourceWrapDegrees(uint z,float a){
 float r=cimSourceRoundStock(z,a-cimSourceRoundStock(z,float(int(a/360.))*360.));
 if(r>=180.)r=cimSourceRoundStock(z,r-360.);if(r< -180.)r=cimSourceRoundStock(z,r+360.);return r;
}
float cimLivingSourceLerp(uint z,float t,float a,float b){return cimSourceRoundStock(z,a+cimSourceRoundStock(z,t*cimSourceRoundStock(z,b-a)));}
float cimLivingSourceRotLerp(uint z,float t,float a,float b){return cimSourceRoundStock(z,a+cimSourceRoundStock(z,t*cimLivingSourceWrapDegrees(z,cimSourceRoundStock(z,b-a))));}
bool cimLivingNativeSetupInputs(uint z,float partial,vec2 bodyYawCurrentOld,vec2 headYawCurrentOld,vec2 pitchCurrentOld,
 vec3 walkCurrentPositionSpeedOldSpeed,float scalarBob,bool sourceAlive,bool sourceRiding,bool sourceLivingVehicle,vec2 sourceVehicleBodyYawCurrentOld,bool sourceBaby,bool sourceUpsideDown,
 out uint args[5],out float bodyYaw){
 if(z!=0u||!cimSourceEntityFinite(partial)||partial<0.||partial>1.||sourceLivingVehicle&&!sourceRiding||any(greaterThan(abs(bodyYawCurrentOld),vec2(100000.)))||
    any(greaterThan(abs(headYawCurrentOld),vec2(100000.)))||any(greaterThan(abs(pitchCurrentOld),vec2(100000.)))||!cimSourceEntityFinite(scalarBob))return false;
 bodyYaw=cimLivingSourceRotLerp(z,partial,bodyYawCurrentOld.y,bodyYawCurrentOld.x);
 float head=cimLivingSourceRotLerp(z,partial,headYawCurrentOld.y,headYawCurrentOld.x);
 float relativeHead=cimSourceRoundStock(z,head-bodyYaw);
 if(sourceRiding&&sourceLivingVehicle){
  if(any(greaterThan(abs(sourceVehicleBodyYawCurrentOld),vec2(100000.))))return false;
  bodyYaw=cimLivingSourceRotLerp(z,partial,sourceVehicleBodyYawCurrentOld.y,sourceVehicleBodyYawCurrentOld.x);
  float limit=clamp(cimLivingSourceWrapDegrees(z,cimSourceRoundStock(z,head-bodyYaw)),-85.,85.);
  bodyYaw=cimSourceRoundStock(z,head-limit);
  if(cimSourceRoundStock(z,limit*limit)>2500.)bodyYaw=cimSourceRoundStock(z,bodyYaw+cimSourceRoundStock(z,limit*.2));
  relativeHead=cimSourceRoundStock(z,head-bodyYaw);
 }
 float pitch=cimLivingSourceLerp(z,partial,pitchCurrentOld.y,pitchCurrentOld.x);
 if(sourceUpsideDown){pitch=-pitch;relativeHead=-relativeHead;}relativeHead=cimLivingSourceWrapDegrees(z,relativeHead);
 float limbPos=0.,limbSpeed=0.;
 if(sourceAlive&&!sourceRiding){
  limbSpeed=cimLivingSourceLerp(z,partial,walkCurrentPositionSpeedOldSpeed.y,walkCurrentPositionSpeedOldSpeed.z);
  limbPos=cimSourceRoundStock(z,walkCurrentPositionSpeedOldSpeed.x-cimSourceRoundStock(z,walkCurrentPositionSpeedOldSpeed.z*cimSourceRoundStock(z,1.-partial)));
  if(sourceBaby)limbPos=cimSourceRoundStock(z,limbPos*3.);if(limbSpeed>1.)limbSpeed=1.;
 }
 if(!cimSourceEntityFinite(bodyYaw)||!cimSourceEntityFinite(limbPos)||!cimSourceEntityFinite(limbSpeed)||!cimSourceEntityFinite(relativeHead)||!cimSourceEntityFinite(pitch))return false;
 args[0]=floatBitsToUint(limbPos);args[1]=floatBitsToUint(limbSpeed);args[2]=floatBitsToUint(scalarBob);args[3]=floatBitsToUint(relativeHead);args[4]=floatBitsToUint(pitch);return true;
}
