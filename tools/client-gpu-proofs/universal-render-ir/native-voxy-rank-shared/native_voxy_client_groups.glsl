// Original native Voxy source section-group camera selection.
// Source original mesh hierarchy is external authoritative data;
// this selects original native directional draw groups, not LODs.
bool cimVoxyNativeVisibleGroup(CimVoxySectionKey k,uint group,ivec3 cameraBlock){
 if(!k.known||group<1u||group>7u)return false;if(group==1u)return true;
 ivec3 relative=k.position-((cameraBlock>>5)>>int(k.level));
 uint face=group-2u,axis=face>>1u;int r=axis==0u?relative.y:(axis==1u?relative.z:relative.x);
 return (face&1u)==0u?r>=0:r<=0;
}
uint cimVoxyNativeTranslucentBucket(CimVoxySectionKey k,ivec3 cameraBlock){
 ivec3 relative=k.position-((cameraBlock>>5)>>int(k.level));uvec3 u=uvec3(abs(relative));
 return 1023u-min(1023u,(u.x+u.y+u.z)<<k.level);
}
