// Original source bounded crop context filter, driven by registered raw
// source capability properties; no mod/block ID tests. The material query
// sees an air operand only when the original source filter rejects a cell.
uint cimCropAxis(uint d){return d<2u?1u:d<4u?2u:0u;}
bool cimCropOccluded(uint x,uint y,uint d){
 uint mode=x&3u,af=(x>>2u)&7u,bf=(y>>2u)&7u,ah=(x>>5u)&1u,bh=(y>>5u)&1u;
 if(mode==1u){if(ah!=bh)return d<2u&&((d==1u)==(ah==0u));if(d<2u)return false;}
 return (af==(bf^1u)&&d==af)||(af==bf&&cimCropAxis(d)!=cimCropAxis(af));
}
bool cimCropFilterAllow(CimCtl p,ivec3 cell,CimCtlFact target){
 uint self=p.cropFilter.x,mode=self&3u,face=(self>>2u)&7u;
 ivec3 center=p.cellOrigin+ivec3(2),delta=center-cell,n=cimCtlDir(face);uint ax=cimCropAxis(face);int dist=delta[int(ax)],sgn=n[int(ax)];
 bool same=target.blockType==p.cropFilter.y,shapeSame=(self&60u)==(target.copycat&60u);
 if(mode==2u){if(all(equal(cell,center+n)))return false;if(!same)return dist!=-sgn;return cimCropOccluded(self,target.copycat,face)||(shapeSame&&dist==0);}
 if(mode==1u){if(all(equal(center,cell+n))||!same)return false;if(delta.y!=0)return cimCropOccluded(target.copycat,self,delta.y>0?1u:0u);return cimCropOccluded(self,target.copycat,face)||(shapeSame&&dist==0);}
 return false;
}
