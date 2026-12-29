#!/usr/bin/env python3
"""Bind target item models to observed original default-stack baked sprite pixels.

No first texture heuristic or fabricated missing sprite. Distinct source stack
variants are outside this default census; nontrivial dispatch remains a gap.
"""
import argparse, collections, hashlib, io, json, re, zipfile
from pathlib import Path
from PIL import Image


def canonical(value):
    return json.dumps(value, sort_keys=True, separators=(',', ':')).encode()


def digest(raw):
    return hashlib.sha256(raw).hexdigest()


def model_refs(node):
    if isinstance(node, dict):
        if node.get('type') == 'minecraft:model' and isinstance(node.get('model'), str):
            yield node['model']
        for entry in node.values():
            yield from model_refs(entry)
    elif isinstance(node, list):
        for entry in node:
            yield from model_refs(entry)


def build(base, receipts, output, report):
    if base.resolve() == output.resolve():
        raise ValueError('independent candidate required')
    source = {}
    complete = False
    for line in receipts.read_text().splitlines():
        r = json.loads(line)
        if r.get('allDefaultsVisited'):
            complete = True
        if r.get('defaultStack') and r.get('item'):
            if r['item'] in source:
                raise ValueError('duplicate original default observation')
            source[r['item']] = r
    if not complete:
        raise ValueError('source registry census incomplete')
    with zipfile.ZipFile(base) as z:
        entries = set(z.namelist())
        owners = collections.defaultdict(list)
        for name in sorted(entries):
            m = re.fullmatch(r'assets/c-imagine/items/([a-z0-9][a-z0-9_.-]*)/(.+)\.json', name)
            if not m:
                continue
            item = f'{m[1]}:{m[2]}'
            node = json.loads(z.read(name)).get('model', {})
            simple = isinstance(node, dict) and node.get('type') == 'minecraft:model'
            for ref in set(model_refs(node)):
                if ref.startswith('c-imagine:items/'):
                    p = f'assets/c-imagine/models/{ref.split(":",1)[1]}.json'
                    if p in entries:
                        owners[p].append((item, simple))
        missing = 0
        gaps = collections.Counter()
        proof = []
        changes = {}
        assets = {}
        for name, items in sorted(owners.items()):
            model = json.loads(z.read(name))
            textures = model.get('textures', {})
            if 'particle' in textures:
                continue
            missing += 1
            try:
                observed = []
                for item, simple in items:
                    if not simple:
                        raise ValueError('nontrivial target dispatch')
                    row = source.get(item)
                    if row is None:
                        raise ValueError('no original default observation')
                    if row.get('status') != 'captured':
                        raise ValueError('original '+row.get('status','unknown'))
                    raw = (receipts.parent/'native-item-particle-textures'/f"{row['sourceImageSha256']}.png").read_bytes()
                    if digest(raw) != row['sourceImageSha256']:
                        raise ValueError('receipt pixel hash mismatch')
                    with Image.open(io.BytesIO(raw)) as im:
                        if list(im.size) != row['sheet']:
                            raise ValueError('receipt sheet extent mismatch')
                    meta = None
                    if 'animation' in row:
                        animation = row['animation']
                        w,h = row['frame']
                        meta = {'animation': {'width':w,'height':h,'frametime':animation['frameTime'], 'interpolate':animation['interpolated'], 'frames':[{'index':index,'time':duration} for index,duration in animation['frames']]}}
                    elif row['sheet'] != row['frame']:
                        raise ValueError('ambiguous unanimated sprite sheet')
                    observed.append((item,row,raw,canonical(meta) if meta else None))
                if len({(o[2],o[3]) for o in observed}) != 1:
                    raise ValueError('shared target model has different source sprites')
                item,row,raw,meta = observed[0]
                identity = digest(raw+b'\x00'+(meta or b''))
                binding = f'c-imagine:item_particle/{identity}'
                texture = f'assets/c-imagine/textures/item_particle/{identity}.png'
                for path, data in [(texture,raw), *(([(texture+'.mcmeta',meta)] if meta else []))]:
                    if path in entries and z.read(path) != data or path in assets and assets[path] != data:
                        raise ValueError('resource identity collision')
                    assets[path] = data
                model.setdefault('textures', {})['particle'] = binding
                changes[name] = canonical(model)
                proof.append({'model':name,'owners':[x[0] for x in observed],'sourceSprite':row['sprite'],'sourceImageSha256':row['sourceImageSha256'],'binding':binding,'animated':meta is not None})
            except (ValueError, KeyError, OSError) as exc:
                gaps[str(exc)] += 1
        if not changes:
            raise ValueError('no source-native bindings resolved: '+str(gaps))
        output.parent.mkdir(parents=True,exist_ok=True)
        with zipfile.ZipFile(output,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=5) as out:
            for info in z.infolist():
                out.writestr(info, changes.get(info.filename,z.read(info)))
            for path,data in sorted(assets.items()):
                if path not in entries:
                    out.writestr(path,data)
    result={'defaultObservations':len(source),'originalRegistryCensusComplete':complete,'targetModelsMissingParticle':missing,'bound':len(proof),'gaps':dict(gaps),'uniqueSourceAssets':len(assets),'runtimeVariantsFullyProven':False,'candidateSha256':digest(output.read_bytes()),'bindings':proof}
    report.write_text(json.dumps(result,indent=2)+'\n')
    print(json.dumps({k:v for k,v in result.items() if k!='bindings'},indent=2))


if __name__ == '__main__':
    p=argparse.ArgumentParser(description=__doc__)
    for key in ('base','receipts','output','report'):
        p.add_argument(key,type=Path)
    args=p.parse_args()
    build(args.base,args.receipts,args.output,args.report)
