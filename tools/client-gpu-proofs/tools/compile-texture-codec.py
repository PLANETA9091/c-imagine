#!/usr/bin/env python3
"""Lossless random-access source textures in a stock map-symbol payload.
No source-world rendering or image generation. Keep actual original atlas
IDs, sheet pixels, frame metadata separate from state geometry rules.
"""
import collections,hashlib,json,math,struct
from pathlib import Path
from PIL import Image
import argparse
arg=argparse.ArgumentParser();arg.add_argument('--atlas-run',type=Path,required=True);arg.add_argument('--output',type=Path,required=True);a=arg.parse_args();r=a.atlas_run.resolve();w=a.output.resolve()
rows=sorted([x for x in map(json.loads,(r/'atlas.jsonl').read_text().splitlines()) if x['type']=='sprite'],key=lambda x:x['id'])
assert len(rows)==json.loads((r/'complete.json').read_text())['observed']
base=192; map_capacity=128*128; raw_header=128; raw_cells=12**3*2; max_dict=(12**3+1)*5
# Reserve worst-case all raw cells distinct. Actual tiles can safely use more
# only with an explicitly versioned atomic layout. This test assumes fixed reserve.
available=map_capacity-raw_header-raw_cells-max_dict
def digits(x,n):
    if not 0<=x<base**n:raise ValueError((x,n))
    out=[0]*n
    for i in range(n-1,-1,-1):out[i]=x%base;x//=base
    return bytes(out)
def undigits(b):
    x=0
    for s in b:
        if s>=base:raise ValueError('invalid symbol')
        x=x*base+s
    return x
def encode(rgba):
    pixels=list(struct.iter_unpack('>I',rgba)); index={}; codes=[];colors=[]
    for (p,) in pixels:
        if p not in index:index[p]=len(colors);colors.append(p)
        codes.append(index[p])
    n=1 if len(colors)<=base else 2 if len(colors)<=base**2 else 3
    # Compare indexed palette against uncompressed 5 symbols per RGBA.
    direct=5*len(pixels)
    pal=5*len(colors)+n*len(pixels)
    if pal>=direct:
        return 0,len(colors),b''.join(digits(p[0],5) for p in pixels)
    return n,len(colors),b''.join(digits(p,5) for p in colors)+b''.join(digits(c,n) for c in codes)
def pixel(data,mode,palette_count,i):
    if mode==0:return undigits(data[i*5:i*5+5])
    start=palette_count*5+i*mode
    c=undigits(data[start:start+mode])
    if c>=palette_count:raise ValueError('palette index')
    return undigits(data[c*5:c*5+5])
out=w;out.mkdir(parents=True,exist_ok=True)
cache={}; manifest=[]; count=collections.Counter(); sum_texels=0; raw_count=0; coded_count=0
with (out/'native-sheet-symbols.bin').open('wb') as bank:
    for stable_id,row in enumerate(rows,1):
        sha=row['sheetSha256']
        if sha not in cache:
            path=r/'sprites'/f'{sha}.png'
            assert hashlib.sha256(path.read_bytes()).hexdigest()==sha
            with Image.open(path) as im: rgba=im.convert('RGBA').tobytes()
            n=len(rgba)//4
            mode,colors,code=encode(rgba)
            # Exact all texels, including transparent RGBA (not perceptual).
            reconstructed=b''.join(struct.pack('>I',pixel(code,mode,colors,i)) for i in range(n))
            assert reconstructed==rgba
            offset=bank.tell();bank.write(code)
            cache[sha]=dict(offset=offset,encodedSymbols=len(code),mode=mode,paletteColors=colors,sheetTexels=n,decodedRGBAHash=hashlib.sha256(rgba).hexdigest())
            sum_texels+=n;raw_count+=5*n;coded_count+=len(code);count[f'mode{mode}']+=1
        e=cache[sha]
        manifest.append(dict(spriteId=stable_id,name=row['id'],sheetSha256=sha,sheetWidth=row['sheetWidth'],sheetHeight=row['sheetHeight'],frameWidth=row['frameWidth'],frameHeight=row['frameHeight'],nativeAnimation=row.get('animation'),nativeUniqueFrames=row['uniqueNativeFrames'],**e))
# Fixed 18-symbol directory entry reserve (stable ID 2, shape 2+2, frame 2+2,
# offset 2, length 2, palette 3, mode1). Actual animations retain metadata in manifest.
fit=[x for x in manifest if x['encodedSymbols']+18<=available]
# Representative actual common source face materials. List fixture only, codec is generic.
names=['create:block/andesite_casing','create:block/copper_casing','create:block/brass_casing','minecraft:block/stone','minecraft:block/dirt','minecraft:block/oak_planks','minecraft:block/andesite']
examples=[x for x in manifest if x['name'] in names]
summary=dict(nativeSpriteCount=len(manifest),uniqueSheets=len(cache),exactDecodedTexels=sum_texels,rawRGBA5SymbolBaseline=raw_count,encodedSymbols=coded_count,compressionRatio=coded_count/raw_count,modeCounts=dict(count),worstCaseRawTileRecordReservation=max_dict,remainingMapSymbolsForTextureData=available,individualNativeSpritesFit=len(fit),individualNativeSpritesTooLarge=len(manifest)-len(fit),exampleMaterialSymbols={x['name']:x['encodedSymbols'] for x in examples},exampleCombinedSymbols=sum(x['encodedSymbols']+18 for x in examples),scope='Exact original texture compression and bounded random-access CPU proof; not stock GPU integrated. Palette-symbol packing needs native MapPatch and shader dispatch; multiple large textures cannot fit a single stock map, explicit overflow fallback or partition. Not a whole-atlas shader sampler binding.')
(out/'manifest.json').write_text(json.dumps(manifest,separators=(',',':'),sort_keys=True))
(out/'summary.json').write_text(json.dumps(summary,indent=2,sort_keys=True)+'\n')
print(json.dumps(summary,indent=2))
