layout(location=4) flat out vec4 cimPView[8];layout(location=12) flat out uint cimPActive;layout(location=13) noperspective out vec2 cimPNdc;
bool cimPRender(){cimPActive=0u;cimPNdc=vec2(0);for(int i=0;i<8;i++)cimPView[i]=vec4(0);if(!cimPMarker())return false;
 cimPActive=1u;vertexColor=vec4(1);texCoord0=UV0;sphericalVertexDistance=0.;cylindricalVertexDistance=0.;gl_Position=vec4(2.,2.,2.,1.);CimPLifetimeHeader h;if(!cimPHeader(h))return true;
 float dt=GameTime*24000.-float(h.anchor);if(dt<-.0025)dt+=24000.;if(dt<-.0025||dt>65.)return true;dt=max(dt,0.);
 vec2 lower=vec2(1.e20),upper=vec2(-1.e20);vec3 root=vec3(h.origin-CameraBlockPos)+CameraOffset;
 for(uint i=0u;i<h.count;i++){vec3 p;float size;if(!cimPCenter(h,i,dt,p,size))continue;vec3 view=(ModelViewMat*vec4(root+p,1.)).xyz;vec4 clip=ProjMat*vec4(view,1.);if(clip.w<=.01)continue;cimPView[i]=vec4(view,size);vec4 a=ProjMat*vec4(view+vec3(-size,-size,0),1),b=ProjMat*vec4(view+vec3(size,size,0),1);if(a.w<=.01||b.w<=.01)continue;lower=min(lower,min(a.xy/a.w,b.xy/b.w));upper=max(upper,max(a.xy/a.w,b.xy/b.w));}
 if(any(greaterThan(lower,upper)))return true;lower=max(lower-vec2(.001),vec2(-1));upper=min(upper+vec2(.001),vec2(1));if(any(greaterThan(lower,upper)))return true;cimPNdc=mix(lower,upper,vec2(UV0.x,1.-UV0.y));gl_Position=vec4(cimPNdc,0.,1.);return true;}
