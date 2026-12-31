// Generic original source appearance operand. Modes compiled from actual
// original source predicate class, no block-ID switch. Original raw material
// state comes from authoritative source Copycat data, never chosen pixels.
// face/directions: down/up/north/south/west/east; delta=selfPos-otherPos.
bool cimNativeAppearanceSourceState(uint mode,uint selfRaw,uint materialRaw,bool materialKnown,uint selfBlockType,uint otherBlockType,bool otherKnown,uint selfFacing,uint otherFacing,uint selfHalf,uint otherHalf,uint queryFace,ivec3 delta,bool positionsKnown,out uint appearanceRaw){
 appearanceRaw=0u;if(selfRaw==0u)return false;if(mode==0u){appearanceRaw=selfRaw;return true;}if(mode>2u||queryFace>5u||selfFacing>5u)return false;
 bool ignored=true;
 if(positionsKnown){if(!otherKnown||selfBlockType==0u||otherBlockType==0u)return false;bool same=selfBlockType==otherBlockType;
  if(mode==1u&&!same)ignored=true;
  else if(mode==2u&&!same)ignored=selfFacing!=(queryFace^1u);
  else{
   if(otherFacing>5u)return false;int axis=(selfFacing<2u)?1:(selfFacing<4u)?2:0;int x=delta[axis],sgn=((selfFacing&1u)!=0u)?1:-1;bool opposed=selfFacing==(otherFacing^1u);
   if(mode==1u){if(selfHalf>1u||otherHalf>1u)return false;ignored=selfHalf!=otherHalf?delta.y==0:opposed&&(x==0||x==sgn);}
   else ignored=opposed&&x!=sgn;
  }
 }
 if(ignored){appearanceRaw=selfRaw;return true;}if(!materialKnown||materialRaw==0u)return false;appearanceRaw=materialRaw;return true;
}
// Original ConnectedTextureBehaviour default pair and default blocker
// source rule. Inputs are raw block identities and original qualified outline
// full-face mask, not a preselected source connectivity result. Both original
// getAppearance operands must be correctly resolved by their source programs.
bool cimNativeCTDefaultBaseConnection(uint centerType,uint neighborAppearanceType,uint frontAppearanceType,uint frontOutlineFaceFull,bool frontOutlineKnown,bool frontAppearanceKnown,bool samePlane,uint sourceFace,out bool connected){
 connected=false;if(centerType==0u||neighborAppearanceType==0u||sourceFace>5u)return false;if(centerType!=neighborAppearanceType)return true;
 if(!samePlane){connected=true;return true;}if(!frontOutlineKnown)return false;if((frontOutlineFaceFull&(1u<<(sourceFace^1u)))==0u){connected=true;return true;}if(!frontAppearanceKnown||frontAppearanceType==0u)return false;connected=centerType!=frontAppearanceType;return true;
}
