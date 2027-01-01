#!/usr/bin/env python3
"""Collapse repeated original source rank reads at CT selector and terrain
coverage callsites. Integer-only grouping; exact raw words, order and all
previous semantic/refusal predicates retained. No driver timing/visual claim."""
import argparse,pathlib,re,hashlib,zipfile,subprocess,json
P=pathlib.Path;V='assets/minecraft/shaders/core/text.vsh'
def need(x,m):
    if not x:raise ValueError(m)
def once(s,old,new):
    need(s.count(old)==1,'source anchor '+old[:60]);return s.replace(old,new)
def rewrite(s):
    old=''' selected=false;ordinal=0u;uint magic,abi,op,count,def,rawState,mask,total,res;
 if(len<19u||!cimGikCTRead(raw,origin,base,len,0u,4u,magic)||magic!=0x435247u||
 !cimGikCTRead(raw,origin,base,len,4u,1u,abi)||abi!=1u||
 !cimGikCTRead(raw,origin,base,len,5u,1u,op)||op<1u||op>3u||
 !cimGikCTRead(raw,origin,base,len,6u,1u,count)||count==0u||count>16u||len!=16u+count*3u||
 !cimGikCTRead(raw,origin,base,len,7u,1u,def)||def==0u||def>8u||(def&(def-1u))!=0u||
 !cimGikCTRead(raw,origin,base,len,8u,3u,rawState)||rawState!=state||
 !cimGikCTRead(raw,origin,base,len,11u,3u,mask)||(mask>>count)!=0u||
 !cimGikCTRead(raw,origin,base,len,14u,1u,total)||
 !cimGikCTRead(raw,origin,base,len,15u,1u,res)||res!=0u||
 candidate==0u||candidate>16u||layer==0u||layer>8u||(layer&(layer-1u))!=0u)return false;'''
    new=''' selected=false;ordinal=0u;if(len<19u)return false;
 // Original contiguous base192 symbols. Group only adjacent fields whose
 // total width fits uint32, then decode the identical raw source words.
 uint hd[5];for(uint k=0u;k<5u;k++){
  uint at=k<2u?4u*k:k<4u?8u+3u*(k-2u):14u;
  uint width=k<2u?4u:k<4u?3u:2u;
  if(!cimGikCTRead(raw,origin,base,len,at,width,hd[k]))return false;
 }
 uint magic=hd[0],abi=hd[1]/7077888u,op=(hd[1]/36864u)%192u,count=(hd[1]/192u)%192u,def=hd[1]%192u,rawState=hd[2],mask=hd[3],total=hd[4]/192u,res=hd[4]%192u;
 if(magic!=0x435247u||abi!=1u||op<1u||op>3u||count==0u||count>16u||len!=16u+count*3u||
 def==0u||def>8u||(def&(def-1u))!=0u||rawState!=state||(mask>>count)!=0u||res!=0u||
 candidate==0u||candidate>16u||layer==0u||layer>8u||(layer&(layer-1u))!=0u)return false;'''
    s=once(s,old,new)
    s=once(s,'''  uint leaf,policy,weight;
  if(!cimGikCTRead(raw,origin,base,len,16u+3u*i,1u,leaf)||leaf==0u||leaf>16u||
  !cimGikCTRead(raw,origin,base,len,17u+3u*i,1u,policy)||policy>8u||
  !cimGikCTRead(raw,origin,base,len,18u+3u*i,1u,weight)||weight==0u)return false;''','''  uint rawRow;if(!cimGikCTRead(raw,origin,base,len,16u+3u*i,3u,rawRow))return false;
  uint leaf=rawRow/36864u,policy=(rawRow/192u)%192u,weight=rawRow%192u;
  if(leaf==0u||leaf>16u||policy>8u||weight==0u)return false;''')
    s=once(s,'''bool cimGklCell(CimGkl g,ivec3 cell,out uint state,out uint sky,out uint blockLight,out uint properties,out float shade){''','''bool cimGklRawFactWords(CimGkl g,uint index,out uvec3 fields){
    if(index==0u||index>=g.count)return false;
    uint at=g.dict+12u*index;
    for(uint k=0u;k<3u;k++){
        uint off=k==0u?0u:k==1u?4u:7u,width=k==0u?4u:k==1u?3u:5u,raw;
        if(!cimGklWord(at+off,width,raw))return false;fields[int(k)]=raw;
    }
    return true;
}
bool cimGklCell(CimGkl g,ivec3 cell,out uint state,out uint sky,out uint blockLight,out uint properties,out float shade){''')
    # Both original functions use identical raw fact words and constraints.
    s=once(s,'''    uint at=uint((p.y*5+p.z)*5+p.x),index,raw;
    if(!cimGklWord(g.cell+at,1u,index)||index==0u||index>=g.count)return false;
    at=g.dict+12u*index;
    uint shadeBits;
    if(!cimGklWord(at,4u,raw)||!cimGklWord(at+4u,3u,properties)||
       !cimGklWord(at+7u,5u,shadeBits)||raw>=33554432u||properties>65535u)return false;''','''    uint at=uint((p.y*5+p.z)*5+p.x),index;
    if(!cimGklWord(g.cell+at,1u,index)||index==0u||index>=g.count)return false;
    uvec3 fields;if(!cimGklRawFactWords(g,index,fields))return false;
    uint raw=fields.x,shadeBits=fields.z;properties=fields.y;
    if(raw>=33554432u||properties>65535u)return false;''')
    s=once(s,'''    uint raw,pr,s;
    if(i==0u||i>=g.count||!cimGklWord(g.dict+12u*i,4u,raw)||
       !cimGklWord(g.dict+12u*i+4u,3u,pr)||!cimGklWord(g.dict+12u*i+7u,5u,s))return false;''','''    uvec3 fields;if(!cimGklRawFactWords(g,i,fields))return false;
    uint raw=fields.x,pr=fields.y,s=fields.z;''')
    s=once(s,'''            uvec3 p;uint rgba,packedUV;
            for(uint j=0u;j<3u;j++)if(!cimGklNativeAttr(h,ids[k],j,p[j]))return false;
            vec3 v=uintBitsToFloat(p);
            if(any(isnan(v))||any(isinf(v))||
               !cimGklNativeAttr(h,ids[k],3u,rgba)||(rgba>>24u)!=255u||
               !cimGklNativeAttr(h,ids[k],7u,packedUV)||(packedUV&65535u)>240u||
               (packedUV>>16u)>240u)return false;
            uint normal;if(dynamicScene&&!cimGklNativeAttr(h,ids[k],8u,normal))return false;''','''            uvec3 p;uint count=dynamicScene?6u:5u;
            // Exact source attributes: XYZ, color, packed UV2, optional normal.
            // One common raw native attribute decoder rather than four cloned
            // callsites. Geometry checks and source normal admission unchanged.
            for(uint j=0u;j<count;j++){
                uint attr=j<4u?j:j+3u,raw;
                if(!cimGklNativeAttr(h,ids[k],attr,raw))return false;
                if(j<3u)p[int(j)]=raw;
                else if(j==3u&&(raw>>24u)!=255u)return false;
                else if(j==4u&&((raw&65535u)>240u||(raw>>16u)>240u))return false;
            }
            vec3 v=uintBitsToFloat(p);
            if(any(isnan(v))||any(isinf(v)))return false;''')
    s=once(s,'''        uint face,bits,tint;
        if(!cimGklWord(g.meta+q*15u,5u,face)||face>5u||
           !cimGklQuadFlags(g.meta,2u*q,bits)||
           !cimGklWord(g.meta+q*15u+10u,5u,tint)||tint!=0xffffffu)return false;''','''        uvec3 meta;
        for(uint i=0u;i<3u;i++){uint raw;if(!cimGklWord(g.meta+q*15u+5u*i,5u,raw))return false;meta[int(i)]=raw;}
        uint face=meta.x,bits=meta.y,tint=meta.z;
        if(face>5u||bits>=512u||((bits>>4u)&7u)>6u||((bits&4u)!=0u&&(bits&256u)!=0u)||tint!=0xffffffu)return false;''')
    return s
