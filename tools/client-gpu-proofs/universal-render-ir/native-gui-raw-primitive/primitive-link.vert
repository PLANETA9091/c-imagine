#version 330
layout(location=0) in vec3 Position;
uniform mat4 Pose;
uniform ivec4 Bounds;
uniform int Z;
uniform uint Mode;
uniform uint ColorA,ColorB;
uniform vec4 UV;
out vec4 c;
out vec2 uv0;
// Generic original 1.21.1 GuiGraphics primitive operator, not a screen id or
// baked output mesh. Source program provides its raw logical operands, exact
// source pose, original resource identity, and source render state separately.
// Actual source native JOML ordinary nonfused transform uses nested RHS order.
// Target driver arithmetic still requires native visual equivalence admission.
#ifndef CIM_NATIVE_GUI_RAW_PRIMITIVE
#define CIM_NATIVE_GUI_RAW_PRIMITIVE
const uint CIM_GUI_FILL=1u,CIM_GUI_GRADIENT=2u,CIM_GUI_BLIT=3u;
struct CimGuiPrimitive {
    uint opcode;
    ivec4 logicalXYXY; // x1,y1,x2,y2, original raw API integer arguments
    int z;
    uint argbA,argbB;
    vec4 uuvv; // original source raw float UV bounds (u1,u2,v1,v2)
    mat4 pose;
};
struct CimGuiRawVertex {vec3 p;vec4 rgba;vec2 uv;};
vec4 cimGuiARGB(uint a){
    return vec4((a>>16u)&255u,(a>>8u)&255u,a&255u,a>>24u)/255.;
}
float cimGuiNativePositionRow(vec4 r,vec3 p){
    float z=r.z*p.z;z=z+r.w;
    float y=r.y*p.y;y=y+z;
    float x=r.x*p.x;x=x+y;
    return x;
}
vec3 cimGuiNativePose(mat4 m,vec3 p){
    return vec3(cimGuiNativePositionRow(vec4(m[0].x,m[1].x,m[2].x,m[3].x),p),
      cimGuiNativePositionRow(vec4(m[0].y,m[1].y,m[2].y,m[3].y),p),
      cimGuiNativePositionRow(vec4(m[0].z,m[1].z,m[2].z,m[3].z),p));
}
bool cimGuiRawPrimitiveVertex(CimGuiPrimitive p,uint vertex,out CimGuiRawVertex v){
    if(vertex>=4u||p.opcode<1u||p.opcode>3u)return false;
    ivec2 a=p.logicalXYXY.xy,b=p.logicalXYXY.zw;
    if(p.opcode==CIM_GUI_FILL){ivec2 lo=min(a,b);a=max(a,b);b=lo;} // native fill sorts descending
    bool right=vertex>=2u,bottom=vertex==1u||vertex==2u;
    vec3 loc=vec3(float(right?b.x:a.x),float(bottom?b.y:a.y),float(p.z));
    v.p=cimGuiNativePose(p.pose,loc);v.rgba=vec4(1.);v.uv=vec2(0.);
    if(p.opcode==CIM_GUI_FILL)v.rgba=cimGuiARGB(p.argbA);
    if(p.opcode==CIM_GUI_GRADIENT)v.rgba=cimGuiARGB(bottom?p.argbB:p.argbA);
    if(p.opcode==CIM_GUI_BLIT)v.uv=vec2(right?p.uuvv.y:p.uuvv.x,bottom?p.uuvv.w:p.uuvv.z);
    return !any(isnan(v.p))&&!any(isinf(v.p))&&!any(isnan(v.uv))&&!any(isinf(v.uv));
}
// Source raw clip semantic. Physical rectangle follows native lower-left GL
// scissor mapping, no source output mask. Nested logical intersection is
// independent of screen/provider identity.
ivec4 cimGuiClipIntersect(ivec4 a,ivec4 b){return ivec4(max(a.xy,b.xy),min(a.zw,b.zw));}
ivec4 cimGuiNativeScissor(ivec4 logicalRect,float guiScale,int framebufferHeight){
    ivec2 lo=ivec2(vec2(logicalRect.xy)*guiScale);
    int y=int(float(framebufferHeight)-float(logicalRect.w)*guiScale);
    ivec2 span=max(ivec2(0),ivec2(vec2(logicalRect.zw-logicalRect.xy)*guiScale));
    return ivec4(lo.x,y,span);
}
// Original general raw logical widget/slot hover. No screen name or layout
// count; original event provider remains authoritative for click/action.
bool cimGuiWidgetHovered(vec2 pointer,ivec4 bounds,bool enabled,bool visible){
    return enabled&&visible&&all(greaterThanEqual(pointer,vec2(bounds.xy)))&&all(lessThan(pointer,vec2(bounds.xy)+vec2(bounds.zw)));
}
bool cimGuiSlotHovered(vec2 pointer,ivec2 guiOrigin,ivec2 slotLocal,bool enabled){
    vec2 p=pointer-vec2(guiOrigin),s=vec2(slotLocal);
    return enabled&&all(greaterThanEqual(p,s-1.))&&all(lessThan(p,s+17.));
}
#endif
void main(){CimGuiPrimitive p=CimGuiPrimitive(Mode,Bounds,Z,ColorA,ColorB,UV,Pose);CimGuiRawVertex v;if(!cimGuiRawPrimitiveVertex(p,uint(gl_VertexID)&3u,v)){gl_Position=vec4(2.);c=vec4(0.);uv0=vec2(0.);return;}gl_Position=vec4(v.p,1.);c=v.rgba;uv0=v.uv;}
