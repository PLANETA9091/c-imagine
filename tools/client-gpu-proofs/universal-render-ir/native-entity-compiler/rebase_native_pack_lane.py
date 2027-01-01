#!/usr/bin/env python3
"""Replay an independently verified source lane delta onto a newer aggregate
without overwriting other rendering paths. Exact old/new entry bytes form a
three-way conflict check. No implicit removals and no shader semantics claim."""
import argparse,pathlib,json,zipfile,hashlib,io
from merge_disjoint_native_pack_lanes import load,sha
P=pathlib.Path
def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('old_lane',type=P);a.add_argument('old_sha1');a.add_argument('new_lane',type=P);a.add_argument('new_sha1');a.add_argument('aggregate',type=P);a.add_argument('aggregate_sha1');a.add_argument('out',type=P);v=a.parse_args();assert not v.out.exists()
 old=load(v.old_lane,v.old_sha1);new=load(v.new_lane,v.new_sha1);base=load(v.aggregate,v.aggregate_sha1)
 removed=set(old)-set(new);assert not removed,'source lane dropped native resource '+str(list(removed)[:5])
 changes=[]
 for key,(info,data) in new.items():
  if key in old and old[key][1]==data:continue
  if key in base and base[key][1]==data:continue
  if key in old:assert key in base and base[key][1]==old[key][1],'native rebase conflict '+key
  else:assert key not in base,'native new resource conflicts '+key
  base[key]=(info,data);changes.append(key)
 v.out.parent.mkdir(parents=True,exist_ok=True)
 packed=io.BytesIO()
 with zipfile.ZipFile(packed,'w',zipfile.ZIP_DEFLATED,compresslevel=6)as z:
  for key,(info,data) in base.items():z.writestr(info,data,compress_type=zipfile.ZIP_DEFLATED,compresslevel=6)
 payload=packed.getvalue();v.out.write_bytes(payload);h=hashlib.sha256()
 with zipfile.ZipFile(io.BytesIO(payload))as z:
  assert z.namelist()==list(base)
  for n in z.namelist():
   b=z.read(n);assert b==base[n][1],n;h.update(n.encode()+b'\0'+hashlib.sha256(b).digest())
 r={'schema':'cim.native-source-lane-rebase-v1','oldLaneSHA1':v.old_sha1,'newLaneSHA1':v.new_sha1,'aggregateSHA1':v.aggregate_sha1,'packSHA1':sha(payload,'sha1'),'packSHA256':sha(payload),'allExactEntryCount':len(base),'changedEntries':changes,'canonicalEntrySHA256':h.hexdigest(),'transportBytes':v.out.stat().st_size,'nativeRebakeOrCompilerVerified':False,'nativeVisualParityVerified':False}
 (v.out.parent/'rebase-receipt.json').write_text(json.dumps(r,indent=2));print(json.dumps({k:x for k,x in r.items()if k!='changedEntries'}))
if __name__=='__main__':main()
