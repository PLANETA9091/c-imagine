#!/usr/bin/env python3
"""Decode actual resident mode8 raw map bytes and independently evaluate source
material/crop selection, visibility and CT palette. Compare exact original
native source oracle; no chosen output is present in any transmitted map."""
import argparse,json,struct
from pathlib import Path
from verify_native_crop_material_cohort import material_tiles,D
from verify_gik_ct_actual_raw_edits import at,words
from verify_gik_ct_compact_relation import tile_lookup
from compile_gik_ct_candidate_pages import fnv
from compile_gik_ct_source_banks import sha,need
P=Path;L=lambda p:json.loads(p.read_bytes())
def main():
 p=argparse.ArgumentParser(description=__doc__)
 for x in ('pages','palette','source-oracle','source-run','out'):p.add_argument('--'+x,type=P,required=True)
 a=p.parse_args();receipt=L(a.pages/'receipt.json');oracle={(tuple(r['root']),r['phase']):r for r in L(a.source_oracle)['roots']};inv={v:i for i,v in enumerate(L(a.palette)['packetBytes'])};result=[]
 for rr in receipt['rootResults']:
  root=tuple(rr['root'])
  for row in rr['phases']:
   phase=row['phase'];expected=oracle[(root,phase)];native=(a.pages/row['nativeMapFile']).read_bytes();need(sha(native)==row['sha256'],'source exact crop page identity');b=bytes(inv[x]for x in native);f=words(b,15600,40);h=words(b,0,34);r=words(b,f[38],20);need(f[1]==f[33]==8 and fnv(f[:39])==f[-1] and r[:2]==[0x43525034,1] and fnv(r[:19])==r[-1],'source mode8 header identity');cf=words(b,r[10],8,5);palette=[]
   for i in range(cf[2]):
    z=r[10]+40+12*i;x=at(b,z,5);y=at(b,z+5,5);q=at(b,z+10,2);palette.append({'state':x&131071,'flags':x>>17&3,'outline':x>>19&63,'copycat':x>>25&63,'block':y&65535})
   mats={}
   for i in range(cf[3]):
    key,j=divmod(at(b,r[10]+cf[5]+4*i,4),192);q=(root[0]+(key>>12)-34,root[1]+((key>>6)&63)-34,root[2]+(key&63)-34);mats[q]=None if j==191 else palette[j]['state']
   halo=b[r[12]:r[13]];need(len(halo)==125,'source exact crop raw halo');scene={}
   for y in range(-2,3):
    for z in range(-2,3):
     for x in range(-2,3):
      q=(root[0]+x,root[1]+y,root[2]+z);i=halo[(x+2)+5*(z+2)+25*(y+2)];scene[q]=(palette[i]['state'],mats.get(q))
   native_source=L(a.source_run/(phase+'-native-context.json'));actual={tuple(q['pos']):q for q in native_source['cells']};need(all(actual[q]['wireNativeId']+1==s for q,(s,m)in scene.items()),'decoded source crop halo raw native state differs')
   raw,material=scene[root];need(raw==r[4]==expected['rawRootNativeStatePlusOne'] and material==expected['rawMaterialNativeStatePlusOne'] and material in r[5:7],'source raw material dispatch differs')
   props={x['state']:(x['copycat']&3,x['copycat']>>2&7,x['copycat']>>5&1)for x in palette if x['copycat']&3};outline={x['state']:x['outline']for x in palette};blocks={x['state']:x['block']for x in palette};need(palette[r[18]>>8]['state']==r[7] and props[raw][0]==r[18]&255,'source original raw crop operation family and air index')
   tiles=None
   if material==r[5]:
    lut=b[r[17]:r[14]];head=words(lut,0,12,4);rp=words(b,r[8],12,4);ty=(rp[6]&15)-1;req=(rp[6]>>4)&255;table=[tile_lookup(lut,head,ty,req,mask)for mask in range(256)];tiles=material_tiles((root,raw),scene,props,outline,r[7],blocks,material,table);need(tiles==expected['sourceComputedSixMaterialTiles'],'source decoded crop CT tile selection differs original oracle')
   nr=at(b,r[13]);rel=dict(zip(words(b,r[13]+5,2*nr)[::2],words(b,r[13]+5,2*nr)[1::2]));visible=0
   for d,n in enumerate(D):
    pos=tuple(x+y for x,y in zip(root,n));v=rel[scene[pos][0]];need(v&(1<<(d+6)),'source raw crop outer face relation unknown');visible|=v&(1<<d)
   mode,face,half=props[raw]
   for d in range(6):
    if (d==face if mode==2 else ((d==1)!=(half==0) if d<2 else d==(face^1))):visible|=1<<d
   static=words(b,h[22],16);need(static[0]==0x43495443 and static[5]*2==h[3],'source exact crop static metadata');actual=[];toks=[]
   for i in range(static[5]):
    meta=b[static[6]+6*i:static[6]+6*i+6];bucket,d=meta[0]>>3,meta[0]&7
    if bucket<6 and not visible&(1<<bucket):continue
    actual.append((bucket,d));
    if tiles is not None:toks.append(tiles[d])
   exp=[(6 if x['nativeBucket']=='unculled'else D.index(D[x['direction']]),x['direction'])for x in expected['sourceOriginalVisibleCropOracleOnly']];need(actual==exp,'source decoded crop visible bucket/nominal order differs original native oracle')
   result.append({'root':root,'phase':phase,'nativeRawHaloStateControls':len(scene),'nativeRawMaterialSlots':len(mats),'originalVisibleQuadControls':len(actual),'sourceComputedMaterialTiles':tiles,'sourceCutoutOrdinary':material==r[6]})
 a.out.write_text(json.dumps({'schema':'cim.native-crop-resident-page-independent-decode.v1','rootPhasePages':len(result),'rawHaloControls':sum(x['nativeRawHaloStateControls']for x in result),'originalVisibleQuadControls':sum(x['originalVisibleQuadControls']for x in result),'sourceSelectedOutputTransported':False,'targetExecuted':False,'pages':result},indent=2));print('native crop resident page decode exact',len(result),sum(x['originalVisibleQuadControls']for x in result))
if __name__=='__main__':main()
