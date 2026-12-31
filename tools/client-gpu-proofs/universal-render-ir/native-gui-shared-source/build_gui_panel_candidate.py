#!/usr/bin/env python3
"""Private native stock CIMG generic raw-state GUI panel proof.
Two original native source menu resource programs, no per-menu shader. Fixed immutable source original assets/slot layout, dynamic real native map raw source pointer/viewport/count facts. Native text shader transports raw map row into guarded opaque panel interior; stock post effect decodes and evaluates original panel texture/slot hit on client. Unadmitted text/item/entity/full-screen effects explicit; no screenshot texture or final server UI geometry.
"""
import collections,hashlib,io,json,pathlib,struct,zipfile,subprocess,re,math
import numpy as np
from PIL import Image
import argparse
P=argparse.ArgumentParser();P.add_argument('--out',type=pathlib.Path,required=True);P.add_argument('--qa-root',type=pathlib.Path,required=True);P.add_argument('--source-evidence',type=pathlib.Path,required=True);P.add_argument('--source-archive',type=pathlib.Path,required=True);P.add_argument('--stock',type=pathlib.Path,required=True);a=P.parse_args();D=a.out;D.mkdir(parents=True,exist_ok=True);R=a.qa_root;Q=D.parent;IR=R/'client-render-ir-compiler';E=a.source_evidence;AE=a.source_archive;J=a.stock;sha=lambda b:hashlib.sha256(b).hexdigest();canon=lambda a:json.dumps(a,sort_keys=True,separators=(',',':'),ensure_ascii=False).encode();F=lambda x:struct.unpack('<f',struct.pack('<I',x&0xffffffff))[0];U=lambda x:x&0xffffffff
palpath=R/'client-map-state-proof/stock-map-state-proof.json';pal=json.loads(palpath.read_bytes());packet=pal['packetBytes'];assert len(packet)==192;inv={b:i for i,b in enumerate(packet)};rgb=pal.get('rgb24') or pal.get('rgb') or pal.get('palette');
def digits(v,n=5):
 a=[0]*n
 for i in range(n-1,-1,-1):a[i]=v%192;v//=192
 assert v==0;return a

def fnv(ws):
 h=0x811c9dc5
 for w in ws:h=U((h^w)*0x1000193)
 return h
rows=[json.loads(l)for l in (E/'source-api.jsonl').open()];beg={r['frame']:r for r in rows if r['type']=='SOURCE_FRAME_BEGIN'};end={r['frame']:r for r in rows if r['type']=='SOURCE_FRAME_END'};resources={r['args']['id']:r['args']for r in rows if r['type']=='SOURCE_RESOURCE'};stockframe=next(f for f,b in beg.items()if b['screen']['class'].endswith('InventoryScreen'));s=beg[stockframe];state=end[stockframe]['nativeScreenState'];a=[r['args']for r in rows if r.get('frame')==stockframe and r['type']=='GUI_API'];orig=state['guiOrigin'];panel=next(x['args']for x in a if x['operation']=='BLIT' and x['args']['resource'].endswith('/container/inventory.png'));x1,x2,y1,y2=panel['xxyy'];assert [x1,y1]==orig;wh=[x2-x1,y2-y1];assert wh==[176,166];recipe=next(x['args']for x in a if x['operation']=='SPRITE_RESOURCE_API'and x['args']['resource']=='minecraft:recipe_book/button');slots=[(v['index'],v['x'],v['y'],v['active'],v['item']['count'])for v in state['slots']];assert len(slots)==46 and [v[0]for v in slots]==list(range(len(slots)));sourceAssets={};sourceAssetProof=[]
def source_png(id):
 r=resources[id];b=(E/'raw'/(r['rawSHA256']+'.bin')).read_bytes();assert sha(b)==r['rawSHA256'];img=Image.open(io.BytesIO(b)).convert('RGBA');return img,r['rawSHA256']
