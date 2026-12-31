#!/usr/bin/env python3
"""Lossless compact source CT sheet banks and immutable source root descriptors.
No world sample, selected leaf, selected texture, or rendered mesh is taken as input.
"""
import argparse,collections,hashlib,json,pathlib,struct
from PIL import Image
BASE=192
P=pathlib.Path
def sha(x):return hashlib.sha256(x).hexdigest()
def need(x,msg):
    if not x:raise ValueError(msg)
def width(n):return 1 if n<=BASE else 2 if n<=BASE**2 else 3
def enc(v,n):
    a=bytearray(n)
    for k in range(n-1,-1,-1):a[k]=v%BASE;v//=BASE
    need(v==0,'native symbol capacity');return bytes(a)
def dec(b):
    v=0
    for x in b:
        need(x<BASE,'invalid optical digit');v=v*BASE+x
    return v
def intern(xs):
    k={}; out=[];reg=[]
    for x in xs:
        if x not in k:k[x]=len(reg);reg.append(x)
        out.append(k[x])
    return reg,out
def packing(radix, length):
    radix=max(2,radix);opts=[]
    for group in range(1,9):
        for w in range(1,5):
            if radix**group<=BASE**w:
                opts.append((((length+group-1)//group)*w,w/group,group,w)); break
    _,_,group,w=min(opts); return group,w
def pack(xs,radix,group,w):
    out=bytearray();radix=max(2,radix)
    for at in range(0,len(xs),group):
        x=0
        for i in range(group):x=x*radix+(xs[at+i]if at+i<len(xs)else 0)
        out.extend(enc(x,w))
    return out
def unpack_at(blob,base,radix,group,w,i):
    at=base+(i//group)*w; x=dec(blob[at:at+w]);radix=max(2,radix)
    return (x//radix**(group-1-i%group))%radix

def encode_sheet(im,grid):
    w,h=im.size
    need(w%grid==h%grid==0 and 1<=grid<=8,'source CT grid')
    tw,th=w//grid,h//grid;px=list(im.getdata())
    colors,idx=intern(tuple(x)for x in px)
    rawrows=[tuple(idx[(ty*th+y)*w+tx*tw:(ty*th+y)*w+(tx+1)*tw])for ty in range(grid)for tx in range(grid)for y in range(th)]
    rows,refs=intern(rawrows); cg,cw=packing(len(colors),tw);rg,rw=packing(len(rows),len(refs))
    rowstride=((tw+cg-1)//cg)*cw
    colorbase=64;rowbase=colorbase+5*len(colors)
    refbase=rowbase+rowstride*len(rows)
    end=refbase+((len(refs)+rg-1)//rg)*rw
    # Fixed 16 native optical words. Packed radix rows and row references,
    # no lossy colors or selected tiles. Native alpha is preserved byte for byte.
    head=[0x435453,2,grid,tw,th,len(colors),len(rows),cg,cw,rg,rw,rowstride,rowbase,refbase,end,0]
    blob=b''.join(enc(v,4)for v in head)
    blob+=b''.join(enc(int.from_bytes(bytes(c),'little'),5)for c in colors)
    blob+=b''.join(pack(row,len(colors),cg,cw)for row in rows)
    blob+=pack(refs,len(rows),rg,rw)
    need(len(blob)==end,'source sheet byte layout')
    decoded=bytearray(w*h*4)
    for tile in range(grid*grid):
        for y in range(th):
            for x in range(tw):
                c=decode_texel(blob,tile,x,y,head)
                i=((tile//grid*th+y)*w+tile%grid*tw+x)*4
                decoded[i:i+4]=c
    need(decoded==im.tobytes(),'original entire source material exact round trip')
    return blob,{'tileGrid':grid,'tileWidth':tw,'tileHeight':th,'sourceColors':len(colors),'distinctTileRows':len(rows),'sourcePixels':w*h,'symbols':len(blob),'originalRGBASHA256':sha(decoded)}
def decode_texel(blob,tile,x,y,h=None):
    if h is None:h=[dec(blob[i:i+4])for i in range(0,64,4)]
    _,_,g,tw,th,nc,nr,cg,cw,rg,rw,stride,rb,refb,end,_=h
    need(0<=tile<g*g and 0<=x<tw and 0<=y<th,'source tile coord')
    ri=unpack_at(blob,refb,nr,rg,rw,tile*th+y)
    need(ri<nr,'row reference')
    ci=unpack_at(blob,rb+ri*stride,nc,cg,cw,x)
    need(ci<nc,'color reference')
    return dec(blob[64+ci*5:69+ci*5]).to_bytes(4,'little')
def main():
    p=argparse.ArgumentParser(description=__doc__)
    for x in ('root-profiles','static-materials','random-materials','atlas','out'):p.add_argument('--'+x,type=P,required=True)
    a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
    profiles=json.loads((a.root_profiles/'source-root-program-directory.json').read_text())
    root_receipt=json.loads((a.root_profiles/'proof.json').read_text())
    payload=(a.root_profiles/'source-root-programs.optical-symbols.u8').read_bytes();need(sha(payload)==root_receipt['sourceRootProfileSHA256'],'authenticated original root profiles')
    banks={};modelrows=[]
    for f in (a.static_materials/'source-neutral-leaf-material-programs.jsonl',a.random_materials/'source-neutral-random-leaf-programs.jsonl'):
        for line in f.open():
            r=json.loads(line); keys=[]
            for m in r['sourceNativeMaterialRows']:
                digest=m['sourcePriorNativeAtlasSHA256'];grid=m.get('sourceNativeCTSheetSize',1)
                k=(digest,grid)
                if k not in banks:
                    file=a.atlas/'sprites'/(digest+'.png');data=file.read_bytes();need(sha(data)==digest,'original source sheet resource hash')
                    with Image.open(file)as im: im=im.convert('RGBA');need(im.size==(m['width'],m['height']),'source sheet size');blob,meta=encode_sheet(im,grid)
                    banks[k]=(blob,meta)
                keys.append(k)
            modelrows.append((r,keys))
    # Stable dictionary; independent repeated material resources stored once.
    key_ids={k:i+1 for i,k in enumerate(sorted(banks))}
    offset=0;dir=[];bulk=bytearray()
    for k,i in key_ids.items():
        b,meta=banks[k];dir.append({'id':i,'sourceAtlasSHA256':k[0],'sourceSourceGrid':k[1],'offset':offset,'sha256':sha(b),**meta});bulk.extend(b);offset+=len(b)
    records=[];partitions=[]
    for r,keys in modelrows:
        # Split immutable candidate geometry by contiguous source q ranges and
        # material resource closure. No world output/selected tile/leaf is used.
        q=r['sourceQMaterialBinding']; start=0; group=set(); segments=[]
        for i,x in enumerate(q):
            refs={x['sourceOriginalFallbackLocalMatQ46']}
            refs.add(x.get('sourceCTEligibleLocalMatQ44',x.get('sourceCTRandomCandidateFirstLocalMatQ44',next(iter(refs)))))
            if x.get('sourceNativeRandomDrawIfCTContextPresent') and x.get('sourceCTRandomCandidateFirstLocalMatQ44',x['sourceOriginalFallbackLocalMatQ46'])!=x['sourceOriginalFallbackLocalMatQ46']: refs.update(range(x['sourceCTRandomCandidateFirstLocalMatQ44'],x['sourceCTRandomCandidateFirstLocalMatQ44']+4))
            need(all(0<=z<len(keys)for z in refs),'source q material binding')
            # Reserve 2k for geometry, runtime source program, raw halo and metadata.
            # Exact geometry packing is a later stage; this is only material capacity.
            cost=lambda s:sum(len(banks[keys[z]][0])for z in s)
            if group and cost(group|refs)>13600:
                segments.append((start,i,sorted(group),cost(group)));start=i;group=set()
            group|=refs
        if group:segments.append((start,len(q),sorted(group),cost(group)))
        key=[r['sourceLeafIdentity'],r.get('sourceShiftRecipeIndex',r.get('sourceOriginalBehaviorClass'))]
        records.append({'key':key,'sourceOriginalQuadCount':len(q),'sourceOriginalMaterialIDs':[key_ids[k]for k in keys],'immutableContiguousPartitions':[{'firstQ':s,'endQ':e,'materialIDs':[key_ids[keys[z]]for z in rr],'materialSymbols':c,'capacityQualified':c<=13600}for s,e,rr,c in segments]})
        partitions.extend(segments)
    (a.out/'material-bank.optical-symbols.u8').write_bytes(bulk)
    (a.out/'material-directory.json').write_text(json.dumps(dir,separators=(',',':')))
    (a.out/'source-neutral-candidate-directory.json').write_text(json.dumps(records,separators=(',',':')))
    (a.out/'source-root-profile.optical-symbols.u8').write_bytes(payload)
    (a.out/'source-root-directory.json').write_text(json.dumps(profiles,separators=(',',':')))
    report={'sourceActualRoots':len(profiles),'sourceRawRootProfileSymbolsMax':max(x['symbols']for x in profiles),'sourceNativeCandidatePrograms':len(records),'sourceDistinctMaterialResources':len(dir),'originalSourceRGBAControls':sum(x['sourcePixels']for x in dir),'sourceMaterialBankSHA256':sha(bulk),'sourceMaterialBankSymbols':len(bulk),'sourceNativeSheetSymbolsMax':max(x['symbols']for x in dir),'sourceCandidatePartitions':len(partitions),'sourceMaterialCapacityRefusedPartitions':sum(c>13600 for _,_,_,c in partitions),'sourceSelectedOutputTransported':False,'sourceRawRuntimeAdmission':False,'sourceNativeGeometryPackingPending':True}
    (a.out/'proof.json').write_text(json.dumps(report,indent=2));print(json.dumps(report))
if __name__=='__main__':main()
