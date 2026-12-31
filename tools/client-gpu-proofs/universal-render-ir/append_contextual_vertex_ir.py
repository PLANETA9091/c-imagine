#!/usr/bin/env python3
"""Append original actual contextual visible quad programs to existing generic
native vertex IR. Prior quad/model/palette IDs preserved, new immutable
generation only. Final source lighting/tint input and context selection separate.
No original asset binary is intended for publication.
"""
import argparse,pathlib,json,math,hashlib,struct,array,shutil
from PIL import Image
from compile_resource_ir import load,write,file_sha
from compile_native_geometry_bvh import word
U24=0xffffff
def pack32(values):
 b=b''.join(struct.pack('<I',x)for x in values);b+=bytes((-len(b))%3)
 return [int.from_bytes(b[i:i+3],'little')for i in range(0,len(b),3)]
def unpack32(values,n):
 b=b''.join(int(x).to_bytes(3,'little')for x in values);assert not any(b[n*4:]);return struct.unpack('<'+'I'*n,b[:n*4])
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('base',type=pathlib.Path);p.add_argument('context',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 m=load(a.base/'manifest.json');ctx=load(a.context/'contextual-program-receipt.json');assert ctx['source_geometry_manifest_sha']==file_sha(a.base/'manifest.json') and not ctx['refused_contexts']
 raw=(a.base/'geometry.u24').read_bytes();assert file_sha(a.base/'geometry.u24')==m['files']['geometry.u24']
 layout=m['layout'];order=sorted(layout['tables'],key=lambda k:layout['tables'][k]['start'])
 tbl={k:array.array('I',(word(raw,i)for i in range(layout['tables'][k]['start'],layout['tables'][k]['start']+layout['tables'][k]['texels'])))for k in order}
 initial={k:len(v)for k,v in tbl.items()}
 oldModel=m['nativeProgramCount'];oldQuad=m['nativeQuadCount']
 programs=load(a.base/'programs.json');sprites=load(a.base/'sprites.json');sprslot={r['nativeSpriteId']:r['denseSlot']for r in sprites}
 assert len(programs)==oldModel
 positions=[unpack32(tbl['positions'][i:i+4],3)for i in range(0,len(tbl['positions']),4)]
 uv=[unpack32(tbl['uv'][i:i+3],2)for i in range(0,len(tbl['uv']),3)]
 attr={}
 for k in ('packed_colors','packed_light','packed_normal'):
  info=layout['packedAttributeLayout'][k];s=info['stride']
  attr[k]=[(tbl[k][i]|(info['fixedHighByte']<<24)) if s==1 else unpack32(tbl[k][i:i+s],1)[0]for i in range(0,len(tbl[k]),s)]
 ids={'positions':{x:i for i,x in enumerate(positions)},'uv':{x:i for i,x in enumerate(uv)},**{k:{x:i for i,x in enumerate(v)}for k,v in attr.items()}}
 init_palette={k:len(v)for k,v in ids.items()}
 def palette(k,values,limit):
  d=ids[k]
  if values not in d:
   assert len(d)<limit, ('native palette capacity',k)
   d[values]=len(d)
   if k=='positions':positions.append(values);tbl[k].extend(pack32(values))
   elif k=='uv':uv.append(values);tbl[k].extend(pack32(values))
   else:attr[k].append(values)
  return d[values]
 payloads=load(a.context/'contextual-quad-payloads.json');native_programs=load(a.context/'contextual-programs.json')
 key_slot={};new_payloads={}
 for key,row in sorted(payloads.items()):
  v=row['payload'];spr,bucket,face,layer,shade,tint=v[:6]
  assert spr in sprslot and 0<=bucket<7 and 0<=face<6 and 0<=layer<4 and shade in (0,1) and -1<=tint<=6
  if row['reusedExistingBaseQuad'] is not None:
   i=row['reusedExistingBaseQuad'];assert 0<=i<oldQuad;key_slot[key]=i;continue
  i=len(tbl['quads'])//9;key_slot[key]=i;new_payloads[i]=v
  h=sprslot[spr]|bucket<<12|face<<15|layer<<18|shade<<20|(tint+1)<<21
  q=[h]
  for j in range(4):
   x,y,z,rgba,u,w,l,n=v[6+j*8:6+j*8+8]
   pi=palette('positions',(x,y,z),65536);ui=palette('uv',(u,w),65536)
   ci=palette('packed_colors',rgba,8);li=palette('packed_light',l,8);ni=palette('packed_normal',n,128)
   q.extend((pi|ci<<16|li<<19,ui|ni<<16))
  assert len(q)==9;tbl['quads'].extend(q)
 attrlayout={}
 for k,values in attr.items():
  highs={x>>24 for x in values}
  stride=1 if len(highs)==1 else 2
  attrlayout[k]={'stride':stride,'fixedHighByte':next(iter(highs))if stride==1 else None}
  tbl[k]=array.array('I',(w for x in values for w in ([x&U24]if stride==1 else pack32((x,)))))
 context_slots={};caps=m['templateCapacities']
 for h,prog in sorted(native_programs.items()):
  layer=prog['layer'];qseq=prog['orderedQuadPrograms'];count=len(qseq);assert 0<count<512
  slot=len(programs);context_slots[h]={'modelSlot':slot,'visibleOnly':True,'sourceQuadHasAO':[ao for _,ao in qseq],'originalContextRequired':True}
  counts=[0]*4;counts[layer]=count;offset=len(tbl['references']);refs=[key_slot[k]for k,_ in qseq]
  tbl['references'].extend(refs)
  ao=prog['modelAmbientOcclusion'];tbl['models'].extend((offset,counts[0]|counts[1]<<9|int(ao)<<18,counts[2]|counts[3]<<9))
  templates=[0]*4;templates[layer]=next(c for c in caps if c>=count)
  programs.append({'id':slot,'contextualVisibleProgramHash':h,'ambientOcclusion':ao,'layerCounts':counts,'layerTemplates':templates,'worldProgram':'UNBOUND'})
 # Exact new quad re-expansion and old IDs retained. Context source per-quad AO
 # is separate sidecar and not lost when geometry payload shared.
 def decode_quad(i):
  h,*q=tbl['quads'][i*9:i*9+9];spr=sprites[h&4095]['nativeSpriteId'];v=[spr,(h>>12)&7,(h>>15)&7,(h>>18)&3,(h>>20)&1,((h>>21)&7)-1]
  for j in range(4):
   x,y=q[2*j:2*j+2];v.extend((*positions[x&65535],attr['packed_colors'][(x>>16)&7],*uv[y&65535],attr['packed_light'][(x>>19)&7],attr['packed_normal'][(y>>16)&127]))
  return v
 for key,row in payloads.items():assert decode_quad(key_slot[key])==row['payload']
 # Existing tables whose data representation unchanged must preserve every
 # old source word; attr layout changes still preserve original decoded values.
 for k in ('models','references','quads','positions','uv','source_bounds'):
  oldstart=layout['tables'][k]['start']
  assert all(tbl[k][i]==word(raw,oldstart+i)for i in range(initial[k]))
 for k,values in attr.items():
  old=layout['packedAttributeLayout'][k]
  for i in range(init_palette[k]):
   start=layout['tables'][k]['start']+i*old['stride']
   expected=word(raw,start)|(old['fixedHighByte']<<24) if old['stride']==1 else unpack32([word(raw,start),word(raw,start+1)],1)[0]
   assert values[i]==expected
 byname={};words=array.array('I')
 for k in order:byname[k]={'start':len(words),'texels':len(tbl[k])};words.extend(tbl[k])
 width=layout['width'];height=1<<(max(1,math.ceil(len(words)/width))-1).bit_length();assert height>=layout['height']and height<=2048
 payload=bytearray(len(words)*3)
 for i,w in enumerate(words):
  assert 0<=w<=U24;p0=i*3;payload[p0:p0+3]=int(w).to_bytes(3,'big')
 a.out.mkdir(parents=True,exist_ok=False);(a.out/'geometry.u24').write_bytes(payload)
 Image.frombytes('RGB',(width,height),bytes(payload)+b'\0'*(width*height*3-len(payload))).convert('RGBA').save(a.out/'geometry.png')
 assert Image.open(a.out/'geometry.png').convert('RGB').tobytes()[:len(payload)]==payload
 write(a.out/'programs.json',programs);shutil.copyfile(a.base/'sprites.json',a.out/'sprites.json')
 write(a.out/'contextual-slot-bindings-unbound.json',context_slots)
 rec={'scope':'Append-only native typed geometry capture generation; all prior IDs stable, contextual visible programs unbound/source-only.',
 'base_manifest_sha':file_sha(a.base/'manifest.json'),'context_capture_receipt_sha':file_sha(a.context/'contextual-program-receipt.json'),
 'original_models':oldModel,'new_models':len(programs),'original_quads':oldQuad,'new_quads':len(tbl['quads'])//9,
 'verified_context_payloads':len(payloads),'reused_existing_quad_payloads':sum(i<oldQuad for i in key_slot.values()),'prior_geometry_reference_order_preserved':True,
 'page_dimensions':[width,height],'payload_bytes':len(payload),'payload_sha':file_sha(a.out/'geometry.u24'),'world_programs_bound':0}
 new=dict(m);new.update({'nativeProgramCount':len(programs),'nativeQuadCount':len(tbl['quads'])//9,'sourceContextAppend':rec,'files':{p.name:file_sha(p)for p in (a.out/'geometry.png',a.out/'geometry.u24',a.out/'programs.json',a.out/'sprites.json')},'activation':'NONE: contextual visible actual source programs, world context selection and target visual proof pending'})
 new['layout']=dict(layout,width=width,height=height,texelsUsed=len(words),tables=byname,packedAttributeLayout=attrlayout)
 new['palettes']={'positions':len(positions),'localUV':len(uv),'colors':len(attr['packed_colors']),'bakedLight':len(attr['packed_light']),'packedNormals':len(attr['packed_normal'])}
 write(a.out/'manifest.json',new);write(a.out/'context-append-receipt.json',rec);print(json.dumps(rec,indent=2))
if __name__=='__main__':main()
