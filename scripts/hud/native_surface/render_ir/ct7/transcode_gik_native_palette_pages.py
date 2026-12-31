#!/usr/bin/env python3
"""Verify/reserve LUT tail on any existing authenticated GIK-style data page.
Transforms optical rank ordering only; all original base192 payload bytes exact.
"""
import argparse,json,pathlib
from compile_gik_native_palette_texture import transcode,sha,load
from compile_gik_ct_source_banks import dec
from compile_gik_ct_candidate_pages import fnv
P=pathlib.Path
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('--old-palette',type=P,required=True);p.add_argument('--new-palette',type=P,required=True);p.add_argument('--out',type=P,required=True);p.add_argument('--bank',type=P,action='append',required=True);p.add_argument('--emit',action='store_true');a=p.parse_args()
 old=load(a.old_palette);new=load(a.new_palette);inv={v:i for i,v in enumerate(old['packetBytes'])};result=[];skipped=[];a.out.mkdir(exist_ok=False)
 for directory in a.bank:
  for path in sorted(directory.rglob('*.map')):
   try:
    data=path.read_bytes();need=lambda b,msg:None if b else (_ for _ in ()).throw(ValueError(msg))
    need(len(data)==16384,'not native map page length');raw=bytes(inv[x]for x in data)
    h=[dec(raw[i:i+5])for i in range(0,170,5)];f=[dec(raw[i:i+5])for i in range(15600,15800,5)]
    need(h[0]==0x43494a31 and h[1]==1 and h[33]==fnv(h[:33]),'not original CIJ1 geometry page')
    need(f[0]==0x4349474b and f[39]==fnv(f[:39]),'not original GIK native runtime footer')
    need(h[22]<=15600,'source native geometry tail overlaps runtime')
    b=transcode(data,old,new);name=f'page-{len(result):05d}.map'
    if a.emit:(a.out/name).write_bytes(b)
    result.append({'sourcePath':str(path.relative_to(directory)),'sourceBank':directory.name,'originalSHA256':sha(data),'rankPaletteSHA256':sha(b),'sourceMode':f[33],'sourceGeometryEnd':h[22],'rankLUTReservedTailAvailable':True,'exactSourcePayloadSymbols':15800,**({'nativeMapFile':name}if a.emit else {})})
   except (ValueError,AssertionError,KeyError)as e:skipped.append({'sourcePath':str(path.relative_to(directory)),'sourceBank':directory.name,'reason':str(e)})
 proof={'actualSourceGIKPages':len(result),'sourceModes':{},'sourceExactOpticalPrefixControls':15800*len(result),'sourceNativeMapTailCapacityRefusals':sum('tail' in x['reason']for x in skipped),'sourceUnqualifiedOtherPages':skipped,'sourceRankLUTBytesPerPage':320,'sourceGeometryEndMax':max((x['sourceGeometryEnd']for x in result),default=0),'sourceSelectedOutputTransported':False}
 for x in result:proof['sourceModes'][str(x['sourceMode'])]=1+proof['sourceModes'].get(str(x['sourceMode']),0)
 (a.out/'receipt.json').write_text(json.dumps({'proof':proof,'pageRows':result},indent=2));print(proof)
if __name__=='__main__':main()
