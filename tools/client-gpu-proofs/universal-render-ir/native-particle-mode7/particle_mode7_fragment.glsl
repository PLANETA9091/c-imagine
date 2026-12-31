vec4 cimPGetView(uint i){if(i==0u)return uintBitsToFloat(gk0);if(i==1u)return uintBitsToFloat(gk1);if(i==2u)return uintBitsToFloat(gk3);if(i==3u)return uintBitsToFloat(gk4);if(i==4u)return uintBitsToFloat(gk5);if(i==5u)return uintBitsToFloat(gk6);if(i==6u)return uintBitsToFloat(gk7);if(i==7u)return uintBitsToFloat(gk8);return vec4(0);}
bool cimPDraw(){if(gk2.w!=7u)return false;uint cimPLaneStart=gk2.x&255u;CimPLifetimeHeader h=CimPLifetimeHeader(7u,(gk2.x>>8u)&255u,0u,ivec3(0),vec3(0),vec3(0),128u,32u,gk2.y&65535u,(gk2.x>>16u)&255u,gk2.y>>16u,gk2.z,ivec3(0),0u); // Vertex-validated immutable directory; no per-fragment rank/FNV header scan.
 if(h.count==0u||h.count>72u||h.mats==0u||h.mats>8u||h.end>15800u||h.mat<h.record+160u*h.count||h.pixels<h.mat+15u*h.mats||h.end<h.pixels||cimPLaneStart>=h.count)discard;vec4 near= inverse(ProjMat)*vec4(gkNdc,0.,1.);vec3 ray=near.xyz;if(abs(ray.z)<1.e-7)discard;float nearest=1.e20;vec4 best=vec4(0);vec3 hit=vec3(0);ivec2 bestLight=ivec2(0);
 for(uint i=0u;i<8u&&i+cimPLaneStart<h.count;i++){vec4 p=cimPGetView(i);if(p.w<=0.)continue;float t=p.z/ray.z;if(t<=0.||t>=nearest)continue;vec3 at=t*ray;vec2 q=(at.xy-p.xy)/p.w;if(any(greaterThan(abs(q),vec2(1))))continue;vec4 rgba;ivec2 light;if(!cimPMaterial(h,i+cimPLaneStart,q,rgba,light))continue;nearest=t;best=rgba;bestLight=light;hit=at;}
 if(nearest==1.e20)discard;vec4 clip=ProjMat*vec4(hit,1.);if(clip.w<=0.)discard;
#ifdef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
 float depth=clip.z/clip.w;
#else
 float depth=.5*clip.z/clip.w+.5;
#endif
 if(depth<0.||depth>1.)discard;gl_FragDepth=depth;
#ifdef OIT_ALPHA_ONLY
 #ifdef OIT_DEPTH_BOUNDS
 calculateDepthBounds(depth,best.a);
 #elif defined(OIT_ADDITIVE)
 discard;
 #elif defined(OIT_TRANSMITTANCE)
 cimNativeAddTransmittanceAtDepth(1.-best.a,depth);
 #else
 discard;
 #endif
#else
 vec3 pos=(inverse(ModelViewMat)*vec4(hit,1.)).xyz;
 vec4 color=apply_fog(best*sample_lightmap(Sampler2,bestLight),fog_spherical_distance(pos),fog_cylindrical_distance(pos),FogEnvironmentalStart,FogEnvironmentalEnd,FogRenderDistanceStart,FogRenderDistanceEnd,FogColor);
 #ifdef OIT_ACCUMULATE
 fragColor=cimNativeSampleColorAtDepth(color,depth);
 #else
 fragColor=color;
 #endif
#endif
 return true;}
