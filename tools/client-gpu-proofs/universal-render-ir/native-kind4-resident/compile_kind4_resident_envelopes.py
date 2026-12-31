#!/usr/bin/env python3
"""Source-authenticated CIW4 static resident variant headers.
No server-selected source seeds/leaf queues/quad geometry/visibility.
Caller supplies actual native resident page byte/symbol layout and original
qualified CFM3 static source context program; no guessed absolute offsets.
"""
import argparse,pathlib,json,hashlib,struct
P=argparse.ArgumentParser(description=__doc__);P.add_argument('wrapper_payload_dir',type=pathlib.Path);P.add_argument('leaf_geometry_dir',type=pathlib.Path);P.add_argument('source_seed_dispatch',type=pathlib.Path);P.add_argument('cfm3_symbols',type=pathlib.Path);P.add_argument('layout',type=pathlib.Path);P.add_argument('out',type=pathlib.Path);P.add_argument('--cfm3-receipt',type=pathlib.Path);a=P.parse_args();a.out.mkdir(parents=True,exist_ok=False)
sha=lambda b:hashlib.sha256(b).hexdigest();read=lambda p:json.loads(p.read_text());prefix=lambda x:int(x[:8],16)
W=a.wrapper_payload_dir;payload=(W/'resident-wrapper.optical-symbols.u8').read_bytes();wp=read(W/'proof.json');bind=read(W/'source-authenticated-kind4-bindings.json');G=a.leaf_geometry_dir;gb=(G/'receipt.json').read_bytes();g=json.loads(gb);seed=read(a.source_seed_dispatch);cfm=a.cfm3_symbols.read_bytes();cfmReceiptPath=a.cfm3_receipt or a.cfm3_symbols.parent/'receipt.json';cfmReceipt=read(cfmReceiptPath);lay=read(a.layout)
assert len(payload)==wp['staticResourcePayloadSymbols'] and sha(payload)==wp['payloadSHA256']==bind['payloadSHA256'];assert wp['sourceGeneration']==bind['sourceGeneration']==g['sourceGeneration']==seed['sourceRegistryGeneration'];assert bind['sameOriginalGraphSHA256']==g['sourceGraphSHA256']
for name,v in g['files'].items():b=(G/name).read_bytes();assert len(b)==v['bytes']and sha(b)==v['sha256']
assert wp['actualLocalLeafIdentityOrder']==[p['actualSourceLeafResourceId']for p in g['programs']]==[p['actualSourceLeafResourceId']for p in bind['localLeafSlots']]
leafCount=len(g['programs']);assert all(x['tileLocalLeafSlot']==i+1 and x['relativeGeometryProgramDirectoryIndex']==i for i,x in enumerate(g['programs']))
dirs=(G/'relative-program-directory.u32').read_bytes();assert len(dirs)==56*leafCount
for i in range(leafCount):row=struct.unpack_from('<14I',dirs,56*i);assert row[0]==i and row[1:4]==(0,0,0)and row[10]==0xffffffff
seedStates={x['nativeStatePlusOne']:x for x in seed['sourceDefaultSeedQualifiedRawStates']};assert all(s in seedStates for s in wp['actualRawStateIds']);assert all(seedStates[s]['sourceDefaultPositionSeedQualified']for s in wp['actualRawStateIds'])
tail=lay['residentTailStart'];end=lay['residentEnd'];graph=lay['wrapperGraphAbsOffset'];cfmBase=lay['cfm3AbsOffset'];cfmWords=lay['cfm3WordCount'];base=lay['leafProgramBase'];cap=lay['nativeGeometryProgramCount'];offsets={int(k):v for k,v in lay['envelopeAbsOffsetsByRawState'].items()}
assert 0<=tail<end<=16384 and 0<=base<cap<=255 and leafCount<=cap-base;assert len(cfm)==cfmWords*4 and cfmWords>0 and all(x<192 for x in cfm);assert sha(cfm)==lay['cfm3SymbolsSHA256']==cfmReceipt['sourceNativeRelationProfileSymbolsSHA256'];assert cfmReceipt['u24Words']==cfmWords and cfmReceipt['actualBase192MapSymbols']==len(cfm) and set(wp['actualRawStateIds'])<=set(cfmReceipt['rawStateKeys']);assert not cfmReceipt['sourceSelectedWorldOutputsTransported'] and not cfmReceipt['sourceStateUnknownCallbacksOrRequiredShapes'] and cfmReceipt['sourceActualNativeWorldFaceControlsExact']>0;assert set(offsets)==set(wp['actualRawStateIds'])
# Decode original static CFM3 source words; this binds exact supplied bytes,
# source face relation proof/generation independently verified by caller.
def undigits(xs):
 n=0
 for x in xs:assert 0<=x<192;n=n*192+x
 return n
