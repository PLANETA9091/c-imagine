#!/usr/bin/env python3
"""Actual native source GuiGraphics raw input operator admission.
The native output mesh is independent equivalence oracle only. No final
geometry, screenshot, selected source output pixels or source program name
is dispatched by screen identity. Raw primitive arguments + transform + source
resource identity form the general client operation contract. Refuse missing
dynamic atlas/item/preview/font/post semantic authority explicitly."""
import sys,pathlib,json,math,struct,hashlib,collections
P=pathlib.Path
F=lambda v:struct.unpack('<f',struct.pack('<I',int(v)&0xffffffff))[0]
B=lambda v:struct.unpack('<I',struct.pack('<f',v))[0]
f=lambda v:F(B(v))
def add(a,b):return f(f(a)+f(b))
def mul(a,b):return f(f(a)*f(b))
def pos(m,x,y,z):
 v=[f(x),f(y),f(z),1.0]
 return tuple(add(mul(m[j],v[0]),add(mul(m[j+4],v[1]),add(mul(m[j+8],v[2]),m[j+12])))for j in range(3))
def rgba(c):return bytes((c>>16&255,c>>8&255,c&255,c>>24&255))
def pack(p,a):return struct.pack('<3f',*p)+a
def lower(a):
 op=a['operation'];m=list(map(F,a['poseF32']));v=a['args'];z=v.get('z',0)
 if op=='FILL':
  x1,y1,x2,y2=v['xyxy']
  x1,x2=max(x1,x2),min(x1,x2);y1,y2=max(y1,y2),min(y1,y2)
  colors=[rgba(v['argb'])]*4;coords=[(x1,y1),(x1,y2),(x2,y2),(x2,y1)]
  return 16,b''.join(pack(pos(m,x,y,z),c)for (x,y),c in zip(coords,colors))
 if op=='GRADIENT_NATIVE':
  x1,y1,x2,y2=v['xyxy'];coords=[(x1,y1),(x1,y2),(x2,y2),(x2,y1)]
  ca,cb=rgba(v['argbA']),rgba(v['argbB']);colors=[ca,cb,cb,ca]
  return 16,b''.join(pack(pos(m,x,y,z),c)for (x,y),c in zip(coords,colors))
 if op=='BLIT':
  x1,x2,y1,y2=v['xxyy'];u1,u2,v1,v2=map(F,v['uuvvF32']);coords=[(x1,y1,u1,v1),(x1,y2,u1,v2),(x2,y2,u2,v2),(x2,y1,u2,v1)]
  return 20,b''.join(pack(pos(m,x,y,z),struct.pack('<2f',u,v0))for x,y,u,v0 in coords)
 return None
