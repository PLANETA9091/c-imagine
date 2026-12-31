#!/usr/bin/env python3
"""Immutable source root×raw-registry-state finite relation compiler.
No positions, neighbor selection, face output, texture index or world geometry
enter this compiler. Runtime world cell/appearance/BE operands are distinct.
Derived from independently qualified original native CT7 callback rules.
"""
import argparse,json,pathlib
from compile_gik_ct_source_banks import sha,need,enc,dec
P=pathlib.Path
DIRS=((0,-1,0),(0,1,0),(0,0,-1),(0,0,1),(-1,0,0),(1,0,0))
OFFSETS=((0,1),(0,-1),(-1,0),(1,0),(-1,1),(1,1),(-1,-1),(1,-1))
U,N,Y=0,1,2
ROOF,COG,BE,BRASS=12,13,14,15
def tri(v):return U if v is None else Y if v else N
def axis(d):return 1 if d<2 else 2 if d<4 else 0
def side(word,face,j):
    x,y=OFFSETS[j];up=(word>>12)&7;right=(word>>15)&7
    if face&1:right^=1
    if face==0:right^=1;up^=1
    if word&(1<<18):right^=1
    if word&(1<<19):up^=1
    if right>=6 or up>=6:return None,None
    return (right^(x<0)if x else 6,up^(y<0)if y else 6)
def blocker_action(no_block,blocked= N):return 3+tri(no_block)+3*blocked
def base(mode,a,b,f):
    if mode in (3,9):return a[4]!=0 and a[4]==b[4] and bool(a[5]&b[5]&(1<<f))
    return a[1]==b[1] and (mode!=10 or ((a[7]>>1)&3)==((b[7]>>1)&3))
def pillar_property(p,d):
    ax=(p>>1)&3
    if d>5 or ax==axis(d)or ax>2:return False
    if ax==0:k=0 if d==1 else 1 if d==2 else 2 if d==3 else 3
    elif ax==1:k=0 if d==5 else 1 if d==2 else 2 if d==3 else 3
    else:k=3 if d==1 else 0 if d==0 else 1 if d==5 else 2
    return bool(p&(1<<(3+k)))
def pillar(a,b,centerCopy,neighborCopy,blocked,h,v):
    if not(a&1 and b&1)or ((a>>1)&3)>2 or ((b>>1)&3)>2 or h>6 or v>6:return None
    ax=(a>>1)&3
    if ax!=((b>>1)&3)or blocked:return False
    if centerCopy or neighborCopy:return True
    if h<6 and axis(h)!=ax and not pillar_property(a,h):return False
    if v<6 and axis(v)!=ax and (not pillar_property(a,v)or not pillar_property(b,v^1)):return False
    return True
def trapdoor(a,b,h,v):
    if not(a&1 and b&1)or h>6 or v>6:return None
    d=h if h<6 else v;f=(a>>3)&7;z=(b>>3)&7
    if d>5 or not 2<=f<=5 or not 2<=z<=5:return None
    if bool(a&2)!=bool(b&2):return False
    ax=axis(d);fa=axis(f)
    if not a&2:return ax!=1 if (a&4)==(b&4)else ax==1
    return (f==(z^1)and ax==fa)or(f==z and ax!=fa)
def scaffold(a,b,blocked):
    if not(a&1 and b&1):return None
    return not blocked and bool(a&2 and b&2)
def roof_direct(a,b):
    if not a[8]or b[9]>>2 not in (1,2):return None
    bh=b[8]if b[9]>>2==2 else 0x100000
    if not bh:return None
    return a[8]!=1 and bh!=1 and a[8]==bh
def roof_high_static(a,b):
    if a[9]&3!=1:return None
    if b[9]&3 in (2,3):return True
    if not a[8]or not b[8]:return None
    return b[8]>a[8]
def action(mode,a,b,f,h,v,bcopy):
    same=a[1]==b[1];ac,bc=a[7]&255,b[7]&255
    if mode==8:
        d=roof_direct(a,b);return U if d is None else Y if d else ROOF
    if mode==9:
        if a[7]>>8!=9:return U
        ax=(ac>>1)&3
        if ac&8 or ax==axis(f):return blocker_action(True)if base(mode,a,b,f)else N
        if same and b[7]>>8==9 and ((bc>>1)&3)==ax:return Y
        return COG
    if mode==10:
        if not same:return N
        if a[7]>>8!=10 or b[7]>>8!=10:return U
        return blocker_action(True)if base(mode,a,b,f)else N
    if mode in (11,12):
        if mode==11:
            if not same:return N
            if a[7]>>8!=11 or b[7]>>8!=11:return U
            if ((ac>>1)&7)!=((bc>>1)&7):return N
        elif a[0]!=b[0]:return N
        return BE
    if mode==13:return BRASS
    if mode==6:
        if not same:return N
        if a[7]>>8!=6 or b[7]>>8!=6:return U
        return tri(trapdoor(ac,bc,h,v))
    if mode in (5,7):
        if not same:return N
        if a[7]>>8!=mode or b[7]>>8!=mode:return U
        if mode==5:
            x=pillar(ac,bc,bool(a[6]&3),bcopy,False,h,v);y=pillar(ac,bc,bool(a[6]&3),bcopy,True,h,v)
        else:x=scaffold(ac,bc,False);y=scaffold(ac,bc,True)
        return blocker_action(x,tri(y))
    if mode in (1,2,3):return blocker_action(True)if base(mode,a,b,f)else N
    return U
