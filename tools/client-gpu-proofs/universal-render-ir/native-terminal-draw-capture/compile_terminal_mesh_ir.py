#!/usr/bin/env python3
"""Exact terminal source native draw receipt -> typed raw geometry IR.
Unknown shader/GL/resource/primitive semantics remain explicit capability gaps.
Optional common CIJ1/GIK DATA-ONLY bank encoding requires authenticated original
native material pixels; does not activate a renderer or invent source visibility.
"""
import argparse, pathlib, hashlib, json, struct, math, uuid, importlib.util
from collections import defaultdict
P=pathlib.Path
sha=lambda x:hashlib.sha256(x).hexdigest()
canon=lambda x:json.dumps(x,sort_keys=True,separators=(',',':')).encode()
WIDTH={'FLOAT':4,'UBYTE':1,'BYTE':1,'USHORT':2,'SHORT':2,'UINT':4,'INT':4}

def need(ok,msg):
 if not ok:raise ValueError(msg)
def digest(x):return isinstance(x,str) and len(x)==64 and all(c in '0123456789abcdef'for c in x)
def readfile(root,name,expected,limit):
 need(isinstance(name,str)and P(name).name==name and digest(expected),'terminal binary path/hash');p=root/name;need(p.is_file()and p.resolve().parent==root.resolve()and p.stat().st_size<=limit,'terminal binary extent');b=p.read_bytes();need(sha(b)==expected,'terminal native binary hash mismatch');return b

def verify_format(m):
 stride=int(m['nativeVertexStrideBytes']);need(0<stride<=512,'native vertex stride');fields=m['nativeVertexFormat'];need(isinstance(fields,list)and 0<len(fields)<=64,'native vertex elements');seen=set();occupied=set();layout={}
 for f in fields:
  key=(f['usage'],int(f['nativeElementIndex']));eid=int(f['nativeElementId']);off=int(f['byteOffset']);size=int(f['byteExtent']);count=int(f['count']);typ=f['type'];need(eid not in seen and eid>=0 and 0<count<=16 and typ in WIDTH and size==WIDTH[typ]*count and 0<=off<=stride-size,'native vertex element format');need(not (set(range(off,off+size))&occupied),'overlapping native vertex elements');seen.add(eid);occupied.update(range(off,off+size));layout[key if key not in layout else ('UNSUPPORTED_DUPLICATE_NATIVE_USAGE',eid)]=(off,size,typ,count)
 return stride,layout

