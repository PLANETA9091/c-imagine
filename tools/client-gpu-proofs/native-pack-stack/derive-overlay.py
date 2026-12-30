#!/usr/bin/env python3
"""Build a resource-only overlay from a certified additive/typed candidate.
This is a local QA packaging utility, NOT a runtime compatibility approval."""
import sys,pathlib,zipfile,hashlib,json
base,full,out=map(pathlib.Path,sys.argv[1:4]);out.mkdir(exist_ok=False)
target=out/'overlay.zip'
with zipfile.ZipFile(base) as b,zipfile.ZipFile(full) as f,zipfile.ZipFile(target,'w',zipfile.ZIP_DEFLATED) as z:
 bs,fs=set(b.namelist()),set(f.namelist())
 if not bs<=fs:raise ValueError('candidate removes base resources; not a simple overlay')
 changed=sorted(n for n in fs if n not in bs or b.read(n)!=f.read(n))
 if any(not n.startswith('assets/') for n in changed):raise ValueError('non-asset change needs explicit pack format review')
 z.writestr('pack.mcmeta',f.read('pack.mcmeta'))
 for n in changed:z.writestr(n,f.read(n))
r={'baseSha1':hashlib.sha1(base.read_bytes()).hexdigest(),'fullCandidateSha1':hashlib.sha1(full.read_bytes()).hexdigest(),'overlaySha1':hashlib.sha1(target.read_bytes()).hexdigest(),'overlaySizeBytes':target.stat().st_size,'changedResources':changed,'ownerInstall':False}
(out/'overlay-receipt.json').write_text(json.dumps(r,indent=2)+'\n');print({k:v for k,v in r.items()if k!='changedResources'})
