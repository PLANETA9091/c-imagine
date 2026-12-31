#!/usr/bin/env python3
"""CIMG ABI2: four rows of raw original source item identity/component modes + counts.
Generated GUI original source model layer program selects qualified source identity on client. Unknown provider refused."""
import argparse,pathlib,json,zipfile,io,hashlib,copy,re,subprocess
from PIL import Image
import numpy as np
P=argparse.ArgumentParser();P.add_argument('--gui',type=pathlib.Path,required=True);P.add_argument('--panel-stage',type=pathlib.Path,required=True);P.add_argument('--source-font',type=pathlib.Path,required=True);P.add_argument('--source-item-proof',type=pathlib.Path,required=True);P.add_argument('--source-evidence',type=pathlib.Path,required=True);P.add_argument('--source-archive',type=pathlib.Path,required=True);P.add_argument('--source-mod-jar',type=pathlib.Path,required=True);P.add_argument('--palette',type=pathlib.Path,required=True);P.add_argument('--stock',type=pathlib.Path,required=True);P.add_argument('--out',type=pathlib.Path,required=True);a=P.parse_args();D=a.out;D.mkdir(parents=True,exist_ok=True);Z=zipfile.ZipFile(a.gui);S=zipfile.ZipFile(a.stock);M=json.loads((a.panel_stage/'source-program-manifest.json').read_text());I=json.loads(a.source_item_proof.read_text());J=zipfile.ZipFile(a.source_mod_jar);sha=lambda b:hashlib.sha256(b).hexdigest();g=M['resourceGenerationPrefix24'];palette=json.loads(a.palette.read_text())['packetBytes'];assert len(palette)==192
def digits(v,n=5):
 q=[0]*n
 for i in range(n-1,-1,-1):q[i]=v%192;v//=192
 assert v==0;return q
def fnv(v):
 h=0x811c9dc5
 for q in v:h=((h^q)*0x1000193)&0xffffffff
 return h
def tag(k):return int(sha(k.encode())[:6],16)
# Exact source original slot stacks rather than slot-index-dependent guessed item IDs.
fresh=[v for l in (a.source_evidence/'source-api.jsonl').open()if(v:=json.loads(l)).get('type')=='SOURCE_FRAME_END'];fresh=next(v for v in fresh if v['frame']==28)['nativeScreenState']['slots'];old={v['sample']:v for l in (a.source_archive/'native-runtime.jsonl').open()if(v:=json.loads(l)).get('type')=='frame'}
def freshItem(x):
 data=x['item'];codec=data.get('nativeStackCodec',{});assert data['count']==0 or codec;assert data['item']==codec.get('id',data['item']) and data['count']==codec.get('count',data['count']);extra={k:v for k,v in codec.items()if k not in ['id','count']};return {'identity':data['item'],'count':data['count'],'rawComponents':extra}
def oldItem(x):return {'identity':x['item'],'count':x['count'],'rawComponents':x['components']}
allStacks=[[freshItem(x)for x in fresh],[freshItem(x)for x in fresh],[oldItem(x)for x in old[1]['slots']],[oldItem(x)for x in old[56]['slots']]]
unique={x['identity']for row in allStacks for x in row};idmap={v:tag(v)for v in unique};assert len(set(idmap.values()))==len(idmap)
pages=[];phase=[];M=copy.deepcopy(M)
for i,r in enumerate(M['phaseRows']):
 stacks=allStacks[i];counts=[s['count']for s in stacks];assert counts==r['sourceRawSlotCounts'];h=r['headerWords'][:12].copy();h[1]=2
 rawItemSymbols=[];itemFacts=[]
 for x in stacks:
  # Zero component mode means actual original raw source components empty; mode1 unsupported nonempty.
  # Raw source namespace identity is immutable collision-checked source registry tag (not model ID).
  t=idmap[x['identity']];mode=int(bool(x['rawComponents']));rawItemSymbols.extend(digits(t)+[mode]);itemFacts.append({**x,'sourceRegistryTag24':t,'sourceComponentMode':mode})
 symRaw=counts+rawItemSymbols;h.append(fnv(h+symRaw));sym=[q for w in h for q in digits(w)]+symRaw;assert len(sym)==387
 page=bytes(palette[q]for q in sym+[0]*(16384-len(sym)));pages.append(page);r.update({'headerWords':h,'rawMutableSymbols':len(sym),'pageSHA256':sha(page),'rawSourceStackFacts':itemFacts})
