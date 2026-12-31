#!/usr/bin/env python3
"""Overlay exact QA-only runtime class + metadata helper; no deploy."""
import sys,pathlib,zipfile,hashlib,json
src,cl,out,receipt=map(pathlib.Path,sys.argv[1:]);assert src.resolve()!=out.resolve()
def sha(b):return hashlib.sha256(b).hexdigest()
base=src.read_bytes();assert sha(base)=='91846664abe042771ec426cfd972e7782bddf48ab34383154bb1eeb73e87880e'
prefix='dev/cim/f2v/'
replace=prefix+'NativeRawTrialRuntime.class';old='2ce3b828de402959aab0f6532e986487403c82990a0da5496b9c123e153efbfe'
added=[prefix+'RawRepairExpiryFault.class',prefix+'RawRepairExpiryFault$Key.class']
changes={};unchanged=0
with zipfile.ZipFile(src) as z,zipfile.ZipFile(out,'w') as w:
 for entry in z.infolist():
  name=entry.filename;b=z.read(entry)
  if name==replace:
   assert sha(b)==old;new=(cl/name).read_bytes();assert new!=b;changes[name]=[sha(b),sha(new)];w.writestr(entry,new)
  else:unchanged+=1;w.writestr(entry,b)
 for p in added:
  assert p not in z.namelist();w.writestr(p,(cl/p).read_bytes(),compress_type=zipfile.ZIP_DEFLATED)
with zipfile.ZipFile(src) as a,zipfile.ZipFile(out) as b:
 assert set(b.namelist())-set(a.namelist())==set(added)
 assert {n for n in a.namelist() if a.read(n)!=b.read(n)}=={replace}
r={'baseGallerySha256':sha(base),'gallerySha256':sha(out.read_bytes()),'changedEntries':changes,'addedEntries':{p:sha((cl/p).read_bytes())for p in added},'unchangedEntries':unchanged,'scope':'Default-off private fault injection of renderer light repair delivery only. No source/physics/pack/shader/expiry/camera/relay/requalification changes. Actual fault scenario not yet run.'}
receipt.write_text(json.dumps(r,indent=2)+'\n');print(json.dumps(r,indent=2))
