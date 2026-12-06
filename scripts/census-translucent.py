# 15-e8 — THE #6 SEE-THROUGH CENSUS (per-family, offline): the verdict's red
# rows mapped to the pack's wrapper models (the render_type row) + the
# referenced textures' alpha histograms. The promotion set = families whose
# textures carry partial alpha (0<alpha<255) while the pack renders them
# cutout (alpha<0.1 discarded) — the honest #6 suspects. The data rides the
# #687 flight verdict (/tmp/flight687/gallery-verdict) and the seed pack
# (/tmp/flight687/pack/pack.zip).
import zipfile, json, re, io, sys
from collections import defaultdict
from PIL import Image

PACK = '/tmp/flight687/pack/pack.zip'
VERDICT = '/tmp/flight687/gallery-verdict/verdict-summary.json'

z = zipfile.ZipFile(PACK)
names = set(z.namelist())

# red rows per family
fam_rows = defaultdict(list)
d = json.load(open(VERDICT))
for sid, s in d['shards'].items():
    for r in s.get('reds', []):
        m = re.match(r'([\w:-]+)(\[[^\]]*\])?\s+ae=(\d+)', r)
        if m:
            fam_rows[m.group(1)].append((m.group(2) or '', int(m.group(3))))

def model_textures(render_type_counter, alpha_stats, family):
    """the wrapper models for one family: the resolved tsv maps state -> model id"""
    pass

# state -> model map from the resolved tsv
state_model = {}
for line in open('/tmp/flight687/pack/visual-gallery.resolved.tsv'):
    parts = line.rstrip('\n').split('\t')
    if len(parts) >= 3 and parts[2].startswith('c-imagine:gallery/'):
        state_model[parts[0]] = parts[2].split('c-imagine:gallery/')[1]

tex_cache = {}
def tex_alpha(path):
    if path in tex_cache:
        return tex_cache[path]
    try:
        img = Image.open(io.BytesIO(z.read('assets/' + path + '.png')))
        img = img.convert('RGBA')
        hist = img.getchannel('A').histogram()
        total = sum(hist)
        partial = sum(hist[1:255]) / max(1, total)
        transparent = hist[0] / max(1, total)
        tex_cache[path] = (partial, transparent)
    except KeyError:
        tex_cache[path] = None
    return tex_cache[path]

fam_stats = {}
for fam, rows in fam_rows.items():
    ns, _, block = fam.partition(':')
    # the family's states' models
    rts = defaultdict(int)
    texs = set()
    n_models = 0
    for state, _ in rows:
        mid = state_model.get(fam + state)
        if mid is None:
            continue
        try:
            mj = json.loads(z.read(f'assets/c-imagine/models/gallery/{mid}.json'))
        except KeyError:
            continue
        n_models += 1
        rt = mj.get('render_type', '(none)')
        rts[rt] += 1
        for t in mj.get('textures', {}).values():
            texs.add(t)
    partials = []
    transps = []
    for t in sorted(texs):
        a = tex_alpha(t)
        if a:
            partials.append(a[0])
            transps.append(a[1])
    fam_stats[fam] = dict(rows=len(rows), ae=sum(a for _, a in rows), models=n_models,
                          rts=dict(rts), n_tex=len(texs),
                          partial_max=max(partials, default=0.0),
                          partial_mean=(sum(partials) / len(partials)) if partials else 0.0,
                          transparent_mean=(sum(transps) / len(transps)) if transps else 0.0)

print(f"{'family':48} {'rows':>4} {'ae_sum':>9} {'m':>4} {'render_type (models)':24} {'tex':>4} {'part_mean':>9} {'part_max':>8} {'trnsp':>6}")
for fam, st in sorted(fam_stats.items(), key=lambda kv: -kv[1]['ae'])[:30]:
    rts = ','.join(f"{k.replace('minecraft:','')}:{v}" for k, v in st['rts'].items())
    print(f"{fam:48} {st['rows']:4} {st['ae']:9} {st['models']:4} {rts[:24]:24} {st['n_tex']:4} "
          f"{st['partial_mean']:9.3f} {st['partial_max']:8.3f} {st['transparent_mean']:6.3f}")
