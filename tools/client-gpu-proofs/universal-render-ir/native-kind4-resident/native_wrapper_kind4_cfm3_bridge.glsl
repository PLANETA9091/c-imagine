// Vertex-stage bridge using actual shared CFM3 source relation v3, not CFM2
// shape bitmap or source-selected face output. Requires CimCluster and native
// source CFM3 relation profile API from shared original visibility lane.
bool cimWrapperKind4Cull(CimCluster h,ivec3 cell,CimWrapperKind4Envelope envelope,out uvec2 faces){
 faces=uvec2(0xc0000000u,0u);
 for(int dir=0;dir<6;dir++){
  bool visible;if(!cimNativeFaceRelationVisibilityV3(h,cell,dir,envelope.contextBase,envelope.contextWords,visible))return false;
  uint token=visible?0u:64u;if(dir<4)faces.x|=token<<(7u*uint(dir));else faces.y|=token<<(7u*uint(dir-4));
 }
 return true;
}
