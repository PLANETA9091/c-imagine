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
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('base',type=pathlib.Path);p.add_argument('source',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);p.add_argument('--include-base',action='store_true');a=p.parse_args();z=zipfile.ZipFile(a.base);new={};selected={};groups={};unsupported=[]
 def blob(folder,h):
  b=(a.source/folder/(h+'.bin')).read_bytes();assert base.sha(b)==h;return b
 for line in (a.source/'direct.jsonl').open():
  r=json.loads(line);state=r.get('sourceBlockState',r['sourceEntityType']);layers=[('direct',l)for l in r['layers']]
  if a.include_base:layers += [('base',l)for l in r.get('baseLayers',[])]
  if not layers:continue
  # Select a coherent actual frame per source state, not one body from an
  # arbitrary time and a different direct render from another time.
  groupKey=(r['sourceEntityType'],state)
  if a.include_base:
   if groupKey in groups:continue
   groups[groupKey]={'type':r['sourceEntityType'],'sourceBlockState':state,'sourceGameTime':r['gameTime'],'parts':[],'gaps':[]}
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
   assert 'gap' not in f;s=f.get('pointSample') or f['originalSprite'];assert 'animation' not in s;img=Image.open(io.BytesIO(blob('instance-textures',s['sourceImageSha256']))).convert('RGBA');assert img.size==(s['sheetWidth'],s['sheetHeight']) and img.size==(s['frameWidth'],s['frameHeight']);assert max(img.size)<=64;sources.setdefault(s['sourceImageSha256'],img)
  # Sprite texels are copied without resampling or cropping; exact 16px edge
  # gutters separate them from other sprites and vertex metadata.
  width=1024;height=2**math.ceil(math.log2(max(256,math.ceil(n/4/8)*8)));atlas=Image.new('RGBA',(width,height),(0,0,0,255));where={};assert len(sources)<=16
  for j,(h,img) in enumerate(sources.items()):
   x=j%4*128+16;y=j//4*128+16;w,hgt=img.size;assert y+hgt+16<=height
   padded=np.pad(np.array(img),((16,16),(16,16),(0,0)),mode='edge');atlas.paste(Image.fromarray(padded),(x-16,y-16));assert atlas.crop((x,y,x+w,y+hgt)).tobytes()==img.tobytes();where[h]=(x,y)
  cutout=shader!='rendertype_solid';elements=[];maxposerr=0.;maxuverr=0.
  for f in binding['faces']:
   k=f['face'];point=f.get('pointSample');s=point or f['originalSprite'];u0,v0,u1,v1=s.get('atlasBounds',(0,0,1,1));sx,sy=where[s['sourceImageSha256']];x=512+(k%8)*64+1;y=(k//8)*8+1;corners=[(x,y),(x,y+4),(x+32,y+4),(x+32,y)];assert y+4<height
   # Classification uses a pixel away from the metadata records. Original
   # cutout threshold is explicitly reconstructed in the fragment shader.
   if cutout:atlas.putpixel((x+22,y+2),(0,0,0,0))
   for j,(mx,my) in enumerate(corners):
    at=(k*4+j)*32;pos=np.array(struct.unpack_from('<3f',raw,at))-.5;color=struct.unpack_from('<4B',raw,at+12);u,v=struct.unpack_from('<2f',raw,at+16);light=struct.unpack_from('<2h',raw,at+24);norm=np.maximum(-1,np.array(struct.unpack_from('<3b',raw,at+28))/127.);assert all(0<=v<=240 for v in light)
    uvx=sx+.5 if point else sx+(u-u0)/(u1-u0)*s['frameWidth'];uvy=sy+.5 if point else sy+(v-v0)/(v1-v0)*s['frameHeight'];payload=struct.pack('<8f8B',*pos,uvx-mx,uvy-my,*norm,*color,*light,j,int(cutout))+b'\0\0';base.pack_rgb(atlas,mx,my,b'\xf9\x39\xc5'+payload+b'\x3e\xb8\x0b');decoded=struct.unpack_from('<8f',payload);maxposerr=max(maxposerr,float(np.linalg.norm(decoded[:3]-pos)));maxuverr=max(maxuverr,abs(decoded[3]+mx-uvx),abs(decoded[4]+my-uvy))
   elements.append({'from':[0,0,0],'to':[16,16,16],'faces':{'south':{'uv':[(x+.5)*16/width,(y+.5)*16/height,(x+32+.5)*16/width,(y+4+.5)*16/height],'texture':'#data','tintindex':0}}})
  ident=l['vertices'];name='cim_client_direct/'+ident;ref='c-imagine:'+name;sprite='c-imagine:block/'+name;model={'parent':'minecraft:block/block','textures':{'data':sprite,'particle':sprite},'elements':elements};node={'model':{'type':'minecraft:model','model':ref,'tints':[{'type':'minecraft:constant','value':(174<<16)|0x1234}]}};png=io.BytesIO();atlas.save(png,format='PNG');new[f'assets/c-imagine/models/{name}.json']=json.dumps(model,separators=(',',':')).encode();new[f'assets/c-imagine/items/{name}.json']=json.dumps(node,separators=(',',':')).encode();new[f'assets/c-imagine/textures/block/{name}.png']=png.getvalue();report.append({'type':type,'role':role,'sourceBlockState':state,'sourceMesh':ident,'sourceVertexCount':n,'sourceFaces':n//4,'sourceShader':shader,'originalSprites':len(sources),'itemModel':ref,'atlasSize':[width,height],'positionMetadataError':maxposerr,'uvMetadataErrorTexels':maxuverr,'sourceGameTime':r['gameTime']})
 assert report
 groupReported=[]
 if a.include_base:
  indexed={r['sourceMesh']:r for r in report}
  for (type,state),group in groups.items():
   missing=[part for part in group['parts'] if part['mesh'] not in indexed]
   if missing:group['gaps'].extend(missing)
   if group['gaps'] or not group['parts']:groupReported.append(group);continue
   parts=[indexed[part['mesh']]['itemModel'] for part in group['parts']];key=hashlib.sha256(json.dumps(parts).encode()).hexdigest();name='cim_client_direct/group_'+key
   models=[{'type':'minecraft:model','model':m,'tints':[{'type':'minecraft:constant','value':(174<<16)|0x1234}]}for m in parts];new['assets/c-imagine/items/'+name+'.json']=json.dumps({'model':{'type':'minecraft:composite','models':models}},separators=(',',':')).encode();group['itemModel']='c-imagine:'+name;group['sourceParts']=len(parts);groupReported.append(group)
 path='assets/minecraft/shaders/core/item.vsh';shader=z.read(path).decode();assert 'cimWord('in shader;shader=shader.replace('void main() {','''layout(location=11) flat out int cimDirectCutout;
uint cimDirectByte(ivec2 p,int b){return cimReadData(p+ivec2(1+b/3,0))[b%3];}
float cimDirectFloat(ivec2 p,int i){int b=i*4;return cimWord(cimDirectByte(p,b),cimDirectByte(p,b+1),cimDirectByte(p,b+2),cimDirectByte(p,b+3));}
void main() {''');insert=shader.index('    cimCrackStage =');shader=shader[:insert]+'''    bool cimDirect=false; cimDirectCutout=0;
    if(mark.r==174 && mark.g==18 && mark.b==52){
        ivec2 extent=textureSize(Sampler0,0);ivec2 p=ivec2(floor(UV0*vec2(extent)));
        if(all(equal(cimReadData(p),uvec3(249,57,197))) && all(equal(cimReadData(p+ivec2(15,0)),uvec3(62,184,11)))){
            vec3 local=vec3(cimDirectFloat(p,0),cimDirectFloat(p,1),cimDirectFloat(p,2));
            int corner=int(cimDirectByte(p,38));vec3 carrier=vec3(corner>=2?0.5:-0.5,(corner==0||corner==3)?0.5:-0.5,0.5);
            cimPosition+=local-carrier;cimNormal=vec3(cimDirectFloat(p,5),cimDirectFloat(p,6),cimDirectFloat(p,7));
            cimColor=vec4(cimDirectByte(p,32),cimDirectByte(p,33),cimDirectByte(p,34),cimDirectByte(p,35))/255.0;
            cimLight=ivec2(cimDirectByte(p,36),cimDirectByte(p,37));cimUv=(vec2(p)+vec2(cimDirectFloat(p,3),cimDirectFloat(p,4)))/vec2(extent);cimDirect=true;cimDirectCutout=int(cimDirectByte(p,39));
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
