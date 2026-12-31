#!/usr/bin/env python3
"""Lossless native source sheet and bounded animation metadata bank.
Static RGBA level-zero storage, not a proof of native mip/filter/lighting/phase.
All output is private data; material shaders/world binding require runtime proof.
"""
import argparse,collections,hashlib,json,pathlib,math
from PIL import Image
from emit_compact_ir import encode,decode,UNBOUND
from compile_resource_ir import load,write,file_sha
W,H,G=2048,1024,16
def sha(data):return hashlib.sha256(data).hexdigest()
def dim(w,h):
 assert 0<w<4096 and 0<h<4096
 return w|(h<<12)
def build_slots(groups):
 rows=[0]*(H//G); out={}; all_width=W//G
 for key in sorted(groups,key=lambda k:(-k[2],-k[1],k[0])):
  _,w,h=key;assert w%G==h%G==0
  bw,bh=w//G,h//G; assert 0<bw<=all_width and 0<bh<=H//G
  found=None
  for y in range(len(rows)-bh+1):
   taken=0
   for r in rows[y:y+bh]:taken|=r
   for x in range(all_width-bw+1):
    m=((1<<bw)-1)<<x
    if not (taken&m):found=(x,y,m);break
   if found:break
  assert found is not None,('atlas capacity',key)
  x,y,m=found
  for i in range(y,y+bh):assert not rows[i]&m;rows[i]|=m
  out[key]=(x*G,y*G,w,h)
 return out
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('bank',type=pathlib.Path);p.add_argument('native_atlas',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);p.add_argument('--derived-atlas',type=pathlib.Path);a=p.parse_args()
 manifest=load(a.bank/'manifest.json');sprites=load(a.bank/'sprites.json')
 assert manifest['files']['sprites.json']==file_sha(a.bank/'sprites.json')
 assert len(sprites)==manifest['nativeSpriteCount']
 native={};derived_names=set();derived_paths={}
 with (a.native_atlas/'atlas.jsonl').open() as f:
  for line in f:
   r=json.loads(line)
   if r['type']=='sprite':native[r['id']]=r
 if a.derived_atlas:
  with (a.derived_atlas/'atlas.jsonl').open()as f:
   for line in f:
    r=json.loads(line);assert r['type']=='sprite' and r['id'] not in native and r['sourceCropProof']['sourceAtlasRegionContributors']
    native[r['id']]=r;derived_names.add(r['id']);derived_paths[r['sheetSha256']]=a.derived_atlas/'sprites'/(r['sheetSha256']+'.png')
 groups={}
 for i,s in enumerate(sprites):
  assert s['denseSlot']==i
  k=(s['nativeDecodedRGBAHash'],*s['nativeSheetSize']);groups.setdefault(k,[]).append(s)
 slots=build_slots(groups); im=Image.new('RGBA',(W,H),(0,0,0,0)); pixels=0
 for k,ss in groups.items():
  x,y,w,h=slots[k];pixels+=w*h; seen=set()
  for s in ss:
   # Each distinct original native source PNG is checked, even if raw RGBA duplicates.
   hash=s['nativeSheetSha256']
   if hash in seen:continue
   seen.add(hash);path=derived_paths.get(hash,a.native_atlas/'sprites'/f'{hash}.png')
   assert file_sha(path)==hash
   with Image.open(path) as src:
    rgba=src.convert('RGBA');assert rgba.size==(w,h) and sha(rgba.tobytes())==k[0]
    im.paste(rgba,(x,y))
 run=[]; timeline=[]; rows=[]; meta=[]; checked_frames=0
 for s in sprites:
  r=native[s['name']];k=(s['nativeDecodedRGBAHash'],*s['nativeSheetSize'])
  x,y,w,h=slots[k];fw,fh=s['nativeFrameSize'];assert w%fw==h%fh==0
  assert (w,h,fw,fh,r['sheetSha256'])==(r['sheetWidth'],r['sheetHeight'],r['frameWidth'],r['frameHeight'],s['nativeSheetSha256'])
  anim=s['nativeAnimation']; assert anim==r.get('animation')
  seq=[]; offset=UNBOUND; total=0;interp=False
  count=w//fw*h//fh
  # Source native reports [1] for static one-frame contents, including
  # four sheets with an animation metadata declaration but no changing frame.
  if anim and count==1:
   assert r['uniqueNativeFrames']==[1] and all(q['index']==0 for q in anim['explicitFrames'])
  if anim and count>1:
   seq=anim['explicitFrames'] or [{'index':i,'time':anim['defaultFrameTime']} for i in range(count)]
   assert sorted(set(q['index'] for q in seq))==sorted(r['uniqueNativeFrames'])
   assert count<=32 and all(0<=q['index']<count and 0<q['time']<512 for q in seq)
   interp=anim['interpolate'];offset=len(timeline)
   for i,q in enumerate(seq):
    frame=q['index']; nextframe=seq[(i+1)%len(seq)]['index']; duration=q['time']; rid=len(run)
    assert rid<1024
    run.append(frame|(nextframe<<5)|(duration<<10)|(int(interp)<<19))
    timeline.extend(rid|(tick<<10) for tick in range(duration))
    total+=duration; checked_frames+=1
  assert total<1<<23
  rows.extend((x+y*W,dim(w,h),dim(fw,fh),offset,total|(int(interp)<<23)))
  meta.append({'slot':s['denseSlot'],'name':s['name'],'sourceSheetSha':s['nativeSheetSha256'],'rgbaSha':k[0],
    'rect':[x,y,w,h],'nativeFrameSize':[fw,fh],'nativeAnimation':anim,'timelineOffset':offset,'cycleTicks':total})
 # Exact sparse tick decode, preserve explicit source ordering, elapsed and next.
 for m in meta:
  anim=m['nativeAnimation']
  if m['cycleTicks']==0:assert m['timelineOffset']==UNBOUND;continue
  fw,fh=m['nativeFrameSize'];_,_,w,h=m['rect']
  seq=anim['explicitFrames'] or [{'index':i,'time':anim['defaultFrameTime']} for i in range(w//fw*h//fh)]
  cursor=m['timelineOffset']; start=cursor
  for i,q in enumerate(seq):
   for t in range(q['time']):
    tickword=timeline[cursor];rr=run[tickword&1023];cursor+=1
    assert (rr&31,(rr>>5)&31,(rr>>10)&511,(rr>>19)&1,tickword>>10)==(q['index'],seq[(i+1)%len(seq)]['index'],q['time'],int(anim['interpolate']),t)
  assert cursor-start==m['cycleTicks']
 a.out.mkdir(parents=True,exist_ok=False); im.save(a.out/'source-sheet-bank.png')
 with Image.open(a.out/'source-sheet-bank.png') as re:
  assert re.mode=='RGBA' and re.size==(W,H)
  for m in meta:
   x,y,w,h=m['rect'];assert sha(re.crop((x,y,x+w,y+h)).tobytes())==m['rgbaSha']
 hlen=12;rs=hlen;ts=rs+len(rows);rrs=ts+len(timeline);end=rrs+len(run)
 words=[0xc14956,1,len(meta),W,H,rs,ts,rrs,len(timeline),len(run),end,5]+rows+timeline+run
 raw=encode(words);assert decode(raw)==words
 dheight=math.ceil(len(words)/256)
 Image.frombytes('RGB',(256,dheight),raw+b'\0'*((256*dheight-len(words))*3)).save(a.out/'material-table.png')
 (a.out/'material-table.u24').write_bytes(raw)
 assert Image.open(a.out/'material-table.png').tobytes()[:len(raw)]==raw
 write(a.out/'material-slots.json',meta)
 receipt={'scope':'Exact original native level-zero RGBA sheets, original animation schedule table; no native mip sampling or target clock/runtime visual claim.',
 'source_geometry_manifest_sha':file_sha(a.bank/'manifest.json'),'source_sprites_sha':file_sha(a.bank/'sprites.json'),
 'original_sprites_verified':len(meta)-len(derived_names),'derived_source_atlas_crops_verified':len(derived_names),'unique_rgba_sheets':len(groups),'unique_source_pixels':pixels,'atlas_dimensions':[W,H],
 'atlas_rgba_bytes':W*H*4,'atlas_png_sha256':file_sha(a.out/'source-sheet-bank.png'),'animation_metadata_sprites':sum(bool(x['nativeAnimation']) for x in meta),'animated_sprites':sum(x['cycleTicks']>0 for x in meta),
 'original_animation_frame_runs':checked_frames,'every_cycle_tick_verified':len(timeline),'timeline_runs':len(run),'metadata_words':len(words),
 'metadata_rgba8_bytes':256*dheight*4,'metadata_sha256':sha(raw),'material_slots_sha256':file_sha(a.out/'material-slots.json')}
 write(a.out/'material-bank-receipt.json',receipt);print(json.dumps(receipt,indent=2))
if __name__=='__main__':main()
