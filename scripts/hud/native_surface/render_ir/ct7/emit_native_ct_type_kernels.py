#!/usr/bin/env python3
"""Compact native source finite CT texture-index kernels, GLSL330.
The client consumes original raw eight-neighbor context booleans. It does not
consume source-rendered texture index or selected material output.
"""
import argparse,json,pathlib,hashlib
a=argparse.ArgumentParser(description=__doc__);a.add_argument('--source-oracle',type=pathlib.Path,required=True);a.add_argument('--out',type=pathlib.Path,required=True);args=a.parse_args();P=args.source_oracle;D=args.out;D.mkdir(exist_ok=False);r=json.load(P.open());fields=r['sourceOriginalContextMaskFields'];words=[];desc=[];checks=0
for t in r['sourceOriginalTypes']:
 used=sum(1<<fields.index(j)for j in t['sourceOriginalCTContextFields']); vals=t['sourceExactTextureIndexLUT256']; compact={}
 def pack(raw):return sum(((raw>>bit)&1)<<i for i,bit in enumerate(j for j in range(8)if used&(1<<j)))
 for mask in range(256):
  k=pack(mask);assert compact.setdefault(k,vals[mask])==vals[mask];checks+=1
 table=[compact[i]for i in range(len(compact))];offset=len(words)*4
 for j in range(0,len(table),4):words.append(sum(v<<(8*k)for k,v in enumerate(table[j:j+4])))
 desc.append((used,offset,len(table),t['sourceOriginalSheetSize']))
assert checks==2048
# Independent decoded exact original 2048 cases.
for t,(mask,start,n,size)in zip(r['sourceOriginalTypes'],desc):
 for x,y in enumerate(t['sourceExactTextureIndexLUT256']):
  bits=[(x>>j)&1 for j in range(8)if mask&(1<<j)];k=sum(b<<i for i,b in enumerate(bits));assert k<n
  i=start+k;assert (words[i//4]>>(8*(i%4)))&255==y
s='// Generic original finite CT type decoder; source type ordinal and raw eight context bits only.\n'
s+='const uint CIM_NATIVE_CT_TYPE_COUNT='+str(len(desc))+'u;\n'
s+='const uvec4 CIM_NATIVE_CT_TYPE_DESC['+str(len(desc))+']=uvec4['+str(len(desc))+']('+','.join('uvec4('+','.join(str(v)+'u'for v in d)+')'for d in desc)+');\n'
s+='const uint CIM_NATIVE_CT_TABLE_WORDS['+str(len(words))+']=uint['+str(len(words))+']('+','.join(hex(v)+'u'for v in words)+');\n'
s+='bool cimNativeCTTextureIndex(uint type,uint rawMask,out uint index,out uint sheetSize){index=0u;sheetSize=0u;if(type>=CIM_NATIVE_CT_TYPE_COUNT||rawMask>255u)return false;uvec4 d=CIM_NATIVE_CT_TYPE_DESC[int(type)];uint k=0u,b=0u;for(uint j=0u;j<8u;j++){if((d.x&(1u<<j))!=0u){k|=((rawMask>>j)&1u)<<b;b++;}}if(k>=d.z)return false;uint at=d.y+k;index=(CIM_NATIVE_CT_TABLE_WORDS[int(at>>2u)]>>((at&3u)*8u))&255u;sheetSize=d.w;return index<sheetSize*sheetSize;}\n'
(D/'native_finite_ct_type_kernels.glsl').write_text(s); (D/'native_finite_ct_type_kernels_compile.frag').write_text('#version 330 core\n'+s+'out vec4 color;void main(){uint a,b;bool q=cimNativeCTTextureIndex(uint(gl_FragCoord.x)%8u,uint(gl_FragCoord.y)%256u,a,b);color=vec4(q?float(a)/64.:0.);}\n')
proof={'sourceOriginalTypeCount':len(desc),'exactOriginalNativeKernelCases':checks,'compressedOriginalRelevantContextCases':sum(d[2]for d in desc),'packedUint32Words':len(words),'sourceOriginalKernelReceiptSHA256':hashlib.sha256(P.read_bytes()).hexdigest(),'sourceShaderSHA256':hashlib.sha256(s.encode()).hexdigest(),'sourceCurrentWorldOutputTransported':False};(D/'source-compact-native-ct-kernels-proof.json').write_text(json.dumps(proof,indent=2));print(proof)
