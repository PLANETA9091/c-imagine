#!/usr/bin/env python3
"""Optional exact native CIJ1 endpoint-node record fast path. All node bounds,
leaf order, triangle/material/visibility/depth/raster inputs identical. Same
single traversal and pixel decoder; no duplicated ray/lighting branch.
ABI1 arbitrary vertices/BVH remains original. No new varying or sidecar shift.
"""
import argparse,hashlib,json,pathlib,re,subprocess,zipfile
P=pathlib.Path;sha=lambda b:hashlib.sha256(b).hexdigest()
VP='assets/minecraft/shaders/core/text.vsh';FP='assets/minecraft/shaders/core/text.fsh'
def need(b,m):
 if not b:raise ValueError(m)
def once(s,a,b):
 need(s.count(a)==1,'source anchor drift: '+a[:120]);return s.replace(a,b)
def fn(s,n):
 m=re.search(r'\b[A-Za-z_][A-Za-z_0-9]*\s+'+re.escape(n)+r'\s*\([^;{}]*\)\s*\{',s);need(m is not None,'missing '+n);j=m.end();d=1
 while j<len(s)and d:d+=(s[j]=='{')-(s[j]=='}');j+=1
 return s[m.start():j]
def transform(v,f):
 originalV=fn(v,'cimIndexedReadHeader');vv=once(originalV,'w[1]!=1u||w[33]!=fnv','(w[1]!=1u&&w[1]!=2u)||w[33]!=fnv')
 vv=once(vv,'w[10],w[11],w[12],w[13],','w[10],w[11]|(w[1]==2u?32768u:0u),w[12],w[13],');v=once(v,originalV,vv)
 # Original vertex only uses the nodeCount in the existing uint16 pair. If
 # another version has introduced a forest/tree arithmetic lane, compose
 # only after it explicitly handles masked counts.
 need(v.count('h.nodeCount')==1 and 'cimGenericPair(h.colorCount-1u,h.nodeCount)'in v,'other nodeCount consumer; new ABI mapping required')
 orig=fn(f,'cimIndexedNearest');new=once(orig,'uint stack[16],sp=1u;','bool endpointNodes=(h.nodeCount&32768u)!=0u;uint nativeNodeCount=h.nodeCount&32767u;\n    uint stack[16],sp=1u;')
 where=new.index('uint stack[16]');new=new[:where]+new[where:].replace('h.nodeCount','nativeNodeCount')
 old='uint w[7];for(uint j=0u;j<7u;j++)if(!cimOpticalWord(raw,o,h.nodes+35u*node+5u*j,5u,w[j]))return false;'
 replacement='''uint w[7];
        // A certified ABI2 endpoint node carries six exact root-endpoint
        // selections and the original source leaf/child metadata in u16.
        // ABI1 uses the same original full seven-word read.
        for(uint j=0u;j<(endpointNodes?1u:7u);j++){
            uint at=h.nodes+(endpointNodes?3u*node:35u*node+5u*j);
            if(!cimOpticalWord(raw,o,at,endpointNodes?3u:5u,w[j]))return false;
        }
        if(endpointNodes){
            uint code=w[0];if(code>=65536u)return false;
            uvec3 lowBits=floatBitsToUint(h.lo),highBits=floatBitsToUint(h.hi);
            for(uint j=0u;j<6u;j++)w[j]=(code&(1u<<j))!=0u?highBits[int(j%3u)]:lowBits[int(j%3u)];
            if((code&64u)!=0u)w[6]=0x80000000u|(((code>>7u)&3u)<<24u)|((code>>9u)&127u);
            else{if(code>=32768u)return false;w[6]=(code>>7u)&255u;}
        }'''
 new=once(new,old,replacement)
 need(new.count('cimIndexedTriangle(')==orig.count('cimIndexedTriangle(')==1,'duplicate native triangle ray');f=once(f,orig,new)
 # Native ABI1 arbitrary paths and all different source operation modules
 # unchanged, except dispatch now recognizes compact immutable node banks.
 return v,f

