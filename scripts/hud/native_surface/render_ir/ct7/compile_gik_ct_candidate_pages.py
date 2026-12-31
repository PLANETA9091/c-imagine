#!/usr/bin/env python3
"""Actual CIJ1 neutral geometry + compact original CT shift resource page compiler.
All candidate leaves retained. Stable contiguous q partitions, no source current
world-selected geometry, lighting, texture or image. Runtime mode remains disabled.
"""
import argparse,json,pathlib,struct,hashlib,importlib.util,sys
import numpy as np
from PIL import Image
from compile_gik_ct_source_banks import sha,need,enc,dec,encode_sheet,decode_texel
P=pathlib.Path
def load(p):return json.loads(p.read_bytes())
def rows(p):return [json.loads(s)for s in p.open()]
def module(p):
 spec=importlib.util.spec_from_file_location('cimActualCIJ1Compiler',p);m=importlib.util.module_from_spec(spec);sys.modules[spec.name]=m;spec.loader.exec_module(m);return m
def fnv(ws):
 h=0x811c9dc5
 for v in ws:h=((h^v)*0x1000193)&0xffffffff
 return h
def words(ws):return b''.join(enc(v,5)for v in ws)
def canon(x):return json.dumps(x,sort_keys=True,separators=(',',':')).encode()
FACES=['down','up','north','south','west','east']
def main():
 p=argparse.ArgumentParser(description=__doc__)
 for x in ('indexed-compiler','native-run','static-materials','random-materials','compact-material-bank','atlas','palette','out'):p.add_argument('--'+x,type=P,required=True)
 p.add_argument('--runtime-reserve',type=int,default=2000);p.add_argument('--opaque-authority',action='store_true')
 a=p.parse_args();a.out.mkdir(exist_ok=False);m=module(a.indexed_compiler)
 generation=load(a.native_run/'source-current-original-ct-nested-graph.json')['sourceGeneration']
 leafs={x['sourceChildId']:x for x in rows(a.native_run/'source-current-original-ct-inner-leaves.jsonl')}
 sourceProof=load(a.compact_material_bank/'proof.json');bank=(a.compact_material_bank/'material-bank.optical-symbols.u8').read_bytes();need(sha(bank)==sourceProof['sourceMaterialBankSHA256'],'source material bank authentic')
 materialDirectory={x['id']:x for x in load(a.compact_material_bank/'material-directory.json')}
 keys=load(a.compact_material_bank/'source-neutral-candidate-directory.json')
 mats=rows(a.static_materials/'source-neutral-leaf-material-programs.jsonl')+rows(a.random_materials/'source-neutral-random-leaf-programs.jsonl')
 need(len(keys)==len(mats),'original compact source candidate universe')
 palette=load(a.palette)['packetBytes'];need(len(palette)==len(set(palette))==192,'original stock Map palette')
 inv={b:i for i,b in enumerate(palette)};result=[];refused=[];materialCache={};groupCache={};alphaCache={}
 def sourceSprite(mat,q):
  k=(mat['sourcePriorNativeAtlasSHA256'],tuple(q['atlasBoundsBits']))
  if k not in materialCache:
   p=a.atlas/'sprites'/(k[0]+'.png');need(sha(p.read_bytes())==k[0],'source original base sprite PNG')
   with Image.open(p)as im:im=im.convert('RGBA');need(im.size==(mat['width'],mat['height']),'source original base sprite dimensions');pix=im.tobytes();dim=im.size
   materialCache[k]=(mat['sprite'],k[0],k[1],dim,pix)
  tex=materialCache[k]
  need(sha(tex[-1])in q['sourceNativeFrameRGBAHashes'].values(),'same-generation native base material pixels')
  return tex
 def groupedSheet(mids):
  k=tuple(mids)
  if k in groupCache:return groupCache[k]
  rows=[materialDirectory[j]for j in k];grid=rows[0]['tileGrid'];tw=rows[0]['tileWidth'];th=rows[0]['tileHeight']
  need(len(k)==4 and all((z['tileGrid'],z['tileWidth'],z['tileHeight'])==(grid,tw,th)for z in rows) and grid*2<=8,'source grouped native ordered CT candidate grid')
  # Shared palette/row dictionary across all 4 original complete candidate sheets.
  # Tile ordinal is candidateOrdinal*grid²+originalTile; all native pixels exact.
  merged=Image.new('RGBA',(grid*2*tw,grid*2*th))
  for j,row in enumerate(rows):
   asset=a.atlas/'sprites'/(row['sourceAtlasSHA256']+'.png');need(sha(asset.read_bytes())==row['sourceAtlasSHA256'],'grouped original material identity')
   with Image.open(asset)as im:
    im=im.convert('RGBA');need(im.size==(grid*tw,grid*th),'source grouped original sheet bounds')
    for tile in range(grid*grid):
     x,y=tile%grid*tw,tile//grid*th;target=j*grid*grid+tile
     merged.paste(im.crop((x,y,x+tw,y+th)),(target%(grid*2)*tw,target//(grid*2)*th))
  blob,meta=encode_sheet(merged,grid*2)
  groupCache[k]=(blob,meta)
  return groupCache[k]
 def opaque_mask(mid):
  if mid in alphaCache:return alphaCache[mid]
  if isinstance(mid,tuple):
   blob,meta=groupedSheet(mid);grid=meta['tileGrid'];tw=meta['tileWidth'];th=meta['tileHeight']
   mask=sum(1<<tile for tile in range(grid*grid) if all(decode_texel(blob,tile,x,y)[3]==255 for y in range(th)for x in range(tw)))
  else:
   row=materialDirectory[mid];grid=row['tileGrid'];tw=row['tileWidth'];th=row['tileHeight']
   file=a.atlas/'sprites'/(row['sourceAtlasSHA256']+'.png');need(sha(file.read_bytes())==row['sourceAtlasSHA256'],'original native material alpha authority')
   with Image.open(file)as im:
    alpha=im.convert('RGBA').getchannel('A')
    mask=sum(1<<tile for tile in range(grid*grid)if alpha.crop((tile%grid*tw,tile//grid*th,(tile%grid+1)*tw,(tile//grid+1)*th)).getextrema()==(255,255))
  alphaCache[mid]=mask;return mask
 def part(r,key,qq,start,end):
  qmeta=r['sourceQMaterialBinding'];mat=r['sourceNativeMaterialRows'];mids=key['sourceOriginalMaterialIDs'];v=[];idx=[];tm=[];sprites=[];sheetIDs=[];metarows=[]
  random='sourceOriginalBehaviorClass'in r
  for i in range(start,end):
   q=qq[i];qr=qmeta[i];need(q['sourceQuadResourceIdentity']==qr['sourceOriginalQuadIdentity'],'original source native neutral quad identity/order')
   f=qr['sourceOriginalFallbackLocalMatQ46'];tex=sourceSprite(mat[f],q)
   if tex not in sprites:sprites.append(tex)
   local=sprites.index(tex);raw=[x&0xffffffff for x in q['rawPackedVertices']];need(len(raw)==32,'original neutral native raw vertex stride')
   for j in range(4):
    vv=raw[8*j:8*j+8];v.append(vv[:6]+[0]+vv[6:])
   at=4*(i-start);idx.extend([(at,at+1,at+2),(at+2,at+3,at)]);tm.extend([local,local])
   refs=[];kind=0
   if random:
    k=qr.get('sourceCTRandomCandidateFirstLocalMatQ44',f)
    if k!=f:
     need(qr.get('sourceNativeRandomDrawIfCTContextPresent'),'native random material without draw')
     refs=list(range(k,k+4));kind=2
    elif qr.get('sourceNativeRandomDrawIfCTContextPresent'):kind=3
   else:
    k=qr.get('sourceCTEligibleLocalMatQ44',f)
    if k!=f:refs=[k];kind=1
   slots=[]
   if kind==2:
    mid=tuple(mids[ref]for ref in refs)
    if mid not in sheetIDs:sheetIDs.append(mid)
    slots.append(sheetIDs.index(mid)+1)
   else:
    for ref in refs:
     mid=mids[ref]
     if mid not in sheetIDs:sheetIDs.append(mid)
     slots.append(sheetIDs.index(mid)+1)
   need(len(slots)<=4,'source ordered CT material candidates')
   face=q['faceOrdinal'];bucket=6 if q['bucket']=='unculled' else FACES.index(q['bucket'])
   if a.opaque_authority:
    # Last descriptor symbol records exact original neutral RGBA alpha
    # authority, independent of source selected CT tile.
    need(len(slots)<=3,'source compact grouped material slot count')
    metarows.extend([bucket*8+face,kind,*slots,*([0]*(3-len(slots))),int(all(z==255 for z in tex[-1][3::4]))])
   else:metarows.extend([bucket*8+face,kind,*slots,*([0]*(4-len(slots)))])
  V=np.array(v,dtype='<u4');IX=np.array(idx,dtype='<u4')
  meshsha=sha(V.tobytes());ixsha=sha(IX.tobytes());source=sha(canon({'key':key['key'],'q':(start,end),'geom':meshsha,'meta':metarows,'sheetIDs':sheetIDs}))
  cij,cirec=m.encoded_page(V,IX,sprites,tm,generation,meshsha,ixsha,source)
  base=len(cij);meta=base+80;dirbase=meta+len(metarows);dirStride=25 if a.opaque_authority else 15;cursor=dirbase+dirStride*len(sheetIDs)
  dr=[];sheets=bytearray()
  for mid in sheetIDs:
   if isinstance(mid,tuple):
    b,_=groupedSheet(mid);ident=int(sha(canon(mid))[:8],16)
   else:
    row=materialDirectory[mid];b=bank[row['offset']:row['offset']+row['symbols']];need(sha(b)==row['sha256'],'source compact sheet data identity');ident=mid
   dr.extend([ident,cursor,len(b)])
   if a.opaque_authority:
    op=opaque_mask(mid);dr.extend([op&0xffffffff,op>>32])
   cursor+=len(b);sheets.extend(b)
  head=[0x43495443,2 if a.opaque_authority else 1,int(key['key'][0]),int(sha(canon(key['key']))[:8],16),start,end-start,meta,dirbase,len(sheetIDs),cursor,int(source[:8],16),int(sourceProof['sourceMaterialBankSHA256'][:8],16),int(random),0,0]
  head.append(fnv(head));tail=words(head)+bytes(metarows)+words(dr)+sheets
  need(len(cij)+len(tail)==cursor,'source exact compact CT candidate page offsets')
  if cursor>15600-a.runtime_reserve:return None
  page=bytearray(16384);page[:cursor]=cij+tail
  h=[dec(cij[i:i+5])for i in range(0,170,5)]
  f=[0]*40;f[:6]=[0x4349474b,1,h[23],h[26],h[24],h[25]];f[35]=0x1bf;f[37]=int(source[:8],16);f[39]=fnv(f[:39])
  page[15600:15800]=words(f);native=bytes(palette[x]for x in page)
  need(bytes(inv[x]for x in native)==page,'source native map palette round trip')
  return native,{'sourceCandidateKey':key['key'],'firstOriginalQuad':start,'endOriginalQuad':end,'sourceNativeQuadCount':end-start,'nativeCIJ1End':base,'sourceStaticCTBase':base,'sourceStaticCTEnd':cursor,'sourceSheetCount':len(sheetIDs),'sourceShiftMetadataSHA256':sha(bytes(metarows)),'sourceGeometrySHA256':meshsha,'sourceIndexSHA256':ixsha,'sourceStaticPageSHA256':sha(native),'runtimeReservedSymbols':15600-cursor,'sourceRawRuntimeAdmission':False,'sourceRandomMaterialProgram':random,'sourceSheetGroups':sheetIDs,'sourceImmutableOpacityAuthority':a.opaque_authority}
 for r,k in zip(mats,keys):
  need(r['sourceLeafIdentity']==k['key'][0],'source candidate identity')
  l=leafs[r['sourceLeafIdentity']];need(l['sourceNeutralLeafComplete'],'original source neutral leaf')
  qq=[q for b in sorted(l['sourceNeutralBuckets'],key=lambda x:6 if x['sourceDirectionOrdinal']<0 else x['sourceDirectionOrdinal'])for q in b['quads']]
  need(len(qq)==k['sourceOriginalQuadCount'],'source candidate original native q count')
  # Attempt full bounded candidate or material partitions, bisect only when actual
  # exact geometry+sheet data exceed a page. Every native q ordinal appears once.
  todo=[(x['firstQ'],x['endQ'])for x in k['immutableContiguousPartitions']]
  while todo:
   start,end=todo.pop(0)
   if end-start>64:
    todo[:0]=[(start,start+64),(start+64,end)];continue
   try:x=part(r,k,qq,start,end)
   except (ValueError,AssertionError)as e:
    refused.append({'sourceCandidateKey':k['key'],'firstQ':start,'endQ':end,'reason':str(e)});continue
   if x is None:
    if end-start<=1:refused.append({'sourceCandidateKey':k['key'],'firstQ':start,'endQ':end,'reason':'exact static resource closure exceeds page capacity'});continue
    middle=(start+end)//2;todo[:0]=[(start,middle),(middle,end)];continue
   native,receipt=x;name=f'candidate-{len(result):04d}.map';(a.out/name).write_bytes(native);receipt['nativeMapFile']=name;result.append(receipt)
 report={'sourceActualCandidatePrograms':len(keys),'sourceOriginalNativeQuads':sum(x['sourceOriginalQuadCount']for x in keys),'exactNativeCandidatePages':len(result),'exactNativeQControls':sum(x['sourceNativeQuadCount']for x in result),'sourceStaticPageMaxSymbols':max(x['sourceStaticCTEnd']for x in result),'runtimeReserveSymbolsMinimum':min(x['runtimeReservedSymbols']for x in result),'sourceRefusedPartitions':refused,'sourceSelectedOutputTransported':False,'sourceRawRuntimeAdmission':False,'sourceImmutableOpacityAuthority':a.opaque_authority,'sourceSharedOrderedCandidateSheetGroups':len(groupCache),'sourceSharedOrderedCandidateSheetMaxSymbols':max((len(v[0])for v in groupCache.values()),default=0)}
 (a.out/'page-directory.json').write_text(json.dumps(result,separators=(',',':')));(a.out/'proof.json').write_text(json.dumps(report,indent=2));print(json.dumps(report))
if __name__=='__main__':main()