assert all(undigits(cfm[i:i+4])<1<<24 for i in range(0,len(cfm),4))
intervals=[(graph,graph+len(payload)),(cfmBase,cfmBase+len(cfm))]+[(v,v+80)for v in offsets.values()]
assert all(tail<=x<y<=end for x,y in intervals);assert all(x[1]<=y[0]or y[1]<=x[0]for i,x in enumerate(intervals)for y in intervals[i+1:])
identity=[prefix(g['sourceGeneration']),prefix(g['sourceNeutralLeavesSHA256']),prefix(g['sourceGraphSHA256']),prefix(sha(gb))]
def digits5(x):
 r=bytearray(5)
 for j in range(4,-1,-1):r[j]=x%192;x//=192
 assert not x
 return r
def fnv(words):
 h=0x811c9dc5
 for v in words:h=((h^v)*0x01000193)&0xffffffff
 return h
rows=[]
for r in bind['programDirectoryRows']:
 state=r['nativeStatePlusOne'];fact=seedStates[state];layer=fact['actualNativeSourceLayerMask'];assert layer in(1,2,4,8)
 flags=1|(2 if fact['actualRootSourceModelDefaultAO']else 0)
 words=[0x43495734,1,r['wrapperRootResourceId'],state,layer,leafCount,graph,len(payload),cfmBase,cfmWords,*identity,flags];assert len(words)==15;words.append(fnv(words));data=b''.join(digits5(x)for x in words);assert len(data)==80 and [undigits(data[i:i+5])for i in range(0,80,5)]==words
 variant=[base,state,4,offsets[state],80];(a.out/f'kind4-envelope-{state}.symbols').write_bytes(data);rows.append({'nativeStatePlusOne':state,'sourceRootResourceId':r['wrapperRootResourceId'],'residentVariantRowU32':variant,'envelopeAbsoluteSymbolOffset':offsets[state],'envelopeSymbolSHA256':sha(data),'envelopeWordsU32':words,'sourcePositionSeedDefaultQualified':True,'sourceParentModelDefaultAO':bool(flags&2)})
result={'layoutScope':lay.get('scope','caller actual resident page layout'),'scope':'Exact source generation static CIW4 envelope + native raw state variant bindings. Actual neutral candidates only; original source default seed recipe and parent model AO gate from actual source class/world witness. CFM3 profile source relationship and native page layout supplied externally, validated range+digest. No selected output transport or GPU claim.','sourceGeneration':g['sourceGeneration'],'sourceRegistryPrefix':identity[0],'sourceGeometryGenerationPrefix':identity[1],'sourceGraphDigestPrefix':identity[2],'sourceLeafBankDigestPrefix':identity[3],'sourceGeometryGenerationPrefixDefinition':'actual same-runtime source neutral leaf resource capture SHA256','sourceLeafBankDigestPrefixDefinition':'compiled complete neutral leaf geometry receipt SHA256','sourceIdentityExpectedUvec4':identity,'sourceGraphPayloadSHA256':sha(payload),'sourceLeafGeometryReceiptSHA256':sha(gb),'sourceSeedDispatchProofSHA256':sha(a.source_seed_dispatch.read_bytes()),'sourceCFM3SymbolsSHA256':sha(cfm),'sourceCFM3ReceiptSHA256':sha(cfmReceiptPath.read_bytes()),'nativeResidentVariantRows':rows,'nativeLeafProgramBase':base,'nativeCandidateLeafCount':leafCount,'nativeGraphSymbols':len(payload),'nativeContextSymbols':len(cfm),'sourceOutputSelectionTransported':False}
(a.out/'proof.json').write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))
