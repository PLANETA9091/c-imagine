#!/usr/bin/env python3
"""Private native client vertex-channel proof, using an actual source mesh and
source instance payload. The shader receives per-corner local-space position
and original UV metadata from the atlas, and the two representable time-state
fields from native item tint. No per-block world coordinates, screenshot, or
animation replay. Not a complete source-time synchronization or parity proof.
"""
import argparse,copy,hashlib,io,json,math,pathlib,struct,zipfile
from PIL import Image
import numpy as np

def sha(x):return hashlib.sha256(x).hexdigest()
def pack_rgb(img,x,y,data):
 assert len(data)%3==0
 for j in range(len(data)//3):img.putpixel((x+j,y),tuple(data[j*3:j*3+3])+(255,))

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('base',type=pathlib.Path);p.add_argument('model',type=pathlib.Path);p.add_argument('native_positions',type=pathlib.Path);p.add_argument('source',type=pathlib.Path);p.add_argument('output',type=pathlib.Path);p.add_argument('--mesh',required=True);a=p.parse_args()
 # Discover the original shader/payload from a real submitted instance receipt.
 chosen=None
 for l in (a.source/'instances.jsonl').open():
  row=json.loads(l)
  for i in row.get('nativeOwnedInstances',[]):
   if i['vertexShader']!='create:instance/rotating.vert' or not i['submitted']:continue
   if not any(m['vertices']==a.mesh for m in i['meshes']):continue
   raw=(a.source/'instance-blobs'/(i['instanceBytes']+'.bin')).read_bytes();assert sha(raw)==i['instanceBytes']
   names={e['name']:e['offset'] for e in i['layout']};rotation=struct.unpack_from('<4f',raw,names['rotation']);speed=struct.unpack_from('<f',raw,names['speed'])[0];offset=struct.unpack_from('<f',raw,names['offset'])[0];axis=struct.unpack_from('<3b',raw,names['axis']);color=struct.unpack_from('<4B',raw,names['color']);assert color==(255,255,255,255)
   if speed:chosen=(i,rotation,speed,offset,axis);break
  if chosen:break
 assert chosen,'no actual changing source instance'
 i,q,speed,phase,axis=chosen;speedCode=round(speed*2)+128;phaseCode=round((phase%360)*256/360)%256
 assert 0<=speedCode<=255 and speed==(speedCode-128)/2 and phase%360==phaseCode*360/256
 assert math.isclose(sum(v*v for v in q),1,abs_tol=1e-5) and sum(x*x for x in axis)==127**2
 # Exact target native original model from pack, same face positions and UVs.
 model=json.loads(a.model.read_text());native=json.loads(a.native_positions.read_text());assert len(native)==len(model['elements']);z=zipfile.ZipFile(a.base);sheets={e['faces']['south']['texture'][1:] for e in model['elements']};assert len(sheets)==1
 ref=model['textures'][sheets.pop()];ns,path=ref.split(':');original=Image.open(io.BytesIO(z.read(f'assets/{ns}/textures/{path}.png'))).convert('RGBA');w,h=original.size
 # The original rendered sheet is copied pixel-exact to the new sprite. The
 # separate data region contains four metadata corner records per native face.
 width=2**math.ceil(math.log2(w+512));tiles=(width-w)//32;rows=math.ceil(len(native)/tiles);height=2**math.ceil(math.log2(max(h,rows*8)));assert tiles>0 and rows*8<=height
 atlas=Image.new('RGBA',(width,height),(0,0,0,255));atlas.paste(original,(0,0));assert atlas.crop((0,0,w,h)).tobytes()==original.tobytes();qxyz=np.array(q[:3]);qw=q[3]
 def rotate(v):return v+2*np.cross(qxyz,np.cross(qxyz,v)+qw*v)
 for idx,(e,positions) in enumerate(zip(model['elements'],native)):
  face=e['faces']['south'];assert face.get('rotation',0)==0;u0,v0,u1,v1=face['uv'];uv=[(u0,v0),(u0,v1),(u1,v1),(u1,v0)]
  x=w+(idx%tiles)*32+1;y=(idx//tiles)*8+1
  corners=[(x,y),(x,y+4),(x+16,y+4),(x+16,y)]
  for (mx,my),pos,(u,v) in zip(corners,positions,uv):
   local=rotate(np.array(pos)-.5);origX=u*w/16;origY=v*h/16
   payload=struct.pack('<5f',*local,origX-mx,origY-my)+b'\0'
   pack_rgb(atlas,mx,my,b'\xf9\x39\xc3'+payload+b'\x3e\xb8\x09'+bytes((k+128 for k in axis)))
  face['uv']=[(x+.5)*16/width,(y+.5)*16/height,(x+16+.5)*16/width,(y+4+.5)*16/height];face['texture']='#data';face['tintindex']=0
 model['textures']={'data':'c-imagine:block/cim_client_vertex/geometry','particle':model['textures']['particle']}
 # Native shader location and original base behaviour preserved except for a
 # double-signature metadata record with dedicated tint escape byte.
 shaderPath='assets/minecraft/shaders/core/item.vsh';shader=z.read(shaderPath).decode();assert 'uniform sampler2D Sampler0;' not in shader
 shader=shader.replace('void main() {','''uniform sampler2D Sampler0;
uvec3 cimReadData(ivec2 p) { return uvec3(round(texelFetch(Sampler0,p,0).rgb*255.0)); }
uint cimByte(ivec2 p,int b){ return cimReadData(p+ivec2(1+b/3,0))[b%3]; }
float cimFloat(ivec2 p,int i){int b=i*4;return uintBitsToFloat(cimByte(p,b)|(cimByte(p,b+1)<<8u)|(cimByte(p,b+2)<<16u)|(cimByte(p,b+3)<<24u));}
vec3 cimRotate(vec3 v,vec3 axis,float angle){float c=cos(angle),s=sin(angle);return v*c+cross(axis,v)*s+axis*dot(axis,v)*(1.0-c);}
void main() {''')
 needle='    cimCrackStage =';at=shader.index(needle);shader=shader[:at]+'''    vec3 cimPosition=Position, cimNormal=Normal; vec4 cimColor=Color; vec2 cimUv=UV0;
    if(mark.r==173){
        ivec2 extent=textureSize(Sampler0,0);ivec2 p=ivec2(floor(UV0*vec2(extent)));
        if(all(equal(cimReadData(p),uvec3(249,57,195))) && all(equal(cimReadData(p+ivec2(8,0)),uvec3(62,184,9)))){
            vec3 local=vec3(cimFloat(p,0),cimFloat(p,1),cimFloat(p,2));
            vec3 axis=vec3(ivec3(cimReadData(p+ivec2(9,0)))-ivec3(128))/127.0;
            float speed=float(mark.g-128)*0.5, phase=float(mark.b)*360.0/256.0;
            float angle=radians(mod(phase+GameTime*1200.0*speed,360.0));
            cimPosition+=cimRotate(local,axis,angle)-local;
            cimNormal=cimRotate(Normal,axis,angle);
            cimColor=vec4(1.0);cimUv=(vec2(p)+vec2(cimFloat(p,3),cimFloat(p,4)))/vec2(extent);
        }
    }
'''+shader[at:]
 for old,new in [('cimProjectedPosition = Position -','cimProjectedPosition = cimPosition -'),('cimProjectedNormal = Normal;','cimProjectedNormal = cimNormal;'),('vec4(Position, 1.0)','vec4(cimPosition, 1.0)'),('distance(Position)','distance(cimPosition)'),('Normal, Color);','cimNormal, cimColor);'),('texCoord0 = UV0;','texCoord0 = cimUv;')]:assert old in shader;shader=shader.replace(old,new)
 png=io.BytesIO();atlas.save(png,format='PNG');node={'model':{'type':'minecraft:model','model':'c-imagine:cim_client_vertex/geometry','tints':[{'type':'minecraft:custom_model_data','index':0,'default':(173<<16)|(speedCode<<8)|phaseCode}]}}
 new={'assets/c-imagine/models/cim_client_vertex/geometry.json':json.dumps(model,separators=(',',':')).encode(),'assets/c-imagine/items/cim_client_vertex/geometry.json':json.dumps(node,separators=(',',':')).encode(),'assets/c-imagine/textures/block/cim_client_vertex/geometry.png':png.getvalue(),shaderPath:shader.encode()}
 with zipfile.ZipFile(a.output,'w',zipfile.ZIP_DEFLATED)as out:
  for path in z.namelist():
   if path not in new:out.writestr(path,z.read(path))
  for k,v in new.items():out.writestr(k,v)
 report={'sourceBytes':i['instanceBytes'],'sourceMesh':a.mesh,'sourceShader':i['vertexShader'],'originalSheetPixelExact':True,'nativeFaces':len(native),'metadataRecords':len(native)*4,'atlasSize':[width,height],'originalSheetSize':[w,h],'sourceRotation':q,'sourceAxis':axis,'sourceSpeedDegPerSec':speed,'sourceOffsetDeg':phase,'tintColor':(173<<16)|(speedCode<<8)|phaseCode,'clock':'vanilla GameTime mod 24000 ticks; source sync not established','targetVisualMeasured':False,'targetPackSha1':hashlib.sha1(a.output.read_bytes()).hexdigest()};a.output.with_suffix('.json').write_text(json.dumps(report,indent=2));print(report)
if __name__=='__main__':main()
