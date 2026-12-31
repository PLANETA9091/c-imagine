#!/usr/bin/env python3
"""Emit exact material frame lookup GLSL330 from certified metadata.
No clock, mip, filtering, alpha blend, light, or world admission guesses.
"""
import argparse,pathlib,hashlib
from emit_compact_ir import decode
from compile_resource_ir import load
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('bank',type=pathlib.Path);a=p.parse_args()
 r=load(a.bank/'material-bank-receipt.json');raw=(a.bank/'material-table.u24').read_bytes();assert hashlib.sha256(raw).hexdigest()==r['metadata_sha256']
 v=decode(raw);magic,abi,n,w,h,ro,ts,rs,nt,nr,e,stride=v[:12]
 assert magic==0xc14956 and abi==1 and ro==12 and stride==5 and ts==ro+n*5 and rs==ts+nt and e==rs+nr==len(v)
 dh=(e+255)//256
 glsl=f"""// Exact source material frame address calculation; no world/render parity claim.
const uint CIM_MATERIAL_COUNT={n}u, CIM_MATERIAL_ROWS={ro}u, CIM_MATERIAL_TICKS={ts}u, CIM_MATERIAL_RUNS={rs}u;
const uint CIM_MATERIAL_TICK_COUNT={nt}u,CIM_MATERIAL_RUN_COUNT={nr}u;
const ivec2 CIM_SHEET_SIZE=ivec2({w},{h}),CIM_MDATA_SIZE=ivec2(256,{dh});
struct CimMaterialFrame {{ ivec2 currentOrigin; ivec2 nextOrigin; ivec2 frameSize; uint elapsed; uint duration; bool interpolate; }};
uint cimMaterialWord(sampler2D atlas,ivec2 origin,uint p) {{
    uvec3 b=uvec3(round(texelFetch(atlas,origin+ivec2(int(p&255u),int(p>>8u)),0).rgb*255.0));
    return b.x|(b.y<<8u)|(b.z<<16u);
}}
bool cimMaterialFrame(sampler2D atlas,ivec2 dataOrigin,sampler2D sheets,ivec2 sheetOrigin,uint sprite,uint exactSourcePhase,out CimMaterialFrame result) {{
    ivec2 ds=textureSize(atlas,0),ss=textureSize(sheets,0);
    if(sprite>=CIM_MATERIAL_COUNT||any(lessThan(dataOrigin,ivec2(0)))||any(greaterThan(dataOrigin+CIM_MDATA_SIZE,ds))||any(lessThan(sheetOrigin,ivec2(0)))||any(greaterThan(sheetOrigin+CIM_SHEET_SIZE,ss)))return false;
    uint p=CIM_MATERIAL_ROWS+5u*sprite;
    uint q=cimMaterialWord(atlas,dataOrigin,p),sh=cimMaterialWord(atlas,dataOrigin,p+1u),fr=cimMaterialWord(atlas,dataOrigin,p+2u);
    ivec2 origin=ivec2(int(q%uint(CIM_SHEET_SIZE.x)),int(q/uint(CIM_SHEET_SIZE.x)));
    ivec2 sheetSize=ivec2(int(sh&4095u),int(sh>>12u)),frameSize=ivec2(int(fr&4095u),int(fr>>12u));
    if(any(lessThanEqual(sheetSize,ivec2(0)))||any(lessThanEqual(frameSize,ivec2(0)))||any(notEqual(sheetSize%frameSize,ivec2(0)))||any(greaterThan(origin+sheetSize,CIM_SHEET_SIZE)))return false;
    result.frameSize=frameSize;result.currentOrigin=sheetOrigin+origin;result.nextOrigin=result.currentOrigin;
    result.elapsed=0u;result.duration=1u;result.interpolate=false;
    uint off=cimMaterialWord(atlas,dataOrigin,p+3u);
    if(off==0xffffffu)return true;
    uint sched=cimMaterialWord(atlas,dataOrigin,p+4u),cycle=sched&0x7fffffu;
    if(cycle==0u||off>=CIM_MATERIAL_TICK_COUNT||cycle>CIM_MATERIAL_TICK_COUNT-off)return false;
    uint tick=cimMaterialWord(atlas,dataOrigin,CIM_MATERIAL_TICKS+off+(exactSourcePhase%cycle));
    uint run=tick&1023u; if(run>=CIM_MATERIAL_RUN_COUNT)return false;
    uint rec=cimMaterialWord(atlas,dataOrigin,CIM_MATERIAL_RUNS+run);
    uint f0=rec&31u, f1=(rec>>5u)&31u,duration=(rec>>10u)&511u,elapsed=tick>>10u;
    ivec2 counts=sheetSize/frameSize;uint count=uint(counts.x*counts.y);
    bool interp=(rec&(1u<<19u))!=0u;
    if(f0>=count||f1>=count||duration==0u||elapsed>=duration||interp!=((sched>>23u)!=0u))return false;
    result.currentOrigin+=ivec2(int(f0%uint(counts.x)),int(f0/uint(counts.x)))*frameSize;
    result.nextOrigin+=ivec2(int(f1%uint(counts.x)),int(f1/uint(counts.x)))*frameSize;
    result.elapsed=elapsed;result.duration=duration;result.interpolate=interp;return true;
}}
// Exact source pixel address only. Actual Minecraft mip/filter/animation blending is separate.
vec4 cimRawMaterialPixel(sampler2D sheets,ivec2 frameOrigin,ivec2 frameSize,ivec2 pixel) {{
    return texelFetch(sheets,frameOrigin+clamp(pixel,ivec2(0),frameSize-1),0);
}}
"""
 (a.bank/'material-frame.glsl').write_text(glsl)
if __name__=='__main__':main()