def tokens(s):
    return re.sub(r'\s+','',re.sub(r'//[^\n]*','',re.sub(r'/\*.*?\*/','',s,flags=re.S)))
def main():
    p=argparse.ArgumentParser(description=__doc__)
    for n in ('base','expanded','out'):p.add_argument(n,type=P)
    a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False);pack=a.out/'CIM-GIK-RANK-ORIGINAL-VOXY-QA.zip'
    with zipfile.ZipFile(a.base)as z,zipfile.ZipFile(pack,'w')as w:
        for i in z.infolist():
            b=z.read(i);w.writestr(i,rewrite(b.decode()).encode() if i.filename==V else b)
    links=[];unchanged=[]
    for vv in sorted(a.expanded.glob('text-*.vert')):
        ff=vv.with_suffix('.frag');ov=a.out/vv.name;of=a.out/ff.name;i=int(vv.stem.split('-')[-1])
        ov.write_text(rewrite(vv.read_text()));of.write_bytes(ff.read_bytes())
        x=subprocess.run(['glslangValidator','-l',str(ov),str(of)],text=True,capture_output=True)
        (a.out/(vv.stem+'.link.log')).write_text(x.stdout+x.stderr);need(x.returncode==0,'native offline link '+str(i));links.append(i)
        if i in (1,2,3,4,5,6,11,12):
            need(tokens(subprocess.check_output(['glslangValidator','-E',str(vv)],text=True))==tokens(subprocess.check_output(['glslangValidator','-E',str(ov)],text=True)),'unaffected variant changed');unchanged.append(i)
    with zipfile.ZipFile(a.base)as z,zipfile.ZipFile(pack)as w:
        need([n for n in z.namelist()if z.read(n)!=w.read(n)]==[V],'unrelated entry change')
    report={'schema':'cim.native-source-grouped-word-reads.v1','baseSHA1':hashlib.sha1(a.base.read_bytes()).hexdigest(),'packSHA1':hashlib.sha1(pack.read_bytes()).hexdigest(),'packSHA256':hashlib.sha256(pack.read_bytes()).hexdigest(),'offlineNativeLinks':sorted(links),'unrelatedNativeVariantsTokenExact':sorted(unchanged),'sourceSelectorDecodeCallsitesBefore':12,'sourceSelectorDecodeCallsitesAfter':2,'terrainCoverageAttributeCallsitesBefore':4,'terrainCoverageAttributeCallsitesAfter':1,'originalF32ArithmeticUnchanged':True,'actualNativeDriverVisualAndLinkTimingQualified':False}
    (a.out/'receipt.json').write_text(json.dumps(report,indent=2)+'\n');print(json.dumps(report))
if __name__=='__main__':main()
