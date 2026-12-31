#!/usr/bin/env python3
"""Immutable source texture alpha-domain certification on original CIJ1 banks.
No dynamic world or selected material is consulted. Exact source pixel alpha
classification enables a fast geometry-first nearest path ONLY for certified
opaque original materials; cutout/ordered alpha remain exact source operations.
Accept explicit static source tile rectangles; do not infer coverage from a
rendered image or server-selected current CT tile.
"""
import argparse,collections,hashlib,json,pathlib
P=pathlib.Path
def need(b,w):
    if not b:raise ValueError(w)
def sha(b):return hashlib.sha256(b).hexdigest()
def fnv(w):
    h=0x811c9dc5
    for v in w:h=((h^v)*0x1000193)&0xffffffff
    return h
def read(s,off,n=5):
    need(0<=off<=len(s)-n,'Actual source material word extent')
    v=0
    for b in s[off:off+n]:v=v*192+b
    need(v<=0xffffffff,'Actual source material word overflow');return v
def decode(raw,palette):
    inv={b:i for i,b in enumerate(palette)};need(len(inv)==192 and len(raw)==16384,'Actual native map extent')
    symbols=bytes(inv[b]for b in raw);h=[read(symbols,i*5)for i in range(34)]
    need(h[0]==0x43494a31 and h[1]==1 and h[33]==fnv(h[:33]) and h[22]<=15600,'Not original CIJ1 immutable bank')
    colors=[read(symbols,h[18]+5*i)for i in range(h[10])]
    mats=[]
    for slot in range(h[4]):
        m=[read(symbols,h[17]+40*slot+5*i)for i in range(8)]
        w,height=m[:2];need(w>0 and height>0 and h[19]+(m[2]+w*height)*h[9]<=h[20],'Invalid original material pixel range')
        px=[]
        for i in range(w*height):
            key=read(symbols,h[19]+(m[2]+i)*h[9],h[9]);need(key<len(colors),'Original source material palette slot');px.append(colors[key])
        mats.append((m,px))
    return mats
def classify(px):
    need(px,'Empty original material domain');alpha=[(x>>24)&255 for x in px]
    n=collections.Counter(alpha);lo,hi=min(n),max(n)
    kind='opaque' if lo==hi==255 else 'transparent' if lo==hi==0 else 'binary-cutout' if set(n)<=set((0,255)) else 'mixed-alpha'
    return {'alphaMin':lo,'alphaMax':hi,'alphaClass':kind,'exactNativeTexelCount':len(px),'opaqueFastPath':kind=='opaque',
            'originalRGBA32LeSHA256':sha(b''.join(x.to_bytes(4,'little')for x in px))}
def main():
    a=argparse.ArgumentParser(description=__doc__);a.add_argument('map_dir',type=P);a.add_argument('palette',type=P);a.add_argument('out',type=P);a.add_argument('--static-regions',type=P);a=a.parse_args()
    palette=json.loads(a.palette.read_bytes())['packetBytes'];custom=json.loads(a.static_regions.read_bytes()) if a.static_regions else {}
    receipts=[];refusals=[];counts=collections.Counter();pixels=0
    for p in sorted(a.map_dir.glob('*.map')):
        raw=p.read_bytes()
        try:
            mats=decode(raw,palette);records=[]
            for slot,(m,px)in enumerate(mats):
                rec={'sourceMaterialSlot':slot,'sourceMaterialWidth':m[0],'sourceMaterialHeight':m[1],**classify(px)}
                counts[rec['alphaClass']]+=1;pixels+=len(px)
                regions=[]
                for region in custom.get(p.name,{}).get(str(slot),[]):
                    x,y,w,h=region;need(0<=x<x+w<=m[0] and 0<=y<y+h<=m[1],'Out-of-bounds original source alpha region')
                    src=[px[(y+dy)*m[0]+x+dx]for dy in range(h)for dx in range(w)]
                    regions.append({'staticOriginalSourceRect':region,**classify(src)})
                rec['staticSourceRegions']=regions;records.append(rec)
            receipts.append({'originalMap':p.name,'originalMapSHA256':sha(raw),'materialDomains':records,
                'allOriginalMaterialDomainsOpaque':all(x['opaqueFastPath'] for x in records)})
        except (ValueError,KeyError,IndexError)as e:refusals.append({'mapName':p.name,'reason':str(e)})
    a.out.mkdir(parents=True,exist_ok=True)
    r={'schema':'cim.native-immutable-material-alpha-domain.v1','actualOriginalSourceMapCount':len(receipts),'actualOriginalMaterialDomainCounts':dict(counts),
      'actualOriginalSourcePixelControls':pixels,'runtimeMaterialSelectionComputed':False,'originalAlphaOrderQualified':False,
      'actualTargetGraphicsExecuted':False,'explicitUnqualifiedMaps':refusals,'sourceMaterialAlphaReceipts':receipts}
    (a.out/'receipt.json').write_text(json.dumps(r,indent=2)+'\n');print(json.dumps({k:v for k,v in r.items()if k!='sourceMaterialAlphaReceipts'},indent=2))
if __name__=='__main__':main()
