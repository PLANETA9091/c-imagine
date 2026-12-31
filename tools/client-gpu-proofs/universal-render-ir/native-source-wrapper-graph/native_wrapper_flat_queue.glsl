// Vertex-produced local immutable leaf resource queue. Each queue is one
// original layer lane; source layer routing must have been certified separately.
// IDs are tile-local static resource slots, 1..255; slot 0 denotes no geometry.
// No selected final surface data or per-fragment RNG. Nine ordered byte slots
// and one length byte: 80 useful bits of three flat unsigned integer words.
bool cimWrapperPackQueue(uint localLeaf[16],uint count,out uvec3 words){
 words=uvec3(0u);if(count>9u)return false;
 for(uint j=0u;j<count;j++){uint v=localLeaf[int(j)];if(v==0u||v>255u)return false;words[int(j>>2u)]|=v<<((j&3u)*8u);}
 words.z|=count<<8u;return true;
}
bool cimWrapperUnpackQueue(uvec3 words,out uint count){count=(words.z>>8u)&255u;return count<=9u&&(words.z>>16u)==0u;}
uint cimWrapperQueueLeaf(uvec3 words,uint j){return j<9u?(words[int(j>>2u)]>>((j&3u)*8u))&255u:0u;}
