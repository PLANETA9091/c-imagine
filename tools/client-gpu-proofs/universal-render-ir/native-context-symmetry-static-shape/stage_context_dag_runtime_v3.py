#!/usr/bin/env python3
"""Source-only, deterministic optional CID3 interpreter extension."""
import argparse,hashlib
from pathlib import Path
BASE='58dd7bad1eb640ea671ac60b43289bef59f7baa2ee6fe15127523209841f0112'
def stage(s):
    def one(a,b):
        nonlocal s
        if s.count(a)!=1:raise ValueError('unexpected prior interpreter source '+a[:50])
        s=s.replace(a,b)
    one('(version!=1u&&version!=2u)','(version!=1u&&version!=2u&&version!=3u)')
    one('(version==2u&&(res0>=payloadWords','((version==2u||version==3u)&&(res0>=payloadWords')
    one(' uint chosen=dirCount;',' uint chosen=dirCount,coordinateCode=136u; // identity: 0 | 1<<3 | 2<<6')
    one('''if(!cimCtxDagGet(h,payloadBase,payloadWords,dirOff+d*6u,sourceFace)||sourceFace>=6u)return false;
   if(sourceFace==uint(sourceDirection)){if(chosen!=dirCount)return false;chosen=d;}''','''if(!cimCtxDagGet(h,payloadBase,payloadWords,dirOff+d*6u,sourceFace))return false;
   uint o=sourceFace,transformCode=136u;
   if(version==3u){o=sourceFace&7u;transformCode=sourceFace>>3u;if(transformCode>=512u)return false;}
   if(o>=6u)return false;
   // Validate signed axis permutation before executing any program.
   uvec3 axis=uvec3(transformCode&3u,(transformCode>>3u)&3u,(transformCode>>6u)&3u);
   if(any(greaterThan(axis,uvec3(2u)))||axis.x==axis.y||axis.x==axis.z||axis.y==axis.z)return false;
   if(o==uint(sourceDirection)){if(chosen!=dirCount)return false;chosen=d;coordinateCode=transformCode;}''')
    one(''' if(chosen==dirCount)return false;
 uint codeOff''',''' if(chosen==dirCount)return false;
 ivec3 coordAxis=ivec3(int(coordinateCode&3u),int((coordinateCode>>3u)&3u),int((coordinateCode>>6u)&3u));
 ivec3 coordSign=ivec3((coordinateCode&4u)!=0u?-1:1,(coordinateCode&32u)!=0u?-1:1,(coordinateCode&256u)!=0u?-1:1);
 uint codeOff''')
    one('''v=cimCtxDagStateRow(h,payloadBase,payloadWords,stateOff,stateCount,cell+off);''','''ivec3 sourceOff=ivec3(off[coordAxis.x],off[coordAxis.y],off[coordAxis.z])*coordSign;
      v=cimCtxDagStateRow(h,payloadBase,payloadWords,stateOff,stateCount,cell+sourceOff);''')
    one('''uint q=word>>5u,axis=q&3u;if(axis>=3u)return false;''','''uint q=word>>5u,axis=q&3u;if(axis>=3u||coordinateCode!=136u)return false;''')
    one('||!cimCtxDagGet(h,payloadBase,payloadWords,1u,version)||version!=2u','||!cimCtxDagGet(h,payloadBase,payloadWords,1u,version)||(version!=2u&&version!=3u)')
    return s
def main():
    a=argparse.ArgumentParser();a.add_argument('source',type=Path);a.add_argument('out',type=Path);p=a.parse_args()
    raw=p.source.read_bytes()
    if hashlib.sha256(raw).hexdigest()!=BASE:raise ValueError('prior CID2 interpreter SHA mismatch')
    p.out.write_text(stage(raw.decode()));print(hashlib.sha256(p.out.read_bytes()).hexdigest())
if __name__=='__main__':main()
