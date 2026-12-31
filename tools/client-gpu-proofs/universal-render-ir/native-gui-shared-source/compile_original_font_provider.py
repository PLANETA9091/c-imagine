#!/usr/bin/env python3
"""Original local font provider bitmap -> generic glyph metrics and immutable text-run operators.
Original native submitted vertex/atlas bytes are independent qualification oracle, never target geometry."""
import json,pathlib,zipfile,io,hashlib,struct,math
from PIL import Image
import numpy as np
import argparse
P=argparse.ArgumentParser();P.add_argument('--out',type=pathlib.Path,required=True);P.add_argument('--source-evidence',type=pathlib.Path,required=True);P.add_argument('--source-archive',type=pathlib.Path,required=True);P.add_argument('--source-client-jar',type=pathlib.Path,required=True);a=P.parse_args();D=a.out;D.mkdir(parents=True,exist_ok=True);E=a.source_evidence;AE=a.source_archive;J=a.source_client_jar;Z=zipfile.ZipFile(J);sha=lambda b:hashlib.sha256(b).hexdigest();F=lambda x:struct.unpack('<f',struct.pack('<I',x&0xffffffff))[0]
rows=[json.loads(l)for l in (E/'source-api.jsonl').open()];sres={r['args']['id']:r['args']for r in rows if r['type']=='SOURCE_RESOURCE'};default=Z.read('assets/minecraft/font/default.json');assert sha(default)==sres['minecraft:font/default.json']['rawSHA256'];inc=Z.read('assets/minecraft/font/include/default.json');space=Z.read('assets/minecraft/font/include/space.json')
provider=next(x for x in json.loads(inc)['providers']if x['file']=='minecraft:font/ascii.png');assert provider['ascent']==7 and provider.get('height',8)==8
raw=Z.read('assets/minecraft/textures/font/ascii.png');atlas=np.array(Image.open(io.BytesIO(raw)).convert('RGBA'));assert atlas.shape==(128,128,4);metrics={};sprites={}
for y,row in enumerate(provider['chars']):
 for x,c in enumerate(row):
  if c=='\0':continue
  t=atlas[y*8:y*8+8,x*8:x*8+8,:];w=np.where(t[:,:,3]!=0)[1];metrics[ord(c)]={'codepoint':ord(c),'advance':int(w.max())+2 if len(w)else 1,'sourceBitmapOrigin':[x*8,y*8],'size':[8,8],'ascent':7,'render':True};sprites[ord(c)]=t
assert json.loads(space)['providers'][0]['advances'][' ']==4;metrics[32]={'codepoint':32,'advance':4,'render':False}
assert len({u['codepoint']for u in metrics.values()})==len(metrics)
def glyphs(text):
 cps=[]
 for x in text:
  if x['font']!='minecraft:default' or any(x.get(k,False)for k in ['bold','italic','underline','underlined','strikethrough','strike','obfuscated'])or x['codepoint']not in metrics:return None
  cps.append(x['codepoint'])
 return cps
def emit(cps,x,y):
 out=[]
 for c in cps:
  g=metrics[c]
  if g['render']:out.append((c,x,y,x+8,y+8))
  x+=g['advance']
 return out
controls=[];programs=[];nativeFresh=0
beg={r['frame']:r for r in rows if r['type']=='SOURCE_FRAME_BEGIN'};end={r['frame']:r for r in rows if r['type']=='SOURCE_FRAME_END'}
for f,b in beg.items():
 if not b['screen']['class'].endswith('InventoryScreen'):continue
 a=[r for r in rows if r.get('frame')==f];api=[i for i,r in enumerate(a)if r['type']=='NATIVE_FONT_API'];assert len(api)>=1
 i=api[0];r=a[i]['args'];cps=glyphs(r['text']);assert cps and r['complete']and not r['shadow'] and r['mode']=='NORMAL' and r['background']==0 and r['light']==15728880
 x,y=map(F,r['xyF32']);pose=list(map(F,r['poseF32']));orig=end[f]['nativeScreenState']['guiOrigin'];assert pose[12:14]==orig
 expected=emit(cps,x+orig[0],y+orig[1]);m=a[i+1]['args'];assert a[i+1]['type']=='NATIVE_RAW_MESH' and m['selectedShader']=='rendertype_text' and m['format']['stride']==28 and m['vertexCount']==4*len(expected)
 vv=(E/'raw'/(m['rawVertexSHA256']+'.bin')).read_bytes();assert sha(vv)==m['rawVertexSHA256']
 for j,g in enumerate(expected):
  q=[struct.unpack_from('<3f4B2f2h',vv,(j*4+k)*28)for k in range(4)];assert (min(t[0]for t in q),min(t[1]for t in q),max(t[0]for t in q),max(t[1]for t in q))==g[1:];nativeFresh+=1
 if not programs:programs.append({'sourceScreen':'InventoryScreen','rawSourceCodepoints':cps,'sourceLocalAnchor':[x,y],'sourceColorARGB':r['color']&0xffffffff,'sourceFont':'minecraft:default','sourceStyle':'normal','sourceShadow':False})
 controls.append({'sourceFrame':f,'glyphCount':len(expected),'sourceRawNativeMeshSHA256':m['rawVertexSHA256']})
