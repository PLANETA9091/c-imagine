#!/usr/bin/env python3
"""Lossless transport for original Voxy native GPU model records, original
material atlas mip texels, and referenced original colour buffer entries.
No mip generation or shader reconstruction. Original source lifetime binding
and full SHA receipts are external to optical map payloads.
"""
import argparse,json,struct,collections
from voxy_native_mesh_wire import P,sha,need,number,read,grouping,CAP
from native_voxy_mesh_abi import quad,model_metadata,model_tile,source_draw_command,geometry_section_metadata
SMAGIC=bytes([19,177,49,117,6,102,181,54])
CMAGIC=bytes([119,27,84,55,170,11,190,75])
MIPPIX=[1536,384,96,24];NP=sum(MIPPIX);HEADER=32
def radix_encode(vals,k):
 g,d=grouping(k);data=bytearray()
 if d:
  for i in range(0,len(vals),g):
   x=0
   for j in range(g):x=x*k+(vals[i+j]if i+j<len(vals)else 0)
   data+=number(x,d)
 return g,d,bytes(data)
def radix_decode(data,k,g,d,n):
 need((g,d)==grouping(k) and len(data)==((n+g-1)//g)*d,'material radix length')
 if k==1:return [0]*n
 vals=[]
 for i in range(0,len(data),d):
  x=read(data[i:i+d]);r=[0]*g
  for j in range(g-1,-1,-1):x,r[j]=divmod(x,k)
  need(x==0,'material radix overflow');vals+=r
 return vals[:n]
def encode_model(i,raw,mips):
 need(len(raw)==64 and [len(x)//4 for x in mips]==MIPPIX,'actual native material shape');words=struct.unpack('<%dI'%NP,b''.join(mips));v=sorted(set(words));k=len(v);index={x:i for i,x in enumerate(v)};g,d,s=radix_encode([index[x]for x in words],k)
 h=SMAGIC+bytes([1])+number(i,3)+number(k,3)+bytes([g,d])+number(NP,3)+bytes(12);need(len(h)==HEADER,'material header length')
 p=h+b''.join(number(x,5)for x in struct.unpack('<16I',raw))+b''.join(number(x,5)for x in v)+s
 need(len(p)<=CAP,'original model material exceeds map body');return p
def decode_model(p):
 need(HEADER<=len(p)<=CAP and p[:8]==SMAGIC and p[8]==1 and p[20:32]==bytes(12),'material header');i=read(p[9:12]);k=read(p[12:15]);g,d=p[15:17];n=read(p[17:20]);need(i<65536 and 0<k<=NP and n==NP,'source material bounds');di=HEADER+80;end=di+5*k;meta=struct.pack('<16I',*[read(p[j:j+5])for j in range(HEADER,di,5)]);v=[read(p[j:j+5])for j in range(di,end,5)];need(v==sorted(set(v))and all(x<2**32 for x in v),'material exact palette');words=[v[x]for x in radix_decode(p[end:],k,g,d,n)];out=[];off=0
 for n0 in MIPPIX:out.append(struct.pack('<%dI'%n0,*words[off:off+n0]));off+=n0
 return i,meta,out
def encode_colour(entries):
 items=sorted(entries.items());need(all(0<=i<65536 and 0<=v<2**32 for i,v in items),'native source colour array bounds')
 p=CMAGIC+bytes([1])+number(len(items),3)+bytes(4)+b''.join(number(i,3)+number(v,5)for i,v in items);need(len(p)<=CAP,'source color map body full')
 need(p[:8]==CMAGIC and p[8]==1 and p[12:16]==bytes(4) and len(p)==16+8*read(p[9:12]),'source colour map header')
 out=[(read(p[j:j+3]),read(p[j+3:j+8]))for j in range(16,len(p),8)];need(out==items,'exact color map roundtrip');return p
def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('sourceRun',type=P);a.add_argument('out',type=P);a=a.parse_args();a.out.mkdir(parents=True,exist_ok=False);source=a.sourceRun;comp=json.loads((source/'complete.json').read_text());need(comp['actualNativeVoxyRuntime']and comp['originalSourceVoxyDataOnly']and comp['sourceObserverNeverGeneratedLOD']and not comp['ownerWorldModified'],'source native actual fixture missing');life=comp['sourceFixtureLifetime'];rows={};frames=[];observed={}
 for path in sorted(source.glob('gpu-*/receipt.json')):
  f=path.parent;r=json.loads(path.read_text());need(r['sourceFixtureLifetime']==life and r['sourceGPUOriginalNativeDrawSubmissionObserved']and r['sourceNativeModelResourceCoverageComplete']and r['sourceOriginalTerrainShaderLinked'],'original GPU source receipt')
  buf=(f/'original-native-model-colour-buffer.bin').read_bytes();need(len(buf)==262144 and sha(buf)==r['sourceNativeModelColourBufferSHA256'],'original actual native colour buffer SHA');colour=struct.unpack('<65536I',buf);meta={};frame_ids=set()
  for m in r['sourceNativeModelResources']:
   i=m['sourceNativeModelId'];frame_ids.add(i);original=(f/f'model-{i}-metadata.bin').read_bytes();need(len(original)==64 and sha(original)==m['sourceNativeGPUModelRecordSHA256'],'source exact original model record');meta[i]=model_metadata(original);mips=[]
   for level,x in enumerate(m['sourceNativeModelTileMipRGBA']):
    need(x['level']==level and tuple(x[k]for k in ('x','y','width','height'))==model_tile(i,level),'source native tile layout');b=(f/f'model-{i}-mip{level}.rgba').read_bytes();need(sha(b)==x['sha256'] and len(b)==x['width']*x['height']*4,'source native original mip hash');mips.append(b)
   need(len(mips)==4,'only four original source mip levels qualified');originaltuple=(original,tuple(mips));need(i not in observed or observed[i]==originaltuple,'source native model changed in same lifetime')
   if i not in observed:
    observed[i]=originaltuple;p=encode_model(i,original,mips);id2,b2,m2=decode_model(p);need((id2,b2,m2)==(i,original,mips),'actual original native model data roundtrip');(a.out/f'model-{i:05}.symbols').write_bytes(p);rows[i]={'sourceNativeModelId':i,'originalModelMetadataSHA':sha(original),'originalMipSHAs':list(map(sha,mips)),'rawBytes':64+sum(map(len,mips)),'exactOriginalNativeMipPixels':NP,'logicalMapSymbols':len(p),'mapPayloadSHA':sha(p),'paletteSize':read(p[12:15]),'sourceActualFrames':[]}
   rows[i]['sourceActualFrames'].append(f.name)
  cmd=(f/'original-native-draw-commands.bin').read_bytes();positions=(f/'original-native-position-scratch.bin').read_bytes();lookup=(f/'original-native-indirect-lookup.bin').read_bytes();need(sha(cmd)==r['sourceNativeDrawCommandSHA256']and sha(positions)==r['sourceNativePositionScratchSHA256']and sha(lookup)==r['sourceNativeIndirectLookupSHA256'],'source original GPU provenance')
  screenshot=(f/'actual-native-voxy-world-frame.png').read_bytes();need(sha(screenshot)==r['sourceActualSameRenderFrameScreenshotSHA256'],'source actual screenshot SHA')
  entries={};reference=0;nativeQ=0;unusedUndefined=0;semanticUnresolved=0
  for j,s in enumerate(r['sourceNativeActualDrawnSectionSamples']):
   raw=(f/f'section-{j}-native-quads.u64le').read_bytes();mb=(f/f'section-{j}-metadata.bin').read_bytes();need(sha(raw)==s['sourceNativeGPUGeometrySHA256']and sha(mb)==s['sourceNativeGPUSectionMetadataSHA256'],'original native section SHA');d=geometry_section_metadata(mb);ci=s['sourceNativeCommandIndex'];c=source_draw_command(cmd[ci*20:(ci+1)*20]);bi=c['baseInstance'];hi,lo=struct.unpack_from('<II',positions,bi*8);slot=struct.unpack_from('<I',lookup,(bi+1)*4)[0]
   need(c['instanceCount']==1 and c['quadStart']==s['sourceNativeDrawQuadStart'] and c['quadCount']==s['sourceNativeDrawQuadCount']and c['baseInstance']==s['sourceNativeDrawBaseInstance']and (hi<<32|lo)==d['key']==int(s['keyUnsigned']) and slot==s['sourceNativeSectionSlot']and d['quadStart']<=c['quadStart']<c['quadStart']+c['quadCount']<=d['quadStart']+d['totalQuads'],'actual native command/lookup/section geometry crosswalk')
   for w, in struct.iter_unpack('<Q',raw):
    q=quad(w,16 if r['sourceActualGL_ARB_gpu_shader_int64']else 20);nativeQ+=1;i=q['sourceVoxyModelId'];need(i in frame_ids,'same actual frame source model missing')
    if meta[i]['sourceFlagsA']&2:
     idx=(meta[i]['sourceColorTint']+q['sourceVoxyBiomeId'])&0xffffffff
     if idx>=65536:
      tintMode=(meta[i]['sourceFaceData'][q['sourceFace']]>>24)&3
      if tintMode in (1,2):semanticUnresolved+=1
      else:unusedUndefined+=1
     else:entries[idx]=colour[idx];reference+=1
  p=encode_colour(entries);(a.out/f'{f.name}-colour.symbols').write_bytes(p);frames.append({'sourceActualGPUFrame':f.name,'sourceNativeOriginalDrawCommandsObserved':r['sourceNativeActualDrawCount'],'sampledSectionDrawLookupCrosswalksExact':len(r['sourceNativeActualDrawnSectionSamples']),'sampledSourceNativeQuads':nativeQ,'actualSourceReferencedColourLookups':reference,'sourceUnreferencedUndefinedColourReads':unusedUndefined,'sourceTintColourUnresolved':semanticUnresolved,'distinctOriginalColourEntries':len(entries),'sourceNativeColourBufferOriginalSHA256':sha(buf),'originalColourEntryBytesExact':len(entries)*4,'logicalMapSymbols':len(p),'mapPayloadSHA':sha(p),'sourceNativeOriginalFrameSHA256':sha(screenshot)})
 out={'scope':__doc__,'sourceFixtureLifetime':life,'originalSourceVoxyRuntime':True,'cimGeneratedLOD':False,'originalModelRecordsExact':len(rows),'originalMipPixelsExact':NP*len(rows),'originalMipLevelsExact':4*len(rows),'originalMipRGBABytesExact':NP*4*len(rows),'originalModelRecordBytesExact':64*len(rows),'materialMaps':len(rows),'materialMapLogicalSymbols':sum(r['logicalMapSymbols']for r in rows.values()),'nativeColourMaps':len(frames),'nativeColourMapLogicalSymbols':sum(x['logicalMapSymbols']for x in frames),'actualSourceColourEntryReferencesExact':sum(x['actualSourceReferencedColourLookups']for x in frames),'sourceUnreferencedUndefinedColourReads':sum(x['sourceUnreferencedUndefinedColourReads']for x in frames),'sourceTintColourUnresolved':sum(x['sourceTintColourUnresolved']for x in frames),'originalDrawnSectionCommandCrosswalksExact':sum(x['sampledSectionDrawLookupCrosswalksExact']for x in frames),'maxMaterialMapBody':max(r['logicalMapSymbols']for r in rows.values()),'rows':list(rows.values()),'nativeFrameColourRows':frames,'nativeVisualParityTargetProven':False};(a.out/'proof.json').write_text(json.dumps(out,indent=2)+'\n');print({k:v for k,v in out.items()if k not in ('rows','nativeFrameColourRows')})
if __name__=='__main__':main()
