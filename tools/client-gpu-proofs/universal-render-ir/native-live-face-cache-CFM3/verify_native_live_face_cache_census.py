#!/usr/bin/env python3
"""Bind original live source native face-cache resources to exact prior native
JVM all-pair relation. No fallback shape guess or origin-world selected q.
Unknown source callback/uncached shape explicitly absent. Runtime resource
lifetime and actual loaded raw state closure remain mandatory.
"""
import argparse,json,struct,hashlib,collections
from pathlib import Path
L=lambda p:json.loads(p.read_text());sha=lambda b:hashlib.sha256(b).hexdigest()
AX=(1,1,2,2,0,0);ORDER=(2,3,4,5,0,1);NAMES=('down','up','north','south','west','east')
def canon(box):return tuple(sorted(tuple(int(v)&0xffffffffffffffff for v in x)for x in box))
def need(ok,msg):
 if not ok:raise ValueError(msg)
def main():
 p=argparse.ArgumentParser(description=__doc__)
 for k in ('run','shapeBank','nativeFullFaceRelation','dispatchProof','out'):p.add_argument(k,type=Path)
 a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True);c=L(a.run/'complete.json');dp=L(a.dispatchProof);full=L(a.nativeFullFaceRelation/'proof.json');need(c['actualNativeSource']and c['sourceRegistryVerified']and not c['ownerWorldModified']and c['sourceCacheCensusCaptured']and c['sourceCacheCensusLifetime']==c['sourceFixtureLifetime'],'actual source cache capture incomplete');need(dp['sourceNativeCacheBranchExact']and dp['actualSourceCacheMethod']==c['sourceNativeFaceCacheMethodDispatch'],'original actual native source cache bytecode changed')
 sf=a.run/'native-live-face-cache-states.jsonl';vf=a.run/'native-live-face-cache-shapes.jsonl';df=a.run/'native-live-face-cache-dispatch.json';need(sha(sf.read_bytes())==c['sourceNativeFaceCacheStateSHA256']and sha(vf.read_bytes())==c['sourceNativeFaceCacheShapesSHA256']and sha(df.read_bytes())==c['sourceNativeFaceCacheDispatchSHA256'],'actual native cache source receipts changed');need(sha(a.shapeBank.read_bytes())==full['sourceShapeBankSha256'],'original native source face geometry bank mismatch');orig={r['sha256']:canon(r['boxesRawDoubleBits'])for line in a.shapeBank.open()if(r:=json.loads(line))};axes=[L(a.nativeFullFaceRelation/f'source-face-shape-ids-axis{i}.json')for i in range(3)];state=(a.nativeFullFaceRelation/'native-state-face-shape-ids.u16').read_bytes();need(len(state)==12*full['sourceStates'],'original global native directional state map rows');relation=(a.nativeFullFaceRelation/'native-original-face-relation.bits').read_bytes();need(sha(relation)==full['nativeRelationSha256'],'original exact JVM relation changed')
 live={r['sourceFaceResourceIdentity']:canon(r['sourceFace']['boxesBinary64Raw'])for line in vf.open()if(r:=json.loads(line))};need(len(live)==c['sourceNativeFaceCacheUniqueShapeObjects'],'actual native shape resource count');nativeDispatch={r['sourceRuntimeBlockClassId']:r for r in L(df)};proofDispatch={r['sourceRuntimeBlockClassId']:r for r in dp['sourceClassRules']};need(set(nativeDispatch)==set(proofDispatch)and len(nativeDispatch)==c['sourceNativeFaceCacheUniqueBlockClasses'],'source actual native callback identity');need(all(nativeDispatch[k]['sourceRuntimeBlockClass']==proofDispatch[k]['sourceRuntimeBlockClass']for k in nativeDispatch),'source runtime block identity differs');
 rows=0;cache=0;bound=0;skip=hide=both=qualified=0;canOcc=0;cacheArrayIdentity=set();stateCacheIdentity=set();bad=[];flags=bytearray();out=bytearray();nativeFaceControls=0;unqualified=[];stateFlags={};stateIdsByResource=collections.defaultdict(list)
 for line in sf.open():
  r=json.loads(line);rows+=1;i=r['sourceNativeStatePlusOne'];need(i==rows,'source original raw registry order differs');cl=r['sourceRuntimeBlockClassId'];need(cl in proofDispatch,'actual source callback identity absent');d=proofDispatch[cl];ds=d['skipRendering']['nativeExactConstantFalse']and d['skipRendering']['actualSourceMethodDigestVerified'];dh=d['hidesNeighborFace']['nativeExactConstantFalse']and d['hidesNeighborFace']['actualSourceMethodDigestVerified'];skip+=ds;hide+=dh;both+=ds and dh
  ids=r['sourceFaceCacheResourceIDs'];need(len(ids)==6,'source native direction width');arr=r['sourceNativeFaceArrayIdentity'];sc=r['sourceNativeCacheObjectIdentity'];can=r['sourceCanOcclude'];support=r['sourceSupportsExternalFaceHiding'];need(type(can)==type(support)==bool,'source actual raw native boolean');canOcc+=can;stateCacheIdentity.add(sc);fl=64|(2 if can else 0)|(4 if ds else 0)|(8 if dh else 0)|(16 if support else 0);got=[65535]*6
  if arr:
   cache+=1;cacheArrayIdentity.add(arr);need(sc and all(v in live for v in ids),'source cached original actual native resource missing');old=struct.unpack_from('<6H',state,(i-1)*12);g=[old[ORDER[d]]for d in range(6)];mismatch=[d for d in range(6)if live[ids[d]]!=orig[axes[AX[d]][g[d]]]];nativeFaceControls+=6
   if mismatch:bad.append({'nativeStatePlusOne':i,'directionRefusals':mismatch,'sourceClass':nativeDispatch[cl]['sourceRuntimeBlockClass']});fl|=32
   else:bound+=1;fl|=1;got=g
  else:need(all(v==0 for v in ids),'source fallback branch carries cached face IDs');unqualified.append(i)
  if ds and dh and fl&1:qualified+=1
  flags.append(fl);out.extend(struct.pack('<6H',*got));stateFlags[i]=fl
 need(rows==c['sourceNativeStateCacheRows']==full['sourceStates'] and cache==c['sourceNativeFaceCacheAdmittedBranch'] and rows-cache==c['sourceNativeFaceCacheFallbackBranch'] and nativeFaceControls==c['sourceNativeFaceCacheActualNativeMethodIdentityReads'] and len(cacheArrayIdentity)==c['sourceNativeFaceCacheUniqueArrays'],'actual original source native cache row/branch receipt mismatch')
 # Independent real original world face context: each source known cache
 # identity must match actual native world/empty direct method object and
 # same prior original shape geometry. Uncached still separate qualification.
 local=[];faceControls=0
 for phase in ('baseline','neighbor-edit','restore'):
  sc=L(a.run/(phase+'-native-context.json'));need(sc['sourceFixtureLifetime']==c['sourceFixtureLifetime'],'actual source scene resource lifetime differs');ww={};
  for r in sc['actualSourceRawStateMethodBindings']:
   i=r['nativeStateId']+1;fl=stateFlags[i];shapeRows=r['sourceFaceResources'];need(len(shapeRows)==6,'source live native face shape rows');old=struct.unpack_from('<6H',state,(i-1)*12);g=[old[ORDER[d]]for d in range(6)];cacheBranch=bool(fl&1);knownOriginal=all(canon(q['actualNativeWorldFace']['boxesBinary64Raw'])==canon(q['actualNativeEmptyFace']['boxesBinary64Raw'])==orig[axes[AX[j]][g[j]]]for j,q in enumerate(shapeRows));
   if cacheBranch:need(r['sourceWorldFaceCacheBranch']and all(q['cachedExactObject']for q in shapeRows)and knownOriginal,'qualified actual native live cached face differs in source world');faceControls+=6
   ww[tuple(r['sourcePosition'])]={'state':i,'cacheBranchQualified':cacheBranch,'actualWorldAndEmptyNativeShapeExact':knownOriginal,'sourceBothDefaultCallbacks':fl&12==12,'sourceCanOcclude':bool(fl&2)}
  for r in sc['samples']:
   k=tuple(r['sourcePosition']);s=ww[k];local.append({'phase':phase,'pos':k,'sourceNativeStatePlusOne':s['state'],'sourceCacheBranchQualified':s['cacheBranchQualified'],'actualWorldAndEmptyNativeShapeExact':s['actualWorldAndEmptyNativeShapeExact'],'sourceBothDefaultCallbacks':s['sourceBothDefaultCallbacks']})
 (a.out/'native-live-qualified-state-face-ids.u16').write_bytes(out);(a.out/'native-live-source-face-qualification.u8').write_bytes(flags);res={'scope':__doc__,'sourceNativeStateCacheRows':rows,'sourceNativeCacheActualMethodFaceReads':nativeFaceControls,'sourceNativeCacheBranchRows':cache,'sourceOriginalLiveCachedShapeRowsExact':bound,'sourceOriginalLiveCachedShapeFaceIDsExact':bound*6,'sourceUncachedFallbackRowsExplicit':rows-cache,'sourceCachedShapeMismatchRowsExplicit':len(bad),'sourceNativeSkipConstantFalseQualifiedRows':skip,'sourceNativeHideConstantFalseQualifiedRows':hide,'sourceBothConstantFalseQualifiedRows':both,'sourceCachedShapeAndBothDefaultCallbacksQualifiedRows':qualified,'sourceCanOccludeTrueRows':canOcc,'sourceActualNativeCacheArrays':len(cacheArrayIdentity),'sourceActualLiveWorldFaceControlsExact':faceControls,'sourceNativeCacheLifetime':c['sourceFixtureLifetime'],'sourceNativeGlobalOriginalJVMRelationSHA256':full['nativeRelationSha256'],'sourceNativeCacheReceiptSHA256':sha((a.run/'complete.json').read_bytes()),'sourceNativeCallbackProofSHA256':sha(a.dispatchProof.read_bytes()),'qualifiedFaceIDsSHA256':sha(out),'sourceFlagsSHA256':sha(flags),'sourceFaceIDsNativeDirectionOrder':list(NAMES),'sourceFaceIDUnknown':65535,'sourceFlagBits':{'0':'cached six native shape IDs exact','1':'native canOcclude','2':'exact source skip constant false','3':'exact source hidesNeighborFace constant false','4':'native supportsExternalFaceHiding','5':'cache exists but original source shape extent mismatch (refused)','6':'actual raw source state bound'},'actualWorldRootSourceControls':local,'sourceShapeMismatches':bad};(a.out/'proof.json').write_text(json.dumps(res,indent=2)+'\n');print({k:v for k,v in res.items()if k!='sourceShapeMismatches'})
if __name__=='__main__':main()