def element_words(raw,layout,byteorder):
 supported={('POSITION',0):('FLOAT',3),('COLOR',0):('UBYTE',4),('UV',0):('FLOAT',2),('UV',1):('SHORT',2),('UV',2):('SHORT',2),('NORMAL',0):('BYTE',3)}
 if not set(layout)<=set(supported) or any((typ,count)!=supported[key]for key,(_,_,typ,count) in layout.items()):raise ValueError('Native declared vertex semantics not representable by current CIJ1 V9; raw typed inputs retained')
 if ('POSITION',0) not in layout or ('UV',0) not in layout:raise ValueError('Native position/UV0 unavailable for CIJ1')
 attrs=0;words=[0]*9
 def attr(key):off,size,_,_=layout[key];return raw[off:off+size]
 def u32s(b):return list(struct.unpack(('<'if byteorder=='little'else '>')+'I'*(len(b)//4),b))
 words[0:3]=u32s(attr(('POSITION',0)));attrs|=7
 words[4:6]=u32s(attr(('UV',0)));attrs|=0x30
 if ('COLOR',0)in layout:words[3]=int.from_bytes(attr(('COLOR',0)),'little');attrs|=8
 for uv,slot in ((1,6),(2,7)):
  key=('UV',uv)
  if key in layout:
   b=attr(key);words[slot]=int.from_bytes(b[:2],byteorder)|(int.from_bytes(b[2:],byteorder)<<16);attrs|=1<<slot
 if ('NORMAL',0)in layout:words[8]=int.from_bytes(attr(('NORMAL',0)),'little');attrs|=1<<8
 for slot in (0,1,2,4,5):need(math.isfinite(struct.unpack('<f',struct.pack('<I',words[slot]))[0]),'Non-finite original terminal geometry or UV')
 return words,attrs

def verify_scope(scope):
 uuid.UUID(scope['sourceLifetime']);need(digest(scope['sourceRegistrySHA256'])and digest(scope['resourceGenerationSHA256'])and type(scope['sourceEpoch']) is int and scope['sourceEpoch']>=0 and scope['sourceKind'] and scope['sourceKey'],'Unqualified source terminal identity')

def verify_draw(source,draw):
 need(draw['kind']=='actualOriginalTerminalNativeDrawReturn' and draw['sourceComputedVisibility'] is False and draw['targetVisualAdmitted'] is False,'Not original raw terminal draw receipt');m=draw['originalVertexInputMetadata'];need(m['sourceComputedVisibility'] is False,'Source visual solve forbidden');stride,layout=verify_format(m);count=int(m['nativeVertexCount']);need(0<count<=4_000_000,'Original vertex count bound');mode=m['nativePrimitiveMode'];primitive=int(m['nativePrimitiveLength']);step=int(m['nativePrimitiveStride']);need(0<primitive<=64 and 0<step<=64,'Original primitive shape');index_count=int(m['nativeIndexCount']);need(0<index_count<=16_000_000,'Original index count');order={'LITTLE_ENDIAN':'little','BIG_ENDIAN':'big'}.get(m['nativeByteOrder']);need(order is not None,'Original vertex byte order');scope=draw['sourceScopeIdentities'];need(0<len(scope)<=8192,'Original source scope extent');
 for k,v in scope.items():need(int(k)>0,'Original source scope ID');verify_scope(v)
 ranges=[];raw_by_scope=defaultdict(list);prev_end=0;entire=True
 for r in draw['originalOwnedVertexRanges']:
  sid=str(r['sourceScope']);first=int(r['originalFirstVertex']);n=int(r['originalVertexCount']);need(sid in scope and first>=prev_end and n>0 and first+n<=count,'Original native vertex range ownership');entire&=first==prev_end;prev_end=first+n;raw=readfile(source,r['nativeVertexBinaryFile'],r['nativeVertexSHA256'],64*1024*1024);need(len(raw)==n*stride,'Original native vertex range byte count');ranges.append((sid,first,n,raw,r));raw_by_scope[sid].append((first,n,raw,r))
 need(ranges and set(raw_by_scope)==set(scope),'Incomplete original scope/range relation');entire&=prev_end==count;single=len(raw_by_scope)==1;need(entire==m['sourceOwnsEntireNativeVertexBuffer'] and single==m['sourceSingleScope'],'Original ownership flags differ');authority=m['nativeIndexAuthority'];explicit=None
 if authority in ('ORIGINAL_NATIVE_EXPLICIT_BUFFER','ORIGINAL_NATIVE_EXPLICIT_REPLACEMENT_BUFFER'):
  need(entire,'Explicit native indices include foreign vertices');width={'SHORT':2,'INT':4}.get(m['nativeIndexType']);ixorder={'LITTLE_ENDIAN':'little','BIG_ENDIAN':'big'}.get(m['nativeIndexByteOrder']);need(width and ixorder,'Original explicit index format');raw=readfile(source,draw['nativeExplicitIndexBinaryFile'],draw['nativeExplicitIndexSHA256'],64*1024*1024);need(len(raw)==index_count*width,'Original explicit index extent');explicit=[int.from_bytes(raw[i:i+width],ixorder)for i in range(0,len(raw),width)];need(all(0<=i<count for i in explicit),'Original native index references unknown vertex')
 elif authority=='UNRESOLVED_SHARED_EXPLICIT_NATIVE_INDEX_ORDER':need(not entire,'Unresolved explicit sharing scope inconsistent')
 elif authority=='ORIGINAL_NATIVE_SEQUENTIAL_MODE':need('nativeExplicitIndexBinaryFile'not in draw,'Unexpected explicit data for sequential native mode')
 else:raise ValueError('Unrecognized original native index authority')
 independent=bool(m['independentPrimitiveRangesStructurallyQualified']);structural=(entire and single) if m['nativeConnectedPrimitives'] or authority!='ORIGINAL_NATIVE_SEQUENTIAL_MODE' else primitive==step and all(first%step==0 and n%primitive==0 for _,first,n,_,_ in ranges)
 need(not independent or structural,'Original native primitive range eligibility invalid');groups=[];gaps=[]
 if mode not in ('QUADS','TRIANGLES'):gaps.append('Native primitive mode not yet exactly representable by common CIJ1 triangle topology')
 elif not independent:gaps.append('Original connected/shared/sorted or unqualified primitive ownership needs full native batch')
 else:
  if authority=='ORIGINAL_NATIVE_SEQUENTIAL_MODE':
   seq=m.get('actualOriginalSequentialIndexProgram',{});need(seq.get('known')and seq['sourceMode']==mode and digest(seq['originalSourceEngineClassResourceSHA256'])and seq['nativeGlStorageReadOrModified'] is False,'Actual original sequential index generator receipt unavailable');vs=int(seq['nativeGeneratorVertexStride']);ixs=int(seq['nativeGeneratorIndexStride']);template=list(seq['actualRelativeIndexTemplate']);need(vs>0 and ixs>0 and len(template)==ixs and index_count%ixs==0 and index_count//ixs*vs==count and all(0<=x<vs for x in template),'Original sequential index program extent');need(all(first%vs==0 and n%vs==0 for _,first,n,_,_ in ranges),'Original primitive group split');need(seq['actualOwnedGroupsVerified']==sum(n//vs for _,_,n,_,_ in ranges),'Original sequential owned groups not exactly verified')
  else:need(explicit is not None and entire and single,'Original explicit topology unavailable')
  for sid,spans in raw_by_scope.items():
   try:
    vertices=[];attrs=None;local={};indices=[]
    for first,n,raw,_ in spans:
     for i in range(n):
      v,mask=element_words(raw[i*stride:(i+1)*stride],layout,order);need(attrs is None or attrs==mask,'Mixed native vertex presence');attrs=mask;local[first+i]=len(vertices);vertices.append(v)
     if explicit is None:
      for base in range(first,first+n,vs):indices.extend(local[base+x]for x in template)
    if explicit is not None:indices=[local[i]for i in explicit]
    need(len(indices)%3==0,'Original native triangle index count');groups.append({'scope':sid,'vertices':vertices,'indices':indices,'attrs':attrs,'sourceOwnedRangeCount':len(spans)})
   except (ValueError,KeyError)as e:gaps.append(f'Scope {sid}: {e}')
 # Resource files are original local inputs only, not GPU pixels or target shader semantics.
 resources=[]
 for r in draw.get('actualSourceTextureResourceEvidence',[]):
  if r['sourceLocalResourceQualified']:
   b=readfile(source,r['sourceLocalResourceBinaryFile'],r['sourceLocalResourceSHA256'],8*1024*1024);need(len(b)==r['sourceLocalResourceBytes'],'Native local resource extent')
  need(r['nativeGpuTextureContentsProven']is False,'Local file cannot certify GPU texture texels');resources.append(r)
 if draw.get('sourceResourceFileEvidenceGenerationBound'):need(len({v['resourceGenerationSHA256']for v in scope.values()})==1,'Mixed source resource generations')
 state=draw['actualNativeDrawState'];need(state['actualGlobalGlStateComplete'] is False,'Unsupported claim of complete arbitrary GL state');
 for matrix in ('nativeModelViewF32Bits','nativeProjectionF32Bits','nativeTextureMatrixF32Bits'):need(len(state[matrix])==16,'Native transform shape')
 return {'draw':int(draw['nativeDrawSequence']),'upload':int(draw['nativeUploadSequence']),'scopeIdentities':scope,'originalVertexInputMetadata':m,'originalDrawState':state,'originalOwnedRanges':[r for *_,r in ranges],'originalLocalResourceEvidence':resources,'groups':groups,'geometryGaps':gaps,'sourceComputedVisibility':False,'targetVisualAdmitted':False}

def compile_ir(source,out,expected_capture_sha=None):
 out.mkdir(parents=True,exist_ok=False);source=source.resolve();last=0;report=[];typed=0;rows=0
 drawfile=source/'draws.jsonl';need(drawfile.stat().st_size<=256*1024*1024,'Original draw manifest bound');capture_sha=sha(drawfile.read_bytes());need(expected_capture_sha is None or capture_sha==expected_capture_sha,'Original externally pinned capture digest mismatch')
 with drawfile.open()as f:
  for line in f:
   need(len(line)<=16*1024*1024,'Original draw row bound');rows+=1;need(rows<=4096,'Original draw receipt bound');draw=json.loads(line);v=verify_draw(source,draw);need(v['draw']>last and v['upload']>0,'Original draw order not strictly increasing');last=v['draw'];programs=[]
   for group in v.pop('groups'):
    stem=f"draw-{v['draw']:06d}-scope-{group['scope']}";vb=b''.join(struct.pack('<9I',*(x&0xffffffff for x in row))for row in group['vertices']);ib=b''.join(struct.pack('<I',i)for i in group['indices']);(out/(stem+'.v9.u32')).write_bytes(vb);(out/(stem+'.tri.u32')).write_bytes(ib);programs.append({**{k:x for k,x in group.items()if k not in ('vertices','indices')},'nativeV9File':stem+'.v9.u32','nativeV9SHA256':sha(vb),'nativeTriangleFile':stem+'.tri.u32','nativeTriangleSHA256':sha(ib),'vertexCount':len(group['vertices']),'triangleCount':len(group['indices'])//3,'coordinateAuthority':'actual original terminal native upload coordinates; source model-view/projection raw inputs separate','originalMaterialAuthority':'requires actual native pixel/material witness','originalShaderSemanticAuthority':'UNBOUND','runtimeVisualAdmission':False});typed+=1
   v['commonCIJ1GeometryInputPrograms']=programs;report.append(v)
 need(rows>0,'No actual terminal source draw receipts');result={'schema':'cim-original-terminal-native-typed-mesh-ir-v1','sourceTerminalDrawReceiptSHA256':capture_sha,'sourceCaptureReceiptExternallyPinned':expected_capture_sha is not None,'sourceNativeDrawsVerified':rows,'exactCIJ1GeometryInputPrograms':typed,'sourceDrawsWithUnresolvedGeometry':sum(bool(x['geometryGaps'])for x in report),'sourceDraws':report,'sourceComputedVisibility':False,'targetVisualAdmitted':False};(out/'typed-native-mesh-ir.json').write_text(json.dumps(result,indent=2));return result

def load_module(path,name):
 spec=importlib.util.spec_from_file_location(name,path);module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module);return module

def encode_data_only_cij1(typed_root,bank_root,encoder_path,encoder_sha,palette_path,material_witness,witness_sha):
 """Use the existing original CIJ1 bank encoder and independent decoder.
 Requires separate native material/pipeline qualification; never promote raw
 terminal geometry or source-local texture files alone to a renderable bank.
 """
 import numpy as np
 ir=json.loads((typed_root/'typed-native-mesh-ir.json').read_text());need(ir['sourceCaptureReceiptExternallyPinned'] and not ir['targetVisualAdmitted'],'Original terminal input receipt must be externally pinned');need(sha(encoder_path.read_bytes())==encoder_sha,'Shared source CIJ1 encoder digest mismatch');need(sha(material_witness.read_bytes())==witness_sha,'Original material/pipeline witness digest mismatch');w=json.loads(material_witness.read_text());need(w['schema']=='cim-native-terminal-material-pipeline-witness-v1'and w['sourceTerminalDrawReceiptSHA256']==ir['sourceTerminalDrawReceiptSHA256'],'Foreign original terminal material witness');
 rows={}
 for r in w['programs']:
  key=(int(r['nativeDrawSequence']),str(r['sourceScope']));need(key not in rows,'Duplicate original terminal material witness');rows[key]=r
 enc=load_module(encoder_path,'shared_terminal_native_encoder');common=load_module(P(__file__).resolve().parent.parent/'native-generic-indexed-kernel/compile_common_native_indexed_banks.py','shared_native_bank_decoder');pal=json.loads(palette_path.read_text());palette=pal['packetBytes'];need(pal['actualStockMapPatchCodec']and len(palette)==192 and len(set(palette))==192,'Actual native raw map palette required');bank_root.mkdir(parents=True,exist_ok=False);pages=[];gaps=[]
 for draw in ir['sourceDraws']:
  for p in draw['commonCIJ1GeometryInputPrograms']:
   key=(draw['draw'],p['scope']);r=rows.get(key);state=draw['originalDrawState'];scope=draw['scopeIdentities'][p['scope']]
   try:
    need(r is not None,'No independent original native material/pipeline witness');need(r['sourcePipelineSemanticsQualified']is True and r['actualOriginalNativeTexturePixelsCaptured']is True and r['sourceMaterialBinding']=='SINGLE_AUTHENTICATED_NATIVE_RGBA_RECT'and digest(r['sourcePipelineSemanticsReceiptSHA256'])and digest(r['sourceNativeMaterialReceiptSHA256']),'Original custom shader/material semantics unresolved');need(digest(r['sourceDrawStateSHA256'])and r['sourceDrawStateSHA256']==sha(canon(state)) and r['sourceResourceGenerationSHA256']==scope['resourceGenerationSHA256'],'Mixed original native draw/material epoch');need(state['nativeShaderAuthority'] is True and state.get('actualDeclaredUniformValuesCaptured')is True,'Original direct/custom shader inputs not qualified');slots=[x for x in state.get('nativeTextureSlots',[])if x['slot']==r['sourceTextureSlot']];need(len(slots)==1 and slots[0]['resourceIdentityQualified']and r['sourceNativeTextureResourcePath'] in slots[0]['actualRegisteredResourcePaths'],'Original native material sampler identity missing');need((p['attrs']&int(r['requiredAttributeMask']))==int(r['requiredAttributeMask']),'Original required native vertex attributes absent');
    width,height=int(r['sourceWidth']),int(r['sourceHeight']);need(width>0 and height>0 and width*height<=4_194_304,'Original native material extent');pixels=readfile(material_witness.parent,r['sourceNativeRgbaFile'],r['sourceNativeRgbaSHA256'],16*1024*1024);need(len(pixels)==width*height*4,'Original native RGBA byte count');bounds=tuple(int(x)&0xffffffff for x in r['sourceUvBoundsF32Bits']);need(len(bounds)==4 and digest(r['sourceTextureAssetSHA256']),'Original texture resource bounds/identity');bvals=[struct.unpack('<f',struct.pack('<I',x))[0]for x in bounds];need(all(math.isfinite(x)and 0<=x<=1 for x in bvals)and bvals[0]<bvals[2]and bvals[1]<bvals[3],'Original exact native UV material extent');sprite=(r['sourceSpriteName'],r['sourceTextureAssetSHA256'],bounds,(width,height),pixels)
    vb=readfile(typed_root,p['nativeV9File'],p['nativeV9SHA256'],64*1024*1024);ib=readfile(typed_root,p['nativeTriangleFile'],p['nativeTriangleSHA256'],64*1024*1024);V=np.frombuffer(vb,dtype='<u4').reshape(-1,9);IX=np.frombuffer(ib,dtype='<u4').reshape(-1,3);need(len(V)==p['vertexCount'] and len(IX)==p['triangleCount'],'Original typed CIJ1 source row counts');uv=V[:,4:6].copy().view('<f4');need(np.all(uv[:,0]>=bvals[0])and np.all(uv[:,0]<=bvals[2])and np.all(uv[:,1]>=bvals[1])and np.all(uv[:,1]<=bvals[3]),'Original UV crosses unqualified texture/atlas extent');namespace=scope['sourceRegistrySHA256'];identity=sha(canon([ir['sourceTerminalDrawReceiptSHA256'],witness_sha,draw['draw'],p['scope'],p['nativeV9SHA256'],p['nativeTriangleSHA256']]));
    def part(lo,hi):
     need(hi>lo,'Empty original terminal partition');ordered={};verts=[];indices=[]
     for tri in IX[lo:hi]:
      row=[]
      for old in map(int,tri):
       if old not in ordered:ordered[old]=len(verts);verts.append(V[old])
       row.append(ordered[old])
      indices.append(row)
     v=np.array(verts,dtype='<u4');ix=np.array(indices,dtype='<u4');geom=sha(v.tobytes());ixsha=sha(ix.tobytes());cap=sha(canon([identity,lo,hi,geom,ixsha]));mats=[0]*len(ix)
     if len(ix)>128:
      mid=(lo+hi)//2;part(lo,mid);part(mid,hi);return
     try:
      raw,encReceipt=enc.encoded_page(v,ix,[sprite],mats,namespace,geom,ixsha,cap)
      need(len(raw)<=15600,'Shared native immutable bank exceeds source extent')
     except (ValueError,AssertionError,OverflowError)as bad:
      if hi-lo<2:raise ValueError('One native source triangle/material exceeds common CIJ1 capacity')from bad
      mid=(lo+hi)//2;part(lo,mid);part(mid,hi);return
     detail={'family':'original-terminal-native-draw','sourceTerminalDrawSequence':draw['draw'],'sourceScope':p['scope'],'sourceOriginalTriangleRange':[lo,hi],'sourceOriginalTypedV9SHA256':p['nativeV9SHA256'],'sourceOriginalTriangleOrderSHA256':p['nativeTriangleSHA256'],'sourceOriginalNativeTextureRGBAHash':r['sourceNativeRgbaSHA256'],'sourceOriginalPipelineSemanticsReceiptSHA256':r['sourcePipelineSemanticsReceiptSHA256'],'sourceOriginalMaterialReceiptSHA256':r['sourceNativeMaterialReceiptSHA256'],'sourceOriginalTerminalReceiptSHA256':ir['sourceTerminalDrawReceiptSHA256'],'nativeTerminalCoordinates':'UNBOUND terminal source upload coordinates; exact original source transforms separate','sourceVisibility':'UNBOUND','sourceRegistryGeneration':namespace}
     pages.append(common.write_bank(bank_root,'terminal-'+identity[:16]+'-'+str(lo)+'-'+str(hi),raw,p['attrs'],0,cap,palette,detail,v,ix,[sprite],mats))
    part(0,len(IX))
   except (ValueError,KeyError,TypeError,FileNotFoundError)as unavailable:gaps.append({'draw':key[0],'scope':key[1],'reason':str(unavailable)})
 result={'schema':'cim-original-terminal-common-cij1-data-only-v1','sourceTerminalDrawReceiptSHA256':ir['sourceTerminalDrawReceiptSHA256'],'originalMaterialPipelineWitnessSHA256':witness_sha,'sharedEncoderSHA256':encoder_sha,'sourceNativeMapPages':len(pages),'pages':pages,'gaps':gaps,'sourceGeometryCompilerNoWorldSelection':True,'targetVisualAdmitted':False};(bank_root/'terminal-common-banks.json').write_text(json.dumps(result,indent=2));return result

def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('capture',type=P);a.add_argument('out',type=P);a.add_argument('--capture-sha256');a.add_argument('--shared-native-encoder',type=P);a.add_argument('--shared-native-encoder-sha256');a.add_argument('--native-palette',type=P);a.add_argument('--original-material-witness',type=P);a.add_argument('--original-material-witness-sha256');x=a.parse_args();r=compile_ir(x.capture,x.out,x.capture_sha256);print(json.dumps({k:v for k,v in r.items()if k!='sourceDraws'},indent=2));opts=(x.shared_native_encoder,x.shared_native_encoder_sha256,x.native_palette,x.original_material_witness,x.original_material_witness_sha256);need(not any(opts)or all(opts),'All exact shared encoder/palette/material witness inputs required');
 if all(opts):
  b=encode_data_only_cij1(x.out,x.out/'cij1-data-only',*opts);print(json.dumps({k:v for k,v in b.items()if k!='pages'},indent=2))
if __name__=='__main__':main()
