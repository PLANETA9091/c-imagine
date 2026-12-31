#!/usr/bin/env python3
"""Immutable uniform random sample of distinct registered mod block/item IDs.
Seed from owner request ID; no renderer compatibility filtering or resampling.
Use original default state/default item stack in source runtime, not selected raw visual state.
"""
import json,pathlib,hashlib,argparse,collections
P=pathlib.Path
p=argparse.ArgumentParser(description=__doc__);p.add_argument('blocks',type=P);p.add_argument('items',type=P);p.add_argument('seed');p.add_argument('out',type=P);a=p.parse_args()
b=json.loads(a.blocks.read_text());rows=[json.loads(l)for l in a.items.open()];bids=sorted(b['blockCounts']);itemrows=[j for j in rows if j.get('type')=='item'];assert len(itemrows)==rows[0]['count'];assert len({j['item']for j in itemrows})==len(itemrows)
def sample(ids,kind):
 ids=sorted(x for x in ids if not x.startswith('minecraft:'));assert len(ids)>=20
 ranked=sorted(ids,key=lambda x:hashlib.sha256((a.seed+'|'+kind+'|'+x).encode()).digest())
 return ranked[:20],len(ids)
blocks,bc=sample(bids,'block');items,ic=sample([j['item']for j in itemrows],'item')
r={'schema':'CIM-random-render-audit-v1','seed':a.seed,'selection':'uniform SHA256 rank over distinct modded registry identifiers; no filtering by known rendering capability; no replacements','blockRegistrySHA256':hashlib.sha256(a.blocks.read_bytes()).hexdigest(),'itemRegistrySourceSHA256':hashlib.sha256(a.items.read_bytes()).hexdigest(),'blockPopulation':bc,'itemPopulation':ic,'blockCount':20,'itemCount':20,'blocks':blocks,'items':items,'blockSelection':'native defaultBlockState in actual source runtime','itemSelection':'native default stack in actual source runtime','status':'selected; actual visual tests pending'}
a.out.write_text(json.dumps(r,indent=2));print(json.dumps(r,indent=2))
