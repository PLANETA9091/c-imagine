# 15-e8 (second leg) — THE #6 GEOMETRY COVERAGE CENSUS: the pack's wrapper
# element set vs the mod's own block models, per red family. The alpha census
# REFUTED the translucent-material hypothesis (the pack textures measure fully
# opaque for the top families); the xray class now reads the GEOMETRY route:
# a wrapper element set that covers less of the mod's own model leaves the
# world visible through the replay — the owner's #6 report.
import zipfile, json, io
from collections import defaultdict
from PIL import Image  # noqa: F401  (the alpha leg rode the first census)

LADDER = {
    'supplementaries': '/tmp/ladder/supplementaries-1.21.1-4.0.2-neoforge.jar',
    'farmersdelight': '/tmp/ladder/FarmersDelight-1.21.1-1.3.4.jar',
    'biomesoplenty': '/tmp/ladder/BiomesOPlenty-neoforge-1.21.1-21.1.0.14.jar',
}
pack = zipfile.ZipFile('/tmp/flight687/pack/pack.zip')
mods = {ns: zipfile.ZipFile(p) for ns, p in LADDER.items()}

# families + a representative state per family from the verdict reds
FAMS = [
    ('supplementaries', 'cage'),
    ('supplementaries', 'timber_brace'),
    ('supplementaries', 'timber_cross_brace'),
    ('farmersdelight', 'rope'),
    ('biomesoplenty', 'webbing'),
    ('biomesoplenty', 'barnacles'),
    ('biomesoplenty', 'willow_vine'),
    ('biomesoplenty', 'palm_door'),
    ('create', 'train_door'),
]

def mod_models(ns, block):
    """the mod's own block model jsons for one block (by assets/models/block/<name*>)"""
    z = mods[ns]
    out = {}
    for n in z.namelist():
        if n.startswith(f'assets/{ns}/models/block/') and n.endswith('.json'):
            base = n.split('/')[-1][:-5]
            if block in base or block.startswith(base) or base.startswith(block):
                try:
                    out[base] = json.loads(z.read(n))
                except Exception:
                    pass
    return out

def wrapper_model(state_model_id):
    try:
        return json.loads(pack.read(f'assets/c-imagine/models/gallery/{state_model_id}.json'))
    except KeyError:
        return None

def geom(m):
    els = m.get('elements', [])
    boxes = []
    for e in els:
        boxes.append(tuple(e.get('from', [])) + tuple(e.get('to', [])))
    return len(els), boxes

# state -> model map
state_model = {}
for line in open('/tmp/flight687/pack/visual-gallery.resolved.tsv'):
    parts = line.rstrip('\n').split('\t')
    if len(parts) >= 3 and parts[2].startswith('c-imagine:gallery/'):
        state_model[parts[0]] = parts[2].split('c-imagine:gallery/')[1]

import re
for ns, block in FAMS:
    # the mod's blockstate: the variant model names
    bstate = {}
    try:
        bstate = json.loads(mods[ns].read(f'assets/{ns}/blockstates/{block}.json'))
    except KeyError:
        pass
    mod_model_names = set()
    if 'variants' in bstate:
        for k, v in bstate['variants'].items():
            vv = v if isinstance(v, list) else [v]
            for x in vv:
                mm = x.get('model', '')
                if mm:
                    mod_model_names.add(mm.split('/')[-1])
    elif 'multipart' in bstate:
        for mp in bstate['multipart']:
            w = mp.get('apply', {})
            w = w if isinstance(w, list) else [w]
            for x in w:
                mm = x.get('model', '')
                if mm:
                    mod_model_names.add(mm.split('/')[-1])
    # element counts on the mod side
    mod_els = {}
    for name in sorted(mod_model_names):
        m = None
        for n in mods[ns].namelist():
            if n.endswith('/' + name + '.json') and '/models/block/' in n:
                try:
                    m = json.loads(mods[ns].read(n))
                    break
                except Exception:
                    pass
        if m is not None:
            mod_els[name] = geom(m)[0]
    # the pack side: sample up to 8 wrapper models of this family's red rows
    pack_els = []
    seen = 0
    for state, mid in state_model.items():
        if not state.startswith(ns + ':' + block):
            continue
        w = wrapper_model(mid)
        if w:
            n, boxes = geom(w)
            pack_els.append((state.split('[')[1] if '[' in state else '', n, len(boxes)))
            seen += 1
            if seen >= 8:
                break
    total_mod = sum(v for _, v in mod_els.items()) if mod_els else 0
    print(f"== {ns}:{block}")
    print(f"   mod blockstate models: {len(mod_model_names)}, element counts: {dict(list(mod_els.items())[:6])}")
    if pack_els:
        counts = [c for _, c, _ in pack_els]
        print(f"   wrapper models sampled: {len(pack_els)}, element counts: {counts}")
        print(f"   wrapper sample states/arms: {[s for s, _, _ in pack_els][:6]}")
    else:
        print("   wrapper: NO gallery model resolved (the family rides another route)")
