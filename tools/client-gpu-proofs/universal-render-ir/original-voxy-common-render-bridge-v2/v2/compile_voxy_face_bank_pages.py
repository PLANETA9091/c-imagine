#!/usr/bin/env python3
"""Compile ORIGINAL native Voxy-produced GPU draw ranges for stock client
packed geometry reconstruction. Actual source mesh words and native material
resources are retained as-is. BVH is a conservative spatial index only;
not a mesher, LOD selector or synthetic source geometry.
"""
import argparse,json,struct,hashlib,math,collections,sys
from pathlib import Path
sys.path.insert(0,str(Path(__file__).parent.parent))
from voxy_native_mesh_wire import P,sha,need,number,read,section_meta,encode_tile,decode_tile
from voxy_native_material_wire import encode_model,decode_model,encode_colour
from native_voxy_mesh_abi import quad,model_metadata,geometry_section_metadata,source_draw_command
from native_voxy_face_geometry import descriptor,corner
from native_voxy_face_bank import encode as encode_face,decode as decode_face
MAGIC=0x43495658;VERSION=2;HDR=160;BANK=4096;END=16128;MAXQ=128
def fnv(words):
 h=0x811c9dc5
 for w in words:h=((h^w)*0x01000193)&0xffffffff
 return h
def bounds(q,model):
 d=descriptor(q,model);p=[corner(d,i)[0]for i in range(4)]
 return tuple(math.floor(min(v[i]for v in p)*16)+1 for i in range(3))+tuple(math.ceil(max(v[i]for v in p)*16)+1 for i in range(3))
def union(rows):return tuple(min(x[i]for x in rows)for i in range(3))+tuple(max(x[i]for x in rows)for i in range(3,6))
def bvh(x):
 nodes=[];ordinals=[]
 def rec(ids):
  n=len(nodes);b=union([x[i]for i in ids]);nodes.append(None)
  if len(ids)<=4:
   first=len(ordinals);ordinals.extend(ids);meta=65536|first|((len(ids)-1)<<8)
  else:
   ax=max(range(3),key=lambda i:b[i+3]-b[i]);ids.sort(key=lambda i:(x[i][ax]+x[i][ax+3],i));mid=len(ids)//2;l=rec(ids[:mid]);r=rec(ids[mid:]);meta=l|(r<<8)
  nodes[n]=(b,meta);return n
 need(rec(list(range(len(x))))==0 and len(nodes)<=63 and sorted(ordinals)==list(range(len(x))),'invalid native conservative BVH')
 def walk(n,seen):
  b,m=nodes[n];need(n not in seen,'native conservative BVH cycle');seen.add(n)
  if m&65536:
   ids=ordinals[m&255:(m&255)+1+((m>>8)&3)];need(ids and b==union([x[i]for i in ids]),'native leaf conservative bounds');return
  for c in (m&255,(m>>8)&255):
   cb=nodes[c][0];need(all(b[i]<=cb[i]and b[i+3]>=cb[i+3]for i in range(3)),'parent conservative bound');walk(c,seen)
 seen=set();walk(0,seen);need(len(seen)==len(nodes),'unreachable native conservative node')
 return nodes,ordinals
