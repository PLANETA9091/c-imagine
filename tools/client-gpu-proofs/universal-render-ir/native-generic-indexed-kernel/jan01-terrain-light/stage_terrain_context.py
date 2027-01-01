#!/usr/bin/env python3
"""Stage source raw optics in unused CT/crop page symbols; exact original source
native per-quad flags are uniform across this admitted source model/layer.
Source and output pack remain separate. No runtime tests."""
import sys,json,pathlib,hashlib,zipfile
P=pathlib.Path
Q=P(sys.argv[1]); D=P(__file__).parent; p=Q/'client-random-render-audit-20261231'; run=p/'native-multi-root-cohort-v1/run-20261231-175321'
base=P(sys.argv[2]); output=D/'terrain-light-candidate.zip'
pal=json.load(open(p/'gik-ct-rank-palette-source-stage-v1/rank-palette.json')); a=pal['packetBytes']; perm=pal['originalPalettePermutation']; original=[a[perm.index(i)]for i in range(len(a))]; inv={v:i for i,v in enumerate(original)}
def word(v,n=5):
 out=[0]*n
 for k in range(n-1,-1,-1):out[k]=v%192;v//=192
 assert not v;return bytes(out)
def rd(d,i,n=5):
 v=0
 for b in d[i:i+n]: v=v*192+b
 return v
sha=lambda b:hashlib.sha256(b).hexdigest()
rows=[]
for family in ('casing','crop'):
 pages=run/(family+'-resident-pages-v2'); out=D/(family+'-resident-pages-lit');out.mkdir(exist_ok=True)
 receipt=json.loads((pages/'receipt.json').read_text())
 for rr in receipt['rootResults']:
  root=rr['root']; prev=None
  for row in rr['phases']:
   phase=row['phase']; source=json.loads((run/(phase+'-native-context.json')).read_text()); index,sample=next((i,s)for i,s in enumerate(source['samples'])if s['sourcePosition']==root)
   # Source metadata admission: same original native AO model tri-state,
   # directional shade, per-quad AO and untinted material across this root's
   # source layers and all witnessed source quads. No selected outputs.
   for layer in sample['sourceLayers']:
    assert layer['modelAmbientTriState']=='DEFAULT' and layer['sourceGlobalAO']
    for quad in layer['sourceBakedQuads']:
     assert quad['shade'] and quad['quadHasAO'] and quad['tintIndex']==-1 and quad['tintRGB']==0xffffff
   native=(pages/row['nativeMapFile']).read_bytes(); assert sha(native)==row['sha256']
   b=bytearray(inv[x]for x in native)
   assert rd(b,0)==0x43494a31 and rd(b,15600)==0x4349474b
   raw=(D/f'{phase}-root{index}.symbols').read_bytes()
   data=word(0x43494c54)+word(7)+raw
   assert 14500+len(data)<15600 and not any(b[14500:14500+len(data)])
   b[14500:14500+len(data)]=data
   native2=bytes(original[x]for x in b);(out/row['nativeMapFile']).write_bytes(native2)
   row['sha256']=sha(native2); row['sourceRawOpticalPageRange']=[14500,14500+len(data)]
   rows.append((family,phase,root,len(data)))
  rr['mutableRanges'].append([14500,15600])
 (out/'receipt.json').write_text(json.dumps(receipt,indent=2))
# Preserve base zip and only change fragment files declaring common GKL.
with zipfile.ZipFile(base) as zi,zipfile.ZipFile(output,'w',compression=zipfile.ZIP_DEFLATED)as zo:
 for item in zi.infolist():
  d=zi.read(item.filename)
  if item.filename=='assets/minecraft/shaders/core/text.fsh':
   src=d.decode(); bridge=(D/'terrain_context_bridge.glsl').read_text()
   # Sampler2 is already stock native bound and used by particle path.
   assert src.count('uniform sampler2D Sampler2;')==1
   src=src.replace('uniform sampler2D Sampler2;','').replace('uniform sampler2D Sampler0;','uniform sampler2D Sampler0;\n#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(IS_GRAYSCALE)\nuniform sampler2D Sampler2;\n#endif\n',1)
   # Reuse the *same* original AO source shader. Do not fork the AO equations.
   token='bool cimGenericFragment(out vec4 color,out float sourceDepth){'
   assert token in src
   src=src.replace(token,'#ifndef OIT_ALPHA_ONLY\n'+bridge+'\n#endif\n'+token,1)
   token='    if(layer==1u&&color.a!=1.)return false;'
   assert token in src
   src=src.replace(token,'#ifndef OIT_ALPHA_ONLY\n    if((gk2.w==4u||gk2.w==8u)&&!cimTerrainContextLight(h,hit,color))return false;\n#endif\n'+token,1)
   d=src.encode()
  zo.writestr(item,d)
print('pages',len(rows),'max symbols',max(x[-1]for x in rows),'candidate',output,sha(output.read_bytes()))
