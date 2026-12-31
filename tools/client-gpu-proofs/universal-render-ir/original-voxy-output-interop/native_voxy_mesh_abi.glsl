// Source data interop for genuine original Voxy0.2.15 packed mesh records.
// This decodes packed source data only; never generates or chooses an LOD.
// Input word order is low uint32, then high uint32 from native u64le.
struct CimVoxyPackedQuad {uvec3 position;uvec2 span;uint face;uint model;uint biome;uint light;bool known;};
CimVoxyPackedQuad cimDecodeOriginalVoxyQuad(uvec2 w,bool sourceModel20){
 uint m=(w.x>>26u)|((w.y&(sourceModel20?16383u:1023u))<<6u);
 uint f=w.x&7u;
 return CimVoxyPackedQuad(uvec3((w.x>>21u)&31u,(w.x>>16u)&31u,(w.x>>11u)&31u),uvec2(1u+((w.x>>3u)&15u),1u+((w.x>>7u)&15u)),f,m,(w.y>>14u)&511u,(w.y>>23u)&255u,f<6u&&m<65536u&&any(notEqual(w,uvec2(0u))));
}
struct CimVoxySectionKey {ivec3 position;uint level;bool known;};
int cimVoxySignExtend(uint v,uint bits){uint s=1u<<(bits-1u);return int((v^s)-s);}
CimVoxySectionKey cimDecodeOriginalVoxySectionKey(uvec2 key){
 uint l=key.y>>28u;uint x=(key.x>>4u)&0xffffffu,y=(key.y>>20u)&255u,z=((key.y&0xfffffu)<<4u)|(key.x>>28u);
 return CimVoxySectionKey(ivec3(cimVoxySignExtend(x,24u),cimVoxySignExtend(y,8u),cimVoxySignExtend(z,24u)),l,l<=4u&&(key.x&15u)==0u);
}
// For an original Voxy-provided section only. The source level and native
// position are authoritative; this conversion never constructs coarse cells.
ivec3 cimOriginalVoxySectionBlockOrigin(CimVoxySectionKey k){return k.position*(32<<int(k.level));}
