#!/usr/bin/env python3
"""Independent original/new directory and nearest-hit policy checks over actual source map rows; no game/GPU claim."""
import json,pathlib,math,struct,itertools,hashlib,copy
Q=pathlib.Path('/mnt/shared/ntfs-data/CIM-QA-generated'); IR=Q/'client-render-ir-compiler'; M=Q/'sable-moving-source-fixture-v3/moving-source-era-v1'
P=json.loads((Q/'client-map-state-proof/stock-map-state-proof.json').read_bytes())['packetBytes']; inv={x:i for i,x in enumerate(P)}
def u32(a):return a&0xffffffff
def signed(a):return a if a<2**31 else a-2**32
def f32(a):return struct.unpack('>f',struct.pack('>I',a))[0]
def fnv(a):
 h=0x811c9dc5
 for x in a:h=u32((h^x)*0x1000193)
 return h
def read(a,o,n=5):
 v=0
 for x in a[o:o+n]:v=v*192+inv[x]
 return v
def vals(a,o,n):return [read(a,o+i*5) for i in range(n)]
def old_static(m,p,c,w):
 if m[0]>=65536 or not(m[11]|m[12]) or m[5]>128 or m[7]>192 or m[10]!=0xffffffff or m[1:4]!=[0,0,0] or m[13]!=0xdddfbf05:return False
 if c[0]==0 or c[1] or not c[2]:return False
 if w[0]!=0x43494256 or w[1]!=1 or w[11]!=fnv(w[:11]) or w[2]>128:return False
 if w[4]==0xfffffffe:
  if m[5]!=6 or w[2]!=0 or not w[3]&1 or w[3]>=524288 or m[9]!=12:return False
 else:
  if w[3]>128:return False
  if w[4]==0xffffffff:
   if m[5]>8 or w[2]!=0 or w[3]!=0:return False
  elif w[2]==0 or w[3]!=m[5] or w[4]>=w[2]:return False
  if 12+4*w[2]+((w[3]+1)>>1)!=m[9]:return False
 return bounds(p,w)
def old_moving(m,p,c,w):
 if m[0]>=65536 or not(m[11]|m[12]) or m[5]>64 or m[7]>16 or m[10]>=77600 or m[13]!=0x8d465813:return False
 if not c[2] or c[0]==0 or c[0]!=m[10]+1:return False
 if w[0]!=0x43494256 or w[1]!=1 or w[11]!=fnv(w[:11]) or w[2]>128 or w[3]>64:return False
 if w[4]==0xffffffff:
  if m[5]>8 or w[2]!=0 or w[3]!=0:return False
 elif w[2]==0 or w[3]!=m[5] or w[4]>=w[2]:return False
 if 12+4*w[2]+((w[3]+1)>>1)!=m[9]:return False
 return bounds(p,w)
def bounds(p,w):
 lo=list(map(f32,w[5:8]));hi=list(map(f32,w[8:11]));return all(abs(v)<=cap for v,cap in zip(p,(30000000,4096,30000000))) and all(math.isfinite(x) and math.isfinite(y) and -1<=x<=y<=3 for x,y in zip(lo,hi))
def merged(m,p,c,w,moving):
 if m[0]>=65536 or not(m[11]|m[12]):return False
 if moving:
  if m[5]>64 or m[7]>16 or m[10]>=77600 or m[13]!=0x8d465813:return False
 elif m[5]>128 or m[7]>192 or m[10]!=0xffffffff or m[1:4]!=[0,0,0] or m[13]!=0xdddfbf05:return False
 if not c[2] or c[0]==0:return False
 if moving:
  if c[0]!=m[10]+1:return False
 elif c[1]:return False
 if w[0]!=0x43494256 or w[1]!=1 or w[11]!=fnv(w[:11]) or w[2]>128:return False
 if not moving and w[4]==0xfffffffe:
  if m[5]!=6 or w[2]!=0 or not w[3]&1 or w[3]>=524288 or m[9]!=12:return False
 else:
  if w[3]>(64 if moving else 128):return False
  if w[4]==0xffffffff:
   if m[5]>8 or w[2] or w[3]:return False
  elif not w[2] or w[3]!=m[5] or w[4]>=w[2]:return False
  if 12+4*w[2]+((w[3]+1)>>1)!=m[9]:return False
 return bounds(p,w)