def sha(x):return hashlib.sha256(x).hexdigest()
def main():
 E=P(sys.argv[1]);out=P(sys.argv[2]);rows=[json.loads(l)for l in (E/'source-api.jsonl').open()];frames={};res={};refusals=collections.Counter();stats=collections.Counter();screens=collections.defaultdict(collections.Counter);examples=[];ops=[]
 for r in rows:
  t=r['type'];a=r.get('args',{})
  if t=='SOURCE_RESOURCE':res[a['id']]=a
  if t=='SOURCE_FRAME_BEGIN':frames[r['frame']]={'screen':r['screen']['class'],'commands':[],'actual':[],'clip':[],'sourceLogical':r['logicalGui'],'sourceScale':r['guiScale'],'viewport':r['actualFramebuffer'],'all':[]}
  if 'order' in r:frames[r['frame']]['all'].append(r)
 for frame,fr in frames.items():
  sc=screens[fr['screen']];sc['actualFrames']+=1
  # Commands are associated with their original native batch in chronological
  # API order. Source native draw-order/mesh only checks the reconstructed bits.
  pending={16:collections.deque(),20:collections.deque()};lastMesh=None;clip=[]
  for r in fr['all']:
   t=r['type'];a=r['args'];order=r['order']
   if t=='GUI_API':
    op=a['operation'];sc['rawApi_'+op]+=1;stats['rawApi_'+op]+=1
    if op=='SCISSOR_PUSH':
     x1,y1,x2,y2=a['args']['xyxy'];q=(x1,y1,x2,y2)
     if clip:
      p=clip[-1];q=(max(x1,p[0]),max(y1,p[1]),min(x2,p[2]),min(y2,p[3]))
     clip.append(q);continue
    if op=='SCISSOR_POP':
     if not clip:refusals['clip_underflow']+=1
     else:clip.pop()
     continue
    lowered=lower(a)
    if lowered is None:
     if op in ('SPRITE_RESOURCE_API','ITEM','ITEM_DECORATION'):refusals['semantic_binding_'+op]+=1
     continue
    stride,data=lowered
    if op=='BLIT':
     source=a['args']['resource'];rec=res.get(source)
     if rec is None:refusals['unbound_original_blit_resource']+=1
     else:
      raw=(E/'raw'/(rec['rawSHA256']+'.bin')).read_bytes();assert sha(raw)==rec['rawSHA256']
    pending[stride].append((order,op,data,a))
   if t=='NATIVE_RAW_MESH':
    stride=a['format']['stride'];mode=a['mode'];shader=a['selectedShader']
    if mode!='QUADS' or stride not in (16,20):continue
    raw=(E/'raw'/(a['rawVertexSHA256']+'.bin')).read_bytes();assert sha(raw)==a['rawVertexSHA256']
    assert len(raw)==stride*a['vertexCount'] and a['vertexCount']%4==0
    # Match exact per-vertex byte output; do not infer missing provider
    # semantic operands from observed vertices. Keep unmatched native draw
    # elements unadmitted (sprite atlas, tooltip, external immediate calls).
    for i in range(0,len(raw),stride*4):
     actual=raw[i:i+stride*4];q=pending[stride]
     if q and q[0][2]==actual:
      so,op,data,rawApi=q.popleft();sc['exact_'+op]+=1;stats['exact_'+op]+=1;stats['nativeExactPrimitiveVertices']+=4
      ops.append(dict(frame=frame,sourceApiOrder=so,nativeMeshOrder=order,sourceRawApi=rawApi,sourceNativeVertexOracleSHA256=sha(actual),sourceNativeShader=shader,originalSourceResourceBound=(op!='BLIT' or rawApi['args']['resource'] in res)))
     else:
      sc['unboundNativeQuad_'+str(shader)]+=1;refusals['unboundNativeQuad_'+str(shader)]+=1
   if t=='NATIVE_SHADER_APPLIED':
    st=a['actualState'];sc['nativeAppliedShader']+=1
    if clip and st['scissor']:
     x1,y1,x2,y2=clip[-1];s=fr['sourceScale'];W,H=fr['viewport'];expected=[int(x1*s),int(H-y2*s),max(0,int((x2-x1)*s)),max(0,int((y2-y1)*s))]
     stats['scissorControls']+=1
     if expected==st['scissorBox']:stats['exactScissorControls']+=1
     else:refusals['native_scissor_transform_unbound']+=1
   if t=='NATIVE_POST_SHADER_APPLIED': sc['nativePostAppliedShader']+=1
  for q in pending.values():
   for order,op,d,a in q:
    refusals['unmatchedRawApi_'+op]+=1
    if len(examples)<8:examples.append((frame,order,op,a))
  if clip:refusals['clip_stack_nonempty']+=1
 for k in ('FILL','GRADIENT_NATIVE','BLIT'):
  assert stats['rawApi_'+k]==stats['exact_'+k]+refusals['unmatchedRawApi_'+k]
 result=dict(schema='CIMG_GENERIC_RAW_PRIMITIVE_ADMISSION_V1',scope='Actual native API operands -> exact native primitive vertex words, no source output geometry transported; screen class is observation label only, never dispatch input.',counts=dict(stats),refusals=dict(refusals),sourceProviderObservations={k:dict(v)for k,v in screens.items()},actualSourceEventSHA256=sha((E/'source-api.jsonl').read_bytes()),sourceNativeTargetRendered=False,explicitMissing=['Runtime Java layout/provider bytecode semantics beyond observed raw API operands', 'Dynamic atlas metadata/native resource binding; raw sprite UV from output prohibited', 'Arbitrary native item/entity GUI 3D model/pose binding and same-frame shader LightTexture', 'General font style/shape/atlas provider beyond previous original native font proofs', 'General native post graph composition and custom shaders', 'Raw original GUI-local input authority; stock shaders cannot poll OS cursor'],unmatchedExamples=examples)
 out.mkdir(exist_ok=True,parents=True);(out/'receipt.json').write_text(json.dumps(result,indent=2));(out/'raw-primitive-admission.json').write_text(json.dumps(ops,indent=2));print(json.dumps({k:v for k,v in result.items()if k not in ('sourceProviderObservations','unmatchedExamples')},indent=2))
if __name__=='__main__':main()
