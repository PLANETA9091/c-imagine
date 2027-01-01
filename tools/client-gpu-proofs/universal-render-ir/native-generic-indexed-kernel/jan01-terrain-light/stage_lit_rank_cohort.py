#!/usr/bin/env python3
"""Preserve original stable root pages and revisions; append source optical
context. Coalesce only actual changed raw rectangle rows, no pack reload."""
import pathlib,json,hashlib,sys
P=pathlib.Path; Q=P(sys.argv[1]);D=P(__file__).parent
sys.path.insert(0,str(Q/'cim-client-gpu-source-integration-worktree/scripts/hud/native_surface/render_ir/ct7'))
from compile_raw_cohort_map_patches import build_bundle
run=Q/'client-random-render-audit-20261231/native-multi-root-cohort-v1/run-20261231-175321'; old=run/'native-nine-root-rank-cohort-v1';out=D/'native-nine-root-rank-cohort-v1';out.mkdir(exist_ok=True)
sha=lambda b:hashlib.sha256(b).hexdigest()
r=json.loads((old/'receipt.json').read_text()); mutable={}
for family in ('casing','crop'):
 d=D/(family+'-resident-pages-lit-rank')
 for row in json.loads((d/'receipt.json').read_text())['rootResults']:mutable[tuple(row['root'])]=row['mutableRanges']
prev=None
for ph in r['phases']:
 current={}; name=ph['phase']
 for row in ph['rootPages']:
  root=tuple(row['root']);p=next(D.glob('*-resident-pages-lit-rank/root-'+'-'.join(map(str,root))+'-'+name+'.map'))
  oldpage=(old/row['nativeMapFile']).read_bytes();assert sha(oldpage)==row['sha256']
  # Preserve earlier local geometry revision of otherwise unchanged raw root.
  newpage=oldpage[:14500]+p.read_bytes()[14500:15600]+oldpage[15600:]
  row['sha256']=sha(newpage);(out/row['nativeMapFile']).write_bytes(newpage);current[root]=(row['stableMapSlot'],newpage)
 if prev is not None:
  affected=[k for k in current if current[k][1]!=prev[k][1]]
  a={'revision':ph['revision'],'rawFactDigest':ph['sourceRawFactDigest'],'stableRootPositions':list(current),'affectedRoots':affected,'bundleEligible':True,'cohortComplete':True}
  bundle=build_bundle(prev,current,a,mutable)
  for i,p in enumerate(bundle['packets']):
   raw=p.pop('payload');f=f'{name}-patch-{i:03}.bin';(out/f).write_bytes(raw);p['payloadFile']=f;p['payloadBytes']=len(raw)
  bundle['totalPayloadBytes']=sum(x['payloadBytes']for x in bundle['packets']);ph['nativeMapPacketBundle']=bundle
 prev=current
r['sourceRawOpticalTransport']=True;r['sourceRawOpticalPageRange']=[14500,15600];r['sourceEraLightTextureRecipeAuthenticated']=False
(out/'receipt.json').write_text(json.dumps(r,indent=2));print([(x['phase'], x['nativeMapPacketBundle']['totalPayloadBytes'] if x['nativeMapPacketBundle'] else 0)for x in r['phases']])
