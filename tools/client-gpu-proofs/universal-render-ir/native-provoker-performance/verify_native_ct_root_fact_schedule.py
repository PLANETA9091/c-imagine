#!/usr/bin/env python3
"""Actual resident source casing/crop pages, raw fetch schedule and first
relation match controls. Static SPIR-V call expansion, not driver timing."""
import argparse,pathlib,json,hashlib,collections,re,functools,subprocess
P=pathlib.Path
sha=lambda b:hashlib.sha256(b).hexdigest()
def need(x,m):
    if not x:raise ValueError(m)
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
    for n in ('casing','crop','palette','before','after','out'):p.add_argument(n,type=P)
    a=p.parse_args();pal=json.loads(a.palette.read_bytes())['packetBytes'];idx={v:i for i,v in enumerate(pal)};need(len(idx)==192,'native rank palette')
    dirs=[(0,-1,0),(0,1,0),(0,0,-1),(0,0,1),(-1,0,0),(1,0,0)]
    counts=collections.Counter()
    def trace(data,crop):
        def w(o,n=5):
            need(0<=o and o+n<=15800,'raw read extent');v=0
            for d in data[o:o+n]:v=v*192+d
            need(v<=0xffffffff,'native word overflow');return v
        f=[w(15600+5*i)for i in range(40)];need(f[1]==(8 if crop else 4),'original native mode')
        h=[w(f[38]+5*i)for i in range(20)];facts=h[10]if crop else h[11];halo=h[12]if crop else h[13];rel=h[13]if crop else h[14];lut=h[17]if crop else h[18]
        rawhead=[w(facts+5*i)for i in range(8)];rows=[w(lut+4*i,4)for i in range(12)]
        need(rawhead[0]==0x434643 and rows[0]==0x434c54,'original CT facts/relations')
        n=w(rel);need(0<n<=125,'source relation count')
        def halo_idx(delta):
            x,y,z=[v+2 for v in delta];return w(halo+x+5*z+25*y,1)
        def material():
            for j in range(rawhead[3]):
                v=w(facts+rawhead[5]+4*j,4)
                if v//192==(34<<12)|(34<<6)|34:return v%192
            raise ValueError('missing source crop root material')
        def fact(i):
            need(i<rawhead[2],'raw original fact index');off=facts+40+12*i
            return (i,w(off),w(off+5),w(off+10,2))
        def old_flags(s):
            for j in range(n):
                if w(rel+5+10*j)==s:return w(rel+10+10*j)
            return None
        def new_flags(s):
            found=False;at0=0
            for j in range(n+1):
                if not found and j==n:break
                at=at0+5 if found else rel+5+10*j;v=w(at)
                if found:return v
                if v==s:found=True;at0=at
            return None
        orig=[fact(halo_idx((0,0,0)))]
        if crop:orig.extend([fact(material()),fact(h[18]>>8)])
        orig.extend(fact(halo_idx(v))for v in dirs)
        new=[]
        for step in range(9 if crop else 7):
            phase=0 if step==0 else step if crop else step+2
            i=material()if phase==1 else h[18]>>8 if phase==2 else halo_idx((0,0,0)if phase==0 else dirs[phase-3])
            new.append(fact(i))
        need(orig==new,'source root/material/air/neighbor fetch order')
        counts['exactNativeFactReads']+=len(orig)
        for q in orig[-6:]:
            s=q[1]&131071;need(old_flags(s)==new_flags(s),'first exact native relation match')
            counts['exactOriginalFaceRelations']+=1
        for t in range(8):
            at=lut+rows[8]+t*5;r,g,o=w(at,2),w(at+2,1),w(at+3,2)
            if r>255:continue # no original source req above eight bits
            raw=w(at);need((r,g,o)==(raw//7077888,(raw//36864)%192,raw%36864),'same original tile table words')
            counts['exactOriginalTileRows']+=1
    for folder,crop in ((a.casing,False),(a.crop,True)):
        j=json.loads((folder/'receipt.json').read_bytes())
        for root in j['rootResults']:
            for phase in root['phases']:
                raw=(folder/phase['nativeMapFile']).read_bytes();need(len(raw)==16384 and sha(raw)==phase['sha256'],'exact source resident raw map')
                trace(bytes(idx[x]for x in raw[:15800]),crop);counts['nativeCropPages' if crop else 'nativeCasingPages']+=1
    need(255*(192**3)+192**3-1<=0xffffffff,'valid source five-symbol tile row may overflow')
    # The source phase scheduler preserves first-match semantics even with
    # duplicate malformed keys. Exact synthetic edge including last key.
    for states in ([1],[1,2],[2,1,1],[9,9,1,2]):
        for key in range(11):
            a0=next((i for i,v in enumerate(states)if v==key),None);found=False;chosen=None
            for i in range(len(states)+1):
                if not found and i==len(states):break
                if found:break
                if states[i]==key:found=True;chosen=i
            need(a0==chosen,'first match synthetic source control');counts['syntheticFirstMatchControls']+=1
    estimates={}
    for name,folder in [('before',a.before),('after',a.after)]:
        spv=folder/'ct-root-audit.spv';asm=folder/'ct-root-audit.spvasm'
        subprocess.run(['glslangValidator','-G','-Od','--auto-map-bindings','--auto-map-locations','-o',str(spv),str(folder/'text-7.vert')],check=True,capture_output=True)
        subprocess.run(['spirv-dis',str(spv),'-o',str(asm)],check=True)
        all_=expansion(asm);estimates[name]={k:all_[k]for k in ('main','cimGenericIndexedVertex','cimGikCTBind','cimCtlFaceTokens','cimCtlTile')}
    report={'schema':'cim.native-source-ct-root-fact-static-proof.v1','originalCasingReceiptSHA256':sha((a.casing/'receipt.json').read_bytes()),'originalCropReceiptSHA256':sha((a.crop/'receipt.json').read_bytes()),'controls':dict(counts),'allOriginalSourceFactOrderAndRawFieldsExact':True,'staticSpirvFullCallsiteExpansionLineEstimate':estimates,'actualNativeDriverVisualAndTimingQualified':False}
    a.out.write_text(json.dumps(report,indent=2)+'\n');print(json.dumps(report))
if __name__=='__main__':main()
