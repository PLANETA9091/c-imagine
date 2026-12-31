layout(location=4) flat in vec4 cimPView[8];layout(location=12) flat in uint cimPActive;layout(location=13) noperspective in vec2 cimPNdc;layout(location=14) flat in uint cimPLaneStart;
bool cimPDraw(){if(cimPActive==0u)return false;if(cimPActive==2u){fragColor=vec4(0.,1.,1.,1.);gl_FragDepth=gl_FragCoord.z;return true;}CimPLifetimeHeader h;if(!cimPHeader(h))discard;vec4 near= inverse(ProjMat)*vec4(cimPNdc,0.,1.);vec3 ray=near.xyz;if(abs(ray.z)<1.e-7)discard;float nearest=1.e20;vec4 best=vec4(0);vec3 hit=vec3(0);ivec2 bestLight=ivec2(0);
 for(uint i=0u;i<8u&&i+cimPLaneStart<h.count;i++){vec4 p=cimPView[i];if(p.w<=0.)continue;float t=p.z/ray.z;if(t<=0.||t>=nearest)continue;vec3 at=t*ray;vec2 q=(at.xy-p.xy)/p.w;if(any(greaterThan(abs(q),vec2(1))))continue;vec4 rgba;ivec2 light;if(!cimPMaterial(h,i+cimPLaneStart,q,rgba,light))continue;nearest=t;best=rgba;bestLight=light;hit=at;}
 if(nearest==1.e20)discard;vec4 clip=ProjMat*vec4(hit,1.);if(clip.w<=0.)discard;
#ifdef RENDERPEARL_DEPTH_IS_ZERO_TO_ONE
 float depth=clip.z/clip.w;
#else
 float depth=.5*clip.z/clip.w+.5;
#endif
 if(depth<0.||depth>1.)discard;gl_FragDepth=depth;vec3 pos=(inverse(ModelViewMat)*vec4(hit,1.)).xyz;fragColor=apply_fog(best*sample_lightmap(Sampler2,bestLight),fog_spherical_distance(pos),fog_cylindrical_distance(pos),FogEnvironmentalStart,FogEnvironmentalEnd,FogRenderDistanceStart,FogRenderDistanceEnd,FogColor);return true;}
