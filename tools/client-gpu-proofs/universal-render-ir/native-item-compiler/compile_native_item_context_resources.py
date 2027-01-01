#!/usr/bin/env python3
"""Lower actual original item context quads to native stock item resource models.
No per-item geometry or substitute icons. Separate candidate; source observations
are not claims of target stock rebake, lighting, animation, or visual parity.
"""
import argparse,collections,hashlib,io,json,math,pathlib,struct,zipfile
import numpy as np
from PIL import Image

P=argparse.ArgumentParser();P.add_argument('source',type=pathlib.Path);P.add_argument('basePack',type=pathlib.Path);P.add_argument('baseSHA1');P.add_argument('out',type=pathlib.Path);P.add_argument('--original-particle-census',type=pathlib.Path,required=True);P.add_argument('--original-render-frames',type=pathlib.Path,required=True);A=P.parse_args();A.out.mkdir(parents=True,exist_ok=False)
sha=lambda b:hashlib.sha256(b).hexdigest();J=lambda x:json.dumps(x,sort_keys=True,separators=(',',':')).encode();assert hashlib.sha1(A.basePack.read_bytes()).hexdigest()==A.baseSHA1
F=lambda u:struct.unpack('<f',struct.pack('<I',u))[0]
M=lambda v:np.array(list(map(F,v['poseF32Bits']))).reshape(4,4).T
base=zipfile.ZipFile(A.basePack);files={n:base.read(n) for n in base.namelist()};original_files=dict(files);ctx=collections.defaultdict(list)
for l in (A.source/'item-context.jsonl').open():
 r=json.loads(l);ctx[r['sourceContextLifetimeLocal']].append(r)
assert len(ctx)==40
# Earlier actual original native default stack source particle instrument. It captures
# the original getParticleIcon(ModelData.EMPTY) with actual source level, not a
# guessed quad texture. The independent census verified each original atlas sheet.
particleRows={r['item']:r for l in (A.original_particle_census/'items.jsonl').open()if(r:=json.loads(l)).get('type')=='item'}
verifiedParticles=json.loads((A.original_particle_census/'verified-item-particle-coverage.json').read_text());needVerified=verifiedParticles['sourceAtlasVerification'].get('originalAtlasPngExact',0)==2059 and not verifiedParticles['sourceAtlasGaps'];assert needVerified
originalFrames={r['sourceItemId']:r for r in json.loads(A.original_render_frames.read_text())}
assert len(originalFrames)==20
from native_stock_rectangular_face import rectangular_stock_face,native_uniform_item_vertex_fields,need
def pose(r):
 b=M(r['actualPoseBeforeSourceHook']);a=M(r['actualPoseAfterSourceHook']);m=np.linalg.solve(b,a);s=np.linalg.norm(m[:3,:3],axis=0);need(min(s)>0,'singular transform');R=m[:3,:3]/s;need(np.max(abs(R@R.T-np.eye(3)))<1e-5 and np.linalg.det(R)>0,'non TRS')
 y=math.asin(float(np.clip(R[0,2],-1,1)))
 if abs(math.cos(y))<1e-5:x=math.atan2(R[2,1],R[1,1]);z=0.
 else:x=math.atan2(-R[1,2],R[2,2]);z=math.atan2(-R[0,1],R[0,0])
 cx,sx,cy,sy,cz,sz=math.cos(x),math.sin(x),math.cos(y),math.sin(y),math.cos(z),math.sin(z)
 d=np.array([[1,0,0],[0,cx,-sx],[0,sx,cx]])@np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]])@np.array([[cz,-sz,0],[sz,cz,0],[0,0,1]])@np.diag(s)
 err=float(np.max(abs(d-m[:3,:3])));need(err<2e-6,'TRS recomposition mismatch')
 return {'rotation':list(map(math.degrees,(x,y,z))),'translation':list(m[:3,3]*16),'scale':list(s)},err


