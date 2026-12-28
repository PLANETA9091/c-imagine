#!/usr/bin/env python3
"""Validate complete native particle-sprite census and its raw sprite receipts.

This is source asset evidence, not proof of target particle rendering parity.
Missing/unsupported states remain explicit gaps and never get fallback sprites.
"""
import argparse
import hashlib
import json
from pathlib import Path


def verify(path: Path) -> dict:
    rows = [json.loads(line) for line in path.read_text().splitlines() if line.strip()]
    if len(rows) < 2 or rows[0].get('type') != 'open' or rows[-1].get('type') != 'end':
        raise ValueError('incomplete catalog')
    start, end = rows[0], rows[-1]
    if start.get('proof') != 'native_baked_model_particle_sprite':
        raise ValueError('not a native baked particle-sprite receipt')
    states, pages, gaps, nonspawning = {}, {}, {}, 0
    for row in rows[1:-1]:
        key = row.get('state')
        if row.get('type') != 'state' or not isinstance(key, str) or not key or key in states:
            raise ValueError('invalid or duplicate state')
        if 'gap' in row:
            if 'spawns' in row or 'sprite' in row or not isinstance(row['gap'], str):
                raise ValueError('mixed gap receipt')
            gaps[key] = row['gap']
        elif row.get('spawns') is False:
            if 'sprite' in row:
                raise ValueError('sprite on nonspawning state')
            nonspawning += 1
        elif row.get('spawns') is True:
            sprite = row['sprite']
            w, h = sprite['width'], sprite['height']
            digest = sprite['sha256']
            if (type(w) is not int or type(h) is not int or not 1 <= w <= 512
                    or not 1 <= h <= 512 or not isinstance(digest, str)
                    or len(digest) != 64 or any(c not in '0123456789abcdef' for c in digest)
                    or sprite.get('encoding') != 'GL_RGBA_UNSIGNED_BYTE'
                    or not sprite.get('resource') or not sprite.get('atlas')):
                raise ValueError('invalid sprite descriptor')
            raw = (path.parent / 'native-item-sprites' / (digest + '.rgba')).read_bytes()
            if len(raw) != w*h*4 or hashlib.sha256(raw).hexdigest() != digest:
                raise ValueError('sprite byte identity failure')
            if digest in pages and pages[digest] != (w, h):
                raise ValueError('conflicting sprite dimensions')
            pages[digest] = w, h
        else:
            raise ValueError('missing spawn declaration')
        states[key] = row
    if not states or start.get('states') != len(states) or end.get('states') != len(states) or end.get('gaps') != len(gaps):
        raise ValueError('catalog coverage counters disagree')
    return dict(observed_states=len(states), native_sprite_states=len(states)-nonspawning-len(gaps),
                nonspawning_states=nonspawning, unique_sprites=len(pages), gap_states=gaps,
                source_census_complete=True, target_visual_parity=False)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('receipt', type=Path)
    a = parser.parse_args()
    print(json.dumps(verify(a.receipt), indent=2, sort_keys=True))