def asset(image,hash0,identity,crop):
 assert crop[0]>=0 and crop[1]>=0 and crop[2]<=image.width and crop[3]<=image.height;im=image.crop(crop);key=(hash0,tuple(crop));i=next((k for k,v in sourceAssets.items()if v[0]==key),None)
 if i is None:i=len(sourceAssets);sourceAssets[i]=(key,im);sourceAssetProof.append({'asset':i,'originalResourceIdentity':identity,'originalSourceHash':hash0,'originalExactSourceCrop':crop,'originalCropRGBAHash':sha(im.tobytes()),'size':im.size})
 return i
im,h=source_png(panel['resource']);iid=asset(im,h,panel['resource'],(0,0,176,166));im,h=source_png('minecraft:textures/gui/sprites/recipe_book/button.png');rid=asset(im,h,'minecraft:recipe_book/button',(0,0,im.width,im.height));rx,ry,z,rw,rh=recipe['xyzhw'];assert (rw,rh)==im.size
# Original source direct source hover is one constant ARGB fill. Original API calls for source hovered empty slot, exact no fake highlighted sprite.
hover=next(x['args']for x in a if x['operation']=='GRADIENT_NATIVE'and x['args']['xyxy']==[80,84,96,100]);assert hover['argbA']==hover['argbB'];hover_argb=U(hover['argbA']);assert hover_argb==0x80ffffff
programs=[{'name':'sourceObservedInventory','sourceNativeScreen':state['class'],'sourceLogical':s['logicalGui'],'panelWH':wh,'panelOrigin':orig,'sourceFrame':stockframe,'sourcePointer':s['mouseLogical'],'sourceActualHover':state['nativeHoveredSlot'],'sourceSlotState':slots,'draws':[[0,0,176,166,iid,0],[rx-orig[0],ry-orig[1],rw,rh,rid,0]],'hoverARGB':hover_argb,'hoverRects':[[0,0,16,16,255,255,255,128]],'nativeBackgroundMode':'gradient','rawGradient':[U(-1072689136),U(-804253680)],'unsupported':['source native player entity preview','actual source item models/entity, title/font, tooltip and other slot overlay sprites are not admitted yet'],'sourceScreenshot':str(E/'actual-vanilla-inventory.png')}]
# Independent original AE2 native source capture. Same generic program format, source raw panel/sprite endpoints from actual original submitted rects, no custom menu shader.
ars=[x for x in map(json.loads,(AE/'native-runtime.jsonl').open())if x.get('type')=='frame'];ar=ars[0];ao=ar['guiOrigin'];a0=next(b for b in ar['nativeGuiDraws']['textureMeshReceipt']['batches']if b['page'].get('resource')=='ae2:textures/guis/drive.png');v=a0['vertices'];x1,y1=int(min(t[0]for t in v)),int(min(t[1]for t in v));x2,y2=int(max(t[0]for t in v)),int(max(t[1]for t in v));assert [x1,y1]==ao

def ae_asset(b):
 p=b['page'];raw=(AE/'native-gui-textures'/(p['sha256']+'.rgba')).read_bytes();assert sha(raw)==p['sha256']and len(raw)==p['width']*p['height']*4;im=Image.frombytes('RGBA',(p['width'],p['height']),raw);v=b['vertices'];crop=(round(min(t[7]for t in v)*im.width),round(min(t[8]for t in v)*im.height),round(max(t[7]for t in v)*im.width),round(max(t[8]for t in v)*im.height));return asset(im,p['sha256'],p.get('resource'),crop)
