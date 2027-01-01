#!/usr/bin/env python3
"""Lossless ZIP transport recompression only. No shader/asset/metadata contents
change; all entry bytes independently compared. New pack SHA needs explicit
generation repin before admission; this is not a new renderer implementation."""
import argparse,hashlib,json,pathlib,zipfile,copy
P=pathlib.Path
def digest(p,alg):
 h=hashlib.new(alg)
 with p.open('rb') as f:
  for block in iter(lambda:f.read(1024*1024),b''):h.update(block)
 return h.hexdigest()
def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('source',type=P);ap.add_argument('source_sha1');ap.add_argument('out',type=P);a=ap.parse_args()
 assert digest(a.source,'sha1')==a.source_sha1 and not a.out.exists()
 a.out.parent.mkdir(parents=True,exist_ok=True)
 with zipfile.ZipFile(a.source)as src,zipfile.ZipFile(a.out,'x',compression=zipfile.ZIP_DEFLATED,compresslevel=6)as dst:
  names=src.namelist();assert len(names)==len(set(names))
  dst.comment=src.comment
  for i in src.infolist():
   j=copy.copy(i);j.compress_type=zipfile.ZIP_DEFLATED
   dst.writestr(j,src.read(i.filename),compress_type=zipfile.ZIP_DEFLATED,compresslevel=6)
 h=hashlib.sha256()
 with zipfile.ZipFile(a.source)as src,zipfile.ZipFile(a.out)as dst:
  assert src.namelist()==dst.namelist() and src.comment==dst.comment
  for n in src.namelist():
   before=src.read(n);after=dst.read(n);assert before==after,n
   h.update(n.encode()+b'\0'+hashlib.sha256(before).digest())
 info={'schema':'cim.native-pack-exact-recompression-v1','sourceSHA1':a.source_sha1,'packSHA1':digest(a.out,'sha1'),'packSHA256':digest(a.out,'sha256'),'entriesAllExact':len(names),'entryNameAndPayloadSHA256':h.hexdigest(),'originalZIPBytes':a.source.stat().st_size,'repackedZIPBytes':a.out.stat().st_size,'runtimeValidation':False,'sourceAssetPayloadsChanged':0,'explicitGenerationRepinRequired':True}
 (a.out.parent/'repack-receipt.json').write_text(json.dumps(info,indent=2));print(json.dumps(info))
if __name__=='__main__':main()
