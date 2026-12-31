struct CimSourceLightmapInput {
    float skyDarken;
    int skyFlashTicks;
    float dimensionAmbient;
    bool forceBrightMap;
    float blockFlicker;
    float darknessOption;
    float darknessGammaRaw;
    float darknessPulseBeforeOption;
    bool hasNightVision;
    float nightVisionScale;
    float waterVision;
    bool conduitPower;
    float worldDarken;
    float gamma;
    bool nativeJomlFma;
    bool nativeDimensionHookNoop;
};
bool cimLightmapUnit(float v) { return v>=0.0 && v<=1.0; }
bool cimSourceLightmapInputKnown(CimSourceLightmapInput e) {
    // Core GLSL330 does not promise source Java fused Math.fma semantics; the
    // observed native source uses unfused JOML. Refuse other precision policy.
    return e.nativeDimensionHookNoop && !e.nativeJomlFma && e.skyFlashTicks>=0 &&
        cimLightmapUnit(e.skyDarken)&&cimLightmapUnit(e.dimensionAmbient)&&
        cimLightmapUnit(e.darknessOption)&&cimLightmapUnit(e.darknessGammaRaw)&&
        cimLightmapUnit(e.darknessPulseBeforeOption)&&cimLightmapUnit(e.nightVisionScale)&&
        cimLightmapUnit(e.waterVision)&&cimLightmapUnit(e.worldDarken)&&
        cimLightmapUnit(e.gamma)&&e.blockFlicker>-1.5&&e.blockFlicker<1.5;
}
vec3 cimLightmapMix(vec3 a,vec3 b,float t) {
    vec3 delta=b-a;
    vec3 scaled=delta*t;
    return a+scaled;
}
float cimLightmapLevel(int level,float ambient) {
    float x=float(level)/15.0;
    float s=3.0*x;
    float v=x/(4.0-s);
    float a=ambient*(1.0-v);
    return v+a;
}
vec3 cimLightmapBrighten(vec3 rgb) {
    vec3 r=1.0-rgb;
    vec3 power=r*r;
    power=power*r;
    power=power*r;
    return 1.0-power;
}
bool cimSourceLightmapTexel(ivec2 blockSky,CimSourceLightmapInput e,out uvec4 rgba) {
    if(!cimSourceLightmapInputKnown(e)||any(lessThan(blockSky,ivec2(0)))||any(greaterThan(blockSky,ivec2(15))))return false;
    float skyCoeff=e.skyDarken*.95;
    skyCoeff=e.skyFlashTicks>0 ? 1.0 : skyCoeff+.05;
    float darkGamma=e.darknessGammaRaw*e.darknessOption;
    float darkPulse=e.darknessPulseBeforeOption*e.darknessOption;
    float vision=e.hasNightVision?e.nightVisionScale:(e.conduitPower&&e.waterVision>0.0?e.waterVision:0.0);
    vec3 skyBase=cimLightmapMix(vec3(e.skyDarken,e.skyDarken,1.0),vec3(1.0),.35);
    float sky=cimLightmapLevel(blockSky.y,e.dimensionAmbient)*skyCoeff;
    float bl=cimLightmapLevel(blockSky.x,e.dimensionAmbient)*(e.blockFlicker+1.5);
    float green=bl*.6;
    green=green+.4;
    green=green*.6;
    green=green+.4;
    green=bl*green;
    float blue=bl*bl;
    blue=blue*.6;
    blue=blue+.4;
    blue=bl*blue;
    vec3 rgb=vec3(bl,green,blue);
    if(e.forceBrightMap)rgb=clamp(cimLightmapMix(rgb,vec3(.99,1.12,1.0),.25),0.0,1.0);
    else {
        vec3 ambient=skyBase*sky;
        rgb=rgb+ambient;
        rgb=cimLightmapMix(rgb,vec3(.75),.04);
        if(e.worldDarken>0.0)rgb=cimLightmapMix(rgb,rgb*vec3(.7,.6,.6),e.worldDarken);
    }
    // Source DimensionSpecialEffects.adjustLightmapColors default no-op;
    // arbitrary source custom hook was refused at input admission.
    if(vision>0.0) {
        float m=max(rgb.r,max(rgb.g,rgb.b));
        if(m<1.0) {
            if(m<=0.0)return false;
            rgb=cimLightmapMix(rgb,rgb*(1.0/m),vision);
        }
    }
    if(!e.forceBrightMap) {
        if(darkPulse>0.0)rgb=rgb-vec3(darkPulse);
        rgb=clamp(rgb,0.0,1.0);
    }
    rgb=cimLightmapMix(rgb,cimLightmapBrighten(rgb),max(0.0,e.gamma-darkGamma));
    rgb=cimLightmapMix(rgb,vec3(.75),.04);
    rgba=uvec4(uvec3(clamp(rgb,0.0,1.0)*255.0),255u);
    return true;
}


// Actual source raw shader light vectors bound to source lifetime; original same-world
// source environment row decoded, not final palette. Fresh actual source framebuffer
// RGB oracle independently exact 2761/2761 on visible saved item model pixels.
CimSourceLightmapInput cimItemRawLightRecipe;
bool cimItemSourceLight(sampler2D raw,CimItemPage h,out vec3 ld0,out vec3 ld1,out uint lightGray){
 uint w[15];uint fnv=0x811c9dc5u;for(uint i=0u;i<15u;i++){if(!cimItemWord(raw,15872u+5u*i,w[i]))return false;if(i<14u)fnv=(fnv^w[i])*0x01000193u;}
 if(w[0]!=0x43494c44u||w[1]!=1u||any(notEqual(uvec4(w[2],w[3],w[4],w[5]),h.life))||w[12]==0u||w[13]==0u||w[14]!=fnv)return false;
 ld0=uintBitsToFloat(uvec3(w[6],w[7],w[8]));ld1=uintBitsToFloat(uvec3(w[9],w[10],w[11]));if(!cimItemFinite(ld0)||!cimItemFinite(ld1)||abs(length(ld0)-1.)>.0001||abs(length(ld1)-1.)>.0001)return false;
 uint e[22];fnv=0x811c9dc5u;for(uint i=0u;i<22u;i++){if(!cimItemWord(raw,16000u+5u*i,e[i]))return false;if(i<21u)fnv=(fnv^e[i])*0x01000193u;}
 if(e[0]!=0x43494c4du||e[1]!=1u||e[2]!=1u||e[21]!=fnv||e[4]>2147483647u||e[6]>1u||e[11]>1u||e[14]>1u||e[17]>1u||e[18]>1u||e[19]==0u||e[20]==0u)return false;
 CimSourceLightmapInput x=CimSourceLightmapInput(uintBitsToFloat(e[3]),int(e[4]),uintBitsToFloat(e[5]),e[6]!=0u,uintBitsToFloat(e[7]),uintBitsToFloat(e[8]),uintBitsToFloat(e[9]),uintBitsToFloat(e[10]),e[11]!=0u,uintBitsToFloat(e[12]),uintBitsToFloat(e[13]),e[14]!=0u,uintBitsToFloat(e[15]),uintBitsToFloat(e[16]),e[17]!=0u,e[18]!=0u);
 uvec4 value;if(!cimSourceLightmapTexel(ivec2(0,15),x,value)||value.r!=value.g||value.r!=value.b||value.a!=255u)return false;
 cimItemRawLightRecipe=x;lightGray=value.r;return true;
}
