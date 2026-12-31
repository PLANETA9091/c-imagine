#!/usr/bin/env python3
"""Bind original raw CIME entity state/programs to GIK CIJ1 immutable part bank.
CIGA v1 in GIK footer ABI3/mode3. Material-only diagnostic, not visible source lighting.
No selected output pose/matrix, no source-frame vertices, no per-ID handcoded visuals.
"""
import argparse,hashlib,json,pathlib,struct,uuid
p=argparse.ArgumentParser();p.add_argument('objects',type=pathlib.Path);p.add_argument('meshbank',type=pathlib.Path);p.add_argument('source',type=pathlib.Path);p.add_argument('palette',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
def sha(b):return hashlib.sha256(b).hexdigest()
def fnv(w):
 h=0x811c9dc5
 for x in w:h=((h^x)*0x1000193)&0xffffffff
 return h
def checked(w):return w+[fnv(w)]
def bits(f):return struct.unpack('<I',struct.pack('<f',f))[0]
pal=json.loads(a.palette.read_bytes())['packetBytes'];inv={b:i for i,b in enumerate(pal)};assert len(inv)==192
def enc(w):
 o=[]
 for x in w:
  ds=[]
  for _ in range(5):x,d=divmod(x,192);ds.append(pal[d])
  assert not x;o.extend(ds[::-1])
 return bytes(o)
def read(b,i,n):
 o=[]
 for k in range(n):
  w=0
  for x in b[i+k*5:i+k*5+5]:w=w*192+inv[x]
  assert w<2**32;o.append(w)
 return o
def words(d):
 b=(a.objects/d['file']).read_bytes();assert sha(b)==d['sha256'];return list(struct.unpack('<%dI'%(len(b)//4),b))
r=json.loads((a.objects/'receipt.json').read_bytes());assets={x['sourceStaticBankSHA256']:x for x in r['assets']};mesh=json.loads((a.meshbank/'receipt.json').read_bytes());original=json.loads((a.source/'actual-source-entity-frames.json').read_bytes());orig={(x['sourceUUID'],x['sourceFrame']):x for x in original};rows=[];counts={}
for f in r['frames']:
 asset=assets[f['staticAssetKey']];raw=words(f['rawStateAndEnvironment']);assert len(raw)==118;state,dirs,env=raw[:81],raw[81:96],raw[96:];assert fnv(state[:80])==state[80] and fnv(dirs[:14])==dirs[14] and fnv(env[:21])==env[21]
 o=orig[(f['sourceUUID'],f['sourceFrame'])];assert o['sourceLifetime']==str(uuid.UUID(bytes=struct.pack('>4I',*f['sourceLifetimeWords']))) and o['sourceTypeId']==f['sourceTypeId']
 # Actual original source layer contract, not guessed from texture alpha.
 calls=o['actualNativeRenderBufferCallOrder'];assert len(calls)==1 and all(s in calls[0]['sourceRenderType'] for s in ('entity_cutout_no_cull','blur=false, mipmap=false','cull[false]','lightmap[true]','overlay[true]','depth_test[<=]','no_transparency'))
 rest=words(asset['sourceRestWords']);pose=words(asset['sourcePoseSSA']);scalar=words(asset['sourceScalarSSA']);assert len(rest)==asset['parts']*9 and len(pose)==4*asset['sourcePoseOps'] and len(scalar)==4*asset['sourceScalarOps']
 for bank in mesh['pageReceipts']:
  if not bank['nativeMapFile'].startswith('entity-'+f['staticAssetKey'][:16]+'-part-'):continue
  b=(a.meshbank/bank['nativeMapFile']).read_bytes();assert sha(b)==bank['nativeMapSHA256'];meta=bank['sourceDetail'];part=meta['actualSourcePartId'];assert 0<=part<asset['parts'];assert meta['sourceOriginalModelSHA256']==asset['originalModelSHA256'] and meta['sourceOriginalTextureSHA256']==asset['originalTextureSHA256'];assert sha(struct.pack('<%dI'%len(pose),*pose))==meta['originalSourceRawPoseProgramSHA256'] and sha(struct.pack('<%dI'%len(scalar),*scalar))==meta['originalSourceRawScalarProgramSHA256']
  q=bytearray(b);foot=read(b,15600,40);assert foot[0:2]==[0x4349474b,1] and fnv(foot[:39])==foot[39];assert bank['sourceImmutableGeometryEnd']<=10000
  # Static region follows the fixed CIGA header; no precomputed pose or matrix.
  at=10000;cursor=at+160
  def emit(w):
   global cursor
   start=cursor;z=enc(w);q[start:start+len(z)]=z;cursor+=len(z);return start
  restAt=emit(rest);scalarAt=emit(scalar);poseAt=emit(pose);stateAt=emit(state);dirAt=emit(dirs);envAt=emit(env)
  assert cursor<=15000 and stateAt>poseAt;assert restAt==at+160
  # Native opaque source program identity from source bank/capture, never live owner binding.
  h=checked([0x43494741,1,part,asset['parts'],restAt,scalarAt,asset['sourceScalarOps'],fnv(scalar),asset['sourceScalarResultRegister'],poseAt,asset['sourcePoseOps'],fnv(pose),stateAt,dirAt,envAt,cursor,*f['sourceLifetimeWords'],*state[9:13],o['sourceNativeTypeId']+1,fnv(rest),f['sourceEpoch'],foot[4],int(asset['originalModelSHA256'][:8],16),int(asset['originalTextureSHA256'][:8],16),int(f['originalPageSHA256'][:8],16)])
  assert len(h)==32;q[at:at+160]=enc(h)
  foot[1]=3;foot[6]=f['sourceEpoch'];foot[7:11]=f['sourceLifetimeWords'];foot[11:29]=[0]*18;foot[29:35]=[0,bits(.1),1,2,3,1];foot[36]=o['sourceNativeTypeId']+1;foot[37]=h[30];foot[38]=at;foot[39]=fnv(foot[:39]);q[15600:15800]=enc(foot)
  assert q[:bank['sourceImmutableGeometryEnd']]==b[:bank['sourceImmutableGeometryEnd']] and read(q,at,32)==h and read(q,stateAt,81)==state and read(q,dirAt,15)==dirs and read(q,envAt,22)==env and read(q,restAt,len(rest))==rest and read(q,scalarAt,len(scalar))==scalar and read(q,poseAt,len(pose))==pose
  name=f"{f['sourceUUID']}-{f['sourceFrame']:02d}-part{part:02d}.map";(a.out/name).write_bytes(q);key=(f['sourceUUID'],part);suffix=sha(q[restAt:stateAt]);old=counts.setdefault(key,(suffix,sha(b[:bank['sourceImmutableGeometryEnd']])));assert old==(suffix,sha(b[:bank['sourceImmutableGeometryEnd']]))
  rows.append({'sourceUUID':f['sourceUUID'],'sourceFrame':f['sourceFrame'],'sourceType':f['sourceTypeId'],'sourceTypeNativeId':o['sourceNativeTypeId'],'sourceRuntimeId':o['sourceRuntimeId'],'sourceLifetime':o['sourceLifetime'],'sourceEpoch':f['sourceEpoch'],'sourcePart':part,'sourceStaticBankSHA256':f['staticAssetKey'],'sourceClientClock':state[:4],'sourceRawLightPackedUV2':state[6],'sourceLightRawDirectionsSymbols':[dirAt,75],'sourceLightRawRecipeSymbols':[envAt,110],'nativeMapFile':name,'nativeMapSHA256':sha(q),'originalNeutralBankSHA256':bank['nativeMapSHA256'],'immutableGeometryBytes':bank['sourceImmutableGeometryEnd'],'immutableOriginalPoseProgramsSHA256':suffix,'mutableRawSymbolRange':[stateAt,cursor],'sourceBindingPrefix':h[30],'runtimeVisibleAdmission':False,'sourceLightingAdmission':False,'mode':'GIK ABI3 mode3 original held raw actor, material-only QA candidate, target native not yet run'})
assert len(rows)==84 and len(counts)==14
out={'schema':'cim.gik-original-actor-binding.v1','sourceOriginalActorFrames':len(r['frames']),'sourceOriginalPartBanks':len(counts),'rawPartPages':len(rows),'exactSourceImmGeometryPreserved':sum(x['immutableGeometryBytes'] for x in rows),'sourcePoseRawStateOnly':True,'nativeMapBytes':len(rows)*16384,'rawLightingRecipeSameFrame':True,'productionVisibleAdmission':False,'receipts':rows};(a.out/'receipt.json').write_text(json.dumps(out,indent=2));print(json.dumps({k:v for k,v in out.items()if k!='receipts'},indent=2))
