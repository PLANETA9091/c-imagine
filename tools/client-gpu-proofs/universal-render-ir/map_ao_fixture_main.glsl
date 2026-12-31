uniform usampler2D SourceQuad;
out uvec4 result;
void main(){
 uint index=uint(gl_FragCoord.x),mode=index/832u,vert=index%832u,corner=vert&3u,quadIndex=vert>>2u;
 uvec4 m=texelFetch(SourceQuad,ivec2(0,int(quadIndex)),0);uint caseIndex=m.x;
 ivec2 origins[5];for(int i=0;i<5;i++)origins[i]=ivec2(0);
 origins[0]=ivec2(0,int(caseIndex*2u+mode)*128);
 if(!cimBindSceneOpticalContext(caseIndex%6u,ivec3(-2),origins,1u)){result=uvec4(0u);return;}
 vec3 positions[4];uvec4 bakedRGBA;
 for(int i=0;i<4;i++){uvec4 q=texelFetch(SourceQuad,ivec2(1+i,int(quadIndex)),0);positions[i]=uintBitsToFloat(q.xyz);bakedRGBA[i]=q.w;}
 uint baseColor=bakedRGBA[int(corner)];
 uvec4 base=uvec4(baseColor&255u,(baseColor>>8u)&255u,(baseColor>>16u)&255u,baseColor>>24u);
 uvec4 bLight=texelFetch(SourceQuad,ivec2(5,int(quadIndex)),0);
 uvec3 tint=texelFetch(SourceQuad,ivec2(6,int(quadIndex)),0).rgb;
 // Only one actual center/adjacent source raw emission witness for this quad;
 // unknown other sample positions must fail closed, not guess.
 uvec4 f=texelFetch(SourceQuad,ivec2(7,int(quadIndex)),0);CimNativeLightFact center;
 if(!cimReadNativeLightFact(ivec3(0),center)){result=uvec4(0u);return;}
 float shape[12];bool offset,partial;cimNativeShape(positions,int(m.y),(center.flags&4u)!=0u,shape,offset,partial);
 ivec3 sampleCell=offset?CIM_LIGHT_DIRECTIONS[int(m.y)]:ivec3(0);
 if((m.w&1u)==0u&&(m.w&4u)!=0u)sampleCell=CIM_LIGHT_DIRECTIONS[int(m.w>>8u)-1];
 bool same=all(equal(sampleCell,ivec3(0)));
 if(same||all(equal(sampleCell,CIM_LIGHT_DIRECTIONS[int(m.y)])))cimSetFlatSourceWitness(ivec3(0),sampleCell,same?f.x:f.z,(same?f.y:f.w)!=0u);
 vec4 shade;uvec4 uv;
 bool ok=cimNativeTerrainQuadLight(ivec3(0),int(m.y),positions,uintBitsToFloat(m.z),(m.w&1u)!=0u,(m.w&2u)!=0u,(m.w&4u)!=0u,int(m.w>>8u)-1,shade,uv);
 if(!ok){result=uvec4(0u);return;}
 uvec4 rgba=cimNativeSourceRGBA(base,shade[int(corner)],tint,1.0);
 uint packedColor=rgba.r|(rgba.g<<8u)|(rgba.b<<16u)|(rgba.a<<24u);
 result=uvec4(packedColor,cimNativeBakedUV2(uv[int(corner)],bLight[int(corner)]),1u,floatBitsToUint(shade[int(corner)]));
}
