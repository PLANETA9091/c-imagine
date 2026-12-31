#!/usr/bin/env python3
"""Source original collision cache construction (=native EmptyBlockGetter,
ZERO, empty context) plus same-registry actual current cache object receipt.
Qualify only exact source native height coordinates and sound object identity."""
import argparse,pathlib,json,struct,hashlib,collections,math
P=argparse.ArgumentParser(description=__doc__)
for n in ('native-live-cache','native-shapes','original-roof-catalog','original-class-facts','out'):
 P.add_argument('--'+n,type=pathlib.Path,required=True)
a=P.parse_args();O=a.out;O.mkdir(exist_ok=False);W=a.native_live_cache;S=a.native_shapes;read=lambda p:json.load(open(p))
cls={x['sourceRuntimeBlockClassId']:x for x in read(a.original_class_facts)};cache={x['sourceNativeStatePlusOne']:x for l in (W/'native-live-face-cache-states.jsonl').open()if(x:=json.loads(l))}
old=read(a.original_roof_catalog);assert old['registrySha256']=='a1b1eddc6f9a308cd1581daec40f0d7a2b654c352a90c910b609767cd96131f5';copper={v['sourceRawStatePlusOne']for v in old['states'].values()}
shape={x['sha256']:x['boxesRawDoubleBits']for l in (S/'shape-bank.jsonl').open()if(x:=json.loads(l))}
def d(x):return struct.unpack('<d',struct.pack('<Q',x&0xffffffffffffffff))[0]
def code(s):
 if not s:return 1 # reserved -infinity (real empty collision shape)
 m=max(d(b[4])for b in s);v=m*65536
 return int(v)+0x100000 if math.isfinite(v) and v.is_integer() and -0x0ffffe<=v<=0x0fffff else 0
height={k:code(v)for k,v in shape.items()};rows=[];counts=collections.Counter();copperEvent={'volumeBits':1065353216,'pitchBits':1065353216,**{k:'minecraft:block.copper.'+k for k in ('break','step','place','hit','fall')}}
for l in (S/'state-shapes.jsonl').open():
 s=json.loads(l)
 if s.get('type')!='state':continue
 raw=s['nativeId']+1;c=cache[raw];a=cls[c['sourceRuntimeBlockClassId']];kind=0
 if a['sourceOriginalSlabSubclass']:
  p=dict(x.split('=')for x in s['canonical'].split('[')[1][:-1].split(','));kind={'bottom':1,'top':2,'double':3}[p['type']]
 h=height.get(s.get('collision'),0)if c['sourceNativeCacheObjectIdentity'] else 0
 # Different known final source sound event/float tuple proves nonidentity;
 # matching tuple alone is NOT enough to assert native singleton identity.
 snd=0
 if a['sourceFinalBlockSoundIdentityProved'] and s.get('sound'):
  if s['sound']!=copperEvent:snd=1
  elif raw in copper:snd=2
 if raw in copper:assert snd==2 and h!=0
 rows.append((raw,h,kind,snd));counts['height']+=h!=0;counts['soundKnown']+=snd!=0;counts['copperIdentity']+=snd==2;counts['slabs']+=kind!=0;counts['allKnown']+=h!=0 and snd!=0
assert len(rows)==77600
data=b''.join(struct.pack('<IBB',h,k,s)for raw,h,k,s in rows);(O/'source-raw-roof-physical-facts.bin').write_bytes(data)
proof={'sourceRegistrySHA256':old['registrySha256'],'sourceRawStateRows':len(rows),'sourceActualCurrentNativeCollisionCachePresentStates':sum(bool(x['sourceNativeCacheObjectIdentity'])for x in cache.values()),'sourceHistoricalNativeShapeWorkerExactCacheConstructorOperands':True,'sourceExactBinaryHeightQualifiedStates':counts['height'],'sourceFinalSoundIdentityQualifiedStates':counts['soundKnown'],'sourceRegisteredOriginalCopperSingletonQualifiedStates':counts['copperIdentity'],'sourceExactNativeSlabSubclassStates':counts['slabs'],'sourceFullRawFactsQualifiedStates':counts['allKnown'],'sourceHeightQuantizationExactStep':'1/65536; no rounding admitted; original native Mth.equal epsilon < step','sourceRawFactsSHA256':hashlib.sha256(data).hexdigest(),'sourceCollisionHeightUnknownExplicitlyZero':True,'sourceSoundMatchingTupleUnknownUnlessSingletonProof':True}
(O/'source-raw-roof-physical-facts-proof.json').write_text(json.dumps(proof,indent=2));print(proof)
