#!/usr/bin/env python3
"""Actual source ticker raw phase fixture for native stock map texture grid.
Source native GPU pixel oracle is independent readback, not in map transport.
The diagnostic renders original texture swatches, not complete world geometry.
"""
import argparse,pathlib,json,hashlib
from PIL import Image
from compile_native_material_compression import enc,dec
from compile_scene_optical_field import checksum
sha=lambda x:hashlib.sha256(x).hexdigest()
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('pages',type=pathlib.Path);p.add_argument('source',type=pathlib.Path);p.add_argument('palette',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);p.add_argument('--page',type=int,default=18);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 r=json.loads((a.pages/'receipt.json').read_text())['pages'][a.page];base=(a.pages/f'animation-page-{a.page:03}.map').read_bytes();assert sha(base)==r['nativeMapSha256'];packet=json.loads(a.palette.read_text())['packetBytes'];inv={b:i for i,b in enumerate(packet)};data=bytes(inv[b]for b in base);h=list(map(int,dec(data[:80],5)));assert h[0:2]==[0x43494d41,1] and h[15]==checksum(h[:15]);names=r['sourceSprites'];assert len(names)==h[3]<=24
 expected=[];rows=[];phases=sorted(a.source.glob('frame-*.json'));assert len(phases)==8
 for j,s in enumerate(phases):
  source=json.loads(s.read_text());by={x.get('sourceSprite'):x for x in source['actualSourceRows']if 'refusal'not in x};out=bytearray(data);hdr=h.copy();hdr[2]=j+1;hdr[4]=1;hdr[5]=source['sourceWorldGameTime']&0xffffffff;hdr[6]=source['sourceClientPartialTickF32Bits']&0xffffffff;hdr[7]=j;hdr[15]=checksum(hdr[:15]);out[:80]=enc(hdr,5);frameRows=[];canvas=Image.new('RGBA',(96,((len(names)+5)//6)*16),(0,0,0,0))
  for i,name in enumerate(names):
   x=by[name];seq=x['sourceNativeSequence'];pos=x['sourceFramePosition'];phase=sum(q['time']for q in seq[:pos])+x['sourceSubFrame'];assert 0<=phase<sum(q['time']for q in seq);out[128+5*i:133+5*i]=enc([phase],5)
   b=(a.source/'pixels'/(x['actualSourceGpuAtlasFrameSha256']+'.rgba')).read_bytes();assert sha(b)==x['actualSourceGpuAtlasFrameSha256']and x['sourceFrameSize']==[16,16];canvas.paste(Image.frombytes('RGBA',(16,16),b),((i%6)*16,(i//6)*16));frameRows.append({'sourceSprite':name,'rawOriginalSourcePhase':phase,'independentSourceGpuPixelSha256':sha(b)})
  assert bytes(out[h[9]:])==data[h[9]:];native=bytes(packet[v]for v in out);phase=f'frame{j:02}';(a.out/(phase+'.map')).write_bytes(native);canvas.save(a.out/(phase+'-source-actual-pixels.png'));rows.append({'phase':phase,'sha256':sha(native),'immutable_sha256':sha(bytes(out[h[9]:])),'source_epoch':j+1,'actualSourceWorldTick':source['sourceWorldGameTime'],'sourceRawTickerRows':frameRows,'sourceOriginalGpuPixelGridSha256':sha(canvas.tobytes())})
 proof={'scope':'Actual eight original source atlas raw ticker phases on one stable native stock texture grid resource page; original independently read source GPU pixels stored outside raw map. This is native texture swatch diagnostic, not world animation.','sourceMaterials':names,'instances':1,'origin':'native map text grid','immutable_start':h[9],'schema':{'used_end':h[14]},'receipts':rows};(a.out/'cluster-page-receipt.json').write_text(json.dumps(proof,indent=2));print({'actualSourceMaterials':len(names),'actualSourceTickerPhases':len(rows),'immutableStart':h[9],'usedSymbols':h[14]})
if __name__=='__main__':main()
