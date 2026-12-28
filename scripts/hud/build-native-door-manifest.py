#!/usr/bin/env python3
"""Bind only observed native rigid door poses to exact emitted model assets."""
import argparse
import json
from pathlib import Path
import zipfile

ENTRY = 'assets/c-imagine/native_door/poses.json'


def build(factors, mesh_manifest, pack, output):
    models = json.loads(mesh_manifest.read_text())['models']
    variants = {}
    for path in sorted(factors.glob('create_*.json')):
        d = json.loads(path.read_text())
        if d['max_residual_block_units'] > .00002 or d['opening_ticks'] != 7 or d['closing_ticks'] != 7:
            raise ValueError(f'uncertified native door: {path}')
        state = d['native_state']
        key = '|'.join(state[name] for name in ('block','facing','hinge'))
        frames = {}
        for row in d['samples']:
            if row['nativeDraw']['status'] != 'captured':
                continue
            v = round(float(row['current']), 5)
            if v in frames:
                continue
            parts = []
            for p in d['poses'][row['nativeDraw']['mesh']]:
                mesh = models[p['model_mesh']]
                ref = 'c-imagine:native_door/'+p['model_mesh']
                if mesh['itemModel'] != ref or mesh['elements'] <= 0 or mesh['modelScale'] < 1:
                    raise ValueError(f'bad model receipt {ref}')
                parts.append({'itemModel':ref, 'scale':mesh['modelScale'], 'matrix':p['matrix_column_major']})
            frames[v] = {'value':v,'parts':parts}
        expect = {0,1,.1,.15,.25,.3,.4,.45,.55,.6,.7,.75,.85,.9}
        if set(frames) != expect or key in variants:
            raise ValueError(f'missing exact native progress samples or duplicate {key}: {sorted(frames)}')
        variants[key] = [frames[v] for v in sorted(frames)]
    if not variants:
        raise ValueError('no actual native renderer variants')
    data = json.dumps({'version':1,'variants':variants},separators=(',',':')).encode()
    if output.resolve() == pack.resolve():
        raise ValueError('independent pack output required')
    with zipfile.ZipFile(pack) as src,zipfile.ZipFile(output,'w',compression=zipfile.ZIP_DEFLATED) as dst:
        if ENTRY in src.namelist():
            raise ValueError('native door manifest collision')
        for info in src.infolist():
            dst.writestr(info, src.read(info.filename))
        dst.writestr(ENTRY,data)
    with zipfile.ZipFile(pack) as src, zipfile.ZipFile(output) as dst:
        assert all(src.read(n)==dst.read(n) for n in src.namelist())
    print(f'{len(variants)} source-certified variants; {sum(len(v) for v in variants.values())} native pose samples')

if __name__ == '__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('factors',type=Path);p.add_argument('manifest',type=Path);p.add_argument('pack',type=Path);p.add_argument('out',type=Path)
    a=p.parse_args();build(a.factors,a.manifest,a.pack,a.out)
