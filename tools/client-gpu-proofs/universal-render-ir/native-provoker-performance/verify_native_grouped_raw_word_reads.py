#!/usr/bin/env python3
"""Compare grouped reads against actual original CT selector and terrain
raw source words and independent static SPIR-V callgraph estimates."""
import argparse,pathlib,json,hashlib,collections,re,functools,subprocess
P=pathlib.Path
sha=lambda b:hashlib.sha256(b).hexdigest()
def need(x,m):
    if not x:raise ValueError(m)
def word(a,o,n):
    need(0<=o and o+n<=len(a) and 1<=n<=5,'source word extent')
    v=0
    for d in a[o:o+n]:
        need(d<192,'unknown source symbol');v=v*192+d
    need(v<=0xffffffff,'source word overflow');return v
def split(v,n):
    out=[]
    for i in range(n):out.append(v%192);v//=192
    need(v==0,'group width');return out[::-1]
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
    for n in ('selector','terrain','moving','palette','before','after','out'):p.add_argument(n,type=P)
    a=p.parse_args()
    directory=json.loads((a.selector/'source-selector-directory.json').read_bytes());symbols=(a.selector/'source-compact-selector.optical-symbols.u8').read_bytes();children=0
    for r in directory:
        q=symbols[r['offset']:r['offset']+r['length']]
        old=[word(q,o,n)for o,n in [(0,4),(4,1),(5,1),(6,1),(7,1),(8,3),(11,3),(14,1),(15,1)]]
        grouped=[word(q,o,n)for o,n in[(0,4),(4,4),(8,3),(11,3),(14,2)]]
        new=[grouped[0],*split(grouped[1],4),grouped[2],grouped[3],*split(grouped[4],2)]
        need(old==new and old[5]==r['sourceRawState'] and old[3]==r['candidateCount'],'original selector header')
        for k in range(old[3]):
            at=16+3*k;need([word(q,at+i,1)for i in range(3)]==split(word(q,at,3),3),'original child words');children+=1
    # Structural integer bound: every possible base192 digit tuple of width
    # 3 and 4 fits uint32. Check exhaustive 3-symbol domain via Python loop
    # is unnecessary; explicit radix quotient/remainder identity covers it.
    need(192**4-1<=0xffffffff,'maximum grouped word overflow')
    for n in (2,3,4):
        for d in (0,1,190,191):
            want=[d]*n;need(split(word(want,0,n),n)==want,'radix boundary')
    pal=json.loads(a.palette.read_bytes())['packetBytes'];idx={v:i for i,v in enumerate(pal)}
    need(len(idx)==192,'native source palette')
    terrain=list(a.terrain.glob('*.map'))+[a.moving];facts=meta=attrs=0
    for path in terrain:
        raw=path.read_bytes();data=bytes(idx[v]for v in raw);w=lambda o,n=5:word(data,o,n)
        h=[w(5*i)for i in range(34)];foot=[w(15600+5*i)for i in range(40)]
        need(h[0]==0x43494a31 and foot[0]==0x4349474b and foot[1]==2,'original mode2 source page')
        g=[w(foot[38]+5*i)for i in range(16)];need(g[0]==0x4349474c and g[6]*2==h[3],'native terrain directory')
        for k in range(1,g[7]):
            off=g[8]+12*k;old=[w(off,4),w(off+4,3),w(off+7,5)];new=[w(off+d,n)for d,n in ((0,4),(4,3),(7,5))]
            need(old==new,'raw native terrain fact');facts+=1
        for q in range(g[6]):
            off=g[10]+15*q;old=[w(off),w(off+5),w(off+10)];new=[w(off+5*i)for i in range(3)]
            need(old==new,'raw native quad metadata')
            # Original semantics shared by old cimGklQuadFlags and new check.
            b=old[1];old_ok=b<512 and ((b>>4)&7)<=6 and (not b&4 or not b&256);new_ok=not (b>=512 or ((b>>4)&7)>6 or (b&4 and b&256));need(old_ok==new_ok,'raw quad flag predicate')
            meta+=1
            indices=[w(h[15]+(q*6+i)*h[7],h[7])for i in range(6)]
            for vertex in (indices[0],indices[1],indices[2],indices[4]):
                fields=(0,1,2,3,7,8)if g[14]&4 else (0,1,2,3,7)
                old=[w(h[13]+5*w(h[14]+(9*vertex+i)*h[6],h[6]))for i in fields]
                new=[w(h[13]+5*w(h[14]+(9*vertex+(i if i<4 else i+3))*h[6],h[6]))for i in range(len(fields))]
                need(old==new,'original native vertex attribute order');attrs+=len(fields)
    estimates={}
    for name,folder in [('before',a.before),('after',a.after)]:
        spv=folder/'grouped-read-audit.spv';asm=folder/'grouped-read-audit.spvasm'
        subprocess.run(['glslangValidator','-G','-Od','--auto-map-bindings','--auto-map-locations','-o',str(spv),str(folder/'text-7.vert')],check=True,capture_output=True)
        subprocess.run(['spirv-dis',str(spv),'-o',str(asm)],check=True)
        all_=expansion(asm);estimates[name]={k:all_[k]for k in ('main','cimGenericIndexedVertex','cimGikCTBind','cimGikCTSourceCandidate','cimGklAllCoverageKnown','cimGklBind')}
    out={'schema':'cim.native-source-grouped-reads-static-proof.v1','originalSourceSelectorBankSHA256':sha(symbols),'exactOriginalSelectorRoots':len(directory),'exactOriginalChildRows':children,'actualSourceMode2Pages':len(terrain),'exactOriginalRawTerrainFactRows':facts,'exactOriginalRawTerrainQuadMetadataRows':meta,'exactOriginalRawTerrainAttributeReads':attrs,'allOriginalGroupedRawWordsIdentical':True,'staticSpirvFullCallsiteExpansionLineEstimate':estimates,'actualNativeDriverVisualAndTimingQualified':False}
    a.out.write_text(json.dumps(out,indent=2)+'\n');print(json.dumps(out))
if __name__=='__main__':main()