aid=ae_asset(a0);ae_draws=[[0,0,x2-x1,y2-y1,aid]]
# Source texture rects that remain byte-identical across every actual native observed AE2 frame, not arbitrary future mod semantics. Only original opaque/static source API-equivalent nearest rectangles, axis-aligned original vertices, identity pose, no tint.
def key(b):return canon({'page':b['page']['sha256'],'vertices':b['vertices'],'color':b['shaderColor'],'shader':b['shader'],'transform':b['drawTransform'],'depth':b['depthTest'],'blend':b['blend'],'drawState':b['drawState']})
invariant=set(key(b)for b in ar['nativeGuiDraws']['textureMeshReceipt']['batches']);
for arow in ars[1:]:invariant &= set(key(b)for b in arow['nativeGuiDraws']['textureMeshReceipt']['batches'])
for b in ar['nativeGuiDraws']['textureMeshReceipt']['batches']:
 if b['order']==a0['order']or key(b)not in invariant or len(b['vertices'])!=4 or b['mode']!='QUADS'or b['shaderColor']!=[1.,1.,1.,1.]:continue
 if b['page']['minFilter']!=9728 or b['page']['magFilter']!=9728:continue
 v=b['vertices'];xx=[t[0]for t in v];yy=[t[1]for t in v];assert all(t[3:7]==[255,255,255,255]for t in v);a1,b1,a2,b2=min(xx),min(yy),max(xx),max(yy)
 if any(z!=int(z)for z in [a1,b1,a2,b2]):continue
 if len(set(xx))!=2 or len(set(yy))!=2:continue
 # Only source texture orientation U increasing x and V increasing y (arbitrary transformed/flip refused).
 if any((t[0]==a1)!=(t[7]==min(q[7]for q in v))or (t[1]==b1)!=(t[8]==min(q[8]for q in v))for t in v):continue
 ai=ae_asset(b);ae_draws.append([int(a1)-ao[0],int(b1)-ao[1],int(a2-a1),int(b2-b1),ai])
 # Actual invariant 2D original command ordering retained.
assert len(ae_draws)>=1
aslots=[(v['index'],v['x'],v['y'],v['active'],v['count'])for v in ar['slots']];assert [v[0]for v in aslots]==list(range(len(aslots)))
hs=aslots[ar['hoveredSlot']]; hx,hy=ao[0]+hs[1],ao[1]+hs[2]; hoverAE=[]
for b in ar['nativeGuiDraws']['primitives']:
 v=b['vertices']
 if len(v)!=4 or b['mode']!='QUADS' or not all(t[3:7]==v[0][3:7] for t in v):continue
 x,y,X,Y=map(int,[min(t[0]for t in v),min(t[1]for t in v),max(t[0]for t in v),max(t[1]for t in v)])
 if hx-1<=x<X<=hx+17 and hy-1<=y<Y<=hy+17: hoverAE.append([x-hx,y-hy,X-x,Y-y,*v[0][3:7]])
assert len(hoverAE)==5,hoverAE


# Actual source AppEngSlot original item-emptiness rule; original ten source slot icon locations, same one native original icon texture.
# Independent all200 native source frames demonstrate 1982 empty/18 occupied exact branch decisions; original native method bytecode audited separately.
slotDraws=[];iconControls=[0,0]
def source_slot_icon(frame,slot):
 x=frame['guiOrigin'][0]+slot['x'];y=frame['guiOrigin'][1]+slot['y']
 return [b for b in frame['nativeGuiDraws']['textureMeshReceipt']['batches'] if b['page'].get('resource')=='ae2:textures/guis/states.png' and len(b['vertices'])==4 and min(v[0]for v in b['vertices'])==x and min(v[1]for v in b['vertices'])==y and max(v[0]for v in b['vertices'])==x+16 and max(v[1]for v in b['vertices'])==y+16]
for frame in ars:
 for slot in frame['slots'][:10]:
  observed=source_slot_icon(frame,slot);assert len(observed)==int(slot['active'] and slot['count']==0);iconControls[bool(slot['count'])]+=1
assert iconControls==[1982,18]
for slot in ar['slots'][:10]:
 b=source_slot_icon(ar,slot)[0];ai=ae_asset(b);slotDraws.append([slot['x'],slot['y'],16,16,ai,slot['index']+1])
