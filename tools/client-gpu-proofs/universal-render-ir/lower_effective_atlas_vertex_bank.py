#!/usr/bin/env python3
"""Correct effective texture binding in immutable native vertex IR.
All prior model/quad/reference IDs and non-UV payload words remain stable.
Original declared BakedQuad sprite is recorded separately from sampled
material. Original atlas crop composites are private LOD0-only derived
materials, never misidentified as original sprites or mip-certified.
"""
import argparse,array,hashlib,json,math,pathlib,shutil,struct
from PIL import Image
from compile_resource_ir import load,write,file_sha
from compile_native_context_quad_programs import Q,f,bits,f32,local_uv,geomkey,keyhash,FACES,BUCKETS,LAYERS
from append_contextual_vertex_ir import pack32,unpack32
from compile_native_geometry_bvh import word
from resolve_native_atlas_uv import AtlasResolver
def sha(data):return hashlib.sha256(data).hexdigest()
def main():
 ap=argparse.ArgumentParser(description=__doc__)
 for name in ('bank','base_raw','context_capture','context_payload','native_atlas','out'):ap.add_argument(name,type=pathlib.Path)
 a=ap.parse_args();m=load(a.bank/'manifest.json');sprites=load(a.bank/'sprites.json');raw=(a.bank/'geometry.u24').read_bytes();assert sha(raw)==m['files']['geometry.u24'];initial_sprites=len(sprites)
 byname={s['name']:s for s in sprites};names={s['nativeSpriteId']:s['name']for s in sprites}
 resolver=AtlasResolver(a.native_atlas,byname);layout=m['layout'];order=sorted(layout['tables'],key=lambda k:layout['tables'][k]['start'])
 tbl={k:array.array('I',(word(raw,i)for i in range(layout['tables'][k]['start'],layout['tables'][k]['start']+layout['tables'][k]['texels'])))for k in order}
 initial={k:len(v)for k,v in tbl.items()};uv=[unpack32(tbl['uv'][i:i+3],2)for i in range(0,len(tbl['uv']),3)];uvid={x:i for i,x in enumerate(uv)}
 corrections={};additional={};material_key={};material_provenance={}
 def candidate(qid,source):
  name=source['sprite'];rawv=source['rawPackedVertices'];b=source['atlasBoundsBits'];x,y,X,Y=map(f,b)
  if all(x<=f(rawv[j*8+4])<=X and y<=f(rawv[j*8+5])<=Y for j in range(4)):return
  # Ensure original immutable source binding and UVs are identical before correction.
  old=tbl['quads'][qid*9:qid*9+9];assert sprites[old[0]&4095]['name']==name
  for j in range(4):assert uv[old[2+2*j]&65535]==local_uv(rawv[8*j+4],rawv[8*j+5],b)
  key,_,meta=resolver.resolve(source);effective=key[0]
  if effective!='@native-atlas':
   r=resolver.rows[effective];bound=resolver.bounds[effective]
   if effective not in byname:
    path=a.native_atlas/'sprites'/(r['sheetSha256']+'.png');assert file_sha(path)==r['sheetSha256']
    with Image.open(path)as im:decoded=im.convert('RGBA').tobytes()
    s={'name':effective,'denseSlot':len(sprites),'nativeSpriteId':max(names)+1+len(material_key),'nativeSheetSha256':r['sheetSha256'],'nativeDecodedRGBAHash':sha(decoded),'nativeSheetSize':[r['sheetWidth'],r['sheetHeight']],'nativeFrameSize':[r['frameWidth'],r['frameHeight']],'nativeAnimation':r.get('animation'),'originalAtlasBoundsBits':list(bound),'bridge':'exact_effective_native_atlas_source'}
    assert s['denseSlot']<4096;sprites.append(s);byname[effective]=s;material_key[effective]=s['denseSlot']
   slot=byname[effective]['denseSlot']
  else:
   if key not in material_key:
    _,w,h,data=resolver.material(key);pw=(w+15)//16*16;ph=(h+15)//16*16;_,x0,y0,_,_=key;aw,ah=resolver.atlas_size
    bound=tuple(bits(v)for v in (x0/aw,y0/ah,(x0+pw)/aw,(y0+ph)/ah))
    im=Image.new('RGBA',(pw,ph));im.paste(Image.frombytes('RGBA',(w,h),data),(0,0))
    n='cim:derived/native_atlas_region/'+sha(data)[:24]
    # Temporary private PNG encoded later, metadata generated from exact source crop.
    s={'name':n,'denseSlot':len(sprites),'nativeSpriteId':max(names)+1+len(material_key),'nativeDecodedRGBAHash':sha(im.tobytes()),'nativeSheetSize':[pw,ph],'nativeFrameSize':[pw,ph],'nativeAnimation':None,'originalAtlasBoundsBits':list(bound),'bridge':'derived_original_native_atlas_lod0_crop','trueSourceCrop':[x0,y0,x0+w,y0+h]}
    assert s['denseSlot']<4096;sprites.append(s);material_key[key]=s['denseSlot'];additional[n]=(im,s,meta)
   slot=material_key[key];bound=sprites[slot]['originalAtlasBoundsBits']
  nu=[local_uv(rawv[8*j+4],rawv[8*j+5],bound)for j in range(4)]
  # Verify that padded or full-sheet remap never accesses a different original atlas texel.
  ab=resolver.atlas_size;old_atlas=tuple((f(rawv[8*j+4]),f(rawv[8*j+5]))for j in range(4))
  lo,vo,hi,vi=map(f,bound)
  for j,(u,v)in enumerate(nu):
   assert (bits(f32(lo+f32(f(u)*f32(hi-lo)))),bits(f32(vo+f32(f(v)*f32(vi-vo)))))==(rawv[8*j+4]&0xffffffff,rawv[8*j+5]&0xffffffff)
  entry={'quad':qid,'declaredSourceSprite':name,'effectiveMaterialSlot':slot,'effectiveMaterialName':sprites[slot]['name'],'sourceAtlasIdentity':meta,'originalUVs':[[rawv[8*j+4]&0xffffffff,rawv[8*j+5]&0xffffffff]for j in range(4)],'correctedUVBits':nu}
  if qid in corrections:assert corrections[qid]==entry;return
  corrections[qid]=entry
 basefile=a.base_raw/'quad-raw.bin';assert file_sha(basefile)==m['sourceReceipt']['quad-raw.bin']
 for i,r in enumerate(Q.iter_unpack(basefile.read_bytes())):
  candidate(i,{'sprite':names[r[0]],'atlasBoundsBits':r[6:10],'rawPackedVertices':r[10:]})
 base_corr=len(corrections)
 # Contextual append uses same sorted key IDs as the earlier source compiler.
 cp=load(a.context_payload/'contextual-quad-payloads.json');idx={};nextid=len(basefile.read_bytes())//Q.size
 for k,row in sorted(cp.items()):
  if row['reusedExistingBaseQuad'] is not None:idx[k]=row['reusedExistingBaseQuad']
  else:idx[k]=nextid;nextid+=1
 assert nextid==m['nativeQuadCount']
 for phase in ('day','night','interior-dark','interior-torch'):
  cap=load(a.context_capture/(phase+'-native-context.json'))
  for s in cap['samples']:
   for l in s['sourceLayers']:
    layer=LAYERS.index(l['layer'].split('[',1)[1].split(':',1)[0])
    for q in l['sourceBakedQuads']:
     sp=byname[q['sprite']]
     kh=keyhash(geomkey(sp['nativeSpriteId'],BUCKETS.index(q['bucket']),FACES.index(q['face']),layer,int(q['shade']),q['tintIndex'],q['atlasBoundsBits'],q['rawPackedVertices']))
     candidate(idx[kh],q)
 # Apply to stable indices after source crosschecks, no geometry/model ID change.
 for i,r in corrections.items():
  off=i*9;tbl['quads'][off]=(tbl['quads'][off]&~4095)|r['effectiveMaterialSlot']
  for j,p in enumerate(r['correctedUVBits']):
   p=tuple(p)
   if p not in uvid:
    uvid[p]=len(uv);uv.append(p);tbl['uv'].extend(pack32(p))
   u=uvid[p];assert u<65536
   off2=off+2+2*j;tbl['quads'][off2]=(tbl['quads'][off2]&~65535)|u
 for k,v in tbl.items():
  if k not in ('quads','uv'):assert len(v)==initial[k] and all(x==word(raw,layout['tables'][k]['start']+i)for i,x in enumerate(v))
 a.out.mkdir(parents=True,exist_ok=False);extra=a.out/'derived-atlas';(extra/'sprites').mkdir(parents=True)
 records=[]
 for n,(im,s,meta)in additional.items():
  path=extra/'sprites'/'temp.png';im.save(path);h=file_sha(path);path.rename(extra/'sprites'/(h+'.png'));s['nativeSheetSha256']=h
  w,hg=im.size;records.append({'type':'sprite','id':n,'atlas':'cim:derived_original_native_atlas','sheetSha256':h,'sheetWidth':w,'sheetHeight':hg,'frameWidth':w,'frameHeight':hg,'uniqueNativeFrames':[1],'sourceCropProof':meta})
 (extra/'atlas.jsonl').write_text(''.join(json.dumps(r,separators=(',',':'))+'\n'for r in records))
 bytable={};words=array.array('I')
 for k in order:bytable[k]={'start':len(words),'texels':len(tbl[k])};words.extend(tbl[k])
 width=layout['width'];height=1<<(max(1,math.ceil(len(words)/width))-1).bit_length();assert height<=2048
 payload=b''.join(int(v).to_bytes(3,'big')for v in words)
 (a.out/'geometry.u24').write_bytes(payload);Image.frombytes('RGB',(width,height),payload+b'\0'*(width*height*3-len(payload))).convert('RGBA').save(a.out/'geometry.png')
 assert Image.open(a.out/'geometry.png').convert('RGB').tobytes()[:len(payload)]==payload
 shutil.copyfile(a.bank/'programs.json',a.out/'programs.json');write(a.out/'sprites.json',sprites)
 rec={'scope':'Original exact native UV effective-sampled material correction; stable model/quad IDs, LOD0 only, no world activation or GPU visual claim.','base_quad_corrections':base_corr,'all_corrected_quad_ids':len(corrections),'contextual_added_corrections':len(corrections)-base_corr,'original_material_slots':initial_sprites,'effective_material_slots':len(sprites),'new_native_original_materials':len(material_key)-len(additional),'derived_composite_materials':len(additional),'native_uv_texel_controls':resolver.sample_controls,'original_model_refs_unchanged':True,'materials_lod0_only':True}
 new=dict(m);new.update({'nativeSpriteCount':len(sprites),'effectiveAtlasBinding':rec,'files':{p.name:file_sha(p)for p in (a.out/'geometry.png',a.out/'geometry.u24',a.out/'programs.json',a.out/'sprites.json')},'activation':'NONE: corrected source material bank, private runtime required'})
 new['layout']=dict(layout,width=width,height=height,texelsUsed=len(words),tables=bytable);new['palettes']=dict(m['palettes'],localUV=len(uv))
 write(a.out/'manifest.json',new);write(a.out/'effective-atlas-binding-receipt.json',dict(rec,bindings=list(corrections.values())));print(json.dumps(rec,indent=2))
if __name__=='__main__':main()
