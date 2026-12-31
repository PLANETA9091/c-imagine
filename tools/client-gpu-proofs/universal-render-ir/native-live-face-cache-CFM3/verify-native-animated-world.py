#!/usr/bin/env python3
"""Independent authentic original world animation source fixture audit.
No target draw claim. Actual same-native-frame source world screenshots,
complete neutral geometry/resource and live raw context vs independent atlas.
"""
import argparse,json,hashlib,struct,collections
from pathlib import Path
from PIL import Image
import numpy as np
Q=struct.Struct('>I4Bi36I');FACES=('down','up','north','south','west','east');BUCKETS=('unculled',*FACES);LAYERS=('solid','cutout_mipped','cutout','translucent')
sha=lambda b:hashlib.sha256(b).hexdigest()
L=lambda p:json.loads(p.read_text())
def need(ok,m):
 if not ok:raise ValueError(m)
def main():
 p=argparse.ArgumentParser(description=__doc__)
 for k in ('run','plan','baseRaw','baseBank','atlas','out'):p.add_argument(k,type=Path)
 a=p.parse_args();comp=L(a.run/'complete.json');plan=L(a.plan);ph=sha(a.plan.read_bytes());need(comp['actualNativeSource']and comp['sameFrameOriginalScreenshotsAndAtlasReadback']and comp['sourceRegistryVerified']and not comp['ownerWorldModified']and comp['privateSourceWorldModified']and comp['sourcePlanSha256']==ph,'actual original source completion authority absent');need(L(a.run/'registry-verified.json')['registrySha256']==plan['sourceRegistrySHA256'],'source registry mismatch')
 sprites={x['name']:x['nativeSpriteId']for x in L(a.baseBank/'sprites.json')};raw=(a.baseRaw/'quad-raw.bin').read_bytes();need(sha(raw)==plan['sourceNativeQuadBankSHA256'],'original geometry mismatch')
 g=[L(a.run/(name+'-native-context.json'))for name in ('initial','final')];quadCount=visibleCount=rawCellCount=meshVertices=0
 rawFacts=[];geometry=[];rawMeshPayloads=[];sourcePaddingDifferences=0
 for x in g:
  need(x['sourceRegistrySha256']==plan['sourceRegistrySHA256']and x['sourcePlanSha256']==ph and x['sourceRawContextSha256']==comp['sourceRawContextSha256'],'actual source context receipt mismatch');need(len(x['samples'])==len(plan['chosen']),'source candidate count')
  f=[];mesh=[];meshPayload=[]
  for s,c in zip(x['samples'],plan['chosen']):
   need(s['sourceState']==c['sourceState']and s['sourceNativeId']==c['sourceNativeId'],'source actual state mismatch');need(len(s['sourceOpticalContext'])==125 and len({tuple(r['offset']) for r in s['sourceOpticalContext']})==125,'source exact optical closure missing');rawCellCount+=125;f.append((s['sourcePosition'],s['sourceState'],s['sourceOpticalContext'],s['sourceDimensionShade']))
   got=[];vis=[];meshRows=[]
   for l in s['sourceLayers']:
    need(l['sourceNativeModel']==c['sourceNativeModelClass'] and l['sourceOffset']==[0,0,0],'source runtime model binding mismatch')
    ly=LAYERS.index(l['layer'].split('[',1)[1].split(':',1)[0])
    def key(q):return (sprites[q['sprite']],BUCKETS.index(q['bucket']),FACES.index(q['face']),ly,int(q['shade']),q['tintIndex'],*map(lambda n:n&0xffffffff,q['atlasBoundsBits']),*map(lambda n:n&0xffffffff,q['rawPackedVertices']))
    got.extend(key(q)for q in l['sourceNeutralBucketQuads']);vis.extend(key(q)for q in l['sourceBakedQuads']);q=l['meshFile'];b=(a.run/q).read_bytes();need(sha(b)==l['meshSha256'] and len(b)==32*l['vertexCount']==4*32*len(l['sourceBakedQuads']),'actual source native mesh receipt');meshRows.append(sha(b''.join(b[j:j+31]for j in range(0,len(b),32))));meshPayload.append(b);meshVertices+=l['vertexCount']
   expected=[Q.unpack_from(raw,i*Q.size)for i in c['neutralQuadIds']];expected.sort(key=lambda t:(t[3],t[1]or 7));need(got==expected,'actual source neutral indexed original q mismatch');need([q for q in expected if q in vis]==vis,'actual visible native q ordered source subset mismatch');quadCount+=len(got);visibleCount+=len(vis);mesh.append((got,vis,meshRows))
  rawFacts.append(f);geometry.append(mesh);rawMeshPayloads.append(meshPayload)
 need(rawFacts[0]==rawFacts[1] and geometry[0]==geometry[1],'actual source raw context or defined source native vertex fields changed over animation');sourcePaddingDifferences=sum(a!=b for x,y in zip(*rawMeshPayloads)for a,b in zip(x[31::32],y[31::32]))
 atlas={r['id']:r for l in (a.atlas/'atlas.jsonl').open()if(r:=json.loads(l)).get('type')=='sprite'and r['atlas']=='minecraft:textures/atlas/blocks.png'};facts={v['sourceSprite']:v for c in plan['chosen']for v in c['sourceAnimatedSpriteFacts']};sheets={};prior={};bad=[];clockMismatch=[];frames=collections.defaultdict(set);phases=collections.defaultdict(set);frameDigests=collections.defaultdict(set);camera=[];shotHashes=[];pixelTotal=pixelExact=0;rows=0;worldTicks=[]
 for name,v in facts.items():
  r=atlas[name];need(r['sheetSha256']==v['sourceOriginalSheetSha256'],'source material sheet identity');p0=a.atlas/'sprites'/(r['sheetSha256']+'.png');sheets[name]=np.asarray(Image.open(p0).convert('RGBA'));need(sheets[name].shape==(r['sheetHeight'],r['sheetWidth'],4),'source sheet dimensions')
 for file in sorted(a.run.glob('frame-*.json')):
  s=L(file);need(s['sameRenderFrameTickerUnchanged'] and s['sourcePlanSha256']==ph and s['sourceRawContextSha256']==comp['sourceRawContextSha256'],'actual synchronized source frame receipt');time=s['sourceWorldGameTime'];worldTicks.append(time);camera.append((s['sourceCameraEye'],s['sourceCameraYaw'],s['sourceCameraPitch'],s['sourceFovOption']));shot=(a.run/s['sourceScreenshotFile']).read_bytes();lm=(a.run/s['sourceLightmapFile']).read_bytes();need(sha(shot)==s['sourceScreenshotSha256']and sha(lm)==s['sourceLightmapSha256'],'actual original source screenshot/lightmap receipt');need(Image.open(a.run/s['sourceScreenshotFile']).size==(720,405)and Image.open(a.run/s['sourceLightmapFile']).size==(16,16),'source original screenshot dimensions');recipe=s['sourceLightmapRecipeInput'];need(recipe['sourceNativeUpdateRecipeReadOnly'] and recipe['sourcePaletteSha256']==s['sourceLightmapSha256'] and recipe['sourcePaletteFile']==s['sourceLightmapFile'] and recipe['sourceNativeUpdatePaletteRGBAHash']==recipe['sourceNativeFramePaletteRGBAHash']==sha(np.asarray(Image.open(a.run/s['sourceLightmapFile']).convert('RGBA')).tobytes()),'same original native LightTexture method return palette differs from rendered source frame');shotHashes.append(s['sourceScreenshotSha256']);need({r['sourceSprite']for r in s['actualSourceRows']}==set(facts),'actual source ticker selected sprite coverage');
  for r in s['actualSourceRows']:
   n=r['sourceSprite'];o=facts[n];a0=sheets[n];need(all(r[k]==o[k]for k in ('sourceSprite','sourceAtlas','sourceNativeSequence','sourceInterpolate','sourceFrameRowSize','sourceFrameSize','sourceOriginalSheetSha256')),'actual source ticker plan differs')
   pos=r['sourceFramePosition'];sub=r['sourceSubFrame'];seq=r['sourceNativeSequence'];dur=seq[pos]['time'];fr=seq[pos]['index'];nxt=seq[(pos+1)%len(seq)]['index'];fw,fh=r['sourceFrameSize'];cols=a0.shape[1]//fw;need(0<=sub<dur and fr==r['sourceActualNativeFrameIndex'],'source actual ticker index/duration')
   def src(i):return a0[(i//cols)*fh:(i//cols+1)*fh,(i%cols)*fw:(i%cols+1)*fw]
   current=src(fr);expect=current
   if r['sourceInterpolate']and sub and fr!=nxt:
    q=1.-float(sub)/float(dur);expect=current.copy();expect[:,:,:3]=(q*current[:,:,:3].astype('f8')+(1.-q)*src(nxt)[:,:,:3].astype('f8')).astype('u1')
   actual=(a.run/'pixels'/(r['actualSourceGpuAtlasFrameSha256']+'.rgba')).read_bytes();need(sha(actual)==r['actualSourceGpuAtlasFrameSha256'] and len(actual)==fw*fh*4==r['actualSourceGpuAtlasFrameBytes'],'actual native atlas frame hash');actual=np.frombuffer(actual,dtype='u1').reshape(fh,fw,4);ok=np.all(actual==expect,axis=2);pixelTotal+=fw*fh;pixelExact+=int(ok.sum());rows+=1
   if not ok.all():bad.append({'sourceSprite':n,'sourceWorldTick':time,'sourceFramePosition':pos,'sourceSubFrame':sub,'pixelMismatches':int((~ok).sum()),'maxChannelError':int(np.max(np.abs(actual.astype('i2')-expect.astype('i2'))))})
   ph0=sum(q['time']for q in seq[:pos])+sub;cyc=sum(q['time']for q in seq);prev=prior.get(n);frames[n].add(fr);phases[n].add(ph0);frameDigests[n].add(r['actualSourceGpuAtlasFrameSha256']);
   if prev is not None and (ph0-prev[1])%cyc!=(time-prev[0])%cyc:clockMismatch.append({'sprite':n,'worldTick':time,'worldDelta':time-prev[0],'phaseDelta':(ph0-prev[1])%cyc})
   prior[n]=(time,ph0)
 need(len(worldTicks)==comp['captures'] and worldTicks==sorted(set(worldTicks)) and len(camera)>0 and all(c==camera[0]for c in camera),'source camera/tick capture changed');need(all(sorted(v)==comp['sourceNativeFramesObserved'][n]for n,v in frames.items())and all(sorted(v)==comp['sourceNativeTickPhasesObserved'][n]for n,v in phases.items()),'actual source capture phase receipt differs')
 m={'scope':'Actual original native world source screenshot+atlas ticker synchronized source-frame receipt, independently original native static geometry/atlas bytes, no selected world output or target rendering claim. Source runtime uses private world only.','sourceRegistrySHA256':plan['sourceRegistrySHA256'],'sourcePlanSHA256':ph,'sourceOriginalNeutralQuadsExact':quadCount,'sourceOriginalVisibleNativeQuadsExact':visibleCount,'sourceActualNativeMeshVertices':meshVertices,'sourceRawOpticalCells':rawCellCount,'sourceFirstFinalRawContextAndDefinedNativeVertexFieldsExact':True,'sourceOriginalNativeVertexStride':32,'sourceOriginalNativeVertexPaddingByte':31,'sourceOriginalUndefinedPaddingChanges':sourcePaddingDifferences,'sourceSameFrameNativeLightUpdatePaletteWitnesses':len(worldTicks),'sourceFrames':len(worldTicks),'sourceDistinctNativeScreenshots':len(set(shotHashes)),'sourceView':camera[0],'sourceTickerAtlasReadbacks':rows,'sourceAtlasGpuPixelsExact':pixelExact,'sourceAtlasGpuPixels':pixelTotal,'sourceGpuAtlasRefusals':bad,'sourceClockTransitionControls':rows-len(facts),'sourceClockMismatches':clockMismatch,'sourceNativeFramesObserved':{k:sorted(v)for k,v in frames.items()},'sourceNativeTickPhasesObserved':{k:sorted(v)for k,v in phases.items()},'sourceDistinctActualAtlasFrames':{k:len(v)for k,v in frameDigests.items()},'sourceCoverageComplete':comp['sourceCoverageComplete']};a.out.write_text(json.dumps(m,indent=2)+'\n');print(json.dumps(m,indent=2));need(not bad,'native original source actual ticker atlas pixels diverge')
if __name__=='__main__':main()
