#!/usr/bin/env python3
"""Compose native opaque physical and depth-only routes; bind same real original source cohort."""
import argparse,hashlib,zipfile,json,pathlib,re,struct,math,subprocess,sys
import numpy as np
D=pathlib.Path(__file__).parent
sys.path.insert(0,str(D.parent/'native-draw-execution-v2'))
import stage_depth_marker as dm

def sha(x):return hashlib.sha256(x).hexdigest()
def F(v):return struct.unpack('<f',struct.pack('<I',v&0xffffffff))[0]
def req(b,why):
 if not b:raise ValueError(why)
def main():
 p=argparse.ArgumentParser();p.add_argument('stock',type=pathlib.Path);p.add_argument('compact',type=pathlib.Path);p.add_argument('opaque',type=pathlib.Path);p.add_argument('source',type=pathlib.Path);p.add_argument('depth_asset',type=pathlib.Path);p.add_argument('depth_descriptor',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
 stock=zipfile.ZipFile(a.stock);base=zipfile.ZipFile(a.compact);opaque=zipfile.ZipFile(a.opaque/'CIM-NATIVE-GENERIC-OPAQUE-PHASE-QA.zip');req(hashlib.sha1(a.compact.read_bytes()).hexdigest() in {'46c73282af871a4ddcdda641da5ee43edc1b03dc','3b3e1a2f1f2497ae2f5ff5a5c5ec4afc814a8d98'},'exact compact source ABI');receipt=json.loads((a.opaque/'receipt.json').read_text());req(hashlib.sha1((a.opaque/'CIM-NATIVE-GENERIC-OPAQUE-PHASE-QA.zip').read_bytes()).hexdigest()==receipt['overlaySHA1'],'exact opaque source pack')
 pal=dm.digits(json.loads(a.depth_descriptor.read_text()));rawlocal=json.loads(a.depth_asset.read_text())['originalSourceLocalPositionsF32Bits'];src={(j['sourceUUID'],j['sourceFrame']):j for j in json.loads((a.source/'actual-source-entity-frames.json').read_text())};out={k:base.read(k) for k in base.namelist()};req(not((set(out)&set(opaque.namelist()))-{'pack.mcmeta'}),'unexpected resource collision')
 for k in opaque.namelist():
  if k!='pack.mcmeta':out[k]=opaque.read(k)
 alias={'cimClusterMeta0':'gk0','cimClusterMeta1':'gk1','cimClusterMeta2':'gk2','cimClusterMeta3':'gk3','cimClusterMeta4':'gk4','cimClusterMeta5':'gk5','cimClusterRect0':'gk6','cimClusterRect1':'gk7','cimClusterRect2':'gk8','cimClusterNdc':'gkNdc'}
 for stage,ext in [('vert','vsh'),('frag','fsh')]:
  k='assets/minecraft/shaders/core/text.'+ext;s=out[k].decode();mod=(D.parent/'native-draw-execution-v2'/('cim_depth_vertex.glsl' if stage=='vert' else 'cim_depth_fragment.glsl')).read_text();mod=mod.replace('defined(OIT_TRANSMITTANCE) || defined(OIT_ACCUMULATE)','defined(OIT_TRANSMITTANCE) || defined(OIT_ACCUMULATE) || defined(OIT_ADDITIVE)');mod=re.sub(r'^#include [^\n]+\n','',mod,flags=re.M).replace('@CIM_DEPTH_VARYINGS@','')
  if stage=='vert':
   lookup='bool cimDepthDigit(uint color,out uint d){ switch(color){'+''.join(f'case {rgb}u:d={i}u;return true;'for i,(_,rgb)in enumerate(pal))+'default:d=0u;return false;}}';mod=mod.replace('@CIM_DEPTH_DIGITS@',lookup).replace('@CIM_DEPTH_INIT@','gk2.w=0u;');hook='if(cimDepthVertex())return;'
  else:hook='if(gk2.w==CIM_DEPTH_MARKER){cimDepthOnlyFragment();return;}'
  for x,y in alias.items():mod=mod.replace(x,y)
  req('@CIM_' not in mod and s.count('void main() {')==1,'depth marker integration')
  s=s.replace('void main() {',mod+'\nvoid main() {\n#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(IS_GRAYSCALE)\n    '+hook+'\n#endif',1);out[k]=s.encode()
 # Actual fresh same original source geometry/lifetime/cohort. The observed original
 # depth mask is source-native, same local canonical immutable geometry. Verify all
 # posed coordinates before writing a conditional private active page.
 locwords=[tuple(v&0xffffffff for v in x)for x in rawlocal];coords=list(dict.fromkeys(locwords));req(len(coords)==8,'exact depth indexed source geometry');faces=[sum(coords.index(x)<<(4*k)for k,x in enumerate(locwords[i:i+4]))for i in range(0,len(locwords),4)];req(len(faces)==6 and len(set(faces))==6,'six source quads')
 loc=np.asarray([[F(v)for v in x]for x in rawlocal],np.float32);resource=int(sha(b''.join(struct.pack('<III',*x)for x in coords))[:8],16);rows=[];checked=0;maxerr=0
 for r in receipt['rows']:
  j=src[r['sourceUUID'],r['sourceFrame']];req(j['sourceLifetime']==r['sourceLifetime'] and j['sourceCurrentPosition']==r['sourceRawPosition'],'same source lifecycle and pose');mask=next(x for x in j['actualNativeSourceRendererOracles'] if x['sourceRawVertexStride']==12);req('writeColor=false, writeDepth=true' in mask['sourceRenderType'] and 'cull[true]' in mask['sourceRenderType'] and mask['sourceRawVertexCount']==24,'actual native source depth contract');b=(a.source/mask['sourceActualRendererOracleMeshFile']).read_bytes();req(sha(b)==mask['sourceActualRendererOracleMeshSha256'],'actual native original source depth hash');actual=np.frombuffer(b,dtype='<f4').reshape(-1,3)
  nativepose=np.asarray([F(v)for v in j['actualNativeDispatcherInputPoseBits']],np.float32).reshape(4,4).T;req(np.array_equal(nativepose[:3,:3],np.eye(3,dtype=np.float32)),'raw source dispatcher only held translation');angle=np.float32(math.radians(-F(j['actualNativeRendererYawBits'])));c=np.cos(angle,dtype=np.float32);s=np.sin(angle,dtype=np.float32);rot=np.asarray([[c,0,s],[0,1,0],[-s,0,c]],np.float32);expected=loc@rot.T+nativepose[:3,3];err=float(abs(expected-actual).max());req(err<=1.e-6,('source original mask coordinates residual',err));maxerr=max(maxerr,err);checked+=len(actual)
  if r['sourceFrame']!=0:continue
  block=[math.floor(x)for x in j['sourceCurrentPosition']];frac=[x-y for x,y in zip(j['sourceCurrentPosition'],block)];session=int(sha(j['sourceLifetime'].encode())[:8],16);w=[0x43494d5a,1,7,8,6,resource,session,1,*[x&0xffffffff for x in block],*[dm.bits(x)for x in frac],j['actualNativeRendererYawBits']&0xffffffff,0,*[p for x in coords for p in x],*faces,0,0x5a4d4943];req(len(w)==48,'raw typed row');w[46]=dm.fnv(w[:46]);active=dm.page_bytes(pal,w);w[2]=0;w[46]=dm.fnv(w[:46]);inactive=dm.page_bytes(pal,w);n=f"source-actor-{len(rows)}";(a.out/(n+'-mask-active.bin')).write_bytes(active);(a.out/(n+'-mask-inactive.bin')).write_bytes(inactive)
  rows.append({**r,'sourceOriginalDepthGeometrySHA256':sha(b),'sourceDepthGeometryMaxPositionError':err,'rawMaskInactiveFile':n+'-mask-inactive.bin','rawMaskInactiveSHA256':sha(inactive),'rawMaskConditionalActiveFile':n+'-mask-active.bin','rawMaskConditionalActiveSHA256':sha(active),'rawMaskMutableRanges':[[16,24],[56,120],[368,376]],'actualTargetSolidBodyMustBeCommittedBeforeMask':True,'exactNativeDepthAndBodyGPUStillUnverified':True})
 req(checked==288 and len(rows)==2,'complete fresh native source cohort')
 outzip=a.out/'CIM-GIK-SHARED-OPAQUE-DEPTH-QA.zip'
 with zipfile.ZipFile(outzip,'w',zipfile.ZIP_DEFLATED)as z:
  for k,v in sorted(out.items()):z.writestr(k,v)
 def expand(x,seen=None):
  seen=set()if seen is None else seen
  def inc(m):
   ns,path=m.group(1),m.group(2);k=f'assets/{ns}/shaders/include/{path}'
   return expand(out[k].decode() if k in out else stock.read(k).decode(),seen)
  return re.sub(r'^\s*#include\s+<([^:>]+):([^>]+)>\s*$',inc,x,flags=re.M)
 variants=[[],['IS_GUI'],['IS_SEE_THROUGH'],['IS_GRAYSCALE'],['IS_GUI','IS_GRAYSCALE'],['OIT','OIT_ALPHA_ONLY','OIT_DEPTH_BOUNDS','OIT_WAVELET_RANK 2','OIT_COEFF_COUNT 8','OIT_COEFF_ATTACHMENT_COUNT 2'],['OIT','OIT_ALPHA_ONLY','OIT_TRANSMITTANCE','OIT_WAVELET_RANK 2','OIT_COEFF_COUNT 8','OIT_COEFF_ATTACHMENT_COUNT 2'],['OIT','OIT_ACCUMULATE','OIT_WAVELET_RANK 2','OIT_COEFF_COUNT 8','OIT_COEFF_ATTACHMENT_COUNT 2'],['OIT','OIT_ALPHA_ONLY','OIT_ADDITIVE','OIT_WAVELET_RANK 2','OIT_COEFF_COUNT 8','OIT_COEFF_ATTACHMENT_COUNT 2']]
 variants +=[v+['RENDERPEARL_DEPTH_IS_ZERO_TO_ONE','RENDERPEARL_EXPLICIT_DEPTH_INVARIANCE']for v in [variants[0],variants[5],variants[6],variants[7]]]
 for idx,defs in enumerate(variants):
  files=[]
  for stage,ext in [('vert','vsh'),('frag','fsh')]:
   t=expand(out['assets/minecraft/shaders/core/text.'+ext].decode());t=t.replace('#version 330','#version 330\n'+'\n'.join('#define '+x for x in defs),1);f=a.out/f'link{idx}.{stage}';f.write_text(t);files.append(f)
  x=subprocess.run(['glslangValidator','-l',*map(str,files)],capture_output=True,text=True,timeout=60);(a.out/f'link{idx}.log').write_text(x.stdout+x.stderr);req(x.returncode==0,(idx,x.stdout,x.stderr))
 report={'schema':'cim.native-shared-opaque-depth.v1','compactSHA1':hashlib.sha1(a.compact.read_bytes()).hexdigest(),'opaqueSHA1':receipt['overlaySHA1'],'outputSHA1':hashlib.sha1(outzip.read_bytes()).hexdigest(),'sourceNativeMaskVerticesChecked':checked,'sourceNativeMaskMaxGeometryError':maxerr,'sourceNativeBodyVerticesChecked':receipt['sourceOriginalNativeVertices'],'actualSharedTextNativeLinks':len(variants),'opaqueNativeItemShaderLinks':receipt['actualGLSLNativeInterfaceVariants'],'sourceCohorts':rows,'productionAdmission':False,'actualGPU':False};(a.out/'receipt.json').write_text(json.dumps(report,indent=2));print({k:v for k,v in report.items()if k!='sourceCohorts'})
if __name__=='__main__':main()