def main():
 ap=argparse.ArgumentParser(description=__doc__)
 for n in ('stock','base','out'):ap.add_argument(n,type=P)
 a=ap.parse_args();o=a.out;o.mkdir(parents=True,exist_ok=False)
 with zipfile.ZipFile(a.stock)as stock,zipfile.ZipFile(a.base)as base:
  resources={n:base.read(n)for n in base.namelist()};ov=resources[VP].decode();of=resources[FP].decode();v,f=transform(ov,of);resources[VP]=v.encode();resources[FP]=f.encode()
  def expand(t,stack=()):
   def inc(m):
    n='assets/'+m[1]+'/shaders/include/'+m[2];need(n not in stack,'native include recursion');return expand((resources[n]if n in resources else stock.read(n)).decode(),stack+(n,))
   return re.sub(r'^\s*#include\s+<([^:>]+):([^>]+)>\s*$',inc,t,flags=re.M)
  ve,fe=expand(v),expand(f);oldve,oldfe=expand(ov),expand(of)
  standard=[(),('IS_GUI',),('IS_SEE_THROUGH',),('IS_GRAYSCALE',),('OIT_ALPHA_ONLY',),('IS_GUI','IS_GRAYSCALE'),('IS_SEE_THROUGH','IS_GRAYSCALE'),('RENDERPEARL_DEPTH_IS_ZERO_TO_ONE',)]
  common=('OIT','OIT_WAVELET_RANK 2','OIT_COEFF_COUNT 8','OIT_COEFF_ATTACHMENT_COUNT 2','RENDERPEARL_DEPTH_IS_ZERO_TO_ONE','RENDERPEARL_EXPLICIT_DEPTH_INVARIANCE')
  variants=standard+[common+('OIT_ALPHA_ONLY','OIT_DEPTH_BOUNDS'),common+('OIT_ALPHA_ONLY','OIT_TRANSMITTANCE'),common+('OIT_ACCUMULATE',),common+('OIT_ALPHA_ONLY','OIT_TRANSMITTANCE','OIT_ADDITIVE'),common+('OIT_ACCUMULATE','OIT_ADDITIVE')]
  def inject(t,defs):return t.replace('#version 330\n','#version 330\n'+''.join('#define '+d+(''if ' 'in d else ' 1')+'\n'for d in defs),1)
  preserved=[]
  for i,defs in enumerate(variants):
   vv=o/f'text-{i}.vert';ff=o/f'text-{i}.frag';vv.write_text(inject(ve,defs));ff.write_text(inject(fe,defs));r=subprocess.run(['glslangValidator','-l',str(vv),str(ff)],capture_output=True,text=True);(o/f'text-{i}.link.log').write_text(r.stdout+r.stderr);need(r.returncode==0,'native offline link '+str(i))
   if any(d in defs for d in ('IS_GUI','IS_SEE_THROUGH','IS_GRAYSCALE')):
    oldv=o/f'old-text-{i}.vert';oldf=o/f'old-text-{i}.frag';oldv.write_text(inject(oldve,defs));oldf.write_text(inject(oldfe,defs))
    for t0,t1 in ((oldv,vv),(oldf,ff)):
     p0=subprocess.check_output(['glslangValidator','-E',str(t0)],text=True);p1=subprocess.check_output(['glslangValidator','-E',str(t1)],text=True);need(re.sub(r'\s+','',p0)==re.sub(r'\s+','',p1),'native unrelated preprocessed branch changed')
    preserved.append(i)
  pack=o/'CIM-GENERIC-NATIVE-AXIS-BVH-QA.zip'
  with zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED)as z:
   for n,b in sorted(resources.items()):z.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),b)
  need(all(resources[n]==base.read(n)for n in resources if n not in(VP,FP)),'unrelated resource changed');(o/'text.vsh').write_text(v);(o/'text.fsh').write_text(f)
  r={'scope':__doc__,'packSHA1':hashlib.sha1(pack.read_bytes()).hexdigest(),'packSHA256':sha(pack.read_bytes()),'basePackSHA256':sha(a.base.read_bytes()),'sourceCIJ1ABI1Fallback':True,'sourceCIJ1ABI2ExactEndpointNodeRecords':True,'oldNodeReadSymbols':35,'newNodeReadSymbols':3,'oneSharedNativeTriangleTraversal':True,'nonGeometryResourcesUnchanged':True,'identicalUnrelatedPreprocessedVariants':preserved,'nativeOfflineVariants':len(variants),'actualDriverOrStockVisual':False};(o/'stage-receipt.json').write_text(json.dumps(r,indent=2)+'\n');print(r)
if __name__=='__main__':main()
