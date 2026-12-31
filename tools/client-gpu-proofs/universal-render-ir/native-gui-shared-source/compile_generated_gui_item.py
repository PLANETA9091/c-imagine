#!/usr/bin/env python3
"""Source original generated-item GUI orthographic specialization; source raw sprites and generic layer operators.
Retain arbitrary 3D geometry in generic scene renderer. Do not admit non-generated/custom GUI model or unresolved provider.
Actual source item vertices/texture/light samples are independent known-source qualification."""
import pathlib,json,zipfile,io,hashlib,subprocess,re
from PIL import Image
import numpy as np
import argparse
P=argparse.ArgumentParser();P.add_argument('--out',type=pathlib.Path,required=True);P.add_argument('--source-archive',type=pathlib.Path,required=True);P.add_argument('--source-mod-jar',type=pathlib.Path,required=True);a=P.parse_args();D=a.out;D.mkdir(parents=True,exist_ok=True);A=a.source_archive;J=a.source_mod_jar;Z=zipfile.ZipFile(J);sha=lambda b:hashlib.sha256(b).hexdigest();item='ae2:item_storage_cell_1k';modelBytes=Z.read('assets/ae2/models/item/item_storage_cell_1k.json');model=json.loads(modelBytes);assert model['parent']=='minecraft:item/generated' and list(sorted(model['textures']))==['layer0','layer1']
layers=[]
for i in range(2):
 key=model['textures']['layer'+str(i)];ns,path=key.split(':');b=Z.read('assets/'+ns+'/textures/'+path+'.png');im=np.array(Image.open(io.BytesIO(b)).convert('RGBA'));assert im.shape==(16,16,4);layers.append((key,b,im))
classes=['appeng.init.client.InitItemColors','appeng.items.storage.BasicStorageCell','appeng.me.cells.BasicCellInventory','appeng.api.storage.cells.CellState'];code={c:subprocess.check_output(['javap','-p','-c','-classpath',str(J),c],text=True)for c in classes[1:]}
assert 'StorageCell.getStatus' in code[classes[1]] and 'CellState.getStateColor' in code[classes[1]]and 'Field appeng/api/storage/cells/CellState.EMPTY' in code[classes[2]]and 'getStoredItemTypes:()J' in code[classes[2]] and 'int 65280' in code[classes[3]]
tints=[np.array([255,255,255],int),np.array([0,255,0],int)] # Original raw component empty status, verified installed Java branch and original enum.
ars=[v for l in (A/'native-runtime.jsonl').open()if(v:=json.loads(l)).get('type')=='frame'];frames=[];qTotal=0;front=0;pixelChecks=0;occupiedPositions=set();lightSamples=set()
for a in ars:
 slots=[s for s in a['slots']if s['count'] and s['item']==item and s['components']=={}]
 # Some actual native frames display item in dragged carried cursor. Only slot-bound source native actual original item is admitted here.
 for b in a['nativeGuiDraws']['itemBufferReceipt']['batches']:
  if b['shader']!='rendertype_entity_translucent_cull' or not b['cull'] or b['cullMode']!=1029 or b['frontFace']!=2305 or not b['depthTest']:continue
  by={}
  for q in b['quads']:
   v=q['vertices'];key=q['page'].get('resource')
   if key not in [w[0]for w in layers]:continue
   x0,y0=min(t[0]for t in v),min(t[1]for t in v);z=list(set(t[2]for t in v));n=v[0][15:18]
   if len(z)==1 and n==[0.,0.,1.]and max(t[0]for t in v)-x0==16 and max(t[1]for t in v)-y0==16:
    by.setdefault((x0,y0),[]).append(q)
  for pos,qs in by.items():
   match=[s for s in slots if pos==(a['guiOrigin'][0]+s['x'],a['guiOrigin'][1]+s['y'])]
   if len(match)!=1:continue
   assert len(qs)==2 and [q['page']['resource']for q in qs]==[w[0]for w in layers]
   # Front facing native orthographic rectangle; negative-Z back culls, generated side faces project zero area.
   controls=[]
   for n,q in enumerate(qs):
    v=q['vertices'];page=q['page'];pixels=(A/'native-item-sprites'/(page['sha256']+'.rgba')).read_bytes();assert sha(pixels)==page['sha256'] and page['width']==page['height']==16
    img=np.frombuffer(pixels,np.uint8).reshape((16,16,4));assert np.array_equal(img,layers[n][2])
    for t in v:
     assert t[3:7]==[*tints[n],255] and t[9:11]==[240,240] and t[15:18]==[0.,0.,1.]
     # exact source native front UV corner relative model generated texture inset .5/512
     assert abs(t[7]-(0.0009765625 if t[0]==pos[0]else .9990234375))<1e-8 and abs(t[8]-(0.0009765625 if t[1]==pos[1]else .9990234375))<1e-8
     lightSamples.add(tuple(t[11:15]))
    controls.append({'originalLayer':n,'originalSourceSpriteNativeSHA256':page['sha256'],'sourceRGBA32TextureExactPixels':256,'originalTintBranchRawEmptyComponents':True});pixelChecks+=256;front+=1
   occupiedPositions.add(match[0]['index']);frames.append({'actualOriginalSourceFrame':a['sample'],'rawSlotIndex':match[0]['index'],'rawItemIdentity':match[0]['item'],'rawCount':match[0]['count'],'rawComponents':match[0]['components'],'originalNativeVisibleLayerControls':controls,'sourceLightDirections':b['lightDirections']});qTotal+=len(b['quads'])