def blocker_enabled(mode,a,f):
    if mode in (2,6,11,12,13):return False
    if mode in (5,10)and ((a[7]>>1)&3)!=axis(f):return False
    if mode==7 and f>=2:return False
    return True
def blocker_match(mode,a,b,f):
    if mode==7:return N if a[1]!=b[1]else tri(scaffold(a[7]&255,b[7]&255,False))
    return tri(base(mode,a,b,f))
def pack_actions(vals):
    need(len(vals)==96 and all(0<=x<16 for x in vals),'source relation action width')
    return b''.join(enc((vals[i]<<8)|(vals[i+1]<<4)|vals[i+2],2)for i in range(0,96,3))
def relation_row(root,a,b):
    mode=root[3];acts=[]
    for f,word in enumerate(root[6:]):
        for j in range(8):
            h,v=side(word,f,j)
            for copy in (False,True):acts.append(U if h is None else action(mode,a,b,f,h,v,copy))
    # Unreachable action operands are canonical unknown, not invented state
    # facts. This allows source registry relation classes to be cached globally.
    block=[blocker_match(mode,a,b,f)if blocker_enabled(mode,a,f)and mode not in (4,8)else U for f in range(6)]
    frontCog=U if mode!=9 or not b[10]&1 else tri(bool(b[10]&2)and((b[10]>>2)&3)==((a[7]>>1)&3))
    roofHigh=tri(roof_high_static(a,b))if mode==8 else U
    above=tri(b[8]>0x100000)if mode==8 and b[8] else U
    return pack_actions(acts)+bytes(block+[roofHigh,above,frontCog])
def type_table(source_types):
    body=bytearray();dir=bytearray()
    for x in source_types:
        req=sum(1<<j for j,k in enumerate(('up','down','left','right','topLeft','topRight','bottomLeft','bottomRight'))if k in x['sourceOriginalCTContextFields']);grid=x['sourceOriginalSheetSize']
        # Source proof contains native all 256 masks. Compact to actual required input bits.
        lut=x['sourceExactTextureIndexLUT256'];bits=[j for j in range(8)if req&(1<<j)]
        data=bytes(lut[sum((v>>i&1)<<j for i,j in enumerate(bits))]for v in range(1<<len(bits)))
        dir.extend(enc(req,2)+bytes([grid])+enc(len(body),2));body.extend(data)
    return bytes(dir+body)
def compile_lut(root,facts,source_types,static_cache=None):
    need(len(root)==12 and root[:2]==[0x435437,4] and facts[:2]==[0x434354,4],'source CT input ABI')
    n=facts[2];need(facts[6]==10+11*n and n<192,'source raw fact registry local capacity')
    rows=[facts[10+11*j:21+11*j]for j in range(n)];center=next(x for x in rows if x[0]==root[2])
    dictionary=[];index={}
    for b in rows:
        rr=static_cache.row(root,center,b)if static_cache is not None else relation_row(root,center,b)
        if rr not in dictionary:dictionary.append(rr)
        index[b[0]]=dictionary.index(rr)
    need(len(dictionary)<192,'source raw relation rows')
    table=type_table(source_types)
    # 12 u24 words. Raw source state row map in sorted source fact order.
    # Row decoder uses raw registered state identity; not cell position.
    rowbase=48+n;typebase=rowbase+73*len(dictionary);end=typebase+len(table)
    blockerMask=sum(1<<f for f in range(6)if blocker_enabled(root[3],center,f))
    head=[0x434c54,1,root[2],root[3],n,len(dictionary),48,rowbase,typebase,end,blockerMask,6]
    return b''.join(enc(x,4)for x in head)+bytes(index[b[0]]for b in rows)+b''.join(dictionary)+table

def main():
 p=argparse.ArgumentParser(description=__doc__)
 for x in ('root-words','raw-facts','native-type-proof','out'):p.add_argument('--'+x,type=P,required=True)
 a=p.parse_args();root=json.loads(a.root_words.read_text());facts=json.loads(a.raw_facts.read_text());types=json.loads(a.native_type_proof.read_text())['sourceOriginalTypes'];b=compile_lut(root,facts,types);a.out.write_bytes(b);print({'symbols':len(b),'sha256':sha(b)})
if __name__=='__main__':main()
