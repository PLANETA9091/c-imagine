#!/usr/bin/env python3
"""Independent byte/geometry/cohort verification of common original-native
Voxy pages against native source snapshot and native actual draw commands.
No generated images or renderer performance claim.
"""
import argparse,json,struct,collections,sys
from pathlib import Path
sys.path.insert(0,str(Path(__file__).parent.parent))
from voxy_native_mesh_wire import P,sha,need,read,decode_tile
from voxy_native_material_wire import decode_model,CMAGIC
from native_voxy_mesh_abi import quad,model_metadata,geometry_section_metadata,source_draw_command
from compile_voxy_face_bank_pages import MAGIC,HDR,BANK,fnv,bounds,union
from native_voxy_face_bank import decode as decode_face
def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('sourceRun',type=P);a.add_argument('compiled',type=P);a.add_argument('palette',type=P);a.add_argument('out',type=P);a=a.parse_args();pal=json.loads(a.palette.read_text())['packetBytes'];inv={b:i for i,b in enumerate(pal)};co=json.loads((a.sourceRun/'complete.json').read_text());life=co['sourceFixtureLifetime'];counts=collections.Counter();proof=[]
 for folder in sorted(a.compiled.glob('gpu-*')):
  rawR=json.loads((folder/'source-native-pages.json').read_text());cat=json.loads((folder/'native-render-pages.json').read_text());source=a.sourceRun/folder.name;r=json.loads((source/'receipt.json').read_text());cm=(source/'original-native-draw-commands.bin').read_bytes();ps=(source/'original-native-position-scratch.bin').read_bytes();il=(source/'original-native-indirect-lookup.bin').read_bytes();colour=struct.unpack('<65536I',(source/'original-native-model-colour-buffer.bin').read_bytes())
  need(cat['schema']=='cim.native-render-pages.v1'and cat['sourceCompilerMetadata']['sourceFixtureLifetime']==life and len(rawR['pages'])==len(cat['pages']),'catalog scope')
  sections={}
  for j,x in enumerate(r['sourceNativeActualDrawnSectionSamples']):
   meta=geometry_section_metadata((source/f'section-{j}-metadata.bin').read_bytes());w=struct.unpack('<%dQ'%meta['totalQuads'],(source/f'section-{j}-native-quads.u64le').read_bytes());sections[x['sourceNativeSectionSlot']]=(meta,w)
  actualModels={x['sourceNativeModelId']:((source/f"model-{x['sourceNativeModelId']}-metadata.bin").read_bytes(),[(source/f"model-{x['sourceNativeModelId']}-mip{i}.rgba").read_bytes()for i in range(4)])for x in r['sourceNativeModelResources']}
  seen=collections.defaultdict(list);frameCounts=collections.Counter()
  for entry,piece in zip(cat['pages'],rawR['pages']):
   raw=(folder/entry['rawFile']).read_bytes();need(len(raw)==16384 and sha(raw)==entry['rawSHA256']==piece['nativePacketSHA256'] and entry['scope']=='viewer' and entry['logicalKey']==piece['logicalKey'],'stock packet catalog exact')
   ranges=entry['mutableRanges'];need(len(ranges)%2==0 and all(0<=a0<b<=BANK for a0,b in zip(ranges[::2],ranges[1::2])),'immutable source bank writable');need(all(b<=a0 for b,a0 in zip(ranges[1::2],ranges[2::2])),'overlapping mutable ranges')
   p=bytes(inv[x]for x in raw);need(sha(p[BANK:])==piece['sourceBankSHA'],'immutable bank digest mismatch');w=[read(p[i:i+5])for i in range(0,HDR,5)];need(w[0]==MAGIC and w[1]==2 and w[31]==fnv(w[:31])and w[10]==HDR and w[15]==BANK,'source native header')
   t=decode_tile(p[HDR:HDR+w[11]]);need(t['key']==int(piece['sourceNativeSectionKey'])==(w[4]<<32|w[3]) and len(t['words'])==w[7],'source packed header') # exact independent comparisons below
   ci=w[5];c=source_draw_command(cm[ci*20:(ci+1)*20]);bi=c['baseInstance'];hi,lo=struct.unpack_from('<II',ps,bi*8);slot=struct.unpack_from('<I',il,(bi+1)*4)[0];m,sourceW=sections[slot];need(t['key']==m['key']==(hi<<32|lo) and t['start']==w[6] and len(t['words'])==w[7] and w[8]==m['totalQuads']and t['groups']==m['groupCounts'],'source actual native key/group/range')
   start=c['quadStart']-m['quadStart'];stop=start+c['quadCount'];group=w[9];g0=sum(m['groupCounts'][:group]);g1=g0+m['groupCounts'][group];need(group>0 and max(g0,start)<=w[6]<w[6]+w[7]<=min(g1,stop),'source original opaque command subset')
   need(list(sourceW[w[6]:w[6]+w[7]])==t['words'],'original source native GPU packed quads changed');seen[(ci,group)].append((w[6],w[7]))
   modelMap={};cursor=BANK+10*w[16]
   for j in range(w[16]):
    at=BANK+j*10;mid=read(p[at:at+3]);base=read(p[at+3:at+7]);n=read(p[at+7:at+10]);need(base==cursor,'non-contiguous original source material');id2,face,meta,pixels=decode_face(p[base:base+n]);need(id2*6+face==mid and meta==actualModels[id2][0],'original source model identity/metadata mismatch')
    pidx=0
    # Independent absolute native atlas lookup; no reconstructed mip data.
    for mip in range(4):
     side=16>>mip;aw=(48*256)>>mip;ah=(32*256)>>mip;mw=48>>mip;mh=32>>mip
     originX=(id2%256)*mw+(face//2)*side;originY=(id2//256)*mh+(face%2)*side
     for y in range(-1,side):
      for x in range(-1,side):
       ax=(originX+x)%aw;ay=(originY+y)%ah;neighbor=ax//mw+256*(ay//mh)
       if neighbor in actualModels:
        at=((ay%mh)*mw+(ax%mw))*4;expected=int.from_bytes(actualModels[neighbor][1][mip][at:at+4],'little');need(expected==pixels[pidx],'original source actual face/gutter texel mismatch');frameCounts['exactNativeFaceAndGutterTexels']+=1
       else:
        need(pixels[pidx]is None and (x<0 or y<0),'invented original source neighbor texture');frameCounts['explicitUnknownOriginalGutterTexels']+=1
       if x>=0 and y>=0:frameCounts['exactOriginalFaceCoreTexels']+=1
       pidx+=1
    need(pidx==len(pixels),'source native face pixel count');modelMap[mid]=model_metadata(meta);cursor+=n;frameCounts['exactModelFaceRecordOccurrences']+=1
   need(cursor==w[18],'source local color table address');cbuf=p[cursor:cursor+w[19]];need(cbuf[:8]==CMAGIC and cbuf[8]==1 and len(cbuf)==16+8*read(cbuf[9:12]),'native source color table shape')
   cv={}
   for j in range(16,len(cbuf),8):
    k=read(cbuf[j:j+3]);v=read(cbuf[j+3:j+8]);need(v==colour[k] and k not in cv,'native full source color buffer mismatch');cv[k]=v
   # Direct replay of serialized BVH tree verifies complete conservative source
   # descriptor coverage without trusting compiler in-memory structure.
   qbs=[]
   for qw in t['words']:
    q=quad(qw,t['modelWidth']);need(q['sourceVoxyModelId']*6+q['sourceFace']in modelMap,'source face model missing');qbs.append(bounds(q,modelMap[q['sourceVoxyModelId']*6+q['sourceFace']]))
   ords=list(p[w[14]:w[14]+w[7]]);need(sorted(ords)==list(range(w[7])) and w[14]==w[12]+16*w[13] and w[12]==HDR+w[11],'source ordinal permutation')
   nodes=[];visited=set();leafSeen=[]
   for j in range(w[13]):
    at=w[12]+16*j;nodes.append((tuple(read(p[at+2*k:at+2*k+2])for k in range(6)),read(p[at+12:at+16])))
   def walk(i):
    need(0<=i<len(nodes)and i not in visited,'source BVH alias/cycle');visited.add(i);b,meta=nodes[i]
    if meta&65536:
     first=meta&255;n=1+((meta>>8)&3);o=ords[first:first+n];need(len(o)==n and b==union([qbs[j]for j in o]),'source actual descriptor leaf bounds');leafSeen.extend(o);return b
    l=walk(meta&255);rr=walk((meta>>8)&255);need(b==union([l,rr]),'source actual BVH parent bound');return b
   root=walk(0);need(root==tuple(w[24:30]) and len(visited)==len(nodes) and sorted(leafSeen)==list(range(w[7])),'source BVH full coverage')
   need(p[w[14]+w[7]:BANK]==bytes(BANK-(w[14]+w[7])) and p[w[17]:]==bytes(16384-w[17]),'source page unused bytes not canonical')
   frameCounts['exactNativeRawQuads']+=len(t['words']);frameCounts['exactNativeMapPackets']+=1;frameCounts['exactNativeBVHNodes']+=len(nodes);frameCounts['exactSourceLUTEntries']+=len(cv)
  for ci in range(len(cm)//20):
   if ci in rawR['uncoveredDrawCommands']:continue
   c=source_draw_command(cm[ci*20:(ci+1)*20]);slot=struct.unpack_from('<I',il,(c['baseInstance']+1)*4)[0];m,_=sections[slot];start=c['quadStart']-m['quadStart'];stop=start+c['quadCount'];offset=0
   for group,gc in enumerate(m['groupCounts']):
    a0=max(start,offset);b=min(stop,offset+gc);offset+=gc
    if a0>=b or group==0:continue
    for pos,n in seen[(ci,group)]:need(pos==a0,'gapped/duplicated actual native draw segment');a0+=n
    need(a0==b,'incomplete original source actual opaque draw coverage')
  counts.update(frameCounts);proof.append({'sourceFrame':folder.name,'allCapturedOriginalOpaqueRangesComplete':True,'uncoveredOriginalDrawCommands':rawR['uncoveredDrawCommands'],'counts':dict(frameCounts)})
 a.out.write_text(json.dumps({'scope':__doc__,'sourceFixtureLifetime':life,'counts':dict(counts),'frames':proof,'stockTargetVisualEquivalence':False},indent=2)+'\n');print(dict(counts))
if __name__=='__main__':main()
