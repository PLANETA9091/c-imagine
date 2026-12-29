#!/usr/bin/env python3
"""Build a data-driven original model-data variant catalog from verified
source renderer receipts. Exact original observed material meshes only;
weighted texture choice and arbitrary world lighting are separate gates."""
import argparse,collections,hashlib,importlib.util,io,json,pathlib,shutil,subprocess,sys,zipfile
import nbtlib
from pathlib import Path

def sha1(p):
 with p.open('rb') as f:return hashlib.file_digest(f,'sha1').hexdigest()

def main():
 ap=argparse.ArgumentParser(description=__doc__)
 ap.add_argument('owner',type=Path);ap.add_argument('source',type=Path)
 ap.add_argument('plan',type=Path);ap.add_argument('work',type=Path)
 args=ap.parse_args();plan=json.loads(args.plan.read_text())
 wanted={(tuple(t['pos']),t['state']) for t in plan['targets']};materials=set(plan['materials'])
 if not wanted or not materials:raise ValueError('empty source material plan')
 work=args.work;filt=work/'selected-source';stage=work/'observed-stage';out=work/'owner-material-pack'
 for p in (filt,stage,out):p.mkdir(parents=True,exist_ok=True)
 s=args.source
 spec=importlib.util.spec_from_file_location('canon',str(Path(__file__).with_name('native-nbt-canonical.py')));canon=importlib.util.module_from_spec(spec);spec.loader.exec_module(canon)
 groups=collections.defaultdict(dict);seen=collections.defaultdict(set)
 for line in (s/'direct.jsonl').open():
  r=json.loads(line);c=r.get('sourceContext',{});h=c.get('sourceOriginalEntityNbtSha256');pos=tuple(r.get('pos',[]));state=r.get('sourceBlockState')
  if not h or (pos,state) not in wanted or not r.get('baseLayers') or r.get('baseGap') or r.get('directGap'):continue
  raw=(s/'source-entity-context'/(h+'.bin')).read_bytes()
  if hashlib.sha256(raw).hexdigest()!=h:raise ValueError('source typed NBT hash mismatch')
  tag=nbtlib.File.parse(io.BytesIO(raw));m=str(tag.get('Material',{}).get('Name'))
  if m not in materials:continue
  key=canon.visual_identity(raw,*pos)
  position_sig=[];texture_sig=[]
  for layer in r['baseLayers']:
   mesh=(s/'instance-blobs'/(layer['vertices']+'.bin')).read_bytes()
   if len(mesh)!=layer['vertexCount']*32:raise ValueError('source mesh size mismatch')
   geom=sorted(mesh[i:i+12]+mesh[i+28:i+32] for i in range(0,len(mesh),32))
   textured=b''.join(mesh[i:i+12]+mesh[i+16:i+24]+mesh[i+28:i+32] for i in range(0,len(mesh),32))
   bindings=json.loads((s/'instance-atlas-bindings'/(layer['atlasBinding']['bindingSha256']+'.bin')).read_bytes())
   sprites=[(v.get('pointSample') or v['originalSprite'])['sourceImageSha256'] for v in bindings['faces']]
   shader=layer['material']['originalShaderName']
   position_sig.append((shader,hashlib.sha256(b''.join(geom)).hexdigest()))
   texture_sig.append((shader,hashlib.sha256(textured).hexdigest(),tuple(sprites)))
  groups[(state,key,m)].setdefault(pos,(r,tuple(position_sig),tuple(texture_sig)))
  seen[m].add((pos,state))
 if any(seen[m]!=wanted for m in materials):raise ValueError('incomplete actual source capture '+str({m:len(seen[m]) for m in materials}))
 selected=[];cert={}
 for (state,key,m),observed in sorted(groups.items()):
  r=next(iter(observed.values()))[0];taghash=r['sourceContext']['sourceOriginalEntityNbtSha256']
  selected.append(r)
  position_same=len(observed)>=2 and len({v[1] for v in observed.values()})==1
  texture_same=position_same and len({v[2] for v in observed.values()})==1
  cert[(state,taghash)]={'state':state,'visualIdentity':key,'nativeMaterial':m,'positionGeometryEquivalent':position_same,'randomTextureEquivalent':texture_same,'actualSourcePositions':[list(p) for p in observed],'sourceNativeEntityNbtSha256':taghash}
 (filt/'direct.jsonl').write_text(''.join(json.dumps(r,separators=(',',':'))+'\n' for r in selected))
 for p in s.iterdir():
  if p.is_dir() and not (filt/p.name).exists():(filt/p.name).symlink_to(p)
 staged=stage/'pack.zip';build=Path(__file__).with_name('stage-client-exact-direct-mesh.py')
 subprocess.run([sys.executable,str(build),str(args.owner/'pack.zip'),str(filt),str(staged),'--include-base','--entity-context-variants','--verified-direct-shader-pack',str(args.owner/'pack.zip')],check=True,stdout=subprocess.DEVNULL)
 report=json.loads((stage/'pack.json').read_text());variants=[]
 for g in report['coherentSourceGroups']:
  k=(g['sourceBlockState'],g.get('sourceOriginalEntityNbtSha256'))
  if k not in cert or g.get('gaps') or not g.get('itemModel'):raise ValueError('unsupported real source group '+str(k))
  row=cert.pop(k);row['model']=g['itemModel'];variants.append(row)
 if cert:raise ValueError('missing staged source geometry for '+str(len(cert))+' model identities')
 with zipfile.ZipFile(args.owner/'pack.zip') as a,zipfile.ZipFile(staged) as b:
  old={x.filename:x.CRC for x in a.infolist()};new={x.filename:x.CRC for x in b.infolist()}
  if old.keys()-new.keys() or any(old[k]!=new[k] for k in old):raise ValueError('preexisting owner pack bytes changed')
 for p in args.owner.iterdir():
  if p.is_file() and p.name not in {'pack.zip','pack.sha1','native-material-visual-catalog.json'}:shutil.copy2(p,out/p.name)
 shutil.copy2(staged,out/'pack.zip');digest=sha1(staged);(out/'pack.sha1').write_text(digest+'\n')
 index={'schema':'native-observed-material-v1','packSha1':digest,'variants':variants,
        'scope':'native material colors/UV/geometry from actual source observations. Exact random selection and per-vertex live source lighting remain independent gates.'}
 (out/'native-material-visual-catalog.json').write_text(json.dumps(index,indent=2)+'\n')
 print(json.dumps({'actualMaterialStates':len(variants),'materialIDs':sorted(materials),'actualPositionReceipts':sum(len(v)for v in seen.values()),'geometryEquivalentAcrossPositions':sum(v['positionGeometryEquivalent'] for v in variants),'textureEquivalentAcrossPositions':sum(v['randomTextureEquivalent']for v in variants),'sourceVertices':report['totalSourceVertices'],'sha1':digest,'originalEntriesPreserved':len(old),'newPackEntries':len(new.keys()-old.keys())}))
if __name__=='__main__':main()