assert len({r[4]for r in slotDraws})==1
occupied=next(f for f in ars if any(s['count']for s in f['slots'][:10]));assert occupied['sample']==56 and occupied['slots'][0]['count']==1 and occupied['hoveredSlot']==0
programs.append({'name':'sourceObservedAe2Drive','sourceNativeScreen':ar['screen'],'sourceLogical':[ar['guiWidth'],ar['guiHeight']],'panelWH':[x2-x1,y2-y1],'panelOrigin':ao,'sourceFrame':ar['sample'],'sourcePointer':ar['nativeGuiDraws']['mouse'],'sourceActualHover':ar['hoveredSlot'],'sourceSlotState':aslots,'draws':[r+[0]for r in ae_draws]+slotDraws,'actualNativeEmptyIconBranchControls':iconControls,'hoverARGB':None,'hoverRects':hoverAE,'nativeBackgroundMode':'gradient','rawGradient':[U(-1072689136),U(-804253680)],'unsupported':['actual source item models, native text/tooltip, non-invariant AE2 controls/semantic animation remain explicit absent'],'sourceInvariantTextureCommands':len(ae_draws),'sourceInvariantAcrossActualFrames':len(ars),'sourceScreenshot':str(AE/'occupied-inventory.png')})
# Exact original source texture atlas from only source raw material crops. Data PNG is raw immutable generic layout descriptors, not source GUI screenshot.
atlas=Image.new('RGBA',(512,512));positions={};xx=yy=rowh=0
for i,(_,src)in sourceAssets.items():
 if xx+src.width>atlas.width:xx=0;yy+=rowh;rowh=0
 assert yy+src.height<=atlas.height;atlas.paste(src,(xx,yy));positions[i]=(xx,yy,src.width,src.height);assert atlas.crop((xx,yy,xx+src.width,yy+src.height)).tobytes()==src.tobytes();xx+=src.width;rowh=max(rowh,src.height)
# Program words 24-bit unsigned RGB, alpha=255. Header[magic,abi,programs,assetCount,dirOffset,assetOffset,genPrefix]. Programs 12-word directory rows; 5-word draw and 4-word slot rows.
generation=sha(canon({'programs':programs,'assets':sourceAssetProof}));gen=int(generation[:6],16);HEADER=8;DIR=8;ASSET=DIR+len(programs)*12;words=[0]*(ASSET+len(positions)*4);words[:8]=[0x43494d,1,len(programs),len(positions),DIR,ASSET,gen,0]
for i,r in positions.items():words[ASSET+i*4:ASSET+i*4+4]=r
for i,p in enumerate(programs):
 w,h=p['panelWH'];assert len(p['sourceSlotState'])<=46;drawOff=len(words)
 for x,y,a,b,material,rawEmptySlot in p['draws']:assert -32768<=x<32768 and -32768<=y<32768;words.extend([x+32768,y+32768,a,b,material,rawEmptySlot])
 slotOff=len(words)
 for id,x,y,act,count in p['sourceSlotState']:words.extend([id,x+32768,y+32768,int(act)])
 hoverOff=len(words)
 for x,y,w0,h0,r,g,b,a in p['hoverRects']:words.extend([x+32768,y+32768,w0,h0,(r<<16)|(g<<8)|b,a])
 words[DIR+i*12:DIR+(i+1)*12]=[w,h,len(p['draws']),drawOff,len(p['sourceSlotState']),slotOff,1,len(p['hoverRects']),hoverOff,p['rawGradient'][0]&0xffffff,p['rawGradient'][1]&0xffffff,((p['rawGradient'][0]>>24)<<8)|(p['rawGradient'][1]>>24)]
 # Guard native raw-state strip with original opaque panel base texture and 15px maximum native blur kernel spread, physical gui scale1. Source texture crop exactly source native asset.
 panel=sourceAssets[p['draws'][0][4]][1];xx=w//2-64;yy=h//2;box=(xx-15,yy-15,xx+128+15,yy+16);assert 0<=box[0]<box[2]<=w and 0<=box[1]<box[3]<=h and panel.crop(box).getchannel('A').getextrema()==(255,255)
 p['opaqueTransportGuardBoxPanelLocal']=box