def cell(a,h,p):
 xyz=[p[i]-signed(h[3+i]) for i in range(3)]; dx,dy,dz=h[6:9]
 if not all(0<=v<d for v,d in zip(xyz,(dx,dy,dz))):return (0,0,False)
 x,y,z=xyz; idx=read(a,128+((y*dz+z)*dx+x)*h[10],h[10]); off=h[14]+12*idx
 if idx>=h[11]:return (0,0,False)
 aa,bb,dd=read(a,off,4),read(a,off+4,3),read(a,off+7); state=aa&0x1ffff
 return (state,(bb>>4)&15,state>0 and state<=77600 and aa<0x2000000 and bb<65536 and math.isfinite(f32(dd)))
roots=[(IR/'native-visible-resident-actual-edits-partition/tile-000',False),(M/'ordinary',True),(M/'depot',True)]
results=[]; controls=0; mismatches=0
for folder,moving in roots:
 r=json.loads((folder/'cluster-page-receipt.json').read_bytes()); selected=r.get('resident_dispatch',{}).get('expected_offline_programs',{}); old=old_moving if moving else old_static
 for rec in r['receipts']:
  phase=rec['phase']; file=folder/rec.get('file',phase+'.map'); a=file.read_bytes(); assert hashlib.sha256(a).hexdigest()==rec['sha256']; h=vals(a,0,25); assert h[0]==0x43494d43 and h[24]==fnv(h[:24]); selected_rows=selected.get(phase,[])
  accepted=0
  for row in selected_rows:
   i=row['program']; p=row['position']; m=vals(a,h[15]+70*i,14); w=vals(a,h[22]+5*m[8],12); c=cell(a,h,p); assert c[0]==row['nativeStatePlusOne'], (file,row,c)
   x=old(m,p,c,w); y=merged(m,p,c,w,moving); assert x==y; accepted+=x; controls+=1
   # Mutate one original record at a time; original page remains immutable.
   variants=[]
   for k,v in [(0,65536),(5,129),(7,193),(10,0xffffffff if moving else c[0]-1),(13,m[13]^1),(11,0)]:
    z=m.copy(); z[k]=v;variants.append((z,p,c,w))
   for cc in [(0,0,False),(c[0]+1,c[1],True),(c[0],1,True)]: variants.append((m,p,cc,w))
   for k,v in [(0,0),(1,2),(2,129),(3,0),(4,0xfffffffe),(5,0x7f800000),(10,0x7fc00000)]:
    zz=w.copy();zz[k]=v;zz[11]=fnv(zz[:11]); variants.append((m,p,c,zz))
   for mm,pp,cc,ww in variants:
    assert old(mm,pp,cc,ww)==merged(mm,pp,cc,ww,moving),(file,k);controls+=1
  results.append({'actualMap':str(file.relative_to(Q)),'actualRows':len(selected_rows),'admittedOriginalAndMerged':accepted})
# Current original CT7 source resident pages use static sentinel and actual center.
for folder in sorted((Q/'client-random-render-audit-20261231/actual-native-ct7-current-source-resident-maps-v3').glob('block-*')):
 r=json.loads((folder/'receipt.json').read_bytes());file=folder/'baseline.map';a=file.read_bytes();assert hashlib.sha256(a).hexdigest()==r['sourceNativeMapSHA256'];h=vals(a,0,25);assert h[24]==fnv(h[:24]);m=vals(a,h[15],14);p=[signed(h[j])+2 for j in range(3,6)];c=cell(a,h,p);w=vals(a,h[22]+5*m[8],12);assert c[0]==r['sourceRawState']+1
 assert old_static(m,p,c,w)==merged(m,p,c,w,False)==True;controls+=1
 results.append({'actualMap':str(file.relative_to(Q)),'actualRows':1,'admittedOriginalAndMerged':1})
print(json.dumps({'scope':'Actual source page and original/new directory predicate controls; no hardware visual claim','actualPageRows':results,'predicateControls':controls,'mismatch':mismatches},indent=2))
