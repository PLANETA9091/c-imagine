#!/usr/bin/env python3
"""Interoperability decoder for original Voxy 0.2.15 native packed mesh data.
No meshing, mip generation, source shader reconstruction, or geometry creation.
Source Voxy producer must supply actual native mesh buffers and model resources.
Raw bytes retained exactly, typed views are diagnostic only.
"""
import argparse,hashlib,json,random,struct,pathlib,collections
P=pathlib.Path
MASK=lambda n:(1<<n)-1

def signed(x,n):return x-(1<<n) if x&(1<<(n-1)) else x

def section_key(key):
 return {'level':(key>>60)&15,'sectionXYZ':[signed((key>>4)&MASK(24),24),signed((key>>52)&255,8),signed((key>>28)&MASK(24),24)],'reservedLow4':key&15}

def encode_section(level,xyz,reserved=0):
 x,y,z=xyz;assert 0<=level<16 and -2**23<=x<2**23 and -128<=y<128 and -2**23<=z<2**23 and 0<=reserved<16
 return level<<60|(y&255)<<52|(z&MASK(24))<<28|(x&MASK(24))<<4|reserved

def quad(word,model_width=16):
 assert model_width in (16,20);return {'sourceWordUnsigned':word,'sourceFace':word&7,'sourceSpan':[1+((word>>3)&15),1+((word>>7)&15)],'sourcePosition':[(word>>21)&31,(word>>16)&31,(word>>11)&31],'sourceVoxyModelId':(word>>26)&MASK(model_width),'sourceVoxyBiomeId':(word>>46)&511,'sourceVoxyLightId':(word>>55)&255,'sourceReservedBit63':word>>63,'sourceModelExtensionBits':(word>>42)&15}

def aabb(word):return {'sourceMinXYZ':[(word>>(5*i))&31 for i in range(3)],'sourceSizeXYZ':[1+((word>>(15+5*i))&31)for i in range(3)],'sourceReserved2':word>>30}

def geometry_section_metadata(raw):
 assert len(raw)==32;hi,lo,a,p,*c=struct.unpack('<8I',raw);key=(hi<<32)|lo;groups=[(v>>(16*j))&65535 for v in c for j in range(2)];return {'key':key,**section_key(key),'aabb':aabb(a),'quadStart':p,'groupCounts':groups,'totalQuads':sum(groups)}

def source_draw_command(raw):
 assert len(raw)==20;count,instance,first,base,bi=struct.unpack('<IIIiI',raw);return {'indexCount':count,'instanceCount':instance,'firstIndex':first,'baseVertex':base,'baseInstance':bi,'quadStart':base//4 if base>=0 and base%4==0 else None,'quadCount':count//6 if count%6==0 else None}

def model_metadata(raw):
 assert len(raw)==64;v=struct.unpack('<16I',raw);return {'sourceFaceData':list(v[:6]),'sourceFlagsA':v[6],'sourceColorTint':v[7],'sourceCustomId':v[8],'sourceOriginalPadding':list(v[9:])}

def model_tile(model,lod):
 assert 0<=model<65536 and 0<=lod<5;return ((model&255)*48>>lod,(model>>8)*32>>lod,48>>lod,32>>lod)

def selftest():
 r=random.Random(74101)
 for i in range(4096):
  l=r.randrange(5);p=[r.randrange(-2**23,2**23),r.randrange(-128,128),r.randrange(-2**23,2**23)];k=encode_section(l,p);assert section_key(k)=={'level':l,'sectionXYZ':p,'reservedLow4':0}
  f=r.randrange(6);u,v=r.randrange(16),r.randrange(16);x,y,z=[r.randrange(32)for _ in range(3)];m=r.randrange(65536);b=r.randrange(512);light=r.randrange(256);w=f|(u<<3)|(v<<7)|(z<<11)|(y<<16)|(x<<21)|(m<<26)|(b<<46)|(light<<55);q=quad(w);assert q['sourceFace']==f and q['sourceSpan']==[u+1,v+1]and q['sourcePosition']==[x,y,z]and q['sourceVoxyModelId']==m and q['sourceVoxyBiomeId']==b and q['sourceVoxyLightId']==light and quad(w,20)['sourceVoxyModelId']==m
 print('4096 synthetic packed source ABI controls only; no original Voxy runtime or mesh generation implied.')
if __name__=='__main__':selftest()
