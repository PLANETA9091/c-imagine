#!/usr/bin/env python3
"""One original actor geometry bank with original source per-part local BVH forest.
Static-only CIJ1 + CIGD data, native visual admission deliberately unbound.
No posed geometry; one complete original actor retains native quad order, material,
local part bounds and source pose programs (separate raw actor state bridge).
"""
import argparse,pathlib,json,hashlib,struct,importlib.util,math,random
import numpy as np
from PIL import Image
import io
p=argparse.ArgumentParser();p.add_argument('indexedCompiler',type=pathlib.Path);p.add_argument('genericCompiler',type=pathlib.Path);p.add_argument('objectbank',type=pathlib.Path);p.add_argument('sourceFixture',type=pathlib.Path);p.add_argument('palette',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
def mod(path,name):s=importlib.util.spec_from_file_location(name,path);m=importlib.util.module_from_spec(s);s.loader.exec_module(m);return m
m=mod(a.indexedCompiler,'originalIndexed');g=mod(a.genericCompiler,'genericOriginal');orig_bvh=m.bvh
sha=lambda x:hashlib.sha256(x).hexdigest();fb=lambda x:struct.unpack('<I',struct.pack('<f',x))[0];F=lambda x:struct.unpack('<f',struct.pack('<I',x))[0]
pal=json.loads(a.palette.read_bytes())['packetBytes'];inv={b:i for i,b in enumerate(pal)};r=json.loads((a.objectbank/'receipt.json').read_bytes());receipts=[]
def blob(rec):b=(a.objectbank/rec['file']).read_bytes();assert sha(b)==rec['sha256'];return b
def raytri(o,d,tr):
 e=tr[1]-tr[0];f=tr[2]-tr[0];p=np.cross(d,f);det=np.dot(e,p)
 if abs(det)<1.e-12:return None
 inv=1/det;s=o-tr[0];u=np.dot(s,p)*inv
 if u<0 or u>1:return None
 q=np.cross(s,e);v=np.dot(d,q)*inv;t=np.dot(f,q)*inv
 return float(t)if v>=0 and u+v<=1 and t>=.00001 else None
def slab(o,d,lo,hi,cap):
 a=.00001;b=cap
 for k in range(3):
  if abs(d[k])<1e-20:
   if o[k]<lo[k]or o[k]>hi[k]:return False
  else:
   x,y=sorted(((lo[k]-o[k])/d[k],(hi[k]-o[k])/d[k]));a=max(a,x);b=min(b,y)
   if b<a:return False
 return True
for asset in r['assets']:
 Q=np.frombuffer(blob(asset['sourceNeutralQuadWords']),dtype='<u4').reshape(-1,24);D=np.frombuffer(blob(asset['sourcePartBoundsWords']),dtype='<u4').reshape(-1,9);assert len(D)==asset['parts'] and len(Q)==asset['quadCount']
 verts=[];indices=[];ranges=[]
 for i,q in enumerate(Q):
  n=[F(int(x))for x in q[1:4]];assert all(v in(-1.,0.,1.)for v in n);norm=sum((int(v*127)&255)<<(8*k)for k,v in enumerate(n));first=len(verts)
  for j in range(4):v=list(map(int,q[4+j*5:9+j*5]));verts.append(v[:3]+[0]+v[3:]+[0,0,norm])
  indices.extend([[first,first+1,first+2],[first+2,first+3,first]])
 V=np.array(verts,dtype='<u4');IX=np.array(indices,dtype='<u4');assert np.array_equal(V[:,[0,1,2,4,5]],Q[:,4:].reshape(-1,5));assert len(IX)<=128 and len(V)<=384
 for i,d in enumerate(D):
  assert d[0]==i;qstart,n=map(int,d[1:3]);assert n>0 and np.all(Q[qstart:qstart+n,0]==i);ranges.append((qstart*2,n*2,qstart*4,n*4,list(map(int,d[3:]))))
 forest=[];nodes=[];ords=[]
 def forest_bvh(pos,tri):
  for part,(start,count,vstart,vcount,box)in enumerate(ranges):
   n,o=orig_bvh(pos,tri[start:start+count]);root=len(nodes);firstord=len(ords)
   for row in n:
    x=list(row);meta=int(x[6]);x[6]=(meta&0xff000000)|((meta&0xffffff)+firstord)if meta&0x80000000 else meta+root;nodes.append(x)
   ords.extend(start+k for k in o);assert nodes[root][:6]==box
   forest.append([part,root,len(n),start,count,vstart,vcount,firstord,count,*box])
  assert sorted(ords)==list(range(len(tri))) and len(nodes)<=255;return nodes,ords
 m.bvh=forest_bvh
 texsha=asset['originalTextureSHA256'];rawtex=(a.sourceFixture/'textures'/(texsha+'.bin')).read_bytes();assert sha(rawtex)==texsha;im=Image.open(io.BytesIO(rawtex)).convert('RGBA');assert list(im.size)==asset['textureWH'];sprite=(texsha,texsha,(fb(0),fb(0),fb(1),fb(1)),im.size,im.tobytes());meshsha=sha(Q.tobytes());indexsha=sha(IX.tobytes());cap=sha(json.dumps({'actualActorSourceModel':asset['originalModelSHA256'],'nativeOriginalActorTexture':texsha,'originalPoseSSA':asset['sourcePoseSSA']['sha256'],'originalScalarSSA':asset['sourceScalarSSA']['sha256'],'nativeOriginalForest':'CIGD v1'},sort_keys=True).encode());generation=sha(('data-only-unbound-original-actor-forest-'+asset['sourceStaticBankSHA256']).encode());raw,rr=m.encoded_page(V,IX,[sprite],[0]*len(IX),generation,meshsha,indexsha,cap);m.bvh=orig_bvh
 h,vv,ii,mat,sp=g.decode_bank(raw);assert np.array_equal(vv,V)and np.array_equal(ii,IX)and mat==[0]*len(IX)and sp[0][1]==im.tobytes()
 assert h[22]<10000;directory=[0x43494744,1,len(forest),len(nodes),len(ords),int(meshsha[:8],16),int(cap[:8],16),len(raw)+45+75*len(forest)]
 directory.append(m.fnv(directory+[x for row in forest for x in row]));assert all(len(x)==15 for x in forest)
 ext=m.words(directory)+m.words([x for row in forest for x in row]);assert len(raw)+len(ext)==directory[7]<=10000
 # Source-neutral data-only GIK footer remains refused (mode0). No current
 # shader is permitted to treat forest as one rigid source geometry object.
 full=bytearray(16384);full[:len(raw)]=raw;full[len(raw):len(raw)+len(ext)]=ext;full[15600:15800]=g.make_footer(h,0x137,0,cap);pkt=bytes(pal[x]for x in full);assert bytes(inv[x]for x in pkt)==full
 # Exact original BVH forest roots, children and global ordinals; compare
 # per-part nearest ray against source native triangle order independently.
 rng=np.random.default_rng(90091);controls=0;hits=0;pos=V[:,:3].view('<f4').astype('f8');tri=pos[IX]
 for part,row in enumerate(forest):
  _,root,ncount,tstart,tcount,vstart,vcount,ostart,ocount,*box=row;assert sorted(ords[ostart:ostart+ocount])==list(range(tstart,tstart+tcount))
  def walk(o,d):
   stack=[root];best=None
   while stack:
    cur=stack.pop();assert root<=cur<root+ncount;z=nodes[cur];lo=np.array(list(map(F,z[:3])));hi=np.array(list(map(F,z[3:6])));cap=best[0]if best else 32768.
    if not slab(o,d,lo,hi,cap):continue
    meta=z[6]
    if meta&0x80000000:
     off=meta&0xffffff;cnt=((meta>>24)&3)+1;assert ostart<=off and off+cnt<=ostart+ocount
     for t in ords[off:off+cnt]:
      v=raytri(o,d,tri[t]);
      if v is not None and (best is None or v<best[0] or v==best[0]and t>best[1]):best=(v,t)
    else:assert root<=cur+1<meta<root+ncount;stack.extend([meta,cur+1])
   return best
  lo=np.array(list(map(F,box[:3])));hi=np.array(list(map(F,box[3:])));center=(lo+hi)*.5
  for _ in range(256):
   d=rng.normal(size=3);d/=np.linalg.norm(d);o=center+d*3;aim=lo+rng.random(3)*(hi-lo);d=aim-o;d/=np.linalg.norm(d);allhits=[(v,t)for t in range(tstart,tstart+tcount)if(v:=raytri(o,d,tri[t]))is not None];expected=min(allhits,key=lambda x:(x[0],-x[1]))if allhits else None;actual=walk(o,d);assert actual==expected,(part,actual,expected);controls+=1;hits+=actual is not None
 name=asset['sourceStaticBankSHA256'][:16]+'-actor-forest.map';(a.out/name).write_bytes(pkt);receipts.append({'sourceOriginalStaticAsset':asset['sourceStaticBankSHA256'],'sourceNativeModelSHA256':asset['originalModelSHA256'],'sourceOriginalTextureSHA256':texsha,'nativeMapFile':name,'nativeMapSHA256':sha(pkt),'sourceCanonicalVertexWords':V.size,'sourceActualTriangles':len(IX),'sourceOriginalPartCount':len(forest),'geometrySymbols':len(raw),'forestDirectorySymbols':len(ext),'staticEnd':directory[7],'rawActorExtensionStart':10000,'freeSymbolsBeforeRawActorExtension':10000-directory[7],'sourceForestParts':forest,'sourceOriginalTriangleOrderExact':True,'independentSourceLocalRayControls':controls,'independentSourceLocalRayHits':hits,'runtimeVisibleAdmission':False})
rr={'schema':'cim.gik-original-actor-forest.v1','actualSourceOriginalActors':len(receipts),'actualSourceOriginalParts':sum(x['sourceOriginalPartCount']for x in receipts),'actualSourceStaticGeometryFitsOneNativeMapEach':True,'runtimeVisualAdmission':False,'originalActorRawStateExtensionPreservedSpace':True,'actualSourceActorDataPages':receipts};(a.out/'receipt.json').write_text(json.dumps(rr,indent=2));print(json.dumps({k:v for k,v in rr.items()if k!='actualSourceActorDataPages'},indent=2));print([(x['sourceOriginalPartCount'],x['geometrySymbols'],x['staticEnd'],x['independentSourceLocalRayControls']) for x in receipts])
