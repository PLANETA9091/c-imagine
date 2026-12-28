#version 330
#extension GL_ARB_separate_shader_objects : require

// Original source screen's individual rasterized geometry, colors, UVs,
// texture-resource samples, GL draw order and depth/blend/scissor state.
uniform sampler2D RawSampler;
uniform sampler2D GeometrySampler;
uniform sampler2D ResourceSampler;
layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 RawSize;
    vec2 GeometrySize;
    vec2 ResourceSize;
};
layout(std140) uniform SurfaceConfig {
    vec2 GuiSize;
    float FrameTable;
    float TileCols;
    float TileRows;
};
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;
vec4 word(int i){int w=textureSize(GeometrySampler,0).x;return texelFetch(GeometrySampler,ivec2(i%w,i/w),0);}
uint number(int i){uvec4 b=uvec4(round(word(i)*255.0));return b.x|(b.y<<8u)|(b.z<<16u)|(b.w<<24u);}
float real(int i){return uintBitsToFloat(number(i));}
vec3 vertex(int i){return vec3(real(i),real(i+1),real(i+2));}
vec2 uv(int i){return vec2(real(i+4),real(i+5));}
vec4 color(int i){return word(i+3)*word(i+6);}
float edge(vec2 a,vec2 b,vec2 p){vec2 x=b-a,y=p-a;return x.x*y.y-x.y*y.x;}
// Shared triangle edges must evaluate with opposite signs, even when GPU
// floating-point rounding would otherwise produce two negative edges. Native
// rasterization also snaps screen coverage onto a subpixel lattice. Keep
// interpolation on original geometry; snap only the coverage test.
float sharedEdge(vec2 a,vec2 b,vec2 p){
    bool reverse=(a.x>b.x||(a.x==b.x&&a.y>b.y));
    return reverse?-edge(b,a,p):edge(a,b,p);
}
bool inside(float e,vec2 a,vec2 b){vec2 d=b-a;return e>0.0||(e==0.0&&(d.y<0.0||(d.y==0.0&&d.x>0.0)));}
void main(){
    ivec2 rawSize=textureSize(RawSampler,0);
    ivec2 xy=clamp(ivec2(texCoord*vec2(rawSize)),ivec2(0),rawSize-1);
    vec4 result=texelFetch(RawSampler,xy,0);
    vec2 gui=vec2(texCoord.x,1.0-texCoord.y)*GuiSize;
    vec2 coverageScale=vec2(rawSize)/GuiSize*256.0;
    vec2 coveragePoint=(vec2(xy.x,rawSize.y-1-xy.y)+0.5)*256.0;
    ivec2 tile=clamp(ivec2(floor(gui/16.0)),ivec2(0),ivec2(int(TileCols)-1,int(TileRows)-1));
    int list=int(number(int(FrameTable)+tile.y*int(TileCols)+tile.x));
    int count=int(number(list));float depth=1.0;
    for(int i=0;i<count&&i<128;i++){
        int base=int(number(list+1+i));uint flags=number(base);int kind=int(flags>>4u);
        vec4 clip=vec4(real(base+22),real(base+23),real(base+24),real(base+25));
        if(gui.x<clip.x||gui.y<clip.y||gui.x>=clip.z||gui.y>=clip.w)continue;
        vec3 a=vertex(base+1),b=vertex(base+8),c=vertex(base+15);
        vec2 ua=uv(base+1),ub=uv(base+8),uc=uv(base+15);
        vec4 ca=color(base+1),cb=color(base+8),cc=color(base+15);
        if(kind==4||kind==5){
            if(kind==5){ca=word(base+4);cb=word(base+11);cc=word(base+18);}
            // Actual source shader mixes two observed native directional lights
            // before per-vertex lightmap multiplication. Source normal floats
            // came from the normalized native NEW_ENTITY byte attribute.
            vec3 l0=vertex(base+44),l1=vertex(base+47);
            vec3 n0=vertex(base+35),n1=vertex(base+38),n2=vertex(base+41);
            ca.rgb*=min(1.0,(max(0.0,dot(l0,n0))+max(0.0,dot(l1,n0)))*0.6+0.4);
            cb.rgb*=min(1.0,(max(0.0,dot(l0,n1))+max(0.0,dot(l1,n1)))*0.6+0.4);
            cc.rgb*=min(1.0,(max(0.0,dot(l0,n2))+max(0.0,dot(l1,n2)))*0.6+0.4);
        }
        bool cached=(kind>=7&&kind<=10);
        if(cached){
            ca=word(base+4)*vec4(real(base+35),real(base+36),real(base+37),real(base+38));
            cb=word(base+11)*vec4(real(base+39),real(base+40),real(base+41),real(base+42));
            cc=word(base+18)*vec4(real(base+43),real(base+44),real(base+45),real(base+46));
        }
        float area=edge(a.xy,b.xy,c.xy);if(abs(area)<1e-8)continue;
        // Source front face CCW in window coordinates (GUI Y is inverted).
        if(((kind==4||kind==5)||(cached&&number(base+47)!=0u))&&area>=0.0)continue;
        vec4 la=word(base+7),lb=word(base+14),lc=word(base+21);
        if(area<0.0){vec4 tl=lb;lb=lc;lc=tl;vec3 t=b;b=c;c=t;vec2 tu=ub;ub=uc;uc=tu;vec4 tc=cb;cb=cc;cc=tc;area=-area;}
        float ea=edge(b.xy,c.xy,gui),eb=edge(c.xy,a.xy,gui),ec=edge(a.xy,b.xy,gui);
        vec2 sa=round(a.xy*coverageScale),sb=round(b.xy*coverageScale),sc=round(c.xy*coverageScale);
        if(sharedEdge(sa,sb,sc)<=0.0)continue;
        if(!inside(sharedEdge(sb,sc,coveragePoint),sb,sc)||!inside(sharedEdge(sc,sa,coveragePoint),sc,sa)||!inside(sharedEdge(sa,sb,coveragePoint),sa,sb))continue;
        vec3 w=vec3(ea,eb,ec)/area;
        float z=dot(w,vec3(a.z,b.z,c.z));if(kind==11){depth=z;continue;}bool depthTest=(flags&1u)!=0u;
        if(depthTest&&z>depth+1e-7)continue;
        vec4 src=ca*w.x+cb*w.y+cc*w.z;
        if(kind!=0){
            vec2 t=ua*w.x+ub*w.y+uc*w.z;
            ivec2 origin=ivec2(number(base+26),number(base+27));
            ivec2 size=ivec2(number(base+28),number(base+29));uint wrap=number(base+30);
            if((wrap&1u)!=0u)t.x=fract(t.x);if((wrap&2u)!=0u)t.y=fract(t.y);
            ivec2 at=clamp(ivec2(floor(t*vec2(size))),ivec2(0),size-1);
            vec4 texel=texelFetch(ResourceSampler,origin+at,0);
            if(kind==5&&texel.a<0.1)continue;
            if(kind==1)src=texel;else src*=texel;
        }
        vec4 modulate=vec4(real(base+31),real(base+32),real(base+33),real(base+34));
        if(kind>=3)src*=modulate;
        if(kind==5)src*=la*w.x+lb*w.y+lc*w.z;
        if(!cached&&kind!=5&&(kind<=1?src.a==0.0:src.a<0.1))continue;
        if(kind==8&&src.a<0.1||kind==9&&src.a<0.5)continue;
        if(kind<3)src*=modulate;
        if((flags&4u)!=0u){
            result.rgb=mix(result.rgb,src.rgb,src.a);
            result.a=src.a+((flags&8u)!=0u?0.0:result.a*(1.0-src.a));
        }else result=src;
        if(depthTest&&(flags&2u)!=0u)depth=z;
    }
    fragColor=result;
}