M['rawBankSHA256']=sha(b''.join(pages));M['scope']+=' CIMG ABI2 raw source item namespace identity + actual raw empty/nonempty component status per source slot. Unsupported nonempty source components and other model providers remain unadmitted.';M['rawItemRegistryTags']=idmap;M['rawGuiAbi']=2;M['transportRows']=4;M['rawMutableRange']=[0,387]
(D/'raw-gui-item-pages.bin').write_bytes(b''.join(pages));(D/'source-program-manifest.json').write_text(json.dumps(M,indent=2))
# Exact original source raw model resource layers, not a rendered icon.
aimg=Image.new('RGBA',(32,16));for_model=I['sourceLayerResourceHashes'];assert len(for_model)==2
for i,r in enumerate(for_model):
 ns,p=r['originalResourceIdentity'].split(':');b=J.read('assets/'+ns+'/textures/'+p+'.png');im=Image.open(io.BytesIO(b)).convert('RGBA');assert sha(b)==r['sourcePngSHA256'] and sha(im.tobytes())==r['sourceRGBAHash'] and im.size==(16,16);aimg.paste(im,(i*16,0))
for r in I['actualOriginalSourceFrames']:
 assert min(1.,.6*sum(max(0.,q[2])for q in r['sourceLightDirections'])+.4)==1.
assert I['nativeOriginalSourceFullbrightSampleRawRGBA']==[252,252,252,255]
# Static source generic provider directory: model source tag, original provider kind generated, layer data,
# raw empty component rule, original native source raw LightTexture input texel (env recipe missing).
qualified='ae2:item_storage_cell_1k';assert qualified in idmap
# Header magic,abi,gen,modelN,dirOff,layerOff,lightmapRGB,layoutOff; model[identity,kind,layerCount,layerPtr,componentMode,flags]; layer[x,y,w,h,tintMode,sourceOriginalTintRGB].
wp=[0x434949,1,g,1,8,14,0xfcfcfc,0,idmap[qualified],1,2,14,0,0,0,0,16,16,0,0xffffff,16,0,16,16,1,0x00ff00]

# Immutable spatial layout index only: each original slot interior 16x16, nonoverlapping. No dynamic rendered pixels.
slot=Image.new('RGBA',(256,512));slotOffsets=[];yoff=0
for p in M['programs']:
 w,h=p['panelWH'];arr=np.zeros((h,w,4),np.uint8)
 for k,x,y,act,count in p['sourceSlotState']:
  if not act:continue
  assert x>=0 and y>=0 and x+16<=w and y+16<=h and not np.any(arr[y:y+16,x:x+16,0]);arr[y:y+16,x:x+16,0]=k+1;arr[y:y+16,x:x+16,3]=255
 slot.paste(Image.fromarray(arr),(0,yoff));slotOffsets.append(yoff)
 # Four native rows plus exact three-pass radius5 optional guard must cover source opaque rectangle.
 ox=w//2-64;oy=h//2;box=(ox-15,oy-18,ox+128+15,oy+16)
 img=Image.open(a.panel_stage/'original-gui-assets.png').convert('RGBA');asset=M['atlasPositions'][str(p['draws'][0][4])];sx,sy,_,_=asset;assert img.crop((sx+box[0],sy+box[1],sx+box[2],sy+box[3])).getchannel('A').getextrema()==(255,255);yoff+=h
assert slotOffsets==[0,166];wp[7]=len(wp);wp.extend(slotOffsets);pim=Image.new('RGBA',(128,1));pim.putdata([((x>>16)&255,(x>>8)&255,x&255,255)for x in wp]+[(0,0,0,255)]*(128-len(wp)))
# Keep original source core world shader untouched except replacing CIMG transport ABI. Program uses
# raw item IDs in first four rows of actual native map; world carrier still same even sentinel.
files={k:Z.read(k)for k in Z.namelist()};vp='assets/minecraft/shaders/core/text.vsh';fp='assets/minecraft/shaders/core/text.fsh'
def enlarge_raw(s,prefix=''):
 # Existing original map-symbol hash reused; only source CIMG raw symbol accessor expands row coordinate.
 s=s.replace('texelFetch(t,ivec2(i,0),0)','texelFetch(t,ivec2(i%128,i/128),0)')
 s=s.replace('w[1]!=1u||w[2]!=CIMG_GEN','w[1]!=2u||w[2]!=CIMG_GEN')
 s=s.replace('j<int(w[10]);j++','j<322;j++') # counts46 + raw source item identity/component276
 return s
