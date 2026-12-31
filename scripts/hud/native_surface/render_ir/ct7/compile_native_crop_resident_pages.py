#!/usr/bin/env python3
"""Compile immutable source crop geometry and both authenticated source material
resources into one resident indexed page. Current raw source material/halo is
separate. No selected source crop geometry, tile, face mask or pixels sent on
edits. Current scope: source crop program with direct opaque CT material and
ordinary native cutout material, both exact original source resources.
"""
import argparse,json,struct,uuid
from pathlib import Path
import numpy as np
from PIL import Image
from compile_gik_ct_actual_raw_edits import load,module,at,sha,need,words,U,B,DIRS
from compile_gik_ct_candidate_pages import fnv
from compile_native_crop_program_bank import descriptor,uv,N,q16
from compile_gik_ct_source_banks import dec
P=Path;F=lambda x:struct.unpack('<f',struct.pack('<I',x&0xffffffff))[0]

def main():
 p=argparse.ArgumentParser(description=__doc__)
 for x in ('source-run','operands','crop-proof','crop-oracle','copycat-props','template-pages','palette','atlas','native-run','root-profiles','static-materials','indexed-compiler','registry','out'):p.add_argument('--'+x,type=P,required=True)
 a=p.parse_args();a.out.mkdir(exist_ok=False);source=load(a.operands);oracle=load(a.crop_oracle);registry=source['sourceRegistrySha256'];src_registry={name:int(i)+1 for i,name in load(a.registry)['byNativeId'].items()};need(sha(a.registry.read_bytes())==registry,'source registry identity');crop_rows={r['wireId']:r for r in load(a.crop_proof)['sourceProceduralGeometry']};crop_ids={r['rawRootNativeStatePlusOne']for r in oracle['roots']};need(len(crop_ids)==1,'mixed crop source root resource');raw=next(iter(crop_ids));crop=list(map(descriptor,crop_rows[raw]['rawCropSourceBoxes']));materials={r['rawMaterialNativeStatePlusOne']for r in oracle['roots']};need(len(materials)==2,'unqualified dynamic material program palette')
 by_name={v:k for k,v in src_registry.items()};rp=load(a.root_profiles/'proof.json');roots={r['raw']:r for r in load(a.root_profiles/'source-root-program-directory.json')};filled=next(x for x in materials if x in roots);blank=next(x for x in materials if x!=filled);need(filled in roots and blank not in roots,'source current raw material policy');root=roots[filled];need(len(root['leafIDs'])==1,'unsupported source crop material root wrapper')
 leaf={r['sourceChildId']:r for l in (a.native_run/'source-current-original-ct-inner-leaves.jsonl').open()if(r:=json.loads(l))}[root['leafIDs'][0]];neutral={q['faceOrdinal']:q for b in leaf['sourceNeutralBuckets']for q in b['quads']};need(set(neutral)==set(range(6)),'source material neutral full face coverage');atlas={r['id']:r for l in (a.atlas/'atlas.jsonl').open()if(r:=json.loads(l)).get('type')=='sprite'}
 phases=[r['phase']for r in source['roots'][0]['phaseOperands']];ctx={phase:load(a.source_run/(phase+'-native-context.json'))for phase in phases};lifetime=struct.unpack('>4I',uuid.UUID(ctx[phases[0]]['sourceFixtureLifetime']).bytes);blank_rows=[q for j in ctx.values()for s in j['samples']if s.get('material')==by_name[blank]for l in s['sourceLayers']for q in l['sourceBakedQuads']];blank_sprites={q['sprite']for q in blank_rows};need(len(blank_sprites)==1,'unsupported source ordinary material multi-sprite');sprite=atlas[next(iter(blank_sprites))];img=a.atlas/'sprites'/(sprite['sheetSha256']+'.png');need(sha(img.read_bytes())==sprite['sheetSha256'],'actual original native sprite image identity');bounds=sprite['bounds'];need(all(list(map(F,q['atlasBoundsBits']))==bounds for q in blank_rows),'actual source blank material atlas provenance');im=Image.open(img).convert('RGBA');need(im.size==(sprite['sheetWidth'],sprite['sheetHeight'])and set(im.tobytes()[3::4])=={0,255},'source ordinary material not exact binary alpha')
 tex=(sprite['id'],sprite['sheetSha256'],tuple(map(B,bounds)),im.size,im.tobytes());v=[];idx=[];meta=[];ordered=[]
 # Original native crop capability order: six directional buckets followed
 # by explicitly always-rendered recessed face, then source crop-piece order.
 props={r:(m,f,h)for r,m,f,h in struct.iter_unpack('<IBBBx',a.copycat_props.read_bytes())};mode,facing,half=props[raw];need(mode in (1,2) and facing<6 and half<2,'source original raw crop operation family/facing/half capability')
 def unc(d):return d==facing if mode==2 else ((d==1)!=(half==0)if d<2 else d==(facing^1))
 for bucket in range(7):
  for d in range(6):
   if (6 if unc(d)else d)!=bucket:continue
   n=DIRS[d];axis=next(i for i,x in enumerate(n)if x);q=neutral[d];original=q['rawPackedVertices']
   for piece,c in enumerate(crop):
    if c[-1]&(1<<d):continue
    rawq=[];pre=[];source_vertex=[]
    for k in range(4):
     o=[F(x)for x in original[8*k:8*k+3]];need(all(x in (0.,1.)for x in o),'source material native root is not exact unit face');xyz=tuple((c[i+3] if x==1. else c[i]) for i,x in enumerate(o));need(xyz[axis]==(c[axis+3]if n[axis]>0 else c[axis]),'source neutral material native face orientation mismatch');pre.append(uv(n,tuple(x/16 for x in xyz)));source_vertex.append((tuple((xyz[i]+c[6+i])/16 for i in range(3)),original[8*k:8*k+8]))
    mn=[min(x[j]for x in pre)for j in range(2)]
    for (xyz,src),uv0 in zip(source_vertex,pre):
     uv1=[bounds[j]+(uv0[j]+(.0009765625 if uv0[j]==mn[j] else -.0009765625))*(bounds[j+2]-bounds[j])for j in range(2)];r=[*map(B,xyz),src[3]&0xffffffff,*map(B,uv1),0,src[6]&0xffffffff,src[7]&0xffffffff];rawq.append(r);v.append(r)
    at0=len(v)-4;idx.extend([(at0,at0+1,at0+2),(at0+2,at0+3,at0)]);meta.extend([bucket*8+d,1,1,0,0,0]);ordered.append({'piece':piece,'direction':d,'bucket':bucket,'vertices':rawq})
 # Actual visible original source q oracle is used only to compare generated
 # immutable resource geometry/order. It does not contribute any vertices.
 checks=0
 for entry in oracle['roots']:
  actual=next(s for s in ctx[entry['phase']]['samples']if s['sourcePosition']==entry['root']);qs=[q for l in actual['sourceLayers']for q in l['sourceBakedQuads']];keys=[(f['piece'],f['direction'])for f in entry['sourceOriginalVisibleCropOracleOnly']];selected=[r for r in ordered if (r['piece'],r['direction'])in keys];need([(r['piece'],r['direction'])for r in selected]==keys,'source native original crop ordinal differs')
  for q,r in zip(qs,selected):
   for k in range(4):
    need(r['vertices'][k][:3]==[x&0xffffffff for x in q['rawPackedVertices'][8*k:8*k+3]],'original source crop vertex winding/position differs');checks+=3
    if entry['rawMaterialNativeStatePlusOne']==blank:need(r['vertices'][k][4:6]==[x&0xffffffff for x in q['rawPackedVertices'][8*k+4:8*k+6]],'original native cutout crop UV words differ');checks+=2
 V=np.array(v,dtype='<u4');IX=np.array(idx,dtype='<u4');cap=sha(json.dumps({'sourceCropState':raw,'sourceCropProgram':crop,'sourceMaterialResources':sorted(materials),'sourceSourceMaterialNativeLeafID':root['leafIDs'][0]},sort_keys=True).encode());m=module(a.indexed_compiler,'cimCropIndexed');cij,geom=m.encoded_page(V,IX,[tex],[0]*len(IX),registry,sha(V.tobytes()),sha(IX.tobytes()),cap);native=load(a.template_pages/'receipt.json');palette=load(a.palette)['packetBytes'];inv={x:i for i,x in enumerate(palette)};template=bytearray(inv[x]for x in (a.template_pages/native['rootResults'][0]['phases'][0]['nativeMapFile']).read_bytes());tf=[at(template,15600+5*j)for j in range(40)];ta=[at(template,tf[38]+5*j)for j in range(20)];ts=[at(template,ta[2]+5*j)for j in range(16)];need(ts[8]==1,'source template exact one opaque CT sheet');sd=[at(template,ts[7]+5*j)for j in range(5)];sheet=template[sd[1]:sd[1]+sd[2]];opacity=sd[3]|sd[4]<<32;need(all(opacity&(1<<t)for row in oracle['roots']if row['sourceComputedSixMaterialTiles'] is not None for t in row['sourceComputedSixMaterialTiles']),'source current selected CT tile not wholly opaque');base=len(cij);metabase=base+80;dirbase=metabase+len(meta);sheetbase=dirbase+25;begin=sheetbase+len(sheet);h=[0x43495443,2,raw,int(cap[:8],16),0,len(ordered),metabase,dirbase,1,begin,int(cap[:8],16),ts[11],0,0,0];h.append(fnv(h));static=cij+words(h)+bytes(meta)+words([sd[0],sheetbase,len(sheet),sd[3],sd[4]])+sheet;need(len(static)==begin,'source immutable crop static region');cf=[at(template,ta[11]+5*j)for j in range(8)];factRows=template[ta[11]+40:ta[11]+40+12*cf[2]];rdesc=template[ta[10]:ta[10]+48];lut=template[ta[18]:ta[15]];allraw=source['roots'][0]['sourceStatePalettePlusOne'];need(len(allraw)==cf[2],'raw original material palette identity');outline={};can={};
 for phase in phases:
  for s in ctx[phase]['samples']:
   for e in s['sourceOpticalContext']:
    i=e['facts']['nativeStatePlusOne'];v=bool(e['facts']['flags']&16);need(i not in can or can[i]==v,'source canOcclude facts context dependent');can[i]=v
  for r in load(a.source_run/(phase+'-raw-bindings.json'))['actualSourceRawStateMethodBindings']:
   i=r['nativeStateId']+1;o=r['actualSourceOutline']['facesFullMask'];need(i not in outline or outline[i]==o,'source raw shape full face facts context dependent');outline[i]=o
 rel=[]
 for i in allraw:
  bits=0
  if i!=raw and i in can and i in outline:
   for d in range(6):bits|=(1<<(d+6))|((not(can[i] and bool(outline[i]&(1<<(d^1)))))<<d)
  rel.extend([i,bits])
 relation=words([len(allraw),*rel]);gh=[at(cij,5*j)for j in range(34)];outputs=[]
 for r in source['roots']:
  if r['phaseOperands'][0]['rootNativeStatePlusOne']!=raw:continue
  xy=r['root'];slots=r['materialSlotKeys'];matcount=len(slots);factlen=40+len(factRows)+4*matcount;rb=begin+100;fb=rb+48;hb=fb+factlen;cb=hb+125;lb=cb+len(relation);end=lb+len(lut);need(end<=15600,'source native crop runtime context page capacity');rows=[];prev=None;mutable=[(fb+40+len(factRows),hb),(hb,hb+125),(begin+75,begin+85),(begin+95,begin+100),(15630,15635),(15785,15790),(15795,15800)]
  for op in r['phaseOperands']:
   phase=op['phase'];j=ctx[phase];generation=int(sha((a.source_run/(phase+'-native-context.json')).read_bytes())[:8],16);revision=j['tick'];need(op['rootNativeStatePlusOne']==raw and set(op['rawMaterialSourceStatePlusOne'])<=materials,'source raw crop material admission');h=[0x43525034,1,base,begin,raw,filled,blank,min(src_registry.values()),rb,48,fb,factlen,hb,cb,end,generation,revision,lb,mode|(allraw.index(min(src_registry.values()))<<8)];h.append(fnv(h));head=[0x434643,1,cf[2],matcount,0,40+len(factRows),factlen,factlen];q=bytearray(16384);q[:begin]=static;q[begin:end]=words(h)+rdesc+words(head)+factRows+bytes(op['rawMaterialSymbols'])+bytes(op['rawHaloSymbols'])+relation+lut;f=tf.copy();f[:6]=[0x4349474b,8,gh[23],gh[26],gh[24],gh[25]];f[6]=revision;f[7:11]=lifetime;f[11:14]=map(U,xy);f[29]=1;f[30]=B(.5);f[31]=1;f[32]=2;f[33]=8;f[34]=1;f[36]=raw;f[37]=generation;f[38]=begin;f[39]=fnv(f[:39]);q[15600:15800]=words(f);changed=[] if prev is None else [i for i,(u,v)in enumerate(zip(prev,q))if u!=v];need(all(any(l<=i<e for l,e in mutable)for i in changed),'native crop immutable resource mutation');b=bytes(palette[x]for x in q);name=f'root-{xy[0]}-{xy[1]}-{xy[2]}-{phase}.map';(a.out/name).write_bytes(b);rows.append({'phase':phase,'nativeMapFile':name,'sha256':sha(b),'sourceRawMaterialOnly':True,'rawChangedSymbols':len(changed)});prev=q
  outputs.append({'root':xy,'sourceNativeStatePlusOne':raw,'sourceRawMaterialCandidatesPlusOne':sorted(materials),'mutableRanges':mutable,'phases':rows})
 receipt={'schema':'cim.native-source-crop-resident-pages.v1','sourceRegistrySha256':registry,'sourceRawCropStatePlusOne':raw,'sourceRawMaterialStatesPlusOne':sorted(materials),'immutableSourceCropQuadCount':len(ordered),'actualOriginalCropPositionUVWordControls':checks,'sourceNativeBlankMaterialAlphaPixels':len(tex[-1][3::4]),'sourceGeometryBankSHA256':sha(cij),'sourceStaticPrefixSHA256':sha(static),'sourceGeometryBankSymbols':len(cij),'sourceStaticBankEnd':begin,'sourceSelectedWorldGeometryOrTileTransported':False,'targetExecuted':False,'rootResults':outputs};(a.out/'receipt.json').write_text(json.dumps(receipt,indent=2));print(json.dumps({k:v for k,v in receipt.items()if k!='rootResults'},indent=2))
if __name__=='__main__':main()
