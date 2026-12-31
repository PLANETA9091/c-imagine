#!/usr/bin/env python3
"""Prepare private actual original source map hash rows and independent rank
wire SHA, no native assets copied into source worktree. Original source ABI1
admissions remain unchanged. Actual rank generation already qualified by its
independent original native palette proof; this checks exact wire encoding.
"""
import argparse,json,pathlib,sys
P=pathlib.Path
for parent in P(__file__).resolve().parents:
 for d in (parent,parent/'src'):
  if (d/'compact_native_axis_vertex.py').is_file():sys.path.insert(0,str(d));break
 else:continue
 break
from compact_native_axis_vertex import *
from verify_native_axis_bvh_fast import sources

def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('qaRoot',type=P);ap.add_argument('out',type=P);a=ap.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 q=a.qaRoot;g=q/'astra-cim-omega-shader/generic-native-indexed-kernel-v1';T=q/'client-random-render-audit-20261231';B=q/'client-animation-state-proof/native-gik-extended-original-actor-source-v5'
 original=json.load(open(q/'client-map-state-proof/stock-map-state-proof.json'))['packetBytes'];r=json.load(open(T/'gik-ct-scheduled-opaque-rank-stage-v1/rank-palette.json'));rank=r['packetBytes'];tail=bytes(r['displacementPacketBytes']+r['keyTablePacketBytes']);need(len(original)==len(rank)==192 and set(original)==set(rank)and len(tail)==320 and (r['displacementAt'],r['keyTableAt'],r['tableEnd'])==(15800,15864,16120),'exact current rank domain')
 inv={v:i for i,v in enumerate(original)};priorRows=list(sources(q));families={};rows=[]
 for name in ('gik-mode6-raw','gik-mode6-raw-lit','gik-native-original-pig-chicken','gik-native-original-pig-chicken-lit'):
    d=B/name;receipt=json.load(open(d/'receipt.json'));actual=receipt.get('rows',receipt.get('receipts'));priorRows.append((name,d,[(x['nativeMapFile'],x['nativeMapSHA256'])for x in actual]))
 for name in ('gik-ct-source-compact-relation-context-v1','gik-ct-source-actual-context-pages-v3'):
    d=T/name;receipt=json.load(open(d/'receipt.json'));priorRows.append((name,d,[(x['nativeMapFile'],x['sha256'])for x in receipt['sourceCandidateRows']]))
 # The previously genuinely visible source mode2 burner and mode1 redstone
 # map have independent actual stock source material receipt hashes.
 d=g/'moving-source-light-v1/native-mode2-stock-proof-v1';r0=json.load(open(d/'raw-transport-manifest.json'));native=(d/'visible-raw-pages.bin').read_bytes();need(sha(native)==r0['twoNativeRawMapPagesSHA256'],'prior actual native visible source pair hash');pair=a.out/'actual-prior-stock-pair';pair.mkdir()
 prior=[]
 for j,digest in enumerate((r0['originalMode2NativeSourceMapSHA256'],r0['unchangedRawMode1SecondPageSHA256'])):
    b=native[j*16384:(j+1)*16384];need(sha(b)==digest,'actual native visible source map hash');name=f'actual-source-map-{j}.map';(pair/name).write_bytes(b);prior.append((name,digest))
 priorRows.append(('actual-native-stock-visible-original-source-pair',pair,prior))
 for family,d,sourceRows in priorRows:
    counts={'sourcePages':0,'ABI1':0,'ABI2':0,'ABI3':0}
    for name,digest in sourceRows:
        f=d/name;raw=f.read_bytes();need(sha(raw)==digest,'original source prior receipt SHA mismatch '+str(f));need(len(raw)==16384,'actual original full source map')
        logical=bytes(inv[x]for x in raw);need(not any(logical[15800:]),'original native source rank tail reserved')
        new,abi,_=vertex_mirror(logical);wire=bytes(rank[x]for x in new[:15800])+tail+bytes([rank[0]])*264;need(len(wire)==16384,'original rank wire length')
        rows.append('\t'.join((family,str(f),digest,str(abi),sha(wire))));counts['sourcePages']+=1;counts['ABI'+str(abi)]+=1
    families[family]=counts
 (a.out/'manifest.tsv').write_text('\n'.join(rows)+'\n');(a.out/'original-palette.bin').write_bytes(bytes(original));(a.out/'rank-palette.bin').write_bytes(bytes(rank));(a.out/'fixed-rank-tail.bin').write_bytes(tail)
 rankManifest=json.load(open(T/'gik-ct-scheduled-opaque-rank-stage-v1/rank-palette.json'));(a.out/'rank-params.txt').write_text(' '.join(map(str,rankManifest['occupancyMasks']))+'\n'+' '.join(map(str,rankManifest['occupancyPrefixes']))+'\n')
 ct=T/'gik-ct-casing-actual-rank-edits-v1';ctReceipt=json.load(open(ct/'receipt.json'));(a.out/'ct-native-phase-rank.tsv').write_text('\n'.join('\t'.join((str(ct/x['nativeMapFile']),x['sourceOriginalPageSHA256'],x['sha256']))for x in ctReceipt['phases'])+'\n')
 proof={'actualOriginalPages':len(rows),'families':families,'manifestSHA256':sha((a.out/'manifest.tsv').read_bytes()),'originalPaletteSHA256':sha(bytes(original)),'rankPaletteSHA256':sha(bytes(rank)),'fixedRankTailSHA256':sha(tail),'actualNativeGraphics':False,'originalSemanticAdmissionChanged':False};(a.out/'receipt.json').write_text(json.dumps(proof,indent=2)+'\n');print(json.dumps(proof,indent=2))
if __name__=='__main__':main()
