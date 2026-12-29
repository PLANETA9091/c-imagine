#!/usr/bin/env python3
"""Translate current genuine native BLOCK buffer quad receipts, not rounded
TSV, into exact target vertex records. Original source color/light/UV/normal
are retained; the original chunk shader already applies baked shading, so
avoid a second entity diffuse multiply. Unknown materials fail closed.
"""
import argparse,hashlib,io,json,math,pathlib,struct,zipfile,collections
from PIL import Image
import numpy as np
from importlib.machinery import SourceFileLoader
base=SourceFileLoader('base_vertex_proof',str(pathlib.Path(__file__).with_name('stage-client-vertex-clock-proof.py'))).load_module()
def plan_source_atlas(sources,faces,max_side=4096):
 """Lossless static sprite packing; maintain the already verified small layout.
 Metadata uses a distinct half-atlas and an eight-face-per-row grid.
 Returns dimensions, original sprite top-lefts and metadata origin.
 This is a conservative capacity bound, not a universal asset coverage claim.
 """
 if faces<=0 or not sources:raise ValueError("empty source geometry")
 pow2=lambda n:1<<(max(1,n)-1).bit_length()
 # Preserve the byte-identical verified legacy layout where it fits.
 legacy_height=max(256,pow2(math.ceil(faces/8)*8),pow2(max((j//4*128+32+im.height for j,im in enumerate(sources.values())),default=1)))
 if len(sources)<=16 and all(max(im.size)<=64 for im in sources.values()) and 1024<=max_side and legacy_height<=max_side:
  return 1024,legacy_height,{h:(j%4*128+16,j//4*128+16)for j,h in enumerate(sources)},512
 # Deterministic height-first shelf packing; no resampling, no overlap.
 items=sorted(sources.items(),key=lambda p:(-p[1].height,-p[1].width,p[0]))
 metadata_height=math.ceil(faces/8)*8
 half=max(512,pow2(max(im.width+32 for _,im in items)))
 while half*2<=max_side:
  x=y=height=0;where={}
  for h,im in items:
   w=im.width+32;hh=im.height+32
   if x+w>half:y+=height;x=height=0
   where[h]=(x+16,y+16);x+=w;height=max(height,hh)
  total_h=pow2(max(256,metadata_height,y+height))
  if total_h<=max_side:return half*2,total_h,where,half
  half*=2
 raise ValueError(f"source atlas exceeds {max_side} texture bound; needs split mesh")
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('base',type=pathlib.Path);p.add_argument('source',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);p.add_argument('--include-base',action='store_true');p.add_argument('--entity-context-variants',action='store_true',help='Private coherent original state + exact source BE context variants');p.add_argument('--rigid-part-manifest',type=pathlib.Path);p.add_argument('--center-light-manifest',type=pathlib.Path);p.add_argument('--verified-direct-shader-pack',type=pathlib.Path,help='Reuse byte-identical direct decoder shaders from a previously verified vanilla pack');a=p.parse_args();center=json.loads(a.center_light_manifest.read_text())['certifiedMeshes'] if a.center_light_manifest else {};rigid=json.loads(a.rigid_part_manifest.read_text()) if a.rigid_part_manifest else {};z=zipfile.ZipFile(a.base);new={};selected={};groups={};unsupported=[]
 def blob(folder,h):
  b=(a.source/folder/(h+'.bin')).read_bytes();assert base.sha(b)==h;return b
 for line in (a.source/'direct.jsonl').open():
  r=json.loads(line);state=r.get('sourceBlockState',r['sourceEntityType']);layers=[('direct',l)for l in r['layers']]
  if a.include_base:layers += [('base',l)for l in r.get('baseLayers',[])]
  if not layers and not (a.include_base and (r.get("baseGap") or r.get("directGap"))):continue
  # Select a coherent actual frame per source state, not one body from an
  # arbitrary time and a different direct render from another time.
  entityContext=r.get('sourceContext',{}).get('sourceOriginalEntityNbtSha256')
  if a.entity_context_variants and not a.include_base:raise ValueError('entity context variants require coherent native base geometry')
  if a.entity_context_variants and not entityContext:continue
  groupKey=(r['sourceEntityType'],state,entityContext if a.entity_context_variants else None)
  if a.include_base:
   if groupKey in groups:continue
   groups[groupKey]={'type':r['sourceEntityType'],'sourceBlockState':state,'sourceGameTime':r['gameTime'],'parts':[],'gaps':[]}
   if a.entity_context_variants:
    blob('source-entity-context',entityContext) # exact native original tag identity verified
    groups[groupKey]['sourceOriginalEntityNbtSha256']=entityContext
    groups[groupKey]['sourceContext']=r['sourceContext']
    groups[groupKey]['sourcePos']=r['pos']
   if r.get('baseGap'):groups[groupKey]['gaps'].append({'role':'base','reason':r['baseGap']})
   if r.get('directGap'):groups[groupKey]['gaps'].append({'role':'direct','reason':r['directGap']})
  for role,l in layers:
   if 'materialOrAtlasGap'in l or 'atlasGap'in l or l.get('atlasBinding',{}).get('unresolved',1):
    if a.include_base:groups[groupKey]['gaps'].append({'role':role,'reason':l.get('materialOrAtlasGap',l.get('atlasGap','unresolved source atlas'))})
    continue
   m=l['material'];key=(role,r['sourceEntityType'],state if a.include_base else r['sourceEntityType'],l['vertexCount'],m['originalShaderName'],l['vertices'] if a.include_base else '')
   selected.setdefault(key,(r,l))
   if a.include_base:groups[groupKey]['parts'].append({'role':role,'mesh':l['vertices']})
 report=[]
 for (role,type,state,n,shader,_),(r,l) in selected.items():
  if shader not in ('rendertype_solid','rendertype_cutout_mipped','rendertype_cutout'):
   unsupported.append({'role':role,'type':type,'sourceMesh':l['vertices'],'reason':'unknown source shader '+shader});continue
  m=l['material'];assert m['originalVertexProgram']==shader and m['originalFragmentProgram']==shader and m['overlayState']=='overlay[false]' and m['lightmapState']=='lightmap[true]' and m['transparencyState']=='no_transparency' and l['mode']=='QUADS' and l['vertexStride']==32 and n%4==0
  offsets={e['attribute']:e['offset'] for e in l['layout']};assert offsets=={'Position':0,'Color':12,'UV0':16,'UV2':24,'Normal':28};raw=blob('instance-blobs',l['vertices']);assert len(raw)==n*32;ib=blob('instance-blobs',l['canonicalEquivalentQuadIndices']);assert np.array_equal(np.frombuffer(ib,dtype='<u4').reshape(-1,6),np.arange(n//4)[:,None]*4+np.array([0,1,2,0,2,3]))
  binding=json.loads(blob('instance-atlas-bindings',l['atlasBinding']['bindingSha256']));assert binding['unresolved']==0 and binding['quads']==n//4
  sources={}
  for f in binding['faces']:
   assert 'gap' not in f;s=f.get('pointSample') or f['originalSprite'];assert 'animation' not in s;img=Image.open(io.BytesIO(blob('instance-textures',s['sourceImageSha256']))).convert('RGBA');assert img.size==(s['sheetWidth'],s['sheetHeight']) and img.size==(s['frameWidth'],s['frameHeight']);sources.setdefault(s['sourceImageSha256'],img)
  # Sprite texels are copied without resampling or cropping; exact 16px edge
  # gutters separate them from other sprites and vertex metadata.
  try:width,height,where,metadata_x=plan_source_atlas(sources,n//4)
  except ValueError as exc:
   unsupported.append({'role':role,'type':type,'sourceMesh':l['vertices'],'reason':str(exc)});continue
  atlas=Image.new('RGBA',(width,height),(0,0,0,255))
  for h,img in sources.items():
   x,y=where[h];w,hgt=img.size;assert y+hgt+16<=height
   padded=np.pad(np.array(img),((16,16),(16,16),(0,0)),mode='edge');atlas.paste(Image.fromarray(padded),(x-16,y-16));assert atlas.crop((x,y,x+w,y+hgt)).tobytes()==img.tobytes();where[h]=(x,y)
  center_light=l['vertices'] in center
  if center_light:
   c=center[l['vertices']];assert c['role']==role and c['sourceBlockState']==r['sourceBlockState'] and c['shader']==shader and len(c['nativeCenterValues'])>=2 and all(x['matchesCenter'] for x in c['observations'])
  cutout=shader!='rendertype_solid';mode=rigid.get(l['vertices'],{}).get('mode','static');assert mode in ('static','yaw-grid','translation','yaw-state');elements=[];faceTints=[];maxposerr=0.;maxuverr=0.
  for f in binding['faces']:
   k=f['face'];point=f.get('pointSample');s=point or f['originalSprite'];u0,v0,u1,v1=s.get('atlasBounds',(0,0,1,1));sx,sy=where[s['sourceImageSha256']];x=metadata_x+(k%8)*64+1;y=(k//8)*8+1;corners=[(x,y),(x,y+4),(x+32,y+4),(x+32,y)];assert y+4<height
   # Classification uses a pixel away from the metadata records. Original
   # cutout threshold is explicitly reconstructed in the fragment shader.
   if cutout:atlas.putpixel((x+22,y+2),(0,0,0,0))
   for j,(mx,my) in enumerate(corners):
    at=(k*4+j)*32;pos=np.array(struct.unpack_from('<3f',raw,at))-.5;color=struct.unpack_from('<4B',raw,at+12);u,v=struct.unpack_from('<2f',raw,at+16);light=struct.unpack_from('<2h',raw,at+24);norm=np.maximum(-1,np.array(struct.unpack_from('<3b',raw,at+28))/127.);assert all(0<=v<=240 for v in light)
    uvx=sx+.5 if point else sx+(u-u0)/(u1-u0)*s['frameWidth'];uvy=sy+.5 if point else sy+(v-v0)/(v1-v0)*s['frameHeight'];payload=struct.pack('<8f8B',*pos,uvx-mx,uvy-my,*norm,*color,*light,j,int(cutout))+bytes((int(center_light),0));base.pack_rgb(atlas,mx,my,(b'\xf9\x39\xc6' if mode=='yaw-state' else b'\xf9\x39\xc5')+payload+(b'\x3e\xb8\x0c' if mode=='yaw-state' else b'\x3e\xb8\x0b'));decoded=struct.unpack_from('<8f',payload);maxposerr=max(maxposerr,float(np.linalg.norm(decoded[:3]-pos)));maxuverr=max(maxuverr,abs(decoded[3]+mx-uvx),abs(decoded[4]+my-uvy))
   if mode!='static':
    colors=[struct.unpack_from('<4B',raw,(k*4+j)*32+12) for j in range(4)];assert all(c==colors[0] and c[0]==c[1]==c[2] and c[3]==255 for c in colors);faceTint=(colors[0][0]<<16) if mode=='yaw-state' else (174<<16)|(colors[0][0]<<8)|(85 if mode=='yaw-grid' else 86);faceTints.append({'type':'minecraft:custom_model_data','index':k,'default':faceTint})
   elements.append({'from':[7,7,7] if mode=='yaw-grid' else [0,0,0],'to':[9,9,9] if mode=='yaw-grid' else [16,16,16],'faces':{'south':{'uv':[(x+.5)*16/width,(y+.5)*16/height,(x+32+.5)*16/width,(y+4+.5)*16/height],'texture':'#data','tintindex':k if mode!='static' else 0}}})
  ident=l['vertices'];name='cim_client_direct/'+ident;ref='c-imagine:'+name;sprite='c-imagine:block/'+name;model={'parent':'minecraft:block/block','textures':{'data':sprite,'particle':sprite},'elements':elements};node={'model':{'type':'minecraft:model','model':ref,'tints':faceTints if mode!='static' else [{'type':'minecraft:constant','value':(174<<16)|0x1234}]}};png=io.BytesIO();atlas.save(png,format='PNG');new[f'assets/c-imagine/models/{name}.json']=json.dumps(model,separators=(',',':')).encode();new[f'assets/c-imagine/items/{name}.json']=json.dumps(node,separators=(',',':')).encode();new[f'assets/c-imagine/textures/block/{name}.png']=png.getvalue();report.append({'type':type,'role':role,'sourceBlockState':state,'sourceMesh':ident,'sourceVertexCount':n,'sourceFaces':n//4,'sourceShader':shader,'carrierMode':mode,'lightMode':'certifiedSourceCenter' if center_light else 'capturedSourceVertex','originalSprites':len(sources),'itemModel':ref,'atlasSize':[width,height],'positionMetadataError':maxposerr,'uvMetadataErrorTexels':maxuverr,'sourceGameTime':r['gameTime']})
 assert report
 groupReported=[]
 if a.include_base:
  indexed={r['sourceMesh']:r for r in report}
  for (type,state,entityContext),group in groups.items():
   missing=[part for part in group['parts'] if part['mesh'] not in indexed]
   if missing:group['gaps'].extend(missing)
   if group['gaps'] or not group['parts']:groupReported.append(group);continue
   parts=[indexed[part['mesh']]['itemModel'] for part in group['parts']];key=hashlib.sha256(json.dumps(parts).encode()).hexdigest();name='cim_client_direct/group_'+key
   models=[{'type':'minecraft:model','model':m,'tints':[{'type':'minecraft:constant','value':(174<<16)|0x1234}]}for m in parts];new['assets/c-imagine/items/'+name+'.json']=json.dumps({'model':{'type':'minecraft:composite','models':models}},separators=(',',':')).encode();group['itemModel']='c-imagine:'+name;group['sourceParts']=len(parts);groupReported.append(group)
 if a.verified_direct_shader_pack:
  with zipfile.ZipFile(a.verified_direct_shader_pack) as verified:
   vsh='assets/minecraft/shaders/core/item.vsh';fsh='assets/minecraft/shaders/core/item.fsh'
   vertex=verified.read(vsh);fragment=verified.read(fsh)
   if vertex.count(b'uint cimDirectByte(')!=1 or b'cimDirectCutout' not in fragment or b'cimDirectFloat' not in vertex:
    raise ValueError('verified direct shader pack lacks the expected exact decoder ABI')
   new[vsh]=vertex;new[fsh]=fragment
 else:
  path='assets/minecraft/shaders/core/item.vsh';shader=z.read(path).decode();assert 'cimWord('in shader;shader=shader.replace('void main() {','''layout(location=11) flat out int cimDirectCutout;
uint cimDirectByte(ivec2 p,int b){return cimReadData(p+ivec2(1+b/3,0))[b%3];}
float cimDirectFloat(ivec2 p,int i){int b=i*4;return cimWord(cimDirectByte(p,b),cimDirectByte(p,b+1),cimDirectByte(p,b+2),cimDirectByte(p,b+3));}
void main() {''');insert=shader.index('    cimCrackStage =');shader=shader[:insert]+'''    bool cimDirect=false; cimDirectCutout=0;
    ivec2 directExtent=textureSize(Sampler0,0);ivec2 directP=ivec2(floor(UV0*vec2(directExtent)));
    bool directInBounds=all(greaterThanEqual(directP,ivec2(0))) && directP.x+15<directExtent.x && directP.y<directExtent.y;
    uvec3 directMagic=directInBounds?cimReadData(directP):uvec3(0);
    bool directYawState=all(equal(directMagic,uvec3(249,57,198))) && all(equal(cimReadData(directP+ivec2(15,0)),uvec3(62,184,12)));
    if(directInBounds && (directYawState||(mark.r==174 && ((mark.g==18 && mark.b==52)||mark.b==85||mark.b==86)))){
        ivec2 extent=directExtent,p=directP;
        if(directYawState||(all(equal(directMagic,uvec3(249,57,197))) && all(equal(cimReadData(p+ivec2(15,0)),uvec3(62,184,11))))){
            vec3 local=vec3(cimDirectFloat(p,0),cimDirectFloat(p,1),cimDirectFloat(p,2));
            int corner=int(cimDirectByte(p,38));vec3 carrier=vec3(corner>=2?0.5:-0.5,(corner==0||corner==3)?0.5:-0.5,0.5);
            cimNormal=vec3(cimDirectFloat(p,5),cimDirectFloat(p,6),cimDirectFloat(p,7));
            if(directYawState){
                // Full native 24-bit tint: original source face grayscale
                // (8 bits) + yaw (16 bits). Double texture signature scopes
                // this lane. Source rotation error is bounded per mesh radius;
                // native Display supplies translation only, no guessed anchor.
                float angle=float((mark.g<<8)|mark.b)*(6.28318530718/65536.0);
                float c=cos(angle),s=sin(angle);
                local.xz=vec2(c*local.x+s*local.z,-s*local.x+c*local.z);
                cimPosition+=local-carrier;
                cimNormal.xz=vec2(c*cimNormal.x+s*cimNormal.z,-s*cimNormal.x+c*cimNormal.z);
            }else if(mark.b==85){
                // The native carrier SOUTH normal is transformed by the
                // actual native Display normal matrix. For a certified yaw
                // part, that one direction uniquely gives sin/cos. No world
                // grid inference; arbitrary translation remains in Position.
                // Native normal encoding precision must be visually checked.
                carrier*=0.125;
                vec2 cs=normalize(vec2(Normal.z,Normal.x));
                vec2 off=local.xz-carrier.xz;
                cimPosition.xz+=vec2(cs.x*off.x+cs.y*off.y,-cs.y*off.x+cs.x*off.y);
                cimPosition.y+=local.y-carrier.y;
                cimNormal.xz=vec2(cs.x*cimNormal.x+cs.y*cimNormal.z,-cs.y*cimNormal.x+cs.x*cimNormal.z);
            }else cimPosition+=local-carrier;
            cimColor=directYawState?vec4(vec3(float(mark.r)/255.0),1.0):(mark.b==85||mark.b==86)?vec4(vec3(float(mark.g)/255.0),1.0):vec4(cimDirectByte(p,32),cimDirectByte(p,33),cimDirectByte(p,34),cimDirectByte(p,35))/255.0;
            cimLight=cimDirectByte(p,40)==1u?UV2:ivec2(cimDirectByte(p,36),cimDirectByte(p,37));cimUv=(vec2(p)+vec2(cimDirectFloat(p,3),cimDirectFloat(p,4)))/vec2(extent);cimDirect=true;cimDirectCutout=int(cimDirectByte(p,39));
        }
    }
'''+shader[insert:];shader=shader.replace('vertexColor = minecraft_mix_light(Light0_Direction, Light1_Direction, cimNormal, cimColor);','vertexColor = cimDirect ? cimColor : minecraft_mix_light(Light0_Direction, Light1_Direction, cimNormal, cimColor);').replace('lightMapColor = sample_lightmap(Sampler2, cimLight);','lightMapColor = cimDirect ? texture(Sampler2,clamp(vec2(cimLight)/256.0,vec2(0.5/16.0),vec2(15.5/16.0))) : sample_lightmap(Sampler2, cimLight);').replace('overlayColor = texelFetch(Sampler1, UV1, 0);','overlayColor = cimDirect ? vec4(0.0,0.0,0.0,1.0) : texelFetch(Sampler1, UV1, 0);');new[path]=shader.encode()
  frag='assets/minecraft/shaders/core/item.fsh';fs=z.read(frag).decode();fs=fs.replace('void main() {','layout(location=11) flat in int cimDirectCutout;\nvoid main() {').replace('vec4 color = texture(Sampler0, texCoord0);','vec4 color = texture(Sampler0, texCoord0);\n    if(cimDirectCutout!=0 && color.a*vertexColor.a*ColorModulator.a<0.5)discard;');new[frag]=fs.encode()
 with zipfile.ZipFile(a.out,'w',zipfile.ZIP_DEFLATED)as out:
  for k in z.namelist():
   if k not in new:out.writestr(k,z.read(k))
  for k,v in new.items():out.writestr(k,v)
 result={'models':report,'coherentSourceGroups':groupReported,'unsupported':unsupported,'totalSourceVertices':sum(r['sourceVertexCount'] for r in report),'targetPackSha1':hashlib.sha1(a.out.read_bytes()).hexdigest(),'actualVanillaVisualMeasured':False,'originalChunkShaderLightSampling':'native source UV2/256 clamp; no target half-texel offset or duplicate entity diffuse','sourceWorldLightmapPixelEqualityMeasured':False};a.out.with_suffix('.json').write_text(json.dumps(result,indent=2));print(result)
if __name__=='__main__':main()
