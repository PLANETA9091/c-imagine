#!/usr/bin/env python3
"""Independent decode of actual source GUI mesh/resource/hover state transport."""
import argparse,hashlib,io,json,math,struct,zipfile
from pathlib import Path
import numpy as np
from PIL import Image

def fp(x):return struct.unpack('<f',struct.pack('<f',x))[0]

def main():
 p=argparse.ArgumentParser();p.add_argument('source',type=Path);p.add_argument('pack',type=Path);p.add_argument('--additional-source',type=Path,action='append',default=[]);p.add_argument('--standalone-screen',action='store_true');p.add_argument('--crosshair-source',type=Path);a=p.parse_args()
 paths=[a.source,*a.additional_source];frames=[{r['sample']:r for l in path.open()if(r:=json.loads(l))['type']=='frame'}for path in paths];menu=next(iter(frames[0].values()))['menu']
 with zipfile.ZipFile(a.pack)as z:
  if a.standalone_screen:
   state=next(iter(frames[0].values()))['nativeScreenState'];profile=next(x for x in json.loads(z.read('assets/cimhud/native-screens.json'))if x['nativeScreenState']==state)
   assert profile['observedFrames']==len(frames[0]) and profile['stableFrames']>=3
   for row in frames[0].values():row['hoveredSlot']=-1;row['slots']=[]
  else:profile=next(x for x in json.loads(z.read('assets/cimhud/native-surfaces.json'))if x['menu']==menu)
  if a.crosshair_source:
   with zipfile.ZipFile(a.crosshair_source)as src:original=src.read('assets/minecraft/textures/gui/sprites/hud/crosshair.png')
   image=Image.open(io.BytesIO(original)).convert('RGBA');mask=profile['crosshairCompensation'];assert image.size==tuple(mask['size'])==(15,15);assert hashlib.sha256(original).hexdigest()==mask['sha256']
   assert mask['rows']==[sum(1<<x for x in range(15)if image.getpixel((x,y))[3])for y in range(15)]
   assert sum(r.bit_count()for r in mask['rows'])==17;assert mask['guiScale']>=1;assert [math.ceil(x/mask['guiScale'])for x in mask['sourceFramebuffer']]==profile['gui']
   chain=json.loads(z.read('assets/c-imagine/post_effect/'+profile['states'][0]['effect'].split(':',1)[1]+'.json'));shader_name=chain['passes'][1]['fragment_shader'].split(':',1)[1];shader=z.read('assets/c-imagine/shaders/'+shader_name+'.fsh').decode();assert 'uint[15]('+','.join(str(v)+'u'for v in mask['rows'])+')' in shader;assert 'const int nativeScale='+str(mask['guiScale'])+';' in shader
   assert 'assets/minecraft/textures/gui/sprites/hud/crosshair.png' not in z.namelist(), 'native normal-game crosshair was globally changed'
  width,height=profile['gui'];tile_size=profile.get('tileSize',16);cols,rows=math.ceil(width/tile_size),math.ceil(height/tile_size)
  first=profile['states'][0]['effect'].split(':',1)[1];prefix=first.rsplit('/',1)[0].replace('/','_')
  raw=Image.open(io.BytesIO(z.read('assets/c-imagine/textures/effect/'+prefix+'_geometry.png'))).convert('RGBA').tobytes()
  atlas=Image.open(io.BytesIO(z.read('assets/c-imagine/textures/effect/'+prefix+'_resources.png'))).convert('RGBA')
  def n(i):return struct.unpack_from('<I',raw,i*4)[0]
  def f(i):return struct.unpack_from('<f',raw,i*4)[0]
  def c(i):return tuple(raw[i*4:(i+1)*4])
  pages={}
  def triangle(i):
   flags=n(i);kind=flags>>4;vs=tuple((f(i+1+7*k),f(i+2+7*k),f(i+3+7*k),c(i+4+7*k),f(i+5+7*k),f(i+6+7*k),c(i+7+7*k))for k in range(3))
   clip=tuple(f(i+22+k)for k in range(4));rect=tuple(n(i+26+k)for k in range(4));wrap=n(i+30);mod=tuple(f(i+31+k)for k in range(4))
   sha=None
   if kind:
    if rect not in pages:
     x,y,w,h=rect;data=atlas.crop((x,y,x+w,y+h)).tobytes();sha=hashlib.sha256(data).hexdigest();folder='native-font-pages'if kind==3 else 'native-item-sprites'if kind in (4,5) else 'native-gui-textures';verified=[path.with_name(folder).joinpath(sha+'.rgba')for path in paths if path.with_name(folder).joinpath(sha+'.rgba').is_file()];assert verified and all(p.read_bytes()==data for p in verified);pages[rect]=sha
    sha=pages[rect]
   out=(flags,vs,clip,sha,wrap,mod)
   if kind in (4,5):out+=(tuple(f(i+35+k)for k in range(15)),)
   return out
  count=0;hovered=set()
  for state in profile['states']:
   row=frames[state.get('sourceRun',0)][state['sourceSample']];assert row['hoveredSlot']==state['hoveredSlot'];hovered.add(row['hoveredSlot']);assert [[s['index'],s['item'],s['count'],s.get('components',{})]for s in row['slots']]==state['slots'];cr=row.get('carried',{'item':'minecraft:air','count':0,'components':{}});assert state['carried']==[cr['item'],cr['count'],cr.get('components',{})];assert state['mouse'] is None or state['mouse']==row['nativeGuiDraws']['mouse']
   if 'nativeIdentity'in profile:
    identity=profile['nativeIdentity'];assert row['menuClass']==identity['menuClass']
    assert [[q['index'],q['slot'],q['owner'],q['slotClass']]for q in row['slots']if q['active']]==identity['slots']
   d=row['nativeGuiDraws'];bs=[(0,b)for b in d['primitives']]+[(1 if b['shader']=='position_tex'else 2,b)for b in d['textureMeshReceipt']['batches']]+[(3,b)for b in d['textMeshReceipt']['batches']];ib=d.get('itemBufferReceipt',{}).get('batches',[]);assert len(bs)+len(ib)==sum(d['textureMeshReceipt']['formats'].values());bs += [(5 if item['shader']=='rendertype_entity_cutout' else 4,{**item,'subOrder':idx,'page':q['page'],'vertices':q['vertices']}) for item in ib for idx,q in enumerate(item['quads'])];bs.sort(key=lambda t:(t[1]['order'],t[1].get('subOrder',0)))
   expected=[[]for _ in range(cols*rows)]
   for kind,b in bs:
    ds=b['drawState'];flags=int(b['depthTest'])+2*int(ds['depthMask'])+4*int(b['blend'])+8*int(ds['blendDstAlpha']==0)+16*kind
    trans=b['drawTransform'];matrix=np.array(trans['projection']).reshape(4,4,order='F')@np.array(trans['modelView']).reshape(4,4,order='F')
    clip=[0.,0.,float(width),float(height)]
    if ds['scissor']:
     sx,sy,sw,sh=ds['scissorBox'];vx,vy,vw,vh=trans['viewport'];clip=[(sx-vx)/vw*width,(vy+vh-sy-sh)/vh*height,(sx+sw-vx)/vw*width,(vy+vh-sy)/vh*height]
    sha=b['page']['sha256']if kind else None;wrap=0 if kind in (0,3,4,5)else int(b['page']['wrapS']==10497)+2*int(b['page']['wrapT']==10497)
    v=[]
    for vert in b['vertices']:
     q=matrix@np.array([*vert[:3],1.]);assert abs(q[3]-1)<1e-6
     uv=vert[7:9]if kind else (0.,0.);light=vert[11:15]if kind in (3,4,5) else [255]*4
     v.append(((q[0]+1)*width/2,(1-q[1])*height/2,q[2],tuple(vert[3:7]),*uv,tuple(light),tuple(vert[15:18])if kind in (4,5) else ()))
    for i in range(0,len(v),4):
     for order in [(0,1,2),(2,3,0)]:
      corners=[v[i+k]for k in order];canon=tuple((fp(k[0]),fp(k[1]),fp(k[2]),k[3],fp(k[4]),fp(k[5]),k[6])for k in corners);t=(flags,canon,tuple(fp(x)for x in clip),sha,wrap,tuple(fp(x)for x in b['shaderColor']));
      if kind in (4,5):t+=(tuple(fp(x)for k in corners for x in k[7])+tuple(fp(x)for d0 in b['lightDirections']for x in d0),)
      for yy in range(max(0,math.floor(max(clip[1],min(k[1]for k in corners))/tile_size)),min(rows-1,math.floor(min(clip[3],max(k[1]for k in corners))/tile_size))+1):
       for xx in range(max(0,math.floor(max(clip[0],min(k[0]for k in corners))/tile_size)),min(cols-1,math.floor(min(clip[2],max(k[0]for k in corners))/tile_size))+1):expected[yy*cols+xx].append(t)
   effect=json.loads(z.read('assets/c-imagine/post_effect/'+state['effect'].split(':',1)[1]+'.json'));assert effect['passes'][1]['uniforms']['SurfaceConfig'][1]['value']==state['frameTable']
   for cell,draws in enumerate(expected):
    ptr=n(state['frameTable']+cell);actual=[triangle(n(ptr+1+i))for i in range(n(ptr))];assert actual==draws, (state['hoveredSlot'],cell);count+=1
  print(f"Exact decoded real surface geometry: {len(profile['states'])} observed state profiles ({len(hovered)} hover IDs), {count} ordered tile lists, {len(pages)} original texture pages.")
if __name__=='__main__':main()