words[7]=len(words);assert all(0<=w<1<<24 for w in words);im=Image.new('RGBA',(128,math.ceil(len(words)/128)));im.putdata([((x>>16)&255,(x>>8)&255,x&255,255)for x in words]+[(0,0,0,255)]*(im.width*im.height-len(words)));assert all(((p[0]<<16)|(p[1]<<8)|p[2])==w for p,w in zip(im.getdata(),words))
def png(i):
 b=io.BytesIO();i.save(b,format='PNG');return b.getvalue()
# Actual raw source state phases: source observed inventory pointer, held-out empty slot, actual AE2 raw source pointer, held-out empty AE2 slot. No final selected hover index transmitted.
PH=[];pages=[]
for i,p in enumerate(programs):
 for mode in ('actual','heldout'):
  mouse=p['sourcePointer'];target=p['sourceActualHover'];
  if mode=='heldout':
   v=next(v for v in p['sourceSlotState']if v[3]and not v[4]and v[0]!=target);mouse=[p['panelOrigin'][0]+v[1]+8,p['panelOrigin'][1]+v[2]+8];target=v[0]
  phaseSource=p['sourceFrame'];actualMode=mode=='actual'
  counts=[v[4]for v in p['sourceSlotState']];
  if i==1 and mode=='heldout':
   counts=[v['count']for v in occupied['slots']];mouse=occupied['nativeGuiDraws']['mouse'];target=occupied['hoveredSlot'];phaseSource=occupied['sample'];actualMode=True
  assert all(0<=x<192 for x in counts);sw,sh=p['sourceLogical'];seq=len(PH)+1;header=[0x43494d47,1,gen,i,seq,sw,sh,mouse[0],mouse[1],1,len(counts),1];header.append(fnv(header+counts));symbols=[d for v in header for d in digits(v)]+counts;assert len(symbols)<=128;page=bytes(packet[v]for v in symbols+[0]*(16384-len(symbols)));pages.append(page)
  local=[mouse[k]-p['panelOrigin'][k]for k in range(2)];hits=[v[0]for v in p['sourceSlotState']if v[3]and v[1]-1<=local[0]<v[1]+17 and v[2]-1<=local[1]<v[2]+17];assert (hits[0]if hits else -1)==target
  PH.append({'phase':seq-1,'name':p['name']+'_'+mode,'program':i,'actualOriginalSourceFrame':phaseSource,'sourcePointerRaw':mouse,'sourceViewportRaw':[sw,sh],'sourceActualHoverOracle':target,'sourcePointerWasActualNativeSourceCapture':actualMode,'sourceRawSlotCounts':counts,'pageSHA256':sha(page),'headerWords':header,'rawMutableSymbols':len(symbols)})
(D/'raw-gui-pages.bin').write_bytes(b''.join(pages));(D/'source-program-manifest.json').write_text(json.dumps({'scope':'Private source original source raw API/actual native source resource programs. Two generic original panel resource and source layout slot-hit lanes only; original text/3D/item/custom provider UI programs not admitted. No per-menu shader, no source screenshots in payload. Dynamic raw map viewport/pointer/counts only, source hover oracle never emitted. Source screenshot independent comparator.','resourceGenerationSHA256':generation,'resourceGenerationPrefix24':gen,'paletteSHA256':sha(palpath.read_bytes()),'programs':programs,'sourceAssets':sourceAssetProof,'atlasSize':atlas.size,'atlasPositions':positions,'programTextureSize':im.size,'phaseRows':PH,'rawBankSHA256':sha(b''.join(pages))},indent=2));(D/'program-words.json').write_text(json.dumps(words));atlas.save(D/'original-gui-assets.png');im.save(D/'gui-program.png');print('PASS source exact original generic programs',len(programs),'immutable original asset crops',len(sourceAssets),'raw state map phases',len(PH),'source GUI slots',sum(len(p['sourceSlotState'])for p in programs),'no expected hover value transmitted')
