#!/usr/bin/env python3
"""Typed native binary NBT canonical identity; reorder compound names only.
Preserve root, tags, all payload bytes, lists and positions, fail closed."""
import hashlib,io,struct
LIMIT=262144
def ordered(raw,visual_coords=None):
 if not 4<=len(raw)<=LIMIT:raise ValueError("native compound extent")
 f=io.BytesIO(raw);seen=set()
 def get(n):
  if not 0<=n<=LIMIT:raise ValueError("native tag extent")
  b=f.read(n)
  if len(b)!=n:raise ValueError("native tag truncated")
  return b
 def unsigned():return get(1)[0]
 def utf():return get(struct.unpack(">H",get(2))[0])
 def wutf(b):return struct.pack(">H",len(b))+b
 def count(width):
  n=struct.unpack(">i",get(4))[0]
  if not 0<=n<=LIMIT//max(1,width):raise ValueError("native tag collection extent")
  return n
 def payload(t,depth):
  if depth>64:raise ValueError("native tag nesting")
  if t in (1,2,3,4,5,6):return get({1:1,2:2,3:4,4:8,5:4,6:8}[t])
  if t in (7,11,12):
   w={7:1,11:4,12:8}[t];n=count(w);return struct.pack(">i",n)+get(n*w)
  if t==8:return wutf(utf())
  if t==9:
   k=unsigned();n=count(1)
   if k>12 or k==0 and n:raise ValueError("native list type")
   return bytes([k])+struct.pack(">i",n)+b"".join(payload(k,depth+1) for _ in range(n))
  if t==10:
   c={}
   while (k:=unsigned())!=0:
    if k>12:raise ValueError("native tag type")
    key=utf()
    if key in c:raise ValueError("duplicate native NBT key")
    if depth==0 and visual_coords is not None and key in (b'x',b'y',b'z'):
     axis=(b'x',b'y',b'z').index(key)
     if k!=3 or key in seen:raise ValueError("invalid original entity coordinate")
     actual=struct.unpack(">i",get(4))[0]
     if actual!=visual_coords[axis]:raise ValueError("source entity coordinate mismatch")
     seen.add(key);v=struct.pack(">i",0)
    else:v=payload(k,depth+1)
    c[key]=bytes([k])+wutf(key)+v
   return b"".join(c[k] for k in sorted(c))+b"\x00"
  raise ValueError("unknown native NBT tag")
 if unsigned()!=10:raise ValueError("native root compound")
 result=b"\x0a"+wutf(utf())+payload(10,0)
 if visual_coords is not None and seen!={b'x',b'y',b'z'}:raise ValueError("incomplete original entity coordinates")
 if f.read(1) or len(result)!=len(raw):raise ValueError("native compound tail/cardinality")
 return result
def sha256(raw):return hashlib.sha256(ordered(raw)).hexdigest()

def visual_identity(raw,x,y,z):return hashlib.sha256(ordered(raw,(x,y,z))).hexdigest()
