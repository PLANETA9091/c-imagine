#!/usr/bin/env python3
"""Bind genuinely observed new source native per-phase raw recipe and exact
new source lifetime/revisions to prior immutable neutral source geometry.
Admit only equal new/old actual raw state/material/optics/BakedQuad semantics
and meaningful emitted mesh bytes as independent verification. Never store
actual output palette or emitted vertex colors. Preserve stable map IDs."""
import sys,json,pathlib,hashlib,struct,uuid,collections
P=pathlib.Path; Q=P(sys.argv[1]); oldrun=P(sys.argv[2]); newrun=P(sys.argv[3]); D=P(__file__).parent; parent=D.parent
sys.path.insert(0,str(Q/'cim-client-gpu-source-integration-worktree/scripts/hud/native_surface/render_ir/ct7'))
from compile_raw_cohort_map_patches import build_bundle
sha=lambda b:hashlib.sha256(b).hexdigest()
L=lambda p:json.loads(p.read_bytes())
rank=L(Q/'client-random-render-audit-20261231/gik-ct-rank-palette-source-stage-v1/rank-palette.json');pal=rank['packetBytes']; inv={v:i for i,v in enumerate(pal)}
def word(b,at,n=5):
 v=0
 for x in b[at:at+n]: v=v*192+inv[x]
 return v
def put(b,at,v,n=5):
 for i in range(n-1,-1,-1):b[at+i]=pal[v%192];v//=192
 assert not v
def words(b,at,n):return [word(b,at+5*i)for i in range(n)]
def putwords(b,at,v):
 for i,x in enumerate(v):put(b,at+5*i,x)
def fnv(w):
 h=0x811c9dc5
 for v in w:h=((h^v)*0x1000193)&0xffffffff
 return h
proof=L(D/'live-phase-recipe-proof.json');assert proof['sourceRecipeFrames']==6 and proof['actualOriginalSourceNativeLightTextureTexels']==1536 and not proof['refused'];rawRec={row['sourceFrame']:row for row in proof['rawRecipeRows']}
newFrames={}; priorByTick={}; count=collections.Counter()
for f in sorted(newrun.glob('*-native-context.json')):
 a=L(oldrun/f.name);b=L(f);newFrames[b['phase']]=b;priorByTick[a['tick']]=(b,sha(f.read_bytes()));assert a['sourceRegistrySha256']==b['sourceRegistrySha256'] and a['sourceCaptureRevision']==b['sourceCaptureRevision'] and a['cells']==b['cells'] and a['sourceDimensionShade']==b['sourceDimensionShade']
 assert len(a['samples'])==len(b['samples'])==9
 for x,y in zip(a['samples'],b['samples']):
  for k in ('sourcePosition','sourceState','sourceNativeId','sourceOpticalContext','sourceActualFaceVisibility','geometryComplete'):assert x[k]==y[k],k
  assert x.get('material')==y.get('material') and len(x['sourceLayers'])==len(y['sourceLayers'])
  count['rawOpticalCellMatches']+=len(y['sourceOpticalContext'])
  for l,m in zip(x['sourceLayers'],y['sourceLayers']):
   for k in ('sourceBakedQuads','modelAmbientTriState','sourceGlobalAO','sourceOffset','vertexStride','vertexCount'):assert l[k]==m[k],k
   aa=(oldrun/l['meshFile']).read_bytes();bb=(newrun/m['meshFile']).read_bytes();assert sha(aa)==l['meshSha256'] and sha(bb)==m['meshSha256'] and len(aa)==len(bb)
   # Native default block-format meaningful bytes 0..30; final byte is
   # padding, not a source shader input. Compare independently emitted mesh.
   for i,(u,v)in enumerate(zip(aa,bb)):
    if i%32!=31:assert u==v;count['meaningfulNativeMeshByteMatches']+=1
    elif u!=v:count['unusedNativeVertexPaddingDifferences']+=1
   count['sourceVisibleQuadMatches']+=len(m['sourceBakedQuads'])
 assert rawRec[f.name]['sourceContextSHA256']==sha(f.read_bytes()) and rawRec[f.name]['sourceNativePaletteTexelsExact']==256
