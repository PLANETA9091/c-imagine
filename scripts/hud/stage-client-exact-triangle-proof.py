#!/usr/bin/env python3
"""Actual source indexed geometry transported through vertex-data atlas records.
Unlike native JSON rectangles, the carrier's positions are discarded in the
vertex shader. Each original source corner (including degenerate triangle
corners), UV and normal is reconstructed from the authenticated native bytes.
This private proof handles the witnessed rotating schema and opaque static
sprites, not unknown source shaders or arbitrary changing topology yet.
"""
import argparse,hashlib,io,json,math,pathlib,struct,zipfile
from PIL import Image,ImageOps
import numpy as np
from importlib.machinery import SourceFileLoader
base=SourceFileLoader('base_vertex_proof',str(pathlib.Path(__file__).with_name('stage-client-vertex-clock-proof.py'))).load_module()

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('base',type=pathlib.Path);p.add_argument('source',type=pathlib.Path);p.add_argument('output',type=pathlib.Path);p.add_argument('--mesh',required=True);a=p.parse_args()
 def blob(folder,h):
  b=(a.source/folder/(h+'.bin')).read_bytes();assert base.sha(b)==h;return b
 mesh=inst=None
 for l in (a.source/'instances.jsonl').open():
  for i in json.loads(l).get('nativeOwnedInstances',[]):
   if i['vertexShader']!='create:instance/rotating.vert' or not i['submitted']:continue
   m=next((m for m in i['meshes'] if m['vertices']==a.mesh),None)
   if not m:continue
   raw=blob('instance-blobs',i['instanceBytes']);names={e['name']:e['offset'] for e in i['layout']};q=struct.unpack_from('<4f',raw,names['rotation']);speed=struct.unpack_from('<f',raw,names['speed'])[0];phase=struct.unpack_from('<f',raw,names['offset'])[0];axis=struct.unpack_from('<3b',raw,names['axis']);color=struct.unpack_from('<4B',raw,names['color']);light=struct.unpack_from('<2h',raw,names['light']);overlay=struct.unpack_from('<2h',raw,names['overlay'])
   if speed:mesh=m;inst=i;break
  if mesh:break
 assert mesh and inst and color==(255,255,255,255) and overlay==(0,10)
 assert mesh['material']['transparency']=='OPAQUE' and not mesh['material']['blur'] and mesh['material']['backfaceCulling']
 sc=round(speed*2)+128;pc=round((phase%360)*256/360)%256;assert 0<=sc<=255 and speed==(sc-128)/2 and phase%360==pc*360/256
 assert sum(x*x for x in axis)==127**2
 vertices=blob('instance-blobs',mesh['vertices']);indices=blob('instance-blobs',mesh['indices']);n=mesh['vertexCount'];assert len(vertices)==n*36 and n%4==0;quads=n//4;idx=np.frombuffer(indices,dtype='<u4').reshape(-1,6);assert len(idx)==quads and np.array_equal(idx,np.arange(quads)[:,None]*4+np.array([0,1,2,0,2,3]))
 bind=json.loads(blob('instance-atlas-bindings',mesh['atlasBinding']['bindingSha256']));assert bind['unresolved']==0 and len(bind['faces'])==quads
 # Place genuine original sprite pixels into data atlas with exact 1:1 copy
 # and edge extrusion for filtering. Metadata never enters fragment UV range.
 sprites={};size=16
 for f in bind['faces']:
  assert 'pointSample' not in f and 'gap' not in f;s=f['originalSprite'];assert 'animation' not in s and s['sheetWidth']==s['frameWidth']==size and s['sheetHeight']==s['frameHeight']==size
  key=s['sourceImageSha256'];sprites.setdefault(key,Image.open(io.BytesIO(blob('instance-textures',key))).convert('RGBA'))
 assert len(sprites)<=16
 atlas=Image.new('RGBA',(2048,1024),(0,0,0,255));where={}
 for j,(key,img) in enumerate(sprites.items()):
  x=(j%8)*64+16;y=(j//8)*64+16;where[key]=(x,y)
  # 16-pixel padding preserves exact neighboring texels at native mip levels.
  pad=Image.new('RGBA',(48,48));pad.paste(img,(16,16));pad.paste(img.crop((0,0,1,16)).resize((16,16),Image.Resampling.NEAREST),(0,16));pad.paste(img.crop((15,0,16,16)).resize((16,16),Image.Resampling.NEAREST),(32,16));pad.paste(pad.crop((0,16,48,17)).resize((48,16),Image.Resampling.NEAREST),(0,0));pad.paste(pad.crop((0,31,48,32)).resize((48,16),Image.Resampling.NEAREST),(0,32));atlas.paste(pad,(x-16,y-16));assert atlas.crop((x,y,x+16,y+16)).tobytes()==img.tobytes()
 qxyz=np.array(q[:3]);qw=q[3]
 def rotate(v):return v+2*np.cross(qxyz,np.cross(qxyz,v)+qw*v)
 elements=[];maxposerr=0.;maxuverr=0.;triangles=0
 # Native carrier geometry is one unit square, SOUTH vertex order known
 # from FaceInfo. It is not the final output geometry. The metadata restores
 # each actual source raw vertex independently, also degenerate quads.
 corners_native=np.array([[-.5,.5,.5],[-.5,-.5,.5],[.5,-.5,.5],[.5,.5,.5]])
 for f in bind['faces']:
  k=f['face'];s=f['originalSprite'];u0,v0,u1,v1=s['atlasBounds'];sx,sy=where[s['sourceImageSha256']];x=512+(k%24)*64+1;y=(k//24)*8+1;corners=[(x,y),(x,y+4),(x+32,y+4),(x+32,y)];assert y+4<1024
  verts=[]
  for j,(mx,my) in enumerate(corners):
   at=(k*4+j)*36;pos=np.array(struct.unpack_from('<3f',vertices,at));verts.append(pos);c=struct.unpack_from('<4B',vertices,at+12);u,v=struct.unpack_from('<2f',vertices,at+16);ov=struct.unpack_from('<2h',vertices,at+24);vl=struct.unpack_from('<2h',vertices,at+28);normal=np.array(struct.unpack_from('<3b',vertices,at+32))/127.;assert c==color and ov==overlay
   local=rotate(pos-.5);norm=rotate(np.maximum(-1,normal));uvx=sx+(u-u0)/(u1-u0)*size;uvy=sy+(v-v0)/(v1-v0)*size;ll=tuple(max(a,b) for a,b in zip(light,vl));assert all(0<=v<=240 and v%16==0 for v in ll)
   payload=struct.pack('<8f',*local,uvx-mx,uvy-my,*norm)+b'\0';base.pack_rgb(atlas,mx,my,b'\xf9\x39\xc4'+payload+b'\x3e\xb8\x0a'+bytes((k+128 for k in axis))+bytes((j,ll[0],ll[1])))
   decoded=struct.unpack_from('<8f',payload);maxposerr=max(maxposerr,float(np.linalg.norm(np.array(decoded[:3])-local)));maxuverr=max(maxuverr,abs(decoded[3]+mx-uvx),abs(decoded[4]+my-uvy))
  for t in ((0,1,2),(0,2,3)):
   if np.linalg.norm(np.cross(verts[t[1]]-verts[t[0]],verts[t[2]]-verts[t[0]]))>1e-10:triangles+=1
  elements.append({'from':[0,0,0],'to':[16,16,16],'faces':{'south':{'uv':[(x+.5)*16/2048,(y+.5)*16/1024,(x+32+.5)*16/2048,(y+4+.5)*16/1024],'texture':'#data','tintindex':0}}})
 model={'parent':'minecraft:block/block','textures':{'data':'c-imagine:block/cim_client_exact/geometry','particle':'c-imagine:block/cim_client_exact/geometry'},'elements':elements};node={'model':{'type':'minecraft:model','model':'c-imagine:cim_client_exact/geometry','tints':[{'type':'minecraft:custom_model_data','index':0,'default':(173<<16)|(sc<<8)|pc}]}}
 z=zipfile.ZipFile(a.base);path='assets/minecraft/shaders/core/item.vsh';shader=z.read(path).decode();assert 'uniform sampler2D Sampler0;' not in shader
 shader=shader.replace('void main() {','''uniform sampler2D Sampler0;
uvec3 cimReadData(ivec2 p) { return uvec3(round(texelFetch(Sampler0,p,0).rgb*255.0)); }
float cimWord(uint a,uint b,uint c,uint d){return uintBitsToFloat(a|(b<<8u)|(c<<16u)|(d<<24u));}
vec3 cimRotate(vec3 v,vec3 axis,float angle){float c=cos(angle),s=sin(angle);return v*c+cross(axis,v)*s+axis*dot(axis,v)*(1.0-c);}
void main() {''')
 at=shader.index('    cimCrackStage =');shader=shader[:at]+'''    vec3 cimPosition=Position,cimNormal=Normal;vec4 cimColor=Color;vec2 cimUv=UV0;ivec2 cimLight=UV2;
    if(mark.r==173){
        ivec2 extent=textureSize(Sampler0,0);ivec2 p=ivec2(floor(UV0*vec2(extent)));
        if(all(equal(cimReadData(p),uvec3(249,57,196))) && all(equal(cimReadData(p+ivec2(12,0)),uvec3(62,184,10)))){
            // One explicit fetch per RGB record, not four redundant reads per float.
            uvec3 b0=cimReadData(p+ivec2(1,0)),b1=cimReadData(p+ivec2(2,0)),b2=cimReadData(p+ivec2(3,0)),b3=cimReadData(p+ivec2(4,0));
            uvec3 b4=cimReadData(p+ivec2(5,0)),b5=cimReadData(p+ivec2(6,0)),b6=cimReadData(p+ivec2(7,0)),b7=cimReadData(p+ivec2(8,0));
            uvec3 b8=cimReadData(p+ivec2(9,0)),b9=cimReadData(p+ivec2(10,0)),b10=cimReadData(p+ivec2(11,0));
            vec3 local=vec3(cimWord(b0.r,b0.g,b0.b,b1.r),cimWord(b1.g,b1.b,b2.r,b2.g),cimWord(b2.b,b3.r,b3.g,b3.b));
            vec2 originalUvDelta=vec2(cimWord(b4.r,b4.g,b4.b,b5.r),cimWord(b5.g,b5.b,b6.r,b6.g));
            vec3 originalNormal=vec3(cimWord(b6.b,b7.r,b7.g,b7.b),cimWord(b8.r,b8.g,b8.b,b9.r),cimWord(b9.g,b9.b,b10.r,b10.g));
            vec3 axis=vec3(ivec3(cimReadData(p+ivec2(13,0)))-ivec3(128))/127.0;
            uvec3 info=cimReadData(p+ivec2(14,0));int corner=int(info.r);
            vec3 carrier=vec3(corner>=2?0.5:-0.5,(corner==0||corner==3)?0.5:-0.5,0.5);
            float speed=float(mark.g-128)*0.5,phase=float(mark.b)*360.0/256.0;
            float angle=radians(mod(phase+GameTime*1200.0*speed,360.0));
            cimPosition+=cimRotate(local,axis,angle)-carrier;
            cimNormal=cimRotate(originalNormal,axis,angle);
            cimColor=vec4(1.0);cimLight=ivec2(info.gb);cimUv=(vec2(p)+originalUvDelta)/vec2(extent);
        }
    }
'''+shader[at:]
 for old,new in [('cimProjectedPosition = Position -','cimProjectedPosition = cimPosition -'),('cimProjectedNormal = Normal;','cimProjectedNormal = cimNormal;'),('vec4(Position, 1.0)','vec4(cimPosition, 1.0)'),('distance(Position)','distance(cimPosition)'),('Normal, Color);','cimNormal, cimColor);'),('texCoord0 = UV0;','texCoord0 = cimUv;'),('sample_lightmap(Sampler2, UV2)','sample_lightmap(Sampler2, cimLight)')]:assert old in shader;shader=shader.replace(old,new)
 png=io.BytesIO();atlas.save(png,format='PNG');new={'assets/c-imagine/models/cim_client_exact/geometry.json':json.dumps(model,separators=(',',':')).encode(),'assets/c-imagine/items/cim_client_exact/geometry.json':json.dumps(node,separators=(',',':')).encode(),'assets/c-imagine/textures/block/cim_client_exact/geometry.png':png.getvalue(),path:shader.encode()}
 with zipfile.ZipFile(a.output,'w',zipfile.ZIP_DEFLATED)as out:
  for k in z.namelist():
   if k not in new:out.writestr(k,z.read(k))
  for k,v in new.items():out.writestr(k,v)
 report={'sourceBytes':inst['instanceBytes'],'sourceMesh':mesh['vertices'],'sourceIndexHash':mesh['indices'],'sourceShader':inst['vertexShader'],'originalSourceSpritesPixelExact':len(sprites),'sourceFaces':quads,'sourceVertices':n,'sourceNondegenerateTriangles':triangles,'sourceDegenerateTrianglesPreserved':quads*2-triangles,'maxMetadataPositionRoundTrip':maxposerr,'maxMetadataUvRoundTripTexels':maxuverr,'sourceRotation':q,'sourceAxis':axis,'sourceSpeedDegPerSec':speed,'sourceOffsetDeg':phase,'sourceLight':light,'tintColor':(173<<16)|(sc<<8)|pc,'targetCarrierRotation':[0,0,0,1],'targetVisualMeasured':False,'targetPackSha1':hashlib.sha1(a.output.read_bytes()).hexdigest()};a.output.with_suffix('.json').write_text(json.dumps(report,indent=2));print(report)
if __name__=='__main__':main()
