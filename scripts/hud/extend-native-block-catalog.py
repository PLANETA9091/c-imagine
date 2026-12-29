#!/usr/bin/env python3
"""Stage all verified original source states into an existing CIM pack ledger.

Only extends a whole block family after actual source renderer receipts cover
every requested state with nonempty coherent mesh groups. Existing rows and
pack assets are retained; unsupported states never get a guessed model.
"""
import argparse, hashlib, json, shutil, zipfile
from pathlib import Path

def sha1(p):
    with p.open('rb') as f: return hashlib.file_digest(f,'sha1').hexdigest()

def main():
    ap=argparse.ArgumentParser(description=__doc__)
    ap.add_argument('owner',type=Path);ap.add_argument('staged',type=Path)
    ap.add_argument('expected',type=Path);ap.add_argument('out',type=Path)
    args=ap.parse_args()
    expected=json.loads(args.expected.read_text())
    if not expected: raise ValueError('empty registered-state census')
    report=json.loads((args.staged/'pack.json').read_text())
    groups=report['coherentSourceGroups']
    by={}
    for g in groups:
        state=g['sourceBlockState']
        if state not in expected: continue
        if g.get('gaps') or not g.get('itemModel') or not g.get('sourceParts'): continue
        if state in by: raise ValueError('duplicate verified state '+state)
        by[state]=g['itemModel']
    if by.keys()!=expected.keys(): raise ValueError('source renderer coverage incomplete: '+str(sorted(expected.keys()-by.keys())))
    base=args.owner/'pack.zip';stage=args.staged/'pack.zip'
    changes={'assets/minecraft/shaders/core/item.vsh','assets/minecraft/shaders/core/item.fsh'}
    with zipfile.ZipFile(base) as old, zipfile.ZipFile(stage) as new:
        prev={i.filename:i.CRC for i in old.infolist()}
        curr={i.filename:i.CRC for i in new.infolist()}
        missing=prev.keys()-curr.keys()
        changed={n for n in prev.keys()&curr.keys() if prev[n]!=curr[n]}
        if missing or changed-changes:raise ValueError(f'original pack changed outside direct shader seam {missing} {changed-changes}')
        for model in by.values():
            ns,path=model.split(':',1)
            if f'assets/{ns}/items/{path}.json' not in curr:raise ValueError('missing staged model '+model)
    original_blocks=(args.owner/'visual-blocks.resolved.tsv').read_text().splitlines()
    original_looks=(args.owner/'visual-block-looks.tsv').read_text().splitlines()
    existing={x.split('\t',1)[0] for x in original_blocks[1:] if x.strip() and not x.startswith('#')}
    looks_ids={x.split('\t',1)[0] for x in original_looks[1:] if x.strip() and not x.startswith('#')}
    ids={s.split('[',1)[0] for s in by}
    if ids&(existing|looks_ids): raise ValueError('refusing to overwrite preexisting block looks: '+str(ids&(existing|looks_ids)))
    for s in sorted(by):
        block,props=s.split('[',1) if '[' in s else (s,'')
        if props and not props.endswith(']'):raise ValueError('invalid native state '+s)
        original_looks.append('\t'.join((block,props.removesuffix(']'),'1',by[s],'0','0')))
    for block in sorted(ids): original_blocks.append('\t'.join((block,'display','0')))
    args.out.mkdir(parents=True,exist_ok=True)
    for f in args.owner.iterdir():
        if f.is_file() and f.name not in {'pack.zip','pack.sha1','visual-blocks.resolved.tsv','visual-block-looks.tsv'}:
            shutil.copy2(f,args.out/f.name)
    shutil.copy2(stage,args.out/'pack.zip')
    digest=sha1(stage)
    (args.out/'pack.sha1').write_text(digest+'\n')
    (args.out/'visual-blocks.resolved.tsv').write_text('\n'.join(original_blocks)+'\n')
    (args.out/'visual-block-looks.tsv').write_text('\n'.join(original_looks)+'\n')
    proof={'schema':'native-default-source-state-placement','states':len(by),'blocks':sorted(ids),'packSha1':digest,'unchangedOriginalPackEntries':len(prev)-len(changed),'changedShaderEntries':sorted(changed),'newPackEntries':len(curr.keys()-prev.keys()),'scope':'actual original default model geometry; arbitrary material and per-vertex light parity not certified'}
    (args.out/'native-placement-catalog-receipt.json').write_text(json.dumps(proof,indent=2)+'\n')
    print(json.dumps(proof))
if __name__=='__main__':main()
