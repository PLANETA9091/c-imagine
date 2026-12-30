#!/usr/bin/env python3
"""Guarded compiled class overlay. Input stays untouched. Exact prior class
hash checks; no world, collision entity, resource pack or owner changes."""
import argparse,copy,hashlib,json,pathlib,zipfile
HERE=pathlib.Path(__file__).parent;p=argparse.ArgumentParser(description=__doc__);p.add_argument('input',type=pathlib.Path);p.add_argument('output',type=pathlib.Path);a=p.parse_args();assert a.input.resolve()!=a.output.resolve()and not a.output.exists(),'new separate private candidate output required';cfg=json.load(open(HERE/'overlay-contract.json'));sha=lambda b:hashlib.sha256(b).hexdigest();orig=zipfile.ZipFile(a.input);src=zipfile.ZipFile(HERE/'gallery-exact-native-collision-census.jar');
for n,h in cfg['inputClassHashes'].items():assert sha(orig.read(n))==h,(n,'input class hash mismatch; revalidate before porting')
assert not any(n in orig.namelist()for n in cfg['added']);mods={n:src.read(n)for n,h in cfg['outputClassHashes'].items()};assert all(sha(mods[n])==h for n,h in cfg['outputClassHashes'].items())
with zipfile.ZipFile(a.output,'x')as z:
 for n in orig.infolist():z.writestr(copy.copy(n),mods.pop(n.filename,orig.read(n.filename)))
 for n,b in mods.items():z.writestr(n,b,compress_type=zipfile.ZIP_DEFLATED)
with zipfile.ZipFile(a.output)as z:
 assert z.testzip()is None;old=set(orig.namelist());new=set(z.namelist());changed=sorted(n for n in old&new if orig.read(n)!=z.read(n));added=sorted(new-old);assert changed==cfg['changed']and added==cfg['added']and not old-new
 print(json.dumps({'inputSha256':sha(a.input.read_bytes()),'outputSha256':sha(a.output.read_bytes()),'changed':changed,'added':added,'unchanged':len(old&new)-len(changed)},indent=2))
