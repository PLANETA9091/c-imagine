#version 330
#extension GL_ARB_separate_shader_objects : require

// Actual source GUI triangles; data texels contain vertices and indices, not
// rasterized source artwork. Only the current tile's source draws are read.
uniform sampler2D RawSampler;
uniform sampler2D BlurredSampler;
uniform sampler2D DepthSampler;
uniform sampler2D GeometrySampler;
uniform sampler2D GlyphSampler;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 RawSize;
    vec2 BlurredSize;
    vec2 DepthSize;
    vec2 GeometrySize;
    vec2 GlyphSize;
};
layout(std140) uniform PonderPrimitiveConfig {
    vec2 GuiSize;
    float FrameTable;
    float TileCols;
    float TileRows;
    float DepthLow;
    float DepthHigh;
    float BackgroundGain;
    float Distance;
    float DepthCompression;
    float FarPlane;
};
layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

vec4 word(int i) {
    int w = textureSize(GeometrySampler,0).x;
    return texelFetch(GeometrySampler,ivec2(i % w,i / w),0);
}
uint number(int i) {
    uvec4 b = uvec4(round(word(i)*255.0));
    return b.x | (b.y<<8u) | (b.z<<16u) | (b.w<<24u);
}
float real(int i) {return uintBitsToFloat(number(i));}
vec3 vertex(int i) {return vec3(real(i),real(i+1),real(i+2));}
float edge(vec2 a,vec2 b,vec2 p) {
    vec2 x=b-a,y=p-a;
    return x.x*y.y-x.y*y.x;
}
bool inside(float e,vec2 a,vec2 b) {
    vec2 d=b-a;
    return e>0.0 || (e==0.0 && (d.y<0.0 || (d.y==0.0 && d.x>0.0)));
}
float reverseDepth(float z) {
    float depth=Distance-(z-200.0)*DepthCompression;
    return (0.05*FarPlane/depth-0.05)/(FarPlane-0.05);
}
void main() {
    ivec2 size=textureSize(RawSampler,0);
    ivec2 p=clamp(ivec2(texCoord*vec2(size)),ivec2(0),size-1);
    vec4 raw=texelFetch(RawSampler,p,0);
    float worldDepth=texelFetch(DepthSampler,p,0).r;
    bool board=worldDepth>=DepthLow && worldDepth<=DepthHigh;
    vec4 blurred=texelFetch(BlurredSampler,p,0);
    vec4 outColor=board?raw:vec4(blurred.rgb*BackgroundGain,blurred.a);
    float testDepth=board?worldDepth:0.0;
    float shadowDepth=1.0;
    vec2 gui=vec2(texCoord.x,1.0-texCoord.y)*GuiSize;
    ivec2 tile=clamp(ivec2(floor(gui/16.0)),ivec2(0),ivec2(int(TileCols)-1,int(TileRows)-1));
    int table=int(FrameTable)+tile.y*int(TileCols)+tile.x;
    int list=int(number(table));
    int count=int(number(list));
    for(int i=0;i<count && i<128;++i) {
        int base=int(number(list+1+i));
        uint flags=number(base);
        bool depthTest=(flags&1u)!=0u;
        bool shadow=(flags&2u)!=0u;
        bool glyph=(flags&4u)!=0u;
        vec4 clip=vec4(real(base+13),real(base+14),real(base+15),real(base+16));
        if(gui.x<clip.x||gui.y<clip.y||gui.x>=clip.z||gui.y>=clip.w)continue;
        if(shadow&&board)continue;
        vec3 a=vertex(base+1),b=vertex(base+5),c=vertex(base+9);
        vec4 ca=word(base+4),cb=word(base+8),cc=word(base+12);
        vec2 ua=vec2(0),ub=vec2(0),uc=vec2(0);
        if(glyph){
            ca*=word(base+24);cb*=word(base+25);cc*=word(base+26);
            ua=vec2(real(base+18),real(base+19));ub=vec2(real(base+20),real(base+21));uc=vec2(real(base+22),real(base+23));
        }
        float area=edge(a.xy,b.xy,c.xy);
        if(abs(area)<1e-8)continue;
        if(area<0.0){vec3 t=b;b=c;c=t;vec4 tc=cb;cb=cc;cc=tc;vec2 tu=ub;ub=uc;uc=tu;area=-area;}
        float ea=edge(b.xy,c.xy,gui),eb=edge(c.xy,a.xy,gui),ec=edge(a.xy,b.xy,gui);
        if(!inside(ea,b.xy,c.xy) || !inside(eb,c.xy,a.xy) || !inside(ec,a.xy,b.xy))continue;
        vec3 w=vec3(ea,eb,ec)/area;
        float z=dot(w,vec3(a.z,b.z,c.z));
        float depth=shadow?z:reverseDepth(z);
        if(shadow){if(depth>shadowDepth)continue;}
        else if(depthTest&&depth+0.000002<testDepth)continue;
        vec4 color=ca*w.x+cb*w.y+cc*w.z;
        if(glyph){
            int page=int(number(base+17)),cols=textureSize(GlyphSampler,0).x/256;
            ivec2 origin=ivec2(page%cols,page/cols)*256;
            vec2 uv=ua*w.x+ub*w.y+uc*w.z;
            ivec2 sampleAt=clamp(ivec2(floor(uv*256.0)),ivec2(0),ivec2(255));
            color*=texelFetch(GlyphSampler,origin+sampleAt,0);
            if(color.a<0.1)continue;
        }
        outColor.rgb=mix(outColor.rgb,color.rgb,color.a);
        outColor.a=color.a+outColor.a*(1.0-color.a);
        if(shadow)shadowDepth=depth;
        else if(depthTest)testDepth=max(testDepth,depth);
    }
    fragColor=outColor;
}
