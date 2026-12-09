"""Check the actual note-slot dispatch in a pack generated with Create 6.0.10.

Usage: python3 scripts/f2v/check-placed-machines.py <pack-output-directory>
"""
import json
import sys
from pathlib import Path
from zipfile import ZipFile


def check(root):
    rows = dict((r[0], r[1:]) for line in (root / 'visual-blocks.resolved.tsv').read_text().splitlines()
                if (r := line.split('\t')) and r[0].startswith('create:'))
    with ZipFile(root / 'pack.zip') as pack:
        variants = json.loads(pack.read('assets/minecraft/blockstates/note_block.json'))['variants']
        for name in ('gearbox', 'mechanical_press', 'mechanical_mixer', 'water_wheel'):
            instrument, note = rows['create:' + name]
            ref = variants[f'instrument={instrument},note={note}']['model']
            ns, path = ref.split(':')
            model = json.loads(pack.read(f'assets/{ns}/models/{path}.json'))
            elements = model['elements']
            by_name = {el.get('name'): el for el in elements}
            for el in elements:
                for face in el['faces'].values():
                    tex = face['texture']
                    while tex.startswith('#'):
                        tex = model['textures'][tex[1:]]
                    if ':' in tex and not tex.startswith('minecraft:'):
                        atlas, sprite = tex.split(':')
                        assert f'assets/{atlas}/textures/{sprite}.png' in pack.namelist(), tex
            if name == 'gearbox':
                assert {tuple(e['from']) for e in elements if e.get('name') == 'Axis'} == {(0, 6, 6), (6, 6, 0)}
            elif name == 'mechanical_press':
                assert by_name['Head']['from'] == [3, 0, 3] and by_name['Axis']['from'] == [6, 6, 0]
            elif name == 'mechanical_mixer':
                assert by_name['MixerCenter']['from'] == [7, -11, 7] and 'Gear' in by_name and 'polebase' in by_name
            else:
                assert any(el['from'][0] < 0 for el in elements) and any(el['to'][2] > 16 for el in elements)
                assert 'minecraft:block/spruce_planks' in model['textures'].values()
                assert 'minecraft:block/spruce_log' in model['textures'].values()
            print(f'{name}: {instrument}:{note}, {len(elements)} elements')


if __name__ == '__main__':
    check(Path(sys.argv[1]))