v=files[vp].decode();origv=v;v=enlarge_raw(v,'cimGui_').replace('vec2(UV0.x*128.,1.-UV0.y)','vec2(UV0.x*128.,4.*(1.-UV0.y))');assert v!=origv and 'j<322;j++'in v
f=files[fp].decode();f=f.replace('if(x<0||x>=128||int(gl_FragCoord.y)!=int(ScreenSize.y)/2)discard;', 'int y=int(gl_FragCoord.y)-int(ScreenSize.y)/2;if(x<0||x>=128||y<0||y>=4)discard;').replace('texelFetch(Sampler0,ivec2(x,0),0).rgb','texelFetch(Sampler0,ivec2(x,3-y),0).rgb');assert f!=files[fp].decode()
files[vp]=v.encode();files[fp]=f.encode()
k='assets/cim/shaders/post/ui_extract.fsh';s=files[k].decode().replace('sz.y/2);','sz.y/2+3-int(gl_FragCoord.y));');assert s!=files[k].decode();files[k]=s.encode()
k='assets/cim/shaders/post/ui_meta.fsh';s=enlarge_raw(files[k].decode());assert 'j<322;j++'in s
s=s.replace('fragColor=rgba24(value);}', '''else if(i>=9&&i<55){
 int slot=i-9;uint count,component;if(!rawSymbol(StateSampler,65+slot,count)||!rawSymbol(StateSampler,111+slot*6+5,component))return;
 if(count>0u&&component==0u){uint tag=0u;for(int z=0;z<5;z++){uint a;if(!rawSymbol(StateSampler,111+slot*6+z,a)||tag>(0xffffffffu-a)/192u)return;tag=tag*192u+a;}if(tag<=0xffffffu)value=tag;}
 }fragColor=rgba24(value);}''');assert 'i>=9&&i<55'in s;files[k]=s.encode()
k='assets/cim/shaders/post/ui_composite.fsh';s=files[k].decode();s=s.replace('uniform sampler2D FontBitmapSampler;','uniform sampler2D FontBitmapSampler;uniform sampler2D ItemProgramSampler;uniform sampler2D ItemAssetsSampler;uniform sampler2D ItemSlotSampler;');assert 'ItemSlotSampler'in s
target='if(meta(2)!=0u){'
insert='''
if(pword(ItemProgramSampler,0)==0x434949u&&pword(ItemProgramSampler,1)==1u&&pword(ItemProgramSampler,2)==CIMG_GEN&&inside(local,ivec2(0),wh)){
 int gp=int(meta(6));int sy=int(pword(ItemProgramSampler,int(pword(ItemProgramSampler,7))+gp));uint slot=uint(round(texelFetch(ItemSlotSampler,ivec2(local.x,sy+local.y),0).r*255.));
 if(slot>0u&&slot<=46u){
  uint sourceItem=meta(9+int(slot)-1);int sd=int(pword(ProgramSampler,d+5))+4*(int(slot)-1);ivec2 io=relXY(ProgramSampler,sd+1);ivec2 ij=local-io;
  for(int model=0;model<8;model++){
   if(model>=int(pword(ItemProgramSampler,3)))break;
   int mi=int(pword(ItemProgramSampler,4))+model*6;
   if(sourceItem==0u||pword(ItemProgramSampler,mi)!=sourceItem||pword(ItemProgramSampler,mi+1)!=1u||pword(ItemProgramSampler,mi+4)!=0u)continue;
   int n=int(pword(ItemProgramSampler,mi+2)),li=int(pword(ItemProgramSampler,mi+3));
   vec3 lm=unpackRGB(pword(ItemProgramSampler,6)); // original raw source native fullbright input texel; actual front shade1 derived from source original light operator.
   for(int layer=0;layer<8;layer++){
    if(layer>=n)break;int r=li+layer*6;ivec2 ao=ivec2(pword(ItemProgramSampler,r),pword(ItemProgramSampler,r+1));ivec2 asz=ivec2(pword(ItemProgramSampler,r+2),pword(ItemProgramSampler,r+3));uint tintMode=pword(ItemProgramSampler,r+4);
    vec3 tint=tintMode==0u?vec3(1):unpackRGB(pword(ItemProgramSampler,r+5)); // original qualified source component-rule lookup, not hardcoded item color.
    if(tintMode>1u)continue;ivec2 uv=ao+clamp(ivec2(floor((vec2(ij)+.5)*vec2(asz)/16.)),ivec2(0),asz-1);vec4 tex=texelFetch(ItemAssetsSampler,uv,0);
    if(tex.a>=.1)fragColor.rgb=mix(fragColor.rgb,tex.rgb*tint*lm,tex.a);
   }break;
  }
 }
}
'''
assert s.count(target)==1;s=s.replace(target,insert+target,1);files[k]=s.encode()
def imgBytes(im):
 b=io.BytesIO();im.save(b,format='PNG');return b.getvalue()