def make_page(words,absStart,m,group,cmd,frame,materials,metadata,colour,life):
 modelIds=sorted({quad(w,m['modelWidth'])['sourceVoxyModelId']for w in words});faceKeys=sorted({6*quad(w,m['modelWidth'])['sourceVoxyModelId']+quad(w,m['modelWidth'])['sourceFace']for w in words});md=[];cursor=BANK+10*len(faceKeys);bank=bytearray();mapped={}
 for i in faceKeys:
  p=materials[i];md.append((i,cursor,len(p)));mapped[i]=cursor;cursor+=len(p);bank+=p
 if cursor>END:raise OverflowError('source immutable local material bank capacity')
 usedColor={}
 for w in words:
  q=quad(w,m['modelWidth']);mi=metadata[q['sourceVoxyModelId']];d=descriptor(q,mi)
  if d['tintMode'] in (1,2) and d['biomeTint']:
   idx=(d['sourceColorTint']+q['sourceVoxyBiomeId'])&0xffffffff
   need(idx<len(colour),'source actual native semantic tint unknown');usedColor[idx]=colour[idx]
 color=encode_colour(usedColor);colorOff=cursor;bank+=color;cursor+=len(color)
 if cursor>END:raise OverflowError('source immutable local colour bank capacity')
 mesh=encode_tile(words,absStart,m);t=decode_tile(mesh);need(t['words']==words and t['start']==absStart,'original source packed mesh changed');bvhRows,ordinals=bvh([bounds(quad(w,m['modelWidth']),metadata[quad(w,m['modelWidth'])['sourceVoxyModelId']])for w in words]);bvhOff=HDR+len(mesh);ordOff=bvhOff+16*len(bvhRows);end=ordOff+len(ordinals)
 if end>BANK:raise OverflowError('source mutable native mesh acceleration capacity')
 # Native model directory uses 3+4+3 symbols: native id, absolute slot, body size.
 bankDir=b''.join(number(i,3)+number(at,4)+number(n,3)for i,at,n in md)
 # Source life, native key and bank allocation are immutable. Native draw
 # command position/group/coverage live in exact source receipt.
 h=[MAGIC,VERSION,int(sha(life.encode())[:8],16),m['key']&0xffffffff,m['key']>>32,cmd,absStart,len(words),m['total'],group,HDR,len(mesh),bvhOff,len(bvhRows),ordOff,BANK,len(faceKeys),cursor,colorOff,len(color),int(m['sourceRawSHA256'][:8],16),0,frame,m['level'],*bvhRows[0][0],0]
 need(len(h)==31,'native common header length');h.append(fnv(h));header=b''.join(number(w,5)for w in h);nodes=b''.join(b''.join(number(v,2)for v in b)+number(meta,4)for b,meta in bvhRows)
 p=header+mesh+nodes+bytes(ordinals)+bytes(BANK-end)+bankDir+bank
 need(len(p)==cursor and all(v<192 for v in p),'native common raw source page exact bounds')
 p=p+bytes(16384-len(p))
 for i,at,n in md:
  mid,face,_,_=decode_face(p[at:at+n]);need(mid*6+face==i,'actual source model face bank identity')
 return p,{'sourceOriginalQuadCount':len(words),'sourceOriginalQuadStart':absStart,'sourceOriginalQuadWordsSHA':sha(struct.pack('<%dQ'%len(words),*words)),'sourceModelIds':modelIds,'sourceNativeModelFaceKeys':faceKeys,'sourceBankSHA':sha(p[BANK:]),'nativeBVHNodes':len(bvhRows),'nativeSourceOriginalColorEntries':len(usedColor),'logicalUsedSymbols':cursor,'sourceLocalConservativeBoundsSixteenthPlus1':bvhRows[0][0]}
