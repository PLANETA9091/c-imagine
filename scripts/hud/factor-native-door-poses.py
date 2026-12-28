#!/usr/bin/env python3
"""Certify rigid parts from observed source-world block-entity door geometry.

The native observer supplies changing real meshes, original texture/UV data,
actual tick progress and source shapes. Never infer a door pose from its name.
Groups remain position/facing/hinge specific until correspondence is proved.
"""
import argparse
import collections
import importlib.util
import json
from pathlib import Path

HERE = Path(__file__).parent
SPEC = importlib.util.spec_from_file_location('factor_native_entity_poses', HERE / 'factor-native-entity-poses.py')
FACTOR = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(FACTOR)


def run(receipt, output):
    root = receipt.parent / 'meshes'
    rows = [json.loads(line) for line in receipt.read_text().splitlines()]
    if any('error' in row for row in rows):
        raise ValueError('source renderer reported a gap')
    grouped = collections.defaultdict(list)
    for row in rows:
        state = row['state']
        block, properties = state.split('[', 1)
        properties = dict(pair.split('=', 1) for pair in properties[:-1].split(','))
        if properties.get('half') != 'lower':
            continue
        key = (block, properties['facing'], properties['hinge'], tuple(row['pos']))
        grouped[key].append(row)
    output.mkdir(parents=True, exist_ok=True)
    summary = []
    for (block, facing, hinge, pos), frames in grouped.items():
        opened = [r for r in frames if r['current'] > r['previous']]
        closed = [r for r in frames if r['current'] < r['previous']]
        if not opened or not closed:
            continue  # a loaded static model is not motion evidence
        if opened[-1]['current'] != 1 or closed[-1]['current'] != 0:
            raise ValueError(f'{block} {pos}: incomplete native opening/closing capture')
        unique = {}
        for r in frames:
            m = r['nativeDraw']
            if m['unresolved'] or m['status'] not in ('captured', 'empty'):
                raise ValueError(f'{block}: unresolved native geometry')
            if m['status'] == 'captured':
                unique.setdefault(m['mesh'], r['current'])
        meshes = [(identity, FACTOR.read_mesh(root / f'{identity}.tsv')) for identity in sorted(unique,key=lambda k:abs(unique[k]))]
        result = FACTOR.factor(meshes)
        name = f'{block.replace(":", "_")}-{facing}-{hinge}-{"_".join(map(str,pos))}'
        result['native_state'] = {'block':block, 'facing':facing, 'hinge':hinge, 'pos':pos}
        result['opening_ticks'] = len(opened)
        result['closing_ticks'] = len(closed)
        result['samples'] = frames
        FACTOR.materialize_groups(root, result, output / name)
        (output / (name + '.json')).write_text(json.dumps(result, indent=2))
        summary.append({'key': name, 'opening_ticks': len(opened), 'closing_ticks': len(closed),
                        'native_faces': result['native_faces'], 'rigid_face_counts': [len(g['faces']) for g in result['groups']],
                        'native_meshes': result['native_meshes'], 'max_residual_block_units': result['max_residual_block_units']})
    if not summary:
        raise ValueError('no complete actual opening and closing motion')
    (output / 'summary.json').write_text(json.dumps({'source_motion':summary, 'target_render_measured':False}, indent=2)+'\n')
    return summary


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('receipt', type=Path)
    parser.add_argument('output', type=Path)
    a = parser.parse_args()
    print(json.dumps(run(a.receipt, a.output), indent=2))