out=D/'native-nine-root-recipe-rank-cohort';out.mkdir(exist_ok=True)
oldcohort=parent/'native-nine-root-rank-cohort-v1';r=L(oldcohort/'receipt.json')
mutable={}
for family in ('casing','crop'):
 d=parent/(family+'-resident-pages-lit-rank')
 for row in L(d/'receipt.json')['rootResults']:mutable[tuple(row['root'])]=row['mutableRanges']
prev=None
for ph in r['phases']:
 current={};phase=ph['phase']; source=newFrames[phase]; rowRec=rawRec[phase+'-native-context.json'];recipe=rowRec['rawRecipeWords'];assert len(recipe)==16
 # New original source raw context digest; retained old local source geometry
 # revision is mapped to corresponding new original source phase.
 ph['sourceContextSHA256']=rowRec['sourceContextSHA256'];ph['sourceRawFactDigest']=rowRec['sourceContextSHA256']
 for row in ph['rootPages']:
  root=tuple(row['root']);p=(oldcohort/row['nativeMapFile']).read_bytes();assert sha(p)==row['sha256']
  b=bytearray(p);foot=words(b,15600,40);assert foot[39]==fnv(foot[:39])
  local,localDigest=priorByTick[foot[6]];mode=foot[1];assert mode in (4,8)
  # Rebind same immutable geometry to newly witnessed source fixture identity.
  foot[6]=local['tick'];foot[7:11]=struct.unpack('>4I',uuid.UUID(local['sourceFixtureLifetime']).bytes);foot[37]=int(localDigest[:8],16);foot[39]=fnv(foot[:39]);putwords(b,15600,foot)
  start=foot[38];h=words(b,start,20);assert h[19]==fnv(h[:19])
  gen=16 if mode==4 else 15;h[gen]=foot[37];h[gen+1]=foot[6];h[19]=fnv(h[:19]);putwords(b,start,h)
  # Existing exact raw optical page context + optional raw recipe program.
  assert word(b,14500)==0x43494c54;dc=word(b,14510);at=14500+15+dc*12+125+35;assert at+85<=15600 and all(inv[x]==0 for x in b[at:15600])
  putwords(b,at,[0x43494c4d]+recipe)
  (out/row['nativeMapFile']).write_bytes(b);row['sha256']=sha(b);row['sourceRawRecipePageRange']=[at,at+85];row['sourceNativeRecipeSerial']=rowRec['sourceNativeUpdateSerial'];row['sourceNativeRecipeEpoch']=rowRec['sourceEpoch'];current[root]=(row['stableMapSlot'],bytes(b))
  count['sourceRecipeRankPages']+=1
 if prev is not None:
  affected=[k for k in current if current[k][1]!=prev[k][1]]
  a={'revision':ph['revision'],'rawFactDigest':ph['sourceRawFactDigest'],'stableRootPositions':list(current),'affectedRoots':affected,'bundleEligible':True,'cohortComplete':True}
  bundle=build_bundle(prev,current,a,mutable)
  for i,p in enumerate(bundle['packets']):
   raw=p.pop('payload');f=f'{phase}-patch-{i:03}.bin';(out/f).write_bytes(raw);p['payloadFile']=f;p['payloadBytes']=len(raw)
  bundle['totalPayloadBytes']=sum(x['payloadBytes']for x in bundle['packets']);ph['nativeMapPacketBundle']=bundle
 prev=current
r['sourceEraLightTextureRecipeAuthenticated']=True;r['sourcePalettePixelsTransported']=False;r['sourceRawRecipeWordsPerPage']=17;r['actualNewSourceRun']=newrun.name;r['sourceRawOpticalAndGeometryCrosswalk']=dict(count);r['sourceFixtureLifetime']=newFrames['baseline']['sourceFixtureLifetime'];r['actualOriginalNativeLightTextureTexelsExact']=proof['actualOriginalSourceNativeLightTextureTexels']
(out/'receipt.json').write_text(json.dumps(r,indent=2));print(dict(count));print([(x['phase'],x['nativeMapPacketBundle']['totalPayloadBytes']if x['nativeMapPacketBundle']else 0)for x in r['phases']])