def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('sourceRun',type=P);a.add_argument('out',type=P);a.add_argument('--pack-sha1',required=True);a.add_argument('--palette',type=P,required=True);a.add_argument('--carrier-private-north',nargs=3,type=int,metavar=('X','Y','Z'));a=a.parse_args();need(len(a.pack_sha1)==40 and all(c in '0123456789abcdef'for c in a.pack_sha1),'exact common pack SHA1 missing');a.out.mkdir(parents=True,exist_ok=False)
 palette=json.loads(a.palette.read_text())['packetBytes'];need(len(palette)==192 and len(set(palette))==192,'exact native map optical alphabet');comp=json.loads((a.sourceRun/'complete.json').read_text());need(comp['actualNativeVoxyRuntime']and comp['originalSourceVoxyDataOnly']and comp['sourceObserverNeverGeneratedLOD']and not comp['ownerWorldModified'],'original native Voxy source unavailable');life=comp['sourceFixtureLifetime'];counts=collections.Counter();proof=[]
 for fp in sorted(a.sourceRun.glob('gpu-*/receipt.json')):
  f=fp.parent;r=json.loads(fp.read_text());need(r['sourceFixtureLifetime']==life and r['sourceGPUOriginalNativeDrawSubmissionObserved']and r['sourceOriginalTerrainShaderLinked'],'actual source native render proof');frame=r['sourceNativeViewportFrameId'];folder=a.out/f.name;folder.mkdir();materials={};metadata={};actualRaw={};unknownFaceTexels=0;faceCoreTexels=0
  for x in r['sourceNativeModelResources']:
   i=x['sourceNativeModelId'];mb=(f/f'model-{i}-metadata.bin').read_bytes();need(sha(mb)==x['sourceNativeGPUModelRecordSHA256'],'original native model meta SHA');mips=[]
   for mi in x['sourceNativeModelTileMipRGBA']:
    raw=(f/f"model-{i}-mip{mi['level']}.rgba").read_bytes();need(sha(raw)==mi['sha256'],'original native model mip SHA');mips.append(raw)
   metadata[i]=model_metadata(mb);actualRaw[i]=(mb,mips)
  for mi,model in actualRaw.items():
   for face,fd in enumerate(metadata[mi]['sourceFaceData']):
    if fd==0xffffffff:continue
    pp,unknown=encode_face(actualRaw,mi,face);materials[mi*6+face]=pp;unknownFaceTexels+=unknown;faceCoreTexels+=340
  cb=(f/'original-native-model-colour-buffer.bin').read_bytes();need(sha(cb)==r['sourceNativeModelColourBufferSHA256'],'source LUT SHA');colour=struct.unpack('<65536I',cb)
  cm=(f/'original-native-draw-commands.bin').read_bytes();ps=(f/'original-native-position-scratch.bin').read_bytes();il=(f/'original-native-indirect-lookup.bin').read_bytes();need(sha(cm)==r['sourceNativeDrawCommandSHA256']and sha(ps)==r['sourceNativePositionScratchSHA256']and sha(il)==r['sourceNativeIndirectLookupSHA256'],'native GPU draw stream digest')
  sections={}
  for j,x in enumerate(r['sourceNativeActualDrawnSectionSamples']):
   raw=(f/f'section-{j}-native-quads.u64le').read_bytes();mb=(f/f'section-{j}-metadata.bin').read_bytes();need(sha(raw)==x['sourceNativeGPUGeometrySHA256']and sha(mb)==x['sourceNativeGPUSectionMetadataSHA256'],'source original mesh digest');d=geometry_section_metadata(mb);need(d['key']==int(x['keyUnsigned']) and d['groupCounts']==x['sourceNativeEightGeometryGroupCounts'],'source actual metadata mismatch');m=section_meta(d['key'],int(x['sourceNativeSectionAABB']),256,d['groupCounts'],16 if r['sourceActualGL_ARB_gpu_shader_int64']else 20,raw);sections[x['sourceNativeSectionSlot']]=(d,m,struct.unpack('<%dQ'%m['total'],raw))
  pages=[];details=[];missing=[];cc=collections.Counter();original=[]
  for ci in range(len(cm)//20):
   c=source_draw_command(cm[ci*20:(ci+1)*20]);bi=c['baseInstance'];hi,lo=struct.unpack_from('<II',ps,bi*8);slot=struct.unpack_from('<I',il,(bi+1)*4)[0]
   if slot not in sections:missing.append(ci);continue
   d,m,w=sections[slot];need((hi<<32|lo)==d['key'] and c['instanceCount']==1 and c['quadStart']is not None and c['quadCount']is not None,'source actual draw lookup');start=c['quadStart']-d['quadStart'];stop=start+c['quadCount'];need(0<=start<stop<=m['total'],'source original draw quad range mismatch');cc['coveredDrawCommands']+=1
   off=0
   for group,gc in enumerate(m['groups']):
    lo0=max(start,off);hi0=min(stop,off+gc);off+=gc
    if lo0>=hi0:continue
    if group==0:cc['refusedTranslucentRawQuads']+=hi0-lo0;continue
    # Native original grouped range is retained, no synthetic geometry.
    i=lo0;seg=0
    while i<hi0:
     n=min(hi0-i,MAXQ)
     while n:
      try:p,md=make_page(list(w[i:i+n]),i,m,group,ci,frame,materials,metadata,colour,life);break
      except OverflowError:n//=2
     need(n>0,'original native mesh/model cannot fit exact local source bank');raw=bytes(palette[v]for v in p);need(len(raw)==16384,'stock native map payload size');name=f'command-{ci:04d}-group-{group}-segment-{seg:03d}.map';(folder/name).write_bytes(raw)
     k=f'private-native-voxy|{life}|minecraft:overworld|{m["key"]}|{group}|{ci}|{seg}|{md["sourceBankSHA"][:20]}'
     carrier=[]
     if a.carrier_private_north:
      x,y,z=a.carrier_private_north;carrier=[{'carrierKey':k+'|private-north','x':x,'y':y,'z':z,'face':'NORTH'}]
     # Bank and source world/section identity cannot change in a raw patch.
     # Logical key changes when bank/capability identity changes.
     pages.append({'logicalKey':k,'scope':'viewer','rawFile':name,'rawSHA256':sha(raw),'mutableRanges':[25,75,100,150,155,4096],'carriers':carrier})
     md.update({'sourceNativeFrame':f.name,'sourceNativeSectionKey':str(m['key']),'sourceOriginalDrawCommandIndex':ci,'sourceNativeGroup':group,'sourceWholeOriginalSectionRawSHA256':m['sourceRawSHA256'],'mapFile':name,'nativePacketSHA256':sha(raw),'logicalKey':k});details.append(md);cc['nativeOriginalOpaqueRawQuads']+=n;cc['nativePages']+=1;original.extend(w[i:i+n]);i+=n;seg+=1
  nativeCatalog={'schema':'cim.native-render-pages.v1','packSha1':a.pack_sha1,'pages':pages,'sourceCompilerMetadata':{'sourceFixtureLifetime':life,'sourceNativeDimension':'minecraft:overworld','sourceOriginalVoxyRuntime':True,'sourceOriginalGPUFrame':frame,'sourceCaptureReceiptSHA256':sha(fp.read_bytes()),'sourceNativeOpaqueDrawStreamSHA256':sha(cm),'sourceRawSectionIdentityAndMaterialBankSHARequired':True,'sourceUncapturedDrawCommands':missing,'privateDiagnosticOnly':True,'stockSourceVisualParityProven':False,'originalTranslucentDrawPassNotCaptured':True,'sourceOriginalTextureSamplerStateAndSourceLightingNotQualified':True,'nativeActualFaceBankVersion':2,'nativeOriginalSourceFaceCorePixels':faceCoreTexels,'nativeOriginalNeighborGutterUnknownPixels':unknownFaceTexels,'carrierQualification':'private NORTH candidate only; default none. Runtime must bind actual carrier visibility/nonpickability and camera.'}}
  (folder/'native-render-pages.json').write_text(json.dumps(nativeCatalog,indent=2)+'\n');(folder/'source-native-pages.json').write_text(json.dumps({'counts':dict(cc),'uncoveredDrawCommands':missing,'pages':details},indent=2)+'\n');proof.append({'sourceOriginalNativeFrame':f.name,'actualOriginalCommands':len(cm)//20,'sourceUncapturedCommands':len(missing),'counts':dict(cc),'catalogSHA':sha((folder/'native-render-pages.json').read_bytes())});counts.update(cc)
 (a.out/'proof.json').write_text(json.dumps({'scope':__doc__,'counts':dict(counts),'originalActualSourceVoxyFixtureLifetime':life,'sourceOriginalVoxyLODOnly':True,'nativeMapBytes':16384,'sourceFrames':proof,'basePaletteSHA256':sha(a.palette.read_bytes()),'packSHA1':a.pack_sha1,'stockTargetVisualEquivalence':False},indent=2)+'\n');print(dict(counts),proof)
if __name__=='__main__':main()
