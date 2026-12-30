#!/usr/bin/env python3
"""Verify actual native EmptyBlockGetter base shape/sound records.
A static empty-neighbor/collision-context read is NOT a real world guarantee."""
import collections,hashlib,json,math,struct,sys
from pathlib import Path
import argparse
arg=argparse.ArgumentParser();arg.add_argument('run',type=Path);arg.add_argument('--registry',type=Path,required=True);arg.add_argument('--base-model-run',type=Path,required=True);args=arg.parse_args();r=args.run.resolve();src=args.registry.resolve()
registry=json.loads(src.read_text());sha=hashlib.sha256(src.read_bytes()).hexdigest()
result=json.loads((r/'complete.json').read_text())
decoder=json.JSONDecoder();shapes={}
def f64(v):return struct.unpack('>d',struct.pack('>Q',v&0xffffffffffffffff))[0]
def f32(v):return struct.unpack('>f',struct.pack('>I',v&0xffffffff))[0]
for line in (r/'shape-bank.jsonl').open():
    row=json.loads(line);start=line.index('"boxesRawDoubleBits":')+len('"boxesRawDoubleBits":');_,end=decoder.raw_decode(line,start)
    key=row['sha256'];assert hashlib.sha256(line[start:end].encode()).hexdigest()==key and key not in shapes
    a=[tuple(f64(b) for b in box) for box in row['boxesRawDoubleBits']]
    assert all(len(b)==6 and all(math.isfinite(v) for v in b) and all(b[i]<=b[i+3] for i in range(3)) for b in a)
    shapes[key]=a
assert len(shapes)==result['uniqueShapePrograms']
base=args.base_model_run.resolve()
candidates={x['nativeId']:x for x in json.loads((base/'native-face-state-index.json').read_text()) if x['simpleOpaqueUnlitBakedCandidate']}
shape_keys=['outline','collision','interaction','visual','occlusion']+['occlusion_'+d for d in ['down','up','north','south','west','east']]
isfull=lambda x:shapes.get(x)==[(0.,0.,0.,1.,1.,1.)]
seen=set();count=collections.Counter();gaps=collections.Counter();reasons=collections.Counter();sound=collections.Counter();selected=[];cube=[];special=[]
with (r/'state-shapes.jsonl').open() as fp:
    start=json.loads(next(fp));assert start['type']=='open' and start['registrySha256']==sha
    for line in fp:
        row=json.loads(line)
        if row['type']=='end':
            assert row['result']==result;break
        i=row['nativeId'];assert i not in seen;seen.add(i);assert registry['byNativeId'][str(i)]==row['canonical']
        for k in shape_keys:
            if k in row:
                assert row[k] in shapes
                count[k+'_present']+=1
                if isfull(row[k]):count[k+'_full']+=1
                if not shapes[row[k]]:count[k+'_empty']+=1
        for k,v in row.get('gaps',{}).items():gaps[k]+=1;reasons[v]+=1
        if row.get('gaps'):count['rows_with_gaps']+=1
        if row['hasOffsetFunction']:count['offset_function']+=1
        if row['canOcclude']:count['can_occlude']+=1
        if row.get('fullCollision'):count['full_collision_flag']+=1
        if row.get('sound'):
            count['sound_present']+=1;sound[row['sound']['break']]+=1
        if row['air'] or row['blockEntity'] or row['hasFluid']:count['air_be_or_fluid']+=1
        if i in candidates:
            flag=(not row['air'] and not row['blockEntity'] and not row['hasFluid'] and not row['hasOffsetFunction'] and row['canOcclude'] and not row.get('gaps') and
                  row.get('fullCollision') and isfull(row.get('outline')) and isfull(row.get('collision')) and isfull(row.get('occlusion')) and
                  all(isfull(row.get('occlusion_'+d)) for d in ['down','up','north','south','west','east']) and row['lightEmission']==0)
            if flag:cube.append(dict(**candidates[i],sourceStaticShape=row))
            selected.append(dict(nativeId=i,canonical=row['canonical'],strictEmptyContextOpaqueFullCube=bool(flag),shape=row.get('outline'),collision=row.get('collision'),occlusion=row.get('occlusion'),canOcclude=row['canOcclude'],hasOffsetFunction=row['hasOffsetFunction'],lightEmission=row['lightEmission'],gaps=row.get('gaps')))
        name=row['canonical'].split('[')[0]
        if name in ['create:andesite_scaffolding','create:andesite_ladder','create:andesite_door','create:copycat_panel','create:copycat_step','create:schematic_table','create:water_wheel','create:analog_lever','create:andesite_casing','create:blaze_burner','create:track','create:acacia_window_pane']:
            special.append(row)
assert len(seen)==result['observed']==len(registry['byNativeId'])
assert count['rows_with_gaps']==result['rowGaps'] and sum(gaps.values())==result['fieldGaps']
summary=dict(nativeStateCount=len(seen),uniqueShapePrograms=len(shapes),nativeRowsWithGaps=result['rowGaps'],nativeFieldGaps=result['fieldGaps'],counts=dict(count),gapFields=dict(gaps),gapReasons=dict(reasons),distinctDefaultBreakSoundIds=len(sound),
    strictSimpleOpaqueBaseCandidates=len(candidates),strictEmptyContextOpaqueFullCubes=len(cube),
    scope='Native actual base shapes and default sounds from EmptyBlockGetter/empty CollisionContext. Context-specific model, shape, sound override, tool behavior, collision and actual world still require source authority.')
(r/'verified-shapes.json').write_text(json.dumps(summary,indent=2,sort_keys=True)+'\n')
(r/'strict-static-full-cube-candidates.json').write_text(json.dumps(cube,separators=(',',':')))
(r/'strict-static-gate-results.json').write_text(json.dumps(selected,separators=(',',':')))
(r/'owner-reported-block-base-shapes.json').write_text(json.dumps(special,separators=(',',':')))
print(json.dumps({k:v for k,v in summary.items() if isinstance(v,int) or k in ('counts','gapFields')},indent=2))
