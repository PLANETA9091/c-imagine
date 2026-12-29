#!/usr/bin/env python3
"""Bounded candidate-archive signature audit (not a baked atlas placement test).

Check exact RGB marker pairs in each decoded sprite. Metadata sprites are
reported separately from ordinary images. Actual atlas padding/adjacency
and native vertex sample coordinates still require a client-side census.
"""
import argparse,io,json,zipfile
from pathlib import Path
from PIL import Image
MARK=b'\xf9\x39\xc5'
END=b'\x3e\xb8\x0b'
def pairs(im):
 w,h=im.size
 if w<=15:return 0
 raw=im.convert('RGB').tobytes();count=0;offset=0
 while True:
  offset=raw.find(MARK,offset)
  if offset<0:break
  if offset%3==0 and (offset//3)%w+15<w and raw[offset+45:offset+48]==END:count+=1
  offset+=1
 return count
def scan(path):
 count=0;ordinary=[];intentional=[];errors=[]
 with zipfile.ZipFile(path) as z:
  for f in z.namelist():
   if '/textures/'not in f or not f.endswith('.png'):continue
   try:
    with Image.open(io.BytesIO(z.read(f)))as im:
     count+=1;n=pairs(im)
     if n:
      dest=intentional if '/textures/block/cim_client_direct/'in f else ordinary
      dest.append({'path':f,'markerPairs':n})
   except Exception as e:errors.append({'path':f,'error':str(e)})
 return {'archive':path.name,'decodedImages':count,'ordinaryMatches':ordinary,'intentionalMetadata':intentional,'decodeErrors':errors}
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('archives',nargs='+',type=Path);p.add_argument('--out',type=Path,required=True);a=p.parse_args()
 results=[scan(f)for f in a.archives]
 report={'archives':results,'scope':'standalone decoded PNG only, no baked atlas or vertex census','ordinaryMatchCount':sum(len(r['ordinaryMatches'])for r in results),'decodeErrorCount':sum(len(r['decodeErrors'])for r in results)}
 a.out.write_text(json.dumps(report,indent=2));print(json.dumps({k:v for k,v in report.items()if k!='archives'}))
 for r in results:print(r['archive'],r['decodedImages'],sum(t['markerPairs']for t in r['intentionalMetadata']))
 if report['ordinaryMatchCount']or report['decodeErrorCount']:raise SystemExit(1)
if __name__=='__main__':main()
