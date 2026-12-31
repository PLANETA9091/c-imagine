#!/usr/bin/env python3
"""Exact native same-map raw source edit patch rectangles, no chosen visual output."""
import argparse,pathlib,json,collections
from compile_gik_native_palette_texture import transcode,load,sha
P=pathlib.Path
def main():
 p=argparse.ArgumentParser(description=__doc__)
 for x in ('source-pages','old-palette','rank-palette','out'):p.add_argument('--'+x,type=P,required=True)
 a=p.parse_args();a.out.mkdir(exist_ok=False);source=load(a.source_pages/'receipt.json');old=load(a.old_palette);rank=load(a.rank_palette)
 prev=None;out=[]
 for r in source['phases']:
  native=(a.source_pages/r['nativeMapFile']).read_bytes();assert sha(native)==r['sha256']
  b=transcode(native,old,rank);phase=r['capture'];(a.out/(phase+'.map')).write_bytes(b);patches=[]
  if prev is not None:
   changed=[i for i,(u,v)in enumerate(zip(prev,b))if u!=v];rows=collections.defaultdict(list)
   for i in changed:rows[i//128].append(i%128)
   rebuilt=bytearray(prev)
   for y,xs in sorted(rows.items()):
    x0=min(xs);x1=max(xs)+1;raw=b[y*128+x0:y*128+x1];fn=f'{phase}-patch-{len(patches):02}.bin';(a.out/fn).write_bytes(raw)
    rebuilt[y*128+x0:y*128+x1]=raw;patches.append({'x':x0,'y':y,'width':x1-x0,'height':1,'nativePacketBytesFile':fn,'sha256':sha(raw),'payloadBytes':len(raw)})
   assert bytes(rebuilt)==b and all(i<15800 for i in changed)
  else:changed=[]
  out.append({'capture':phase,'nativeMapFile':phase+'.map','sha256':sha(b),'sourceOriginalPageSHA256':r['sha256'],'rawHaloStateChanges':r['rawHaloChanges'],'actualRankMapByteChanges':len(changed),'nativeMapPatchPayloadBytes':sum(x['payloadBytes']for x in patches),'nativeSameMapPatchRectangles':patches})
  prev=b
 proof={'sourceSameMapIdInvariantRequired':True,'sourceExactRankPaletteAndLUTTailUnchanged':True,'nativeMapPatchApplicationExact':True,'resourcePackReloadRequired':False,'sourceSelectedOutputTransported':False,'nativeTargetRuntimeExecuted':False,'phases':out}
 (a.out/'receipt.json').write_text(json.dumps(proof,indent=2));print(json.dumps(proof))
if __name__=='__main__':main()
