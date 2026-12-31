#!/usr/bin/env python3
"""Independent portable bit-level Java float remainder validation (CPU)."""
import random,struct,math,json,argparse,pathlib
bits=lambda x:struct.unpack('<I',struct.pack('<f',x))[0]
f=lambda x:struct.unpack('<f',struct.pack('<I',x))[0]
def native(a,b):
 ab=bits(a);bb=bits(b);sign=ab&0x80000000;ax=ab&0x7fffffff;bx=bb&0x7fffffff
 if ax>=0x7f800000 or bx==0 or bx>=0x7f800000:return None
 if ax<bx:return ab
 if ax==bx:return sign
 e=ax>>23;g=bx>>23;am=ax&0x7fffff;bm=bx&0x7fffff
 if e==0:
  e=1
  while am<0x800000:am<<=1;e-=1
 else:am|=0x800000
 if g==0:
  g=1
  while bm<0x800000:bm<<=1;g-=1
 else:bm|=0x800000
 while e>g:
  if am>=bm:am-=bm
  if am==0:return sign
  am<<=1;e-=1
 if am>=bm:am-=bm
 if am==0:return sign
 while am<0x800000:am<<=1;e-=1
 if e>0:return sign|(e<<23)|(am&0x7fffff)
 shift=1-e
 assert shift<=23
 return sign|(am>>shift)
def main():
 p=argparse.ArgumentParser();p.add_argument('out',type=pathlib.Path);a=p.parse_args();rng=random.Random(31);checks=0
 for i in range(500000):
  x=f(rng.getrandbits(32));y=f(rng.getrandbits(32));
  if not math.isfinite(x) or not math.isfinite(y) or y==0:continue
  q=native(x,y);o=bits(math.fmod(x,y));assert q==o,(x,y,q,o);checks+=1
 for i in range(100000):
  ticks=rng.randrange(1728000);speed=f(bits((rng.random()-.5)*128));x=f(bits(ticks*speed));y=360.;assert native(x,y)==bits(math.fmod(x,y));checks+=1
 a.out.write_text(json.dumps({'scope':'CPU proof portable integer-mantissa algorithm mirrors exact f32 remainder, no actual GLSL GPU readback','exactControlCount':checks,'sourceClockMotionControls':100000,'falseMismatches':0},indent=2));print(checks)
if __name__=='__main__':main()