receipt=[];models=collections.defaultdict(dict);assets={}
for rows in ctx.values():
 first=rows[0];item=first['sourceItemId'];display=first['sourceDisplayContext'];index=first['privateOriginalSampleIndex'];status={'item':item,'displayContext':display,'index':index,'sourceContextLifetimeLocal':first['sourceContextLifetimeLocal'],'sourceObserveOnly':True}
 quads=[r for r in rows if r['kind']=='actualOriginalItemSuccessfulQuadInput'];status['actualQuads']=len(quads)
 try:
  need(first['sourceFixtureExactNativeDefaultStack'],'no exact default stack');need(rows[-1]['kind']=='actualOriginalItemRendererReturn','incomplete renderer')
  need(quads,'custom renderer requires terminal submission capture');need(not any(r['kind']=='actualOriginalCustomRendererReturn' for r in rows),'custom renderer needs terminal capture')
  p,err=pose(next(r for r in rows if r['kind']=='actualOriginalCameraTransformReturn'));layers={r['actualNativeSourceSinkID']:r['actualNativeLayerDescription']for r in rows if r['kind']=='actualOriginalItemLayerConsumerReturn'}
  elements=[];textures={};tints=[];meta=[];local_assets={};partial_alpha=False;historicalControls=collections.Counter();usesNativeUniformFields=False;frame=originalFrames[item]
  for q in quads:
   layer=layers[q['actualSourceNativeSinkID']];need(any(layer.startswith('RenderType['+n+':')for n in ('entity_cutout','entity_translucent_cull','neoforge_item_entity_cutout')),'unknown native render layer');mat=q['sourceActualMaterialAuthority'];h=mat['sourceNativeImageRGBAHash'];wh=mat['sourceOriginalSheetSize'];need(wh==mat['sourceFrameSize'] and not mat['sourceOriginalSpriteTickerAuthority'],'animated texture missing source clock')
   b=(A.source/'item-context'/mat['sourceRawMaterialFile']).read_bytes();need(sha(b)==h and len(b)==4*wh[0]*wh[1],'raw sprite receipt mismatch');a=b[3::4];partial_alpha|=any(x not in (0,255)for x in a);need(not any(x not in (0,255)for x in a),'true translucent alpha needs separate layer semantics')
   d,l,u,(uv,rot)=rectangular_stock_face(q['sourceRawBakedQuadVertices'],q['sourceQuadDirection'],q['actualOriginalAtlasBoundsF32Bits']);rgba,emission=native_uniform_item_vertex_fields(q['sourceRawBakedQuadVertices'],d);need(q['sourceBakedShade'],'non-native original shade mode');usesNativeUniformFields|=rgba!=(255,255,255,255) or emission!=0;color=[F(x)for x in q['actualNativeBulkTintF32Bits']];need(color[3]==1 and all(0<=x<=1 for x in color),'non-opaque tint');rgb=tuple(round(x*255) for x in color[:3]);need(max(abs(x-i/255)for x,i in zip(color[:3],rgb))<1e-7,'non-byte RGB tint');need(all((a*b)%255==0 for a,b in zip(rgb,rgba[:3])),'nonexact baked RGB × original tint product');rgb=tuple(a*b//255 for a,b in zip(rgb,rgba[:3]));oldLight=frame['actualClientPackedLight'];historicalControls[(rgb+(255,),(max(oldLight&0xffff,emission*16),max(oldLight>>16,emission*16)))]+=4
   forceTranslucent=layer.startswith('RenderType[entity_translucent_cull:');key='s'+h[:24]+('t' if forceTranslucent else 'c');alias='cim-context:item/source/'+h;textures[key]={'sprite':alias,'force_translucent':True} if forceTranslucent else alias;tex='assets/cim-context/textures/item/source/'+h+'.png';im=Image.frombytes('RGBA',tuple(wh),b);buf=io.BytesIO();im.save(buf,format='PNG');local_assets[tex]=buf.getvalue()
   f={'texture':'#'+key,'uv':uv,'rotation':rot};
   if rgb!=(255,255,255):
    if rgb not in tints:tints.append(rgb)
    f['tintindex']=tints.index(rgb)
   elements.append({'from':list(l*16),'to':list(u*16),'shade':bool(q['sourceBakedShade']),'faces':{d:f},**({'light_emission':emission} if emission else {})});meta.append({'sourceQuadID':q['actualNativeQuadID'],'sourceDirection':d,'sourceOriginalRawAtlasUV':q['actualOriginalAtlasBoundsF32Bits'],'sourceMaterialSHA256':h,'sourceLayer':layer,'targetNativeMaterialForceTranslucent':forceTranslucent,'rawPackedLight':q['actualNativePackedLight'],'rawPackedOverlay':q['actualNativePackedOverlay'],'uniformBakedRGBA':rgba,'nativeLightEmission':emission})
  # Particle is a separately captured original provider, never first-face fallback.
  particle=particleRows.get(item);need(particle and particle.get('status')=='captured' and not particle.get('contextProbeGap') and not particle.get('observedDifferentSpriteContext') and not particle.get('possibleContextSensitive'),'original source particle provider unresolved')
  ph=particle['sourceImageSha256'];pb=(A.original_particle_census/'sprites'/(ph+'.png')).read_bytes();need(sha(pb)==ph and particle['sheet']==particle['frame'] and not particle.get('animation'),'source particle animation or bytes unqualified')
  textures['particle']='cim-context:item/particle/'+ph;local_assets['assets/cim-context/textures/item/particle/'+ph+'.png']=pb
  if usesNativeUniformFields:
   old=collections.Counter();field={'GUI':'actualNativeGuiModelOracle','FIRST_PERSON_RIGHT_HAND':'actualNativeStaticHandModelOracle'}[display]
   for layer in frame[field]:
    b=(A.original_render_frames.parent/layer['meshFile']).read_bytes();need(sha(b)==layer['sha256'] and layer['stride']==36,'independent original terminal source mesh bytes changed');old.update((tuple(b[i+12:i+16]),struct.unpack_from('<HH',b,i+28))for i in range(0,len(b),36))
   need(old==historicalControls,'original terminal static color/light receipts differ from lowering')
  need(frame['nativeModelClass']==first['sourceIncomingModelClass'],'historical original block-light mode model identity mismatch')
  native_display={'GUI':'gui','FIRST_PERSON_RIGHT_HAND':'firstperson_righthand'}[display];stem=f'item/context/{item.replace(":","/")}/{native_display}';model={'textures':textures,'elements':elements,'display':{native_display:p},'gui_light':'side' if frame['nativeModelUsesBlockLight']else 'front'}
  # Candidate only: source default gui_light is independent original model receipt; target UV shrink and current lighting must be qualified.
  modelpath='assets/cim-context/models/'+stem+'.json';local_assets[modelpath]=J(model);assets.update(local_assets)
  models[item][display]={'type':'minecraft:model','model':'cim-context:'+stem,**({'tints':[{'type':'minecraft:constant','value':(r<<16)|(g<<8)|b}for r,g,b in tints]} if tints else {})};status.update({'candidate':True,'nativeStockModel':modelpath,'sourceRelativePose':p,'matrixMaxResidual':err,'sourceQuadRecords':meta,'sourceOriginalParticleSprite':particle['sprite'],'sourceOriginalParticlePNGHash':ph,'sourceHistoricalDefaultModelGuiLight':model['gui_light'],'sourceIndependentTerminalUniformColorLightQualified':usesNativeUniformFields,'actualTargetRebake':False,'targetUvShrinkAndLightingAuthority':False})
 except (ValueError,KeyError,StopIteration,AssertionError) as e:status.update({'candidate':False,'reason':str(e)})
 receipt.append(status)
for item,contexts in models.items():
 path='assets/c-imagine/items/'+item.replace(':','/')+'.json';old=json.loads(files[path]) if path in files else {'model':{'type':'minecraft:empty'}};fallback=old['model'];old['model']={'type':'minecraft:select','property':'minecraft:display_context','cases':[{'when':{'GUI':'gui','FIRST_PERSON_RIGHT_HAND':'firstperson_righthand'}[k],'model':v} for k,v in sorted(contexts.items())],'fallback':fallback};assets[path]=J(old)
files.update(assets);out=A.out/'CIM-NATIVE-CONTEXT-STOCK-QA.zip'
with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED)as z:
 for n,b in files.items():z.writestr(n,b)
report={'schema':'cim.native-context-stock-resource-candidate.v1','originalParticleCensusSHA256':sha((A.original_particle_census/'items.jsonl').read_bytes()),'sourceCaptureSHA256':sha((A.source/'item-context.jsonl').read_bytes()),'basePackSHA1':A.baseSHA1,'candidatePackSHA1':hashlib.sha1(out.read_bytes()).hexdigest(),'sourceContexts':len(receipt),'resourceCandidates':sum(r['candidate']for r in receipt),'itemsWithAnyCandidate':len(models),'explicitRefusals':sum(not r['candidate']for r in receipt),'previousPackNativeShadersAllUnchanged':all(files[k]==b for k,b in original_files.items() if '/shaders/' in k),'actualNativeTargetLaunched':False,'actualTargetPresentationAuthority':False,'sourceContextsDetailed':receipt}
(A.out/'source-context-resource-admission.json').write_bytes(J(report));print({k:v for k,v in report.items()if k!='sourceContextsDetailed'});print(collections.Counter(r.get('reason')for r in receipt if not r['candidate']))
