#!/usr/bin/env python3
"""Rank-bind exact canonical original Voxy source output pages, immutable
canonical source words and captured source draw/bank identity. No carrier
activation, original source renderer can produce new LODs, not this binder."""
import argparse,pathlib,json,hashlib,collections
P=pathlib.Path
sha=lambda b:hashlib.sha256(b).hexdigest()
sha1=lambda b:hashlib.sha1(b).hexdigest()
def need(x,m):
 if not x:raise ValueError(m)
def rd(d):
 v=0
 for n in d:v=v*192+n
 return v
def fnv(w):
 h=0x811c9dc5
 for v in w:h=((h^v)*0x1000193)&0xffffffff
 return h
def main():
 p=argparse.ArgumentParser(description=__doc__);[p.add_argument(n,type=P)for n in ('canonical','oldPalette','rank','source','independentProof','pack','out')];a=p.parse_args()
 rank=json.loads(a.rank.read_bytes());old=json.loads(a.oldPalette.read_bytes())['packetBytes'];new=rank['packetBytes'];tail=bytes(rank['displacementPacketBytes']+rank['keyTablePacketBytes'])
 need(len(old)==len(new)==192 and len(set(old))==192 and set(old)==set(new),'exact original optical domain')
 need(sha(bytes(old))=='1fec6ca1621d28eb1009cf105c9620563aaa66d0093b1c656c130e55f02bcbe5','canonical original Voxy logical alphabet')
 need(sha(bytes(new))=='3939643fed01ec2657748f141bb07149e96dc0d08c097d63f931b5a3d2bbdb1e'and sha(tail)=='555891b765e1fecd71cab4ceba1f811324d632afee527a64d63cbcc35f096a19','frozen actual native rank generation')
 oi={b:i for i,b in enumerate(old)};ni={b:i for i,b in enumerate(new)}
 proof=json.loads(a.independentProof.read_bytes());src0=json.loads((a.source/'complete.json').read_text());need(proof['sourceFixtureLifetime']==src0['sourceFixtureLifetime'] and src0['actualNativeVoxyRuntime'] and src0['sourceObserverNeverGeneratedLOD'],'actual independent Voxy native source authority')
 a.out.mkdir(parents=True,exist_ok=False);packsha=sha1(a.pack.read_bytes());details=[];counts=collections.Counter()
 for f in sorted(a.canonical.glob('gpu-*')):
  folder=a.out/f.name;folder.mkdir();cat=json.loads((f/'native-render-pages.json').read_text());rec=json.loads((f/'source-native-pages.json').read_text());src=(a.source/f.name/'receipt.json').read_bytes();j=json.loads(src)
  need(cat['sourceCompilerMetadata']['sourceCaptureReceiptSHA256']==sha(src) and j['sourceGPUOriginalNativeDrawSubmissionObserved'],'actual original source native draw receipt')
  pp=next(x for x in proof['frames']if x['sourceFrame']==f.name);need(pp['allCapturedOriginalOpaqueRangesComplete'] and pp['counts']['exactNativeMapPackets']==len(rec['pages'])==len(cat['pages']),'independent native source coverage')
  target=[];per=[]
  for e,r in zip(cat['pages'],rec['pages']):
   raw=(f/e['rawFile']).read_bytes();need(len(raw)==16384 and e['rawSHA256']==r['nativePacketSHA256']==sha(raw),'original complete native page digest')
   symbols=bytes(oi[b]for b in raw);w=[rd(symbols[i:i+5])for i in range(0,160,5)]
   need(w[0]==0x43495658 and w[1]==2 and w[31]==fnv(w[:31])and w[22]==j['sourceNativeViewportFrameId'] and w[17]<=15800 and not any(symbols[w[17]:]),'canonical original Voxy header and tail')
   need(sha(symbols[4096:])==r['sourceBankSHA']and w[9]>0 and w[9]<=7 and w[7]==r['sourceOriginalQuadCount'] and (w[4]<<32|w[3])==int(r['sourceNativeSectionKey']) and w[6]==r['sourceOriginalQuadStart'] and w[5]==r['sourceOriginalDrawCommandIndex'],'exact source draw range and native face bank')
   wire=bytes(new[d]for d in symbols[:15800])+tail+bytes([new[0]])*(16384-16120)
   back=bytes(old[ni[b]]for b in wire[:15800])+bytes([old[0]])*(16384-15800)
   need(back==raw and wire[15800:16120]==tail and all(b==new[0]for b in wire[16120:]),'rank exact reverse')
   (folder/e['rawFile']).write_bytes(wire)
   target.append({'logicalKey':e['logicalKey'],'scope':'viewer','rawFile':e['rawFile'],'rawSHA256':sha(wire),'mutableRanges':[],'carriers':[]})
   per.append({'logicalKey':e['logicalKey'],'rawFile':e['rawFile'],'canonicalOriginalSHA256':sha(raw),'rankNativeMapSHA256':sha(wire),'sourceOriginalRawQuadWordsSHA':r['sourceOriginalQuadWordsSHA'],'sourceBankSHA256':r['sourceBankSHA'],'sourceSectionKeyUnsigned':r['sourceNativeSectionKey'],'sourceGroup':w[9],'sourceLevel':w[23],'sourceFrame':w[22],'sourceDrawCommandIndex':w[5],'sourceQuadStart':w[6],'sourceQuadCount':w[7],'sourceBankEnd':w[17]})
   counts['exactRankNativeMapRoundtrips']+=1;counts['exactOriginalOpaqueNativeQuads']+=w[7];counts['exactRankPayloadSymbols']+=15800
  meta=dict(cat['sourceCompilerMetadata']);meta.update({'sourceRawCameraF64':j['sourceNativeCamera'],'sourceRawViewportSize':j['sourceNativeViewportSize'],'sourceOriginalCameraBoundOnly':True,'exactRankTailSHA256':sha(tail),'canonicalSourceOriginalProofSHA256':sha(a.independentProof.read_bytes()),'sourceLivePageAdmission':False,'targetCarrierAdmission':False,'sourceOriginalLightingFogSSAOTranslucencyUnqualified':True,'stockSourceVisualParityProven':False,'sourceCompilerDoesNotGenerateLOD':True})
  catalog={'schema':'cim.native-render-pages.v1','packSha1':packsha,'pages':target,'sourceCompilerMetadata':meta}
  cpath=folder/'native-render-pages.UNADMITTED-DATA-ONLY.json';cpath.write_text(json.dumps(catalog,indent=2)+'\n')
  rows={'sourceOriginalVoxyRuntime':True,'sourceFixtureLifetime':j['sourceFixtureLifetime'],'sourceNativeCamera':j['sourceNativeCamera'],'sourceNativeViewportFrameId':j['sourceNativeViewportFrameId'],'sourceCaptureReceiptSHA256':sha(src),'originalNativeDrawCommands':j['sourceNativeDrawCount'],'uncoveredDrawCommands':rec['uncoveredDrawCommands'],'catalogSHA256':sha(cpath.read_bytes()),'rows':per}
  rpath=folder/'source-native-rank-pages.json';rpath.write_text(json.dumps(rows,indent=2)+'\n');details.append({'sourceFrame':f.name,'sourceRankReceiptSHA256':sha(rpath.read_bytes()),'catalogSHA256':sha(cpath.read_bytes()),'pages':len(per)})
 need(counts['exactOriginalOpaqueNativeQuads']==proof['counts']['exactNativeRawQuads']==9202 and counts['exactRankNativeMapRoundtrips']==proof['counts']['exactNativeMapPackets']==123,'original native source repartition coverage')
 output={'scope':__doc__,'packSHA1':packsha,'sourceFixtureLifetime':src0['sourceFixtureLifetime'],'actualSourceIndependentRepartitionProofSHA256':sha(a.independentProof.read_bytes()),'originalVoxyRuntime':True,'sourceActualNativeVisibleLODLevels':src0['sourceActualGPUVisibleLODLevels'],'rankPaletteSHA256':sha(bytes(new)),'immutableRankTailSHA256':sha(tail),'counts':dict(counts),'frames':details,'stockSourceVisualParityProven':False,'sourceLivePageAdmission':False,'carrierAdmission':False}
 (a.out/'receipt.json').write_text(json.dumps(output,indent=2)+'\n');print(json.dumps(output,indent=2))
if __name__=='__main__':main()
