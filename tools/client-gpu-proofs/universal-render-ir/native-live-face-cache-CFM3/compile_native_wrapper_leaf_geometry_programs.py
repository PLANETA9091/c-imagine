#!/usr/bin/env python3
"""Compile complete neutral original wrapper child resources to resident geometry
program bank. Runtime source wrapper queue and source visibility are independent.
No chosen child ID, source selected q, world output, or tint inference. Current
world AO/state-layer/context qualification is an external activation gate.
"""
import argparse,collections,hashlib,json,math,re,struct
from pathlib import Path
from compile_static_cfm2_resident_page import compile_bvh,rect_flags,indexed,syms,u,need,L,file_sha,sha
from compile_scene_optical_field import checksum
from resolve_native_atlas_uv import AtlasResolver
FACES=('down','up','north','south','west','east');BUCKETS=('unculled',*FACES)
def main():
 p=argparse.ArgumentParser(description=__doc__)
 for k in ('sourceRun','resourceProof','wrapperPayload','baseBank','nativeAtlas','common','dimensionSource','out'):p.add_argument(k,type=Path)
 a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True);c=L(a.sourceRun/'complete.json');g=L(a.resourceProof);root=L(a.wrapperPayload/'source-authenticated-kind4-bindings.json');gen=c['sourceGeneration'];need(g['sourceGeneration']==root['sourceGeneration']==gen and g['sourceGraphSHA256']==root['sameOriginalGraphSHA256']==c['sameRuntimeSourceGraphSHA256'],'original wrapper generation mismatch');need(g['sourceNeutralLeafRowsSHA256']==c['sourceNeutralLeavesSHA256']==file_sha(a.sourceRun/'actual-native-neutral-leaves.jsonl')and not g['refusals']and not g['materialResourceRefusals'],'original neutral resource proof missing');need(file_sha(a.sourceRun/'actual-native-state-default-layers.json')==c['sourceNativeStateDefaultLayersSHA256'],'original source default layers changed')
 actualDefault=L(a.sourceRun/'actual-native-state-default-layers.json')['nativeStatePlusOneToLayerSet'];ids=[r['actualSourceLeafResourceId']for r in root['localLeafSlots']];allRows={}
 for line in (a.sourceRun/'actual-native-neutral-leaves.jsonl').open():
  x=json.loads(line);i=x['sourceChildId'];
  if i in ids:allRows[i]=x
 need(set(ids)==set(allRows) and len(ids)==len(set(ids)),'exact all candidate leaf resources missing');manifest=L(a.baseBank/'manifest.json');need(manifest['nativeRegistry']==gen,'source base resource generation mismatch');spriteByName={x['name']:x for x in L(a.baseBank/'sprites.json')};resolver=AtlasResolver(a.nativeAtlas,spriteByName)
 dimension=L(a.dimensionSource);need(dimension['sourceRegistrySha256']==gen,'actual source dimension shade generation mismatch');shade=dimension['samples'][0]['sourceDimensionShade'];need(all(s['sourceDimensionShade']==shade for s in dimension['samples']+dimension.get('vanillaNeighborSamples',[])),'native source directional shade not static in measured context')
 common=[int(v,16)for v in re.findall(r'0x([0-9a-fA-F]{8})u',a.common.read_text())];need(len(common)==64 and len(set(common))==64,'native common geometry word dictionary')
 descs=[];bwords=[];mrefs=[];materials=[];materialIds={};directory=[];programs=[];rays=0;rects=0;corners=0;sourceWordControls=0
 # Wire profile independent leaf slots; no source selected output. Geometry
 # program IDs are relative and can be reindexed by external page allocator.
 for bind in root['localLeafSlots']:
  slot=bind['tileLocalLeafSlot'];program=slot-1;i=bind['actualSourceLeafResourceId'];r=allRows[i];need(r['sourceGeneration']==gen and r['sourceNeutralLeafComplete'] and r['sourceWorldVisibilityApplied']==False and r['sourceWorldLightingComputed']==False and r['sourceWorldTintColorComputed']==False,'non-neutral source leaf');need(r['sourceNeutralQuadCount']==bind['sourceNeutralQuadCount'] and r['representativeNativeStatePlusOne']==bind['sourceActualRepresentativeRawStateId'],'original leaf source binding mismatch');need(r['sourceRenderLayerPolicy']==bind['sourceRenderLayerPolicy'],'source layer policy differs');need(r['sourceRenderLayerPolicy']=='nativeStateRenderLayerFallback' and actualDefault[str(r['representativeNativeStatePlusOne'])]==1,'current kind4 profile ordinary original solid default layer only');need(r['sourceRepresentativeNativeLayers'][0]['nativeChunkLayerOrdinal']==0 and r['sourceModelAmbientOcclusion'],'current kind4 profile native solid AO source only')
  need([b['sourceBucket']for b in r['sourceNeutralBuckets']]==[*FACES,'unculled'],'native source bucket order mismatch');qs=[q for b in r['sourceNeutralBuckets']for q in b['quads']];need(len(qs)==r['sourceNeutralQuadCount']and all(q['tintIndex']==-1 and q['quadHasAO'] and q['sourceNativeFramePixelDigestsComplete'] and len(q['sourceNativeFrameRGBAHashes'])==1 for q in qs),'nonordinary native source quad requires separate source rule');resolved=[resolver.resolve(q)for q in qs];localNames=sorted(set(x[0]for x in resolved));need(len(localNames)<=16,'native material reference bound')
  desc=[]
  for ordinal,(q,tex)in enumerate(zip(qs,resolved)):
   bucket=BUCKETS.index(q['bucket']);face=q['faceOrdinal'];verts=[u(x)for x in q['rawPackedVertices']];need(FACES[face]==q['face']and len(verts)==32,'actual native quad shape');sourceShade=u(shade['shadedF32Bits'if q['shade']else'unshadedF32Bits'][face]);flags=int(r['sourceModelAmbientOcclusion'])|(int(q['quadHasAO'])<<1)|(int(bucket!=0)<<2)|(bucket<<8);h=[program,face,sourceShade,flags]
   for j in range(4):h.extend(verts[8*j:8*j+4])
   h.extend(verts[8*j+6]for j in range(4));h.extend((255,255,255,0));h.extend((0,0,0,0))
   for uv in tex[1]:h.extend(uv)
   h.extend(verts[8*j+7]for j in range(4));h.extend((localNames.index(tex[0]),ordinal,u(q['tintIndex'])));need(len(h)==47,'native leaf descriptor size');f=rect_flags(h);h[3]|=f;rects+=bool(f);desc.append(h+[checksum(h)]);corners+=4
   # Independently reverse source position/RGBA/normal/UV2 packed words;
   # original local UV resolver retains full native atlas affine identity.
   for j in range(4):need(h[4+4*j:8+4*j]==verts[8*j:8*j+4] and h[20+j]==verts[8*j+6]and h[40+j]==verts[8*j+7],'native leaf geometry lowering mismatch');sourceWordControls+=6
  bvh,bounds,nr=compile_bvh(desc);rays+=nr;digest=sha(json.dumps(r['sourceNeutralBuckets'],sort_keys=True,separators=(',',':')).encode());directory.extend((program,0,0,0,len(descs),len(desc),len(mrefs),len(localNames),len(bwords),len(bvh),0xffffffff,int(digest[:8],16),int(digest[8:16],16),int(manifest['files']['geometry.u24'][:8],16)))
  descs.extend(v for q in desc for v in q);bwords.extend(bvh)
  for name in localNames:
   if name not in materialIds:
    ns,w,h,rgba=resolver.material(name);need(w*h*4==len(rgba),'original source material bytes');materialIds[name]=len(materials);materials.append((ns,w,h,rgba,name))
   mrefs.append(materialIds[name])
  programs.append({'tileLocalLeafSlot':slot,'relativeGeometryProgramDirectoryIndex':program,'actualSourceLeafResourceId':i,'neutralGeometryResourceSha256':digest,'sourceRepresentativeNativeStatePlusOne':r['representativeNativeStatePlusOne'],'originalNeutralQuadCount':len(desc),'originalNativeQuadObjectIdentities':[q['sourceQuadResourceIdentity']for q in qs],'sourceNativeStaticModelAmbientOcclusion':r['sourceModelAmbientOcclusion'],'sourceNativeQuadAOTrue':len(qs),'sourceRenderLayerPolicy':r['sourceRenderLayerPolicy'],'sourceNativeDimensionShadeRequiresMatchingWorld':True,'sourceWorldAOStateGateRequired':True,'sourceRawTintRuleRequired':False,'originalMaterialNames':localNames,'sourceExactLocalBounds':bounds})
 gdict=sorted(set(descs)-set(common));qix,qw=indexed(descs,common+gdict);colorData=[];mtable=[]
 for slot,w,h,rgba,name in materials:
  colorData0=[int.from_bytes(rgba[j:j+4],'little')for j in range(0,len(rgba),4)];mtable.extend((slot,w,h,len(colorData),int(all(x==255 for x in rgba[3::4])),int(sha(rgba)[:8],16)));colorData.extend(colorData0)
 colors=sorted(set(colorData));pixix,pw=indexed(colorData,colors)
 sections={'geometry-words.u32':struct.pack('<%dI'%len(descs),*descs),'geometry-index.symbols':bytes(qix),'geometry-rare-dictionary.symbols':bytes(syms(gdict)),'material-table.symbols':bytes(syms(mtable)),'material-refs.symbols':bytes(syms(mrefs)),'material-rgba-dictionary.symbols':bytes(syms(colors)),'material-pixel-index.symbols':bytes(pixix),'bvh.symbols':bytes(syms(bwords)),'relative-program-directory.u32':struct.pack('<%dI'%len(directory),*directory)}
 for name,data in sections.items():(a.out/name).write_bytes(data)
 # Directory fields world position/native parent-state deliberately sentinel;
 # kind4 root binding and current source raw context must qualify externally.
 receipt={'schema':'cim.native-neutral-wrapper-geometry-bank.v1','scope':__doc__,'sourceGeneration':gen,'sourceGraphSHA256':root['sameOriginalGraphSHA256'],'sourceNeutralLeavesSHA256':c['sourceNeutralLeavesSHA256'],'sourceIndependentResourceProofSHA256':file_sha(a.resourceProof),'sourceNativeDefaultLayersSHA256':c['sourceNativeStateDefaultLayersSHA256'],'sourceActualDimensionShadeSHA256':file_sha(a.dimensionSource),'sourceOriginalModelCandidatePrograms':len(programs),'sourceNativeNeutralQuads':len(descs)//48,'sourceNativeNeutralCorners':corners,'sourceNativePackedWordControlsExact':sourceWordControls,'sourceExactRectangleWinding':rects,'sourceConservativeBVHRayControls':rays,'sourceMaterialCount':len(materials),'sourceMaterialPixelCount':len(colorData),'sourceGeometryDictionaryWords':len(common)+len(gdict),'sourceGeometryIndexWidth':qw,'sourceMaterialPaletteCount':len(colors),'sourceMaterialPixelIndexWidth':pw,'sourceCommonDictionarySha256':file_sha(a.common),'sourceNoChosenLeafOutput':True,'sourceNoWorldSelectedQuadGeometry':True,'worldPositionAndParentStateSentinelRequireProfileBinding':True,'sourceCurrentWorldSceneEligibilityRequiresExactRawContextAndVisibility':True,'programs':programs,'files':{name:{'bytes':len(data),'sha256':sha(data)}for name,data in sections.items()}}
 (a.out/'receipt.json').write_text(json.dumps(receipt,indent=2)+'\n');print({k:v for k,v in receipt.items()if k not in ('programs','files')})
if __name__=='__main__':main()