# Original AE2 genuine source raw GUI text/API + actual uploaded source glyph atlas bytes.
ars=[v for l in (AE/'native-runtime.jsonl').open()if(v:=json.loads(l)).get('type')=='frame'];qualified=0;nativeFontPixels=0;AEcontrols=[]
for a in ars:
 td=a['nativeGuiDraws']['textDraws'];mb=a['nativeGuiDraws']['textMeshReceipt']['batches'];o=a['guiOrigin']
 for r in td:
  cps=glyphs(r['glyphs']);x,y=r['x'],r['y']
  if not cps or r['shadow']or r['displayMode']!='NORMAL'or r['background']!=0 or r['light']!=15728880 or r['matrix'][12:14]!=o:continue
  e=emit(cps,x+o[0],y+o[1]);c=r['color']&0xffffffff;color=[(c>>16)&255,(c>>8)&255,c&255,(c>>24)&255]
  # Search actual native batch by first native source font corner; exact unique sequence, no approximate match.
  valid=[]
  for b in mb:
   v=b['vertices']
   if len(v)!=len(e)*4:continue
   if all((min(t[0]for t in v[j*4:j*4+4]),min(t[1]for t in v[j*4:j*4+4]),max(t[0]for t in v[j*4:j*4+4]),max(t[1]for t in v[j*4:j*4+4]))==g[1:]for j,g in enumerate(e)):valid.append(b)
  if len(valid)!=1:continue
  b=valid[0];page=b['page'];p=(AE/'native-font-pages'/(page['sha256']+'.rgba')).read_bytes();assert sha(p)==page['sha256'];native=np.frombuffer(p,np.uint8).reshape((page['height'],page['width'],4));local=0
  for j,g in enumerate(e):
   v=b['vertices'][j*4:j*4+4];assert all(t[3:7]==color for t in v);U,V=round(min(t[7]for t in v)*native.shape[1]),round(min(t[8]for t in v)*native.shape[0]);act=native[V:V+8,U:U+8];orig=sprites[g[0]]
   assert np.array_equal(act[:,:,3],orig[:,:,3]),('original source bitmap/atlas alpha mismatch',g[0],a['sample']);assert np.array_equal(act[orig[:,:,3]!=0,:3],orig[orig[:,:,3]!=0,:3]);local+=64
  qualified+=len(e);nativeFontPixels+=local;AEcontrols.append({'sourceSample':a['sample'],'glyphCount':len(e),'originalGlyphAtlasSHA256':page['sha256'],'sourceCodepoints':cps,'sourceAnchor':[x,y]})
  if a is ars[0]:programs.append({'sourceScreen':'AE2DriveScreen','rawSourceCodepoints':cps,'sourceLocalAnchor':[x,y],'sourceColorARGB':c,'sourceFont':'minecraft:default','sourceStyle':'normal','sourceShadow':False})
assert len(programs)==3 and qualified>1000
receipt={'scope':'Actual original ASCII bitmap provider, space provider, client integer advances from original alpha glyph bounds +1, source raw codepoints/styles/local anchors. Original source native submitted glyph geometry and original source raw glyph atlas exact comparisons; no final per-string glyph mesh or screenshot supplied to target. Source exact admitted default ASCII normal full-bright no shadow only, other font providers/styles/Unicode/tooltip not admitted.','originalFontDefaultSHA256':sha(default),'originalFontIncludeSHA256':sha(inc),'originalFontSpaceSHA256':sha(space),'originalASCIIBitmapSHA256':sha(raw),'originalGlyphMetrics':list(metrics.values()),'nativeSourceFreshInventoryGlyphQuadsExact':nativeFresh,'nativeSourceAE2GlyphQuadsExact':qualified,'nativeSourceAE2GlyphAtlasPixelsExact':nativeFontPixels,'sourceRuns':programs,'nativeSourceActualInventoryControls':controls,'nativeSourceActualAE2Controls':AEcontrols}
(D/'actual-original-font-provider-proof.json').write_text(json.dumps(receipt,indent=2));Image.fromarray(atlas).save(D/'original-font-provider-ascii.png');print('PASS source original provider metrics',len(metrics),'native source Inventory exact glyphs',nativeFresh,'native AE2 exact glyphs',qualified,'original native glyph pixels',nativeFontPixels,'raw original source runs',len(programs))
