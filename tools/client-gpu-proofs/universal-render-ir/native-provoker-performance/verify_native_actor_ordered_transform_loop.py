#!/usr/bin/env python3
"""Independent original raw source map operation descriptor controls + static
SPIR-V callgraph inline expansion estimate. No driver runtime claim."""
import pathlib,argparse,json,struct,hashlib,collections,re,functools,subprocess
P=pathlib.Path
F=lambda v:struct.unpack('<f',struct.pack('<f',v))[0]
B=lambda v:struct.unpack('<I',struct.pack('<f',v))[0]
U=lambda v:struct.unpack('<f',struct.pack('<I',v))[0]
sha=lambda b:hashlib.sha256(b).hexdigest()
def need(x,m):
    if not x:raise ValueError(m)
def rot(t,a,b):
    v=F(b-a);q=F(v/360.);w=F(v-F(float(int(q))*360.))
    if w>=180.:w=F(w-360.)
    if w< -180.:w=F(w+360.)
    return F(a+F(t*w))
def original(h,s,a):
    rows=[]
    def translate(*v):rows.append(('translate',tuple(map(B,v))))
    def axis(k,v):rows.append((k,(B(v),)))
    def scale(*v):rows.append(('scale',tuple(map(B,v))))
    if h[13]:
        axis('axisY',F(180.-rot(U(s[3]),U(s[22]),U(s[21]))));scale(-1.,-1.,1.);axis('axisY',90.)
    rows.append(('part',()))
    if h[13]:need(h[15]==0,'unsupported vehicle attachment');return rows
    if h[15]==1:axis('axisX',-90.);axis('axisY',180.);translate(-.0625 if a[3] else .0625,.125,-.625)
    elif h[15]==2:translate(0.,-.25,0.);axis('axisY',180.);scale(.625,-.625,-.625)
    if h[15]:
        if not a[4]:
            t=list(map(U,a[8:11]));t[0]=-t[0]if a[3]else t[0];translate(*t);scale(*([U(a[11])]*3))
        else:need(a[8:11]==[0]*3 and a[11]==0x3f800000,'native direct attachment guard')
        translate(-.5,-.5,-.5)
    return rows
def rewritten(h,s,a):
    seq=[]
    if h[13]:
        seq.extend([(F(180.-rot(U(s[3]),U(s[22]),U(s[21]))),0.,0.,2),(-1.,-1.,1.,3),(90.,0.,0.,2)])
    seq.append((0.,0.,0.,4))
    if h[13]:need(h[15]==0,'unsupported vehicle attachment')
    else:
        if h[15]==1:seq.extend([(-90.,0.,0.,1),(180.,0.,0.,2),(-.0625 if a[3] else .0625,.125,-.625,0)])
        elif h[15]==2:seq.extend([(0.,-.25,0.,0),(180.,0.,0.,2),(.625,-.625,-.625,3)])
        if h[15]:
            if not a[4]:
                t=list(map(U,a[8:11]));t[0]=-t[0]if a[3]else t[0];seq.append((*t,0));seq.append((U(a[11]),U(a[11]),U(a[11]),3))
            else:need(a[8:11]==[0]*3 and a[11]==0x3f800000,'native direct attachment guard')
            seq.append((-.5,-.5,-.5,0))
    need(0<len(seq)<=10,'ordered native stream bound')
    return [(['translate','axisX','axisY','scale','part'][op],tuple(map(B,(x,y,z)if op in (0,3)else (x,)if op in (1,2)else ())))for x,y,z,op in seq]
def expansion(path):
    names={};sizes=collections.Counter();calls=collections.defaultdict(collections.Counter);fn=None
    for l in path.read_text().splitlines():
        if m:=re.search(r'OpName (%\S+) "(.*)"',l):names[m[1]]=m[2].split('(')[0]
        if m:=re.search(r'(%\S+) = OpFunction ',l):fn=m[1]
        if fn:
            sizes[fn]+=1
            if m:=re.search(r'OpFunctionCall %\S+ (%\S+)',l):calls[fn][m[1]]+=1
        if 'OpFunctionEnd' in l:fn=None
    @functools.lru_cache(None)
    def expanded(fn):return sizes[fn]+sum(n*expanded(k)for k,n in calls[fn].items())
    return {names.get(k,k):expanded(k)for k in sizes}
def main():
    p=argparse.ArgumentParser(description=__doc__)
    for n in ('maps','palette','before','after','out'):p.add_argument(n,type=P)
    a=p.parse_args();rows=json.loads((a.maps/'receipt.json').read_bytes())['rows'];pal=json.loads(a.palette.read_bytes())['packetBytes'];idx={v:i for i,v in enumerate(pal)}
    need(len(idx)==192,'original palette')
    counts=collections.Counter();nops=0
    for row in rows:
        b=(a.maps/row['nativeMapFile']).read_bytes();need(len(b)==16384 and sha(b)==row['nativeMapSHA256'],'original raw page identity')
        def words(o,n):return [sum(idx[x]*192**(4-k)for k,x in enumerate(b[o+5*i:o+5*i+5]))for i in range(n)]
        h=words(10000,32);need(h[0]==0x43494758 and h[13]in (0,1) and h[15]in(0,1,2),'native mode6 input')
        st=words(h[8],96);att=words(h[14],24)
        old=original(h,st,att);new=rewritten(h,st,att)
        need(old==new,'source original operation operand/order differs')
        nops+=len(old);counts[str((h[13],h[15]))]+=1
    results={}
    for i,folder in [('before',a.before),('after',a.after)]:
        spv=folder/'vertex-audit.spv';asm=folder/'vertex-audit.spvasm'
        subprocess.run(['glslangValidator','-G','-Od','--auto-map-bindings','--auto-map-locations','-o',str(spv),str(folder/'text-7.vert')],check=True,capture_output=True)
        subprocess.run(['spirv-dis',str(spv),'-o',str(asm)],check=True)
        ex=expansion(asm);results[i]={k:ex[k]for k in ('main','cimGenericIndexedVertex','cimGenericExtendedActorTransform')}
    report={'schema':'cim.native-source-mode6-op-stream-static-proof.v1','originalSourceRawReceiptSHA256':sha((a.maps/'receipt.json').read_bytes()),'actualSourceRawMode6Pages':len(rows),'exactSourceRawOperationDescriptors':nops,'rootEquipmentSourceClasses':dict(counts),'allOriginalOperationOperandF32BitsAndOrderExact':True,'staticSpirvFullCallsiteExpansionLineEstimate':results,'actualNativeDriverCompileTimingMeasured':False,'actualNativeDriverVisualParityProven':False}
    a.out.write_text(json.dumps(report,indent=2)+'\n');print(json.dumps(report))
if __name__=='__main__':main()