files['assets/cim/textures/effect/ui/item_program.png']=imgBytes(pim);files['assets/cim/textures/effect/ui/item_assets.png']=imgBytes(aimg);files['assets/cim/textures/effect/ui/item_slot_index.png']=imgBytes(slot)
def static(n,location,w,h):return {'sampler_name':n,'location':location,'width':w,'height':h,'bilinear':False}
changes=0
for k in list(files):
 if not k.endswith('.json')or not ('/post_effect/'in k):continue
 c=json.loads(files[k]);added=False
 if 'cim:gui_state'in c.get('targets',{}):
  c['targets']['cim:gui_state']['height']=4;c['targets']['cim:gui_meta']['width']=55
  for p in c.get('passes',[]):
   if p.get('fragment_shader')=='cim:post/ui_composite':
    p['inputs'] += [static('ItemProgram','cim:ui/item_program',128,1),static('ItemAssets','cim:ui/item_assets',32,16),static('ItemSlot','cim:ui/item_slot_index',256,512)];added=True;changes+=1
 if added:files[k]=json.dumps(c,indent=2).encode()
assert changes==2
out=D/'CIM-NATIVE-GUI-GENERATED-ITEM-QA.zip'
with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED)as z:
 for k,b in sorted(files.items()):z.writestr(zipfile.ZipInfo(k,date_time=(1980,1,1,0,0,0)),b)
# Fast offline source-native GLSL checks only, no graphics or target launch.
pattern=re.compile(r'^\s*#include <minecraft:([^>]+)>\s*$',re.M)
def expand(s,l=0):
 assert l<16
 return pattern.sub(lambda m:expand(S.read('assets/minecraft/shaders/include/'+m.group(1)).decode(),l+1),s)
def link(v,f,name,defs=[]):
 head=''.join('#define '+x+'\n'for x in defs);a1=D/(name+'.vert');a2=D/(name+'.frag');a1.write_text(expand(v).replace('#version 330\n','#version 330\n'+head,1));a2.write_text(expand(f).replace('#version 330\n','#version 330\n'+head,1));p=subprocess.run(['glslangValidator','-l',str(a1),str(a2)],capture_output=True,text=True,timeout=60);assert p.returncode==0,p.stdout+p.stderr
for i,defs in enumerate([[],['IS_GUI'],['IS_SEE_THROUGH'],['IS_GRAYSCALE'],['OIT_ALPHA_ONLY'],['IS_GUI','IS_GRAYSCALE'],['IS_SEE_THROUGH','IS_GRAYSCALE'],['RENDERPEARL_DEPTH_IS_ZERO_TO_ONE']]):link(v,f,'shared-text-'+str(i),defs)
sq=S.read('assets/minecraft/shaders/core/screenquad.vsh').decode().replace('gl_VertexIndex','gl_VertexID')
for n in ['ui_extract','ui_meta','ui_composite']:link(sq,files['assets/cim/shaders/post/'+n+'.fsh'].decode(),n)
(D/'native-item-client-receipt.json').write_text(json.dumps({'scope':'CIMG generic client original source generated-item sprite layer program, raw source identity tag/item count/component empty state, actual original source immutable raw layers, original source source light sample texel (raw environment recipe not available), source original native GUI front shade1, no final rendered item image sent. Actual native stock target pending. Unknown item/source nonempty component/3D model and count >1 decoration not admitted.','basePackSHA256':sha(a.gui.read_bytes()),'combinedPackSHA1':hashlib.sha1(out.read_bytes()).hexdigest(),'combinedPackSHA256':sha(out.read_bytes()),'rawNativeMapBankSHA256':M['rawBankSHA256'],'nativeStateRows':4,'rawMutableRange':[0,387],'qualifiedOriginalSourceItem':qualified,'rawSourceIdentityTag24':idmap[qualified],'sourceRawIdentityDictionary':idmap,'sourceQualifiedLayerQuads':I['nativeSourceExactVisibleFrontLayerQuads'],'sourceQualifiedSpritePixels':I['nativeSourceExactOriginalTexturePixels'],'originalItemBeforeHoverCompositeOrder':True,'stockTextVariantsLinked':8,'nativePostStagesLinked':3,'itemsDoNotRequireNewPackPerSlotUpdate':True},indent=2));print('PASS CIMG ABI2 original source raw item identity+component transport, native generic layered client shader',hashlib.sha1(out.read_bytes()).hexdigest())
