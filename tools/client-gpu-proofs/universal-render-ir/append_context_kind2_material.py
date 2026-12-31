#!/usr/bin/env python3
"""Append immutable source-derived dynamic context program and compressed
original full material sheet to a neutral ABI4 resident geometry page.
Only raw source optical state/epoch changes across original edit captures.
No current source renderer-selected face/material index is stored.
"""
import argparse,json,pathlib,hashlib
from compile_scene_optical_field import BASE,word,checksum
def sha(x):return hashlib.sha256(x).hexdigest()
def main():
 ap=argparse.ArgumentParser(description=__doc__)
 for name in ('base','palette','binding','selector','compressed','out'):ap.add_argument(name,type=pathlib.Path)
 a=ap.parse_args();r=json.loads((a.base/'cluster-page-receipt.json').read_text());binding=json.loads(a.binding.read_text());packet=json.loads(a.palette.read_text())['packetBytes'];inv={v:i for i,v in enumerate(packet)}
 assert r['resident_programs']==r['instances']==1 and r['quads']==binding['sourceBaseModelFaceCount']
 sel=a.selector.read_bytes();assert len(sel)%3==0
 words=[int.from_bytes(sel[k:k+3],'big')for k in range(0,len(sel),3)]
 comp=a.compressed.read_bytes();assert all(v<BASE for v in comp)
 def digits(v,n):
  out=[0]*n
  for i in range(n-1,-1,-1):out[i]=v%BASE;v//=BASE
  assert v==0;return out
 def read(page,off,n=5):
  x=0
  for v in page[off:off+n]:x=x*BASE+inv[v]
  return x
 def put(page,off,words):page[off:off+5*len(words)]=bytes(packet[v]for w in words for v in word(w))
 def put_symbols(page,off,data):page[off:off+len(data)]=bytes(packet[v]for v in data)
 a.out.mkdir(parents=True,exist_ok=False);receipts=[];static=None;schema=None
 for p in r['receipts']:
  page=bytearray((a.base/(p['phase']+'.map')).read_bytes());assert sha(page)==p['sha256']
  h=[read(page,5*j)for j in range(25)];assert h[:2]==[0x43494d43,4] and h[-1]==checksum(h[:24])
  tail=read(page,125,3);old=[read(page,tail+5*j)for j in range(13)];assert old[:3]==[0x43495253,2,1] and old[-1]==checksum(old[:12])
  instOff=tail+65;varOff=instOff+25;dictOff=varOff+25;witOff=dictOff+12
  cidOff=witOff;materialOff=cidOff+4*len(words);end=materialOff+len(comp);assert end<=16384
  pos=[read(page,old[6]+5*j)for j in range(3)]
  # Replace captured-witness selector table entirely. One neutral source program
  # and source-authoritative generic CID2 face rule. Dummy UNKNOWN witness row
  # only maintains compatibility with old ABI4 header data-structure sizes.
  page[tail:]=bytes([packet[0]])*(16384-tail)
  dh=[0x43495253,2,1,1,1,1,instOff,varOff,dictOff,witOff,end,int(r['common_dictionary_sha'][:8],16)];dh.append(checksum(dh));put(page,tail,dh)
  put(page,instOff,[*pos,0,1]);put(page,varOff,[0,binding['sourceCenterNativeId']+1,2,cidOff,len(words)])
  put_symbols(page,dictOff,[0]*12)
  put_symbols(page,cidOff,[v for w in words for v in digits(w,4)])
  put_symbols(page,materialOff,comp)
  # Same immutable neutral q/material index; material descriptor switches to
  # actual full original compressed sheet plus the exact source native grid.
  matOff=h[19];grid=binding['sourceSheetSize'];mat=[binding['sourceTargetMaterialSlot'],grid*16,grid*16,materialOff,2|(grid<<8),int(binding['sourceTargetMaterialRGBAHash'][:8],16)]
  put(page,matOff,mat);h[23]=end;h[24]=checksum(h[:24]);put(page,0,h)
  assert [read(page,cidOff+4*i,4)for i in range(len(words))]==words
  assert bytes(inv[v]for v in page[materialOff:end])==comp
  assert [read(page,varOff+5*j)for j in range(5)]==[0,binding['sourceCenterNativeId']+1,2,cidOff,len(words)]
  sd=sha(bytes(page[h[15]:]));assert static is None or sd==static;static=sd
  (a.out/(p['phase']+'.map')).write_bytes(page);receipts.append(dict(p,sha256=sha(page),immutable_sha256=sd))
  row={'dispatch_offset':tail,'instance_off':instOff,'variant_off':varOff,'witness_count':1,'witness_width':1,'witness_dict_off':dictOff,'witness_index_off':witOff,'cid2_payload_off':cidOff,'cid2_u24_words':len(words),'cid2_symbols':len(words)*4,'compressed_material_off':materialOff,'compressed_material_symbols':len(comp),'material_descriptor_off':matOff,'used_end':end,'native_grid':grid,'header':dh}
  assert schema is None or row==schema;schema=row
 result={'scope':'Actual original native neutral BakedQuad source model, actual changing raw source data, actual source compiler CID2 generic runtime program + exact full source compressed texture. No source-selected contextual geometry/face/tile index uploaded. Native target kind2 world shader pending.','instances':1,'resident_programs':1,'neutral_original_quads':binding['sourceBaseModelFaceCount'],'source_center_native_id':binding['sourceCenterNativeId'],'source_native_binding_sha':sha(a.binding.read_bytes()),'source_selector_sha':sha(sel),'source_compressed_material_sha':sha(comp),'schema':schema,'online_optical_append_only':True,'immutable_start':r['immutable_start'],'receipts':receipts}
 (a.out/'cluster-page-receipt.json').write_text(json.dumps(result,indent=2));print(json.dumps({k:v for k,v in result.items()if k!='receipts'},indent=2))
if __name__=='__main__':main()
