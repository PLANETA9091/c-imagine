// Actual stock 26.3 Globals GameTime = ((ClientLevel.getGameTime()%24000)
// + worldPartialTicks)/24000 as Java float. It is not day time and not a
// persistent local texture lifetime clock. Original source phase must be
// explicitly anchored; generation/tracking must guarantee freshness.
// A shader alone cannot detect an entire modulo wrap or world rejoin.
struct CimNativeLocalClock{uint tickLow;uint tickHigh;uint nominalTick;float partial;};
bool cimNativeLocalClockAt(float gameTime,uint targetAnchorMod,uint sourcePhaseTick,float sourcePhaseFraction,uint horizon,out CimNativeLocalClock c){
 // Actual Java float uniform loses up to ~0.002 ticks on tested domain.
 // Conservative interval prevents claiming exact discrete frame at ambiguous
 // boundary. Caller may use exact frame if both possible ticks agree.
 const float eps=.0025;
 if(isnan(gameTime)||isinf(gameTime)||gameTime<0.||gameTime>1.||targetAnchorMod>=24000u||horizon==0u||horizon>6000u||sourcePhaseTick>0xffffffffu-horizon-2u||isnan(sourcePhaseFraction)||sourcePhaseFraction<0.||sourcePhaseFraction>=1.)return false;
 float dt=gameTime*24000.-float(targetAnchorMod);
 if(dt< -eps)dt+=24000.;
 if(dt>24000.-eps)dt-=24000.;
 if(dt< -eps||dt>float(horizon)+eps)return false;
 float p=max(0.,dt)+sourcePhaseFraction;
 float nominal=floor(p),lo=floor(max(0.,p-eps)),hi=floor(p+eps);
 c=CimNativeLocalClock(sourcePhaseTick+uint(lo),sourcePhaseTick+uint(hi),sourcePhaseTick+uint(nominal),p-nominal);
 return true;
}
