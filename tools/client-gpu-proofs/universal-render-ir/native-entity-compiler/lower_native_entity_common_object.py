#!/usr/bin/env python3
"""Lossless original native object IR: local primitive bank+source state program.
No final pose, selected hit, source framebuffer, or server-calculated geometry.
Shared runtime geometry/pose/shading execution and visual admission remain separate.
"""
import argparse,hashlib,json,math,pathlib,struct,uuid
p=argparse.ArgumentParser();p.add_argument('source',type=pathlib.Path);p.add_argument('palette',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
def sha(b):return hashlib.sha256(b).hexdigest()
def pack(w):return struct.pack('<%dI'%len(w),*w)
def f(w):return struct.unpack('<f',struct.pack('<I',w))[0]
def bits(x):return struct.unpack('<I',struct.pack('<f',x))[0]
def fnv(w):
 h=0x811c9dc5
 for x in w:h=((h^x)*0x1000193)&0xffffffff
 return h
pal=json.loads(a.palette.read_bytes())['packetBytes'];inv={b:i for i,b in enumerate(pal)};assert len(inv)==192
def word(b,o):
 v=0
 for x in b[o:o+5]:v=v*192+inv[x]
 assert v<=0xffffffff
 return v
def words(b,o,n):return [word(b,o+5*i) for i in range(n)]
def encode(w):
 s=[]
 for x in w:
  row=[]
  for _ in range(5):x,d=divmod(x,192);row.append(pal[d])
  assert not x;s+=row[::-1]
 return bytes(s)
def write(name,data):
 f=a.out/name
 if f.exists():assert f.read_bytes()==data
 else:f.write_bytes(data)
 return {'file':name,'sha256':sha(data),'bytes':len(data)}
r=json.loads((a.source/'entity-cube-page-receipt.json').read_bytes()); assets={};frames=[];qcount=0;cornerCount=0;staticBytes=0
for row in r['items']:
 if not row.get('sourceGeometryProgramAdmitted'):continue
 b=(a.source/row['sourceFile']).read_bytes();assert len(b)==16384 and sha(b)==row['sourcePageSHA256'];h=words(b,0,32);raw=words(b,160,81);assert h[0:2]==[0x43494d45,2] and fnv(h[:31])==h[31] and fnv(raw[:80])==raw[80] and h[29]==1
 assert h[9]==2048 and h[30]==h[9]+h[4]*45 and h[10]==h[30]+h[4]*45 and h[11]==h[10]+h[5]*120
 rest=words(b,h[9],h[4]*9);directory=words(b,h[30],h[4]*9);quads=words(b,h[10],h[5]*24);pose=words(b,h[11],h[12]*4);scalar=words(b,h[14],h[15]*4)
 assert fnv(pose)==h[13] and fnv(scalar)==h[16] and sha(b[2048:15872])==row['sourceStaticBankSHA256']
 # Common raw triangle kernel local geometry uses exact original model units /16.
 # Preserve original global quad index and order, part ownership, original native normal, UV and raw source material.
 canonical=[];actual=[]
 for i in range(h[5]):
  q=quads[i*24:(i+1)*24]; pts=[];cn=q[:4]; assert q[0]<h[4]
  for j in range(4):
   v=q[4+j*5:9+j*5]; xyz=[bits(f(x)*.0625) for x in v[:3]]; assert all(math.isfinite(f(x)) for x in xyz+v[3:]);cn+=xyz+v[3:];pts.append([f(x) for x in xyz]);assert [bits(f(x)*16) for x in xyz]==v[:3]
  canonical+=cn;actual.append((q[0],pts))
 for i in range(h[4]):
  d=directory[i*9:(i+1)*9]; assert d[0]==i and d[1]+d[2]<=h[5]; owned=actual[d[1]:d[1]+d[2]];assert all(part==i for part,_ in owned)
  if owned:
   points=[v for part,verts in owned for v in verts];box=[bits(min(v[k] for v in points)) for k in range(3)]+[bits(max(v[k] for v in points)) for k in range(3)];assert box==d[3:]
 assetKey=row['sourceStaticBankSHA256'];prefix=assetKey[:16];asset={'sourceStaticBankSHA256':assetKey,'originalModelSHA256':row['sourceImmutableModelSHA256'],'originalTextureSHA256':row['sourceTextureSHA256'],'parts':h[4],'quadCount':h[5],'textureWH':h[19:21],'sourceRestWords':write(prefix+'-rest.u32',pack(rest)),'sourcePartBoundsWords':write(prefix+'-directory.u32',pack(directory)),'sourceNeutralQuadWords':write(prefix+'-quads.u32',pack(canonical)),'originalSourceQuadWords':write(prefix+'-original-quads.u32',pack(quads)),'sourcePoseSSA':write(prefix+'-pose.u32',pack(pose)),'sourceScalarSSA':write(prefix+'-scalar.u32',pack(scalar)),'originalLocalMaterialSymbols':write(prefix+'-material.symbols',bytes(inv[x] for x in b[h[18]:h[21]])),'sourceScalarResultRegister':h[17],'sourcePoseOps':h[12],'sourceScalarOps':h[15], 'semanticTags':{'primitive':'ordered native quad (0,1,2)+(2,3,0)','transform':'native per-part local rigid and original actor root; dynamic raw SSA','material':'original native texture/nearest sampler; source cutout/no-cull branch','lighting':'native same-frame entity light directions+packed LightTexture recipe; no terrain AO substitution','depthTie':'original CIME source ordered primitive tie; do not infer terrain order'}}
 if assetKey not in assets:assets[assetKey]=asset;qcount+=h[5];cornerCount+=4*h[5];staticBytes+=sum(x['bytes'] for x in asset.values() if isinstance(x,dict) and 'bytes'in x)
 else:assert assets[assetKey]==asset
 # Distinct lifecycle source raw frame data; no posed verts or pre-evaluated matrices.
 life=words(b,15872,15);env=words(b,16000,22);assert life[0]==0x43494c44 and env[0]==0x43494c4d and fnv(life[:14])==life[14] and fnv(env[:21])==env[21]
 assert life[2:6]==h[23:27] and raw[13:17]==h[23:27];state=pack(raw+life+env);framePrefix=row['sourceUUID']+'-%02d'%row['sourceFrame'];frames.append({'sourceUUID':row['sourceUUID'],'sourceFrame':row['sourceFrame'],'sourceTypeId':row['sourceTypeId'],'sourceLifetimeWords':h[23:27],'staticAssetKey':assetKey,'sourceEpoch':h[2],'sourceCurrentClock':raw[:4],'rawStateAndEnvironment':write(framePrefix+'-state.u32',state),'originalPageSHA256':row['sourcePageSHA256'],'sourceRawFields':81,'sourceNativeLightDirectionFields':15,'sourceNativeLightRecipeFields':22,'targetVisibleAdmitted':False})
 # Exact reconstruction of all used original page regions, preserving layout.
 # Source original bank has zero-symbol padding; canonical geometry remains local.
 out=bytearray([pal[0]]*16384);out[:160]=encode(h);out[160:565]=encode(raw);out[h[9]:h[30]]=encode(rest);out[h[30]:h[10]]=encode(directory);out[h[10]:h[11]]=encode(quads);out[h[11]:h[14]]=encode(pose);out[h[14]:h[18]]=encode(scalar);out[h[18]:h[21]]=b[h[18]:h[21]];out[15872:15947]=encode(life);out[16000:16110]=encode(env)
 assert out==b,('original page reconstruct mismatch',row['sourceFile'],next(i for i in range(16384) if out[i]!=b[i]))
result={'scope':'Lossless common native object data preparation, original exact CIME local geometry and raw source pose/lighting state; no actual shared target kernel or final visual admission','admittedOriginalSourceFrames':len(frames),'distinctOriginalStaticAssets':len(assets),'uniqueSourceQuadRecords':qcount,'uniqueSourceVertexRecords':cornerCount,'exactOriginalMapBytesReconstructed':len(frames)*16384,'rawDynamicStateBytesPerFrame':(81+15+22)*4,'uniqueStaticAssetBytes':staticBytes,'originalSourceRefusals':len(r['items'])-len(frames),'assets':list(assets.values()),'frames':frames}
(a.out/'receipt.json').write_text(json.dumps(result,indent=2));print(json.dumps({k:v for k,v in result.items() if k not in ('assets','frames')},indent=2))