assert len(frames)>10 and len(occupiedPositions)>=2 and len(lightSamples)==1
# Exact actual original source native GUI uploaded lightmap sample at raw UV2=(240,240); this is calibration
# input, not a server-rendered final pixel. Same-frame raw LightTexture environment was not captured in old AE2 source archive.
ls=next(iter(lightSamples))
receipt={'scope':'Actual source original source generated-item two-layer GUI specialization. Original source backend native item renderer model remains authoritative, source original texture layers exact; raw item registry ID + raw empty item components + native slot count select generic model and original tint rule. Native front face axis aligned GUI, side faces zero-area/back culled. Actual raw source native fullbright input texel observed, source raw full LightTexture recipe not captured in archive; no claim complete client source light evaluation. Arbitrary 3D/enchanted/dynamic item models unadmitted. No final source framebuffer or icon crop copied.','originalModelHash':sha(modelBytes),'originalParent':model['parent'],'sourceLayerResourceHashes':[{'originalResourceIdentity':k,'sourcePngSHA256':sha(b),'sourceRGBAHash':sha(im.tobytes())}for k,b,im in layers],'sourceOriginalTintProviderClasses':{c:sha(Z.read(c.replace('.','/')+'.class'))for c in classes},'sourceOriginalTintRule':'layer0=white; layer1 original StorageCell status first branch stored types0=>EMPTY=>65280 green. Only actual original empty raw components admitted.','nativeOriginalSourceFullbrightSampleRawRGBA':list(ls),'nativeSourceFramesSlotBound':len(frames),'nativeSourceSlotIDs':sorted(occupiedPositions),'nativeSourceExactVisibleFrontLayerQuads':front,'nativeSourceExactOriginalTexturePixels':pixelChecks,'nativeOriginalFullGeometryBatchQuadsObserved':qTotal,'actualOriginalSourceFrames':frames}
(D/'actual-original-generated-gui-item-proof.json').write_text(json.dumps(receipt,indent=2));print('PASS original native GUI generated layers slots',sorted(occupiedPositions),'actual visible layer quads',front,'exact raw original sprite pixels',pixelChecks,'original source item frame occurrences',len(frames),'actual source raw light texel',ls)
