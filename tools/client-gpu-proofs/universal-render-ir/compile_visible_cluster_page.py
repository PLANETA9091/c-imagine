#!/usr/bin/env python3
"""Lossless multi-instance native-map scene page from authentic ABI2 pages.

Shared dictionary for exact original descriptor words, shared sprite color
dictionary, deduplicated optical world cells. Dynamic region contains only
raw context indices and source epoch; immutable native model programs and
materials remain the same for each original lighting capture.
This is a CPU format proof, not a native renderer or production world claim.
"""
import argparse,json,pathlib,hashlib,math,re
from compile_scene_optical_field import BASE,word,checksum
from scene_optical_context_wire import decode_pages,tuple_symbols,untuple
from compile_native_visible_map_page import HDR,QOFFSET,QWORDS,align128

def sha(b):return hashlib.sha256(b).hexdigest()
def syms(words):return [d for w in words for d in word(w)]
def dictionary(rows):return sorted(set(rows))
def ids(rows,d):
 inv={v:i for i,v in enumerate(d)}
 return [inv[x] for x in rows]
def indexed(rows,d):
 ix=ids(rows,d)
 if len(d)<=BASE:return ix,1
 assert len(d)<=BASE**2
 return [v for i in ix for v in (i//BASE,i%BASE)],2
def decode_ix(raw,i,width):
 return raw[i] if width==1 else raw[i*2]*BASE+raw[i*2+1]
def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('source',type=pathlib.Path);ap.add_argument('palette',type=pathlib.Path);ap.add_argument('out',type=pathlib.Path);ap.add_argument('--optical-capacity',type=int,default=192);ap.add_argument('--resident',action='store_true');ap.add_argument('--common-words',type=pathlib.Path);a=ap.parse_args();assert 1<=a.optical_capacity<=BASE**2 and (not a.common_words or a.resident)
 src=json.loads((a.source/'visible-map-page-receipt.json').read_text());pal=json.loads(a.palette.read_text());assert sha(a.palette.read_bytes())==src['palette_sha'];packet=pal['packetBytes'];inv={v:i for i,v in enumerate(packet)}
 def read(b,off,n):
  result=[]
  for j in range(n):
   x=0
   for v in b[off+j*5:off+j*5+5]:x=x*BASE+inv[v]
   assert x<=0xffffffff;result.append(x)
  return result
 phases={};models=None;materials=None;contexts={}
 for r in src['page_receipts']:
  phase=r['capture'];sid=r['sample'];b=(a.source/f'{phase}-sample{sid}.map').read_bytes();assert sha(b)==r['page_sha256'];h=read(b,HDR,24);assert h[1]==2 and h[-1]==checksum(h[:-1])
  q=read(b,QOFFSET,h[3]*QWORDS);m=[];pix=[]
  for i in range(h[6]):
   w=read(b,h[7]+i*30,6);pixels=read(b,w[3],w[1]*w[2]);m.append((tuple(w[:3]+w[4:]),tuple(pixels)))
  bb=read(b,h[22],(h[21]-h[22])//5)
  row=(sid,tuple(r['source_position']),tuple(q),tuple(m),tuple(bb),h[11],tuple(h[16:19]))
  phases.setdefault(phase,[]).append((row,h[10],h[19],h[20]))
  raw=decode_pages([b],(5,5,5),sid,packet);world=contexts.setdefault(phase,{})
  pos=r['source_position']
  for i,cell in enumerate(raw):
   y,z,x=i//25,i//5%5,i%5;p=(pos[0]+x-2,pos[1]+y-2,pos[2]+z-2)
   assert world.setdefault(p,cell)==cell, ('overlap conflict',phase,p)
 base=next(iter(phases));models=[x[0]for x in phases[base]]
 if a.resident:
  # Source model program bank is a union of original captured resident variants.
  # Raw scene updates carry only cells. Program choices are verified offline,
  # never transmitted in a phase update.
  models=list(dict.fromkeys(x[0]for rows in phases.values()for x in rows))
  expected_positions={x[1]for x in models}
  assert all({x[0][1]for x in rows}==expected_positions and len(rows)==len(expected_positions)for rows in phases.values())
 else:assert all([x[0]for x in rows]==models for rows in phases.values())
 # A rectangular raw world tile with explicit unknown holes.
 coords=set(contexts[base]);assert all(set(w)==coords for w in contexts.values())
 origin=tuple(min(p[j]for p in coords)for j in range(3));shape=tuple(max(p[j]for p in coords)-origin[j]+1 for j in range(3))
 points=[(x+origin[0],y+origin[1],z+origin[2])for y in range(shape[1])for z in range(shape[2])for x in range(shape[0])]
 raw_by_phase={k:[w.get(p,(0,0,0))for p in points]for k,w in contexts.items()}
 # Online append-only optical IDs. The first page never sees future phase facts.
 optic_by_phase={};optic=[(0,0,0)];seen=set(optic)
 for phase,raw in raw_by_phase.items():
  for v in raw:
   if v not in seen:seen.add(v);optic.append(v)
  assert len(optic)<=a.optical_capacity,'optical dictionary full: split/rebind tile or use wide page'
  optic_by_phase[phase]=tuple(optic)
 ow=1 if a.optical_capacity<=BASE else 2
 def encode_opt(rows,d):
  ix=ids(rows,d)
  return ix if ow==1 else [v for i in ix for v in (i//BASE,i%BASE)]
 # Shared exact RGBA values, static original descriptor words and sprites.
 gd=dictionary([w for row in models for w in row[2]])
 common=[];common_sha=None
 if a.common_words:
  common=[int(v,16)for v in re.findall(r'0x([0-9a-fA-F]{8})u',a.common_words.read_text())]
  assert len(common)==64 and len(set(common))==64;common_sha=sha(a.common_words.read_bytes())
  gd=[v for v in gd if v not in common]
 full_gd=common+gd
 materials=list(dict.fromkeys(m for row in models for m in row[3]))
 pd=dictionary([v for _,p in materials for v in p])
 qwords=[w for row in models for w in row[2]];qix,qw=indexed(qwords,full_gd)
 pixels=[v for _,p in materials for v in p];pixix,pw=indexed(pixels,pd)
 # Fixed directory: id,position xyz, quad index offset/count, material ref offset/count,
 # BVH word offset/count, native state ID, source hash prefixes (14 u32).
 qoff=moff=boff=0;direct=[];mrefs=[];bwords=[]
 for sid,pos,q,ms,bv,native,hashes in models:
  direct.extend((sid,*[x&0xffffffff for x in pos],qoff,len(q)//QWORDS,moff,len(ms),boff,len(bv),native,*hashes))
  qoff+=len(q);mrefs.extend(materials.index(m)for m in ms);moff+=len(ms);bwords.extend(bv);boff+=len(bv)
 assert len(direct)==14*len(models);assert len(materials)<=BASE
 mtable=[];off=0
 for (sid,w,h,opaque,hsh),p in materials:mtable.extend((sid,w,h,off,opaque,hsh));off+=len(p)
 dyn=encode_opt(raw_by_phase[base],optic_by_phase[base])
 # Page: fixed header at0, dynamic raw cell grid at128, static tables after aligned grid.
 dynamic=128;cursor=align128(dynamic+len(dyn));sections={}
 def place(name,data):
  nonlocal cursor
  sections[name]=(cursor,data);cursor+=len(data)
 place('optical_dictionary',[0]*(a.optical_capacity*12))
 place('directory',syms(direct));place('geometry_dictionary',syms(gd));place('quad_indices',qix)
 place('material_refs',mrefs);place('material_table',syms(mtable));place('color_dictionary',syms(pd));place('pixel_indices',pixix);place('bvh_words',syms(bwords))
 dispatch=None
 if a.resident:
  # Kind1 is exact complete captured raw source witness, strictly bounded
  # verification fallback. Not a claim of arbitrary source context behavior.
  # Kind2 reserved for source dependency/decision program lowering.
  inst=[];variants=[];wit=[];oracle={k:[]for k in phases};all_witness_cells=[]
  for pos in sorted(expected_positions):
   by_condition={}
   for phase,rows in phases.items():
    row=next(x[0]for x in rows if x[0][1]==pos)
    native=row[5]+1
    w=tuple(contexts[phase][(pos[0]+x,pos[1]+y,pos[2]+z)]for y in range(-2,3)for z in range(-2,3)for x in range(-2,3))
    assert w[62][0]&0x1ffff==native
    program=models.index(row)
    assert by_condition.setdefault((native,w),program)==program,'identical raw witness maps to different source program; opaque dependency'
    oracle[phase].append({'position':pos,'program':program,'nativeStatePlusOne':native})
   inst.extend((*[x&0xffffffff for x in pos],len(variants)//5,len(by_condition)))
   for (native,w),idx in by_condition.items():
    variants.extend((idx,native,1,len(wit),len(w)));wit.extend(w)
  wd=dictionary(wit);wix,ww=indexed(wit,wd)
  dispatch_offset=cursor;cursor+=65 if common else 60
  place('resident_instances',syms(inst));place('resident_variants',syms(variants));place('resident_witness_dictionary',[s for t in wd for s in tuple_symbols(t)])
  place('resident_witness_indices',wix)
  dh=[0x43495253,2 if common else 1,len(inst)//5,len(variants)//5,len(wd),ww,*[sections[k][0]for k in ('resident_instances','resident_variants','resident_witness_dictionary','resident_witness_indices')],cursor]
  assert len(dh)==11
  if common:dh.append(int(common_sha[:8],16))
  dh.append(checksum(dh))
  dispatch={'offset':dispatch_offset,'header':dh,'instance_count':len(inst)//5,'variant_count':len(variants)//5,'witness_cells':len(wit),'witness_dictionary_count':len(wd),'expected_offline_programs':oracle}
  # Independent exact lookup on every source phase; no final program choice
  # stored in network page dynamic bytes.
  for phase,expected in oracle.items():
   for e in expected:
    pos=e['position'];w=tuple(contexts[phase][(pos[0]+x,pos[1]+y,pos[2]+z)]for y in range(-2,3)for z in range(-2,3)for x in range(-2,3))
    i=sorted(expected_positions).index(pos);off,count=inst[i*5+3:i*5+5];matches=[]
    for j in range(off,off+count):
     prog,native,kind,start,n=variants[j*5:j*5+5]
     if native==e['nativeStatePlusOne'] and tuple(wit[start:start+n])==w:matches.append(prog)
    assert matches==[e['program']]
 assert cursor<=16384,('scene exceeds native map capacity',cursor)
 a.out.mkdir(parents=True,exist_ok=False);receipts=[];staticsha=None
 for phase,rows in phases.items():
  opt=optic_by_phase[phase];dyn=encode_opt(raw_by_phase[phase],opt);out=[0]*16384;out[dynamic:dynamic+len(dyn)]=dyn
  # header fields: magic,ABI, phase source epoch hash, origin xyz, shape xyz,
  # instanceCount,raw optical index width,dict count,geometry width/color width,
  # 9 static section offsets, used end, checksum.
  import struct
  epoch=rows[0][1];assert all(x[1]==epoch for x in rows)
  header=[0x43494d43,4 if common else 3 if a.resident else 1,epoch,*[x&0xffffffff for x in origin],*shape,len(models),ow,len(opt),qw,pw,*[v[0]for v in list(sections.values())[:9]],cursor]
  assert len(header)==24;header.append(checksum(header));out[:125]=syms(header)
  if dispatch:
   off=dispatch['offset'];assert off<BASE**3
   out[125:128]=[off//(BASE*BASE),off//BASE%BASE,off%BASE]
   out[off:off+5*len(dispatch['header'])]=syms(dispatch['header'])
  for off,data in sections.values():out[off:off+len(data)]=data
  doff=sections['optical_dictionary'][0];payload=[s for t in opt for s in tuple_symbols(t)];out[doff:doff+len(payload)]=payload
  enc=bytes(packet[v]for v in out);assert read(enc,0,25)==header
  static=sha(enc[sections['directory'][0]:cursor]);assert staticsha is None or staticsha==static;staticsha=static
  raw=[inv[v]for v in enc];dc=sections['optical_dictionary'][0]
  od=[untuple(raw[dc+i*12:dc+(i+1)*12])for i in range(len(opt))]
  assert [od[decode_ix(raw[dynamic:dynamic+len(dyn)],i,ow)]for i in range(len(points))]==raw_by_phase[phase]
  gi=sections['geometry_dictionary'][0];g=common+read(enc,gi,len(gd));qi=sections['quad_indices'][0]
  assert [g[decode_ix(raw[qi:qi+len(qix)],i,qw)]for i in range(len(qwords))]==qwords
  pi=sections['color_dictionary'][0];colors=read(enc,pi,len(pd));px=sections['pixel_indices'][0]
  assert [colors[decode_ix(raw[px:px+len(pixix)],i,pw)]for i in range(len(pixels))]==pixels
  for key,expect in [('directory',direct),('material_table',mtable),('bvh_words',bwords)]:assert read(enc,sections[key][0],len(expect))==expect
  (a.out/(phase+'.map')).write_bytes(enc);receipts.append({'phase':phase,'sha256':sha(enc),'immutable_sha256':static,'source_epoch':epoch,'optical_dictionary_count':len(opt)})
 result={'scope':'Lossless actual source raw scene cluster CPU wire proof. Native visible renderer/scaling not yet measured.','instances':dispatch['instance_count']if dispatch else len(models),'resident_programs':len(models),'quads':len(qwords)//QWORDS,'source_materials':len(materials),'actual_raw_cells_before_spatial_dedup':len(models)*125,'unique_world_cells':len(coords),'bounding_cells':len(points),'geometry_dictionary_words':len(gd),'geometry_common_words':len(common),'common_dictionary_sha':common_sha,'color_dictionary_words':len(pd),'optical_dictionary_rows':len(optic),'optical_dictionary_capacity':a.optical_capacity,'index_widths':[ow,qw,pw],'used_symbols':cursor,'native_capacity':16384,'dynamic_index_symbols':len(dyn),'online_optical_append_only':True,'immutable_start':sections['directory'][0],'static_sections':{k:[v[0],len(v[1])]for k,v in sections.items()},'receipts':receipts,'resident_dispatch':dispatch}
 (a.out/'cluster-page-receipt.json').write_text(json.dumps(result,indent=2)+'\n');print(json.dumps(result,indent=2))
if __name__=='__main__':main()
