// Optional source-only continuation after original source state + independently
// witnessed target tracking clock. Caller must first verify source CIGA raw
// state FNV/lifecycle; no authority proof is invented by this shader.
// This helper intentionally permits only the same original state tick, not
// extrapolation of native previous/current walk, flap, yaw or position fields.
// Requires native_local_animation_clock.glsl exact stock Globals GameTime.
bool cimGikOriginalActorWithinTick(float gameTime,uint targetAnchorMod,uint sourceActorAge,uint sourceStateFNV,uint clockSourceStateFNV,
    uint partialSlot,uint lifecycleAgeBound,uint clockTrackingEpoch,uint admittedTrackingEpoch,bool exactAuthority,int mode,
    inout uint rawState[81],out float partialErrorBound){
    partialErrorBound=0.;
    if(mode==0)return true; // authoritative original held partial, unchanged
    if(mode!=1||!exactAuthority||clockTrackingEpoch==0u||clockTrackingEpoch!=admittedTrackingEpoch||lifecycleAgeBound>1u||
       sourceActorAge!=rawState[0]||sourceStateFNV!=rawState[80]||clockSourceStateFNV!=sourceStateFNV||partialSlot>=rawState[38]||partialSlot>=32u||rawState[39u+partialSlot]!=rawState[3])return false;
    CimNativeLocalClock c;
    if(!cimNativeLocalClockAt(gameTime,targetAnchorMod,sourceActorAge,0.,1u,c)||c.tickLow!=sourceActorAge||c.tickHigh!=sourceActorAge||c.nominalTick!=sourceActorAge||c.partial<.0025)return false;
    // Native float clock quantization is bounded, not exact original held
    // source fraction. Source primitive inputs and source tick remain as sent.
    rawState[3]=floatBitsToUint(c.partial);rawState[39u+partialSlot]=rawState[3];
    partialErrorBound=.0025;
    return true;
}
