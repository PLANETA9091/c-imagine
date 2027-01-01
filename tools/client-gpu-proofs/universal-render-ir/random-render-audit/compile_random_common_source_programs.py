#!/usr/bin/env python3
"""Immutable full random block/item audit lowered to exact common CIJ1 raw banks.
Existing source winner/visibility/lighting are not geometry compiler inputs.
Every root in the pinned fixed sample is accounted for, including unsupported
context, animated sprites, custom item renderers and unresolved source BERs.
Physical maps contain data-only GIK (mode 0); no publication manifest.
"""
import argparse,hashlib,importlib.util,json,math,struct,sys,zipfile,re
from pathlib import Path
import numpy as np
from PIL import Image
P=Path;sha=lambda b:hashlib.sha256(b).hexdigest();H=lambda p:sha(p.read_bytes());J=lambda p:json.loads(p.read_bytes())
def need(ok,msg):
 if not ok:raise ValueError(msg)
def load(p):
 spec=importlib.util.spec_from_file_location(p.stem,p);m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m);return m
def main():
 a=argparse.ArgumentParser(description=__doc__)
 for name in ('manifest','blockAudit','sourceBlockCapture','sourceItemCapture','sourceItemBank','sourceAtlas','sourceBaseBank','nativeEncoder','nativeRank','pack','out'):a.add_argument(name,type=P)
 a.add_argument('--manifest-sha256',required=True);a.add_argument('--pack-sha1',required=True);a=a.parse_args()
 need(H(a.manifest)==a.manifest_sha256,'immutable random source manifest hash')
 need(hashlib.sha1(a.pack.read_bytes()).hexdigest()==a.pack_sha1,'exact aggregate pack')
 selection=J(a.manifest);need(len(selection['blocks'])==len(selection['items'])==20 and all(len(set(selection[k]))==20 for k in ('blocks','items')),'fixed original full sample, no replacement')
 rank=J(a.nativeRank);palette=bytes(rank['packetBytes']);tail=bytes(rank['displacementPacketBytes']+rank['keyTablePacketBytes'])
 need(len(palette)==192 and len(set(palette))==192 and len(tail)==320 and rank['tableEnd']==16120 and rank['displacementAt']==15800,'native rank generation')
 with zipfile.ZipFile(a.pack)as z:
  vs=z.read('assets/minecraft/shaders/core/text.vsh').decode();fs=z.read('assets/minecraft/shaders/core/text.fsh').decode()
  need('0x43494a31u' in vs and '0x4349474bu' in vs and 'cimDirectRankK' in vs and 'cimGenericFragment' in fs,'common native indexed renderer absent')
  # Validate actual current frozen direct-rank constants against every original palette key.
  keys=re.search(r'const uvec4 cimDirectRankK\[64\]=uvec4\[64\]\((.*?)\);',vs,re.S)
  need(keys is not None,'current rank dictionary source absent')
  vals=[int(x)for x in re.findall(r'([0-9]+)u',keys.group(1))]
  need(len(vals)==256 and sorted(x for x in vals if x!=0xffffffff)==sorted((x<<8)|i for i,x in enumerate(rank['rgb'])),'current aggregate rank dictionary mismatch')
  legacy_item_marker='0x43494d49u' in vs and 'cimItemHeader' in vs and 'cimItemReadVertex' in fs
 # Independent previously authenticated complete leaf resources/digest, graph and CFM3 coverage.
 bank=a.blockAudit/'random-neutral-geometry-bank-v4';m=J(bank/'source-authenticated-resource-manifest.json')
 need(m['sourceManifestSHA256']==a.manifest_sha256 and m['sourceNoSelectionTransport'],'source v4 resource bank manifest')
 complete=J(a.sourceBlockCapture/'complete.json');need(complete['sourceManifestSha256']==a.manifest_sha256 and complete['actualNativeSource'] and complete['recordedRandomBlockResults']==20 and complete['capturedActualNativeSourceScreenshots']==20 and not complete['ownerWorldModified'],'original native random block receipt')
 itemOld=J(a.sourceItemBank/'random-item-page-receipt.json');need(itemOld['sourceManifestSHA256']==a.manifest_sha256 and itemOld['sourceRandomItems']==20,'original item bank receipt')
 itemRows=J(a.sourceItemCapture/'actual-source-item-frames.json');need(len(itemRows)==20 and len(itemOld['items'])==20,'original item sample completeness')
 IR=Path(__file__).resolve().parents[1];sys.path.insert(0,str(IR));helper=load(IR/'native-generic-indexed-kernel/compile_common_native_indexed_banks.py');enc=load(a.nativeEncoder)
 from resolve_native_atlas_uv import AtlasResolver
 resolver=AtlasResolver(a.sourceAtlas,{x['name']:x for x in J(a.sourceBaseBank/'sprites.json')})
 a.out.mkdir(parents=True,exist_ok=False)
 def pack_parts(out,quads,gen,identity,kind):
  """Canonical whole unlit resource, split by original ordinal only when needed."""
  out.mkdir(parents=True,exist_ok=False);pages=[]
  def part(lo,hi):
   verts=[];ix=[];mats=[];sprites=[];orig=[]
   for raw,tex,meta in quads[lo:hi]:
    raw=[x&0xffffffff for x in raw];need(len(raw)==32,'original neutral 4x8 source')
    if tex not in sprites:sprites.append(tex)
    mi=sprites.index(tex);start=len(verts)
    for k in range(4):v=raw[k*8:k*8+8];verts.append(v[:6]+[0]+v[6:]);orig.extend(v)
    ix.extend([[start,start+1,start+2],[start+2,start+3,start]]);mats.extend([mi,mi])
   V=np.array(verts,dtype='<u4');IX=np.array(ix,dtype='<u4')
   geom=sha(np.array(orig,dtype='<u4').tobytes());ixsha=sha(IX.tobytes());cap=sha(json.dumps([identity,lo,hi,geom,ixsha,[q[2]for q in quads[lo:hi]],[(s[0],s[1],s[2],sha(s[4]))for s in sprites]],sort_keys=True,separators=(',',':')).encode())
   if len(ix)>128:
    mid=(lo+hi)//2;need(mid>lo,'source triangle capacity');part(lo,mid);part(mid,hi);return
   raw,r=enc.encoded_page(V,IX,sprites,mats,gen,geom,ixsha,cap)
   if len(raw)>15600:
    mid=(lo+hi)//2;need(mid>lo,'one original quad exceeds native bank, material partition required');part(lo,mid);part(mid,hi);return
   need(V[:,[0,1,2,3,4,5,7,8]].reshape(-1).tolist()==orig,'original 8 native packed words')
   name=f'{kind}-{lo:03}-{hi:03}';detail={'family':kind,'sourceLocalResourceIdentity':identity,'originalQuadOrdinals':[lo,hi],'originalQuadMetadata':[q[2]for q in quads[lo:hi]],'sourceNeutralGeometry':True,'sourceAbsentEntityOverlay':True}
   page=helper.write_bank(out,name,raw,0x1bf,0,cap,palette,detail,V,IX,sprites,mats)
   f=out/page['nativeMapFile'];pkt=bytearray(f.read_bytes());need(len(pkt)==16384,'raw native map');pkt[15800:16120]=tail;f.write_bytes(pkt)
   inv={v:k for k,v in enumerate(palette)};s=bytes(inv[k]for k in pkt[:15800]);h,v,i,mt,sp=helper.decode_bank(s)
   need(np.array_equal(v,V) and np.array_equal(i,IX) and mt==mats and helper.rd(s,15600+33*5)==0,'exact original bytes under native current rank, source mode dormant')
   page.update({'rawSHA256':H(f),'nativeMapSHA256':H(f),'immutableRankTailSHA256':sha(tail),'exactOriginalQuadCount':hi-lo,'rawBankMode':0,'rawFile':str(f.relative_to(a.out)),'sourceRenderAuthorityAdmitted':False})
   pages.append(page)
  need(quads,'original source leaf/ground model has no native quad')
  part(0,len(quads));need(sum(r['exactOriginalQuadCount']for r in pages)==len(quads),'complete original neutral quad ordinal coverage');return pages
 blocks=[]
 for idx,bid in enumerate(selection['blocks']):
  stem=f'block-{idx:02}';b=m['samples'][idx];orig=complete['sourceRandomBlockResults'][idx];r={'index':idx,'sourceId':bid,'originalScreenshotRecorded':True,'originalNativeSourceScope':complete['sourceFixtureLifetime'],'pages':[],'runtimeVisualAdmission':False,'blockers':['actual fresh target stock visual/clock/lighting not verified']}
  need(b['index']==orig['sampleIndex']==idx and b['requestedBlock']==orig['requestedBlock']==bid,'fixed native block sample mismatch')
  prof=a.blockAudit/'random-neutral-root-profiles-v1'/stem/'proof.json';need(H(prof)==b['sourceGraphProfileReceiptSHA256'],'exact source neutral wrapper graph profile receipt')
  root=J(prof)
  if not orig['sourceDefaultStateExact']:r['blockers'].append('original source recorded non-default state; requested default state has no exact witness');blocks.append(r);continue
  if not b['compiled']:
   r['blockers'].append(b['refusal']);blocks.append(r);continue
  p=bank/stem/'receipt.json';need(H(p)==b['geometryBankReceiptSHA256'],'source bank v4 receipt digest')
  v4=J(p);need(v4['sourceCurrentWorldSceneEligibilityRequiresExactRawContextAndVisibility'] and v4['sourceNoChosenLeafOutput'] and v4['sourceNoWorldSelectedQuadGeometry'],'source selected visual output prohibited')
  for name,ref in v4['files'].items():f=bank/stem/name;need(H(f)==ref['sha256'] and f.stat().st_size==ref['bytes'],'v4 source bank section digest')
  leafFile=a.sourceBlockCapture/(stem+'-neutral-source-leaves.jsonl');need(H(leafFile)==root['sourceCurrentNeutralLeavesSHA256']==v4['sourceNeutralLeavesSHA256'],'source neutral leaf original digest')
  leaves={x['sourceChildId']:x for line in leafFile.open() if (x:=json.loads(line))}
  need(set(leaves)==set(root['actualLocalLeafIdentityOrder']),'complete candidate source leaf set')
  r.update({'sourceRawStatePlusOne':root['sourceRawStatePlusOne'],'originalRawRootOperator':root['sourceRootOperator'],'originalRootProgramSHA256':H(prof),'originalSourceGraphSHA256':root['sourceCurrentNeutralGraphSHA256'],'sourceCurrentCFM3Exact':b['sourceCurrentCFM3Exact'],'sourceOriginalBER':b['sourceOriginalBER']})
  if not b['sourceCurrentCFM3Exact']:r['blockers'].append('original CFM3 visibility/shape context not exact')
  if b['sourceOriginalBER']:r['blockers'].append('original block-entity renderer not covered by neutral geometry')
  if b['sourceRawTintRequired']:r['blockers'].append('original raw tint state/context rule not admitted')
  if root['sourceRootOperator']!='static_leaf':r['blockers'].append('original context/wrapper program must bind current neighborhood/selection')
  for leafid in root['actualLocalLeafIdentityOrder']:
   l=leaves[leafid];need(l['sourceNeutralLeafComplete'] and not l['sourceWorldVisibilityApplied'] and not l['sourceWorldLightingComputed'] and not l['sourceWorldTintColorComputed'],'native neutral source leaf required')
   q=[v for bucket in l['sourceNeutralBuckets'] for v in bucket['quads']];need(len(q)==l['sourceNeutralQuadCount'],'source quad count')
   try:
    inputs=[]
    for quad in q:
     # Source same-generation raw original declared sprite bytes must match its native captured frame digest.
     d=resolver.rows[quad['sprite']];need(quad['sourceNativeFramePixelDigestsComplete'] and len(quad['sourceNativeFrameRGBAHashes'])==1 and d['frameWidth']==d['sheetWidth'] and d['frameHeight']==d['sheetHeight'],'source animated/incomplete sprite')
     with Image.open(a.sourceAtlas/'sprites'/(d['sheetSha256']+'.png'))as im:
      need(sha(im.convert('RGBA').tobytes())==next(iter(quad['sourceNativeFrameRGBAHashes'].values())),'exact original native sprite digest')
     key,_,mat=resolver.resolve(quad);_,w,h,pix=resolver.material(key)
     inputs.append((quad['rawPackedVertices'],(str(key),sha(pix),tuple(mat['cropAtlasBoundsBits']),(w,h),pix),{k:quad[k]for k in ('sourceQuadResourceIdentity','bucket','face','shade','quadHasAO','tintIndex','sprite','atlasBoundsBits')}))
    r['pages']+=pack_parts(a.out/stem/f'leaf-{leafid}',inputs,l['sourceGeneration'],l['sourceModelClassSha256']+':'+str(leafid),'original-neutral-block')
   except (ValueError,AssertionError,KeyError,FileNotFoundError)as ex:r['blockers'].append(f'original leaf {leafid} common geometry refusal: {ex}')
  r['sourceAllCandidateGeometryCompiled']=sum(x['exactOriginalQuadCount']for x in r['pages'])==b['sourceCandidateQuads'];blocks.append(r);print(idx,bid,len(r['pages']),r['blockers'],flush=True)
 items=[]
 for idx,iid in enumerate(selection['items']):
  old=itemOld['items'][idx];row=itemRows[idx];need(old['sourceItemId']==row['sourceItemId']==iid and old['index']==row['sourceRandomSampleIndex']==idx,'fixed native item sample mismatch')
  f=a.sourceItemBank/old['file'];need(H(f)==old['sha256'],'exact old source item map receipt')
  r={'index':idx,'sourceId':iid,'originalItemSourceBankAdmitted':old['admitted'],'originalSourcePageSHA256':H(f),'pages':[],'runtimeVisualAdmission':False,'blockers':['actual default stack ground-model geometry only; hand/GUI and continuous source item lifetime not verified']}
  if not old['admitted']:r['blockers'].append(old['refusal']);items.append(r);continue
  if not legacy_item_marker:r['blockers'].append('legacy CIMI source item page ABI is absent from exact aggregate pack; common dynamic pose/copy/light binding required')
  passes=row['actualSourceBakedModelPasses'];need(len(passes)==1 and not row['nativeCustomModelRenderer'] and row['nativeRenderedCopies']==1,'previous source qualified default-stack ground model')
  gen=sha(json.dumps([selection['itemRegistrySourceSHA256'],row['sourceLifetime'],row['nativeModelClass'],row['actualNativeGroundModelClass']],separators=(',',':')).encode())
  try:
   qs=[]
   for quad in passes[0]['sourceQuads']:
    name=quad['sourceSprite'];fp=a.sourceItemCapture/'sprites'/(sha(name.encode())+'.png');meta=J(fp.with_suffix('.json'))
    need(H(fp)==quad['sourceOriginalNativeImageSha256']==meta['sourceOriginalNativeImageSha256'] and meta['sourceSprite']==name and len(meta['sourceUniqueFrameIndices'])<=1,'same original source item texture/sprite')
    with Image.open(fp)as im:im=im.convert('RGBA');dim=im.size;pix=im.tobytes()
    need(dim==(meta['sourceSpriteFrameWidth'],meta['sourceSpriteFrameHeight']),'source animated item requires actual texture clock')
    qs.append((quad['rawPackedVertices'],(name,H(fp),tuple(quad['sourceAtlasBoundsBits']),dim,pix),{k:quad[k]for k in ('bucket','face','shade','tintIndex','sourceSprite','sourceAtlasBoundsBits')}))
   r['pages']=pack_parts(a.out/f'item-{idx:02}',qs,gen,old['sourceNativeProgram'],'original-neutral-item-ground')
   r['originalGroundTransformSHA256']=sha(json.dumps([row['actualNativeGroundMatrixF32Bits'],row['actualNativeGroundNormalF32Bits'],row['nativeGroundTransform']],sort_keys=True,separators=(',',':')).encode())
   r['sourceAllCandidateGeometryCompiled']=sum(x['exactOriginalQuadCount']for x in r['pages'])==len(qs)
  except (ValueError,AssertionError,KeyError,FileNotFoundError)as ex:r['blockers'].append(f'common item neutral geometry refusal: {ex}')
  items.append(r)
 receipt={'schema':'cim.full-fixed-random-common-source-native-banks.v1','scope':__doc__,'exactPackSHA1':a.pack_sha1,'fixedSourceManifestSHA256':a.manifest_sha256,'rankSHA256':H(a.nativeRank),'nativeEncoderSHA256':H(a.nativeEncoder),'allBlocks':20,'allItems':20,'actualBlockScreenshots':20,'originalItemCandidates':sum(x['admitted']for x in itemOld['items']),'currentPackHasLegacyItemMarker':legacy_item_marker,'completeBlockNeutralGeometry':sum(x.get('sourceAllCandidateGeometryCompiled',False)for x in blocks),'completeItemNeutralGeometry':sum(x.get('sourceAllCandidateGeometryCompiled',False)for x in items),'dataOnlyCommonPages':sum(len(x['pages'])for x in blocks+items),'exactOriginalNativeQuads':sum(p['exactOriginalQuadCount']for x in blocks+items for p in x['pages']),'visibleRuntimeAdmitted':0,'noSelectionOrFinalSourceRenderOutput':True,'blocks':blocks,'items':items}
 (a.out/'receipt.json').write_text(json.dumps(receipt,indent=2)+'\n');print({k:v for k,v in receipt.items()if k not in ('blocks','items')})
if __name__=='__main__':main()
