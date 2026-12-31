#!/usr/bin/env python3
"""Stage small stock text CIMZ typed raw depth-only hook; no GUI/game/GPU."""
import argparse,pathlib,json,hashlib,zipfile,struct,subprocess,re,shutil
D=pathlib.Path(__file__).parent
def sha(x):return hashlib.sha256(x).hexdigest()
def bits(v):return struct.unpack('<I',struct.pack('<f',v))[0]
def fnv(words):
 h=2166136261
 for v in words:h=((h^v)*16777619)&0xffffffff
 return h
def digits(p):
 # Exact native MapColor packed-byte/RGB mapping, choose16 distinct opaque colors.
 result=[];seen=set()
 for byte,rgb in p['nativeMapPaletteRGB']:
    if rgb in seen:continue
    seen.add(rgb);result.append((byte,rgb))
    if len(result)==16:break
 assert len(result)==16
 return result
def varying(stage,common):
 direction='out' if stage=='vert' else 'in'; names=['cimClusterMeta0','cimClusterMeta1','cimClusterMeta2','cimClusterMeta3','cimClusterMeta4','cimClusterMeta5','cimClusterRect0','cimClusterRect1','cimClusterRect2']
 text='\n'.join(f'layout(location={4+i}) flat {direction} uvec4 {name};'for i,name in enumerate(names))+'\n'+f'layout(location=13) {direction} vec2 cimClusterNdc;'
 if stage=='vert':text='uniform sampler2D Sampler0;\n'+text
 if common:text='#ifdef OIT\n'+text+'\n#endif'
 return text
def patch(src,stage,common,pal):
 mod=(D/('cim_depth_vertex.glsl' if stage=='vert' else 'cim_depth_fragment.glsl')).read_text().replace('@CIM_DEPTH_VARYINGS@',varying(stage,common))
 if stage=='vert':
    lookup='bool cimDepthDigit(uint color,out uint d){ switch(color){'+''.join(f'case {rgb}u:d={i}u;return true;'for i,(_,rgb)in enumerate(pal))+'default:d=0u;return false;}}'
    mod=mod.replace('@CIM_DEPTH_DIGITS@',lookup).replace('@CIM_DEPTH_INIT@','#ifdef OIT\n    cimClusterMeta2=uvec4(0);\n#endif' if common else 'cimClusterMeta2=uvec4(0);')
    hook='if(cimDepthVertex())return;'
 else:hook='if(cimClusterMeta2.w==CIM_DEPTH_MARKER){cimDepthOnlyFragment();return;}'
 assert src.count('void main() {')==1, 'main anchor not unique'
 guard='#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(IS_GRAYSCALE)\n    '+hook+'\n#endif\n'
 return src.replace('void main() {',mod+'\nvoid main() {\n'+guard,1)
def page_bytes(pal,words):
 assert len(words)==48
 raw=bytearray([pal[0][0]])*16384
 for i,w in enumerate(words):
    for j in range(8):raw[i*8+j]=pal[(w>>(28-4*j))&15][0]
 return bytes(raw)
def make_pages(src_asset,source,qua,pal,out):
 v=[tuple(x&0xffffffff for x in row)for row in src_asset['originalSourceLocalPositionsF32Bits']]
 coords=list(dict.fromkeys(v)); assert len(coords)==8
 quads=[sum(coords.index(x)<<(4*k) for k,x in enumerate(v[i:i+4]))for i in range(0,len(v),4)]
 assert len(quads)==6 and len(set(quads))==6
 resource=int(sha(b''.join(struct.pack('<III',*x)for x in coords))[:8],16)
 sources={(x['sourceUUID'],x['sourceFrame']):x for x in source};rows=[]
 for r in qua['nativeGeometryCohorts']:
    if r['sourceFrame']!=0:continue
    j=sources[r['sourceUUID'],0];pos=j['sourceCurrentPosition'];block=[int(__import__('math').floor(x))for x in pos];frac=[x-y for x,y in zip(pos,block)]
    session=int(sha(j['sourceLifetime'].encode())[:8],16)
    words=[0x43494d5a,1,0,8,6,resource,session,1,*[x&0xffffffff for x in block],*[bits(x)for x in frac],j['actualNativeRendererYawBits']&0xffffffff,0,*[p for row in coords for p in row],*quads,0,0x5a4d4943]
    assert len(words)==48; words[46]=fnv(words[:46])
    raw=page_bytes(pal,words);name=f'qa-source-depth-{len(rows)}-inactive.bin';(out/name).write_bytes(raw)
    # Active is a PRIVATE conditional test input only; explicit production refusal
    # because actual original earlier body can be clipped in OIT.
    words[2]=7;words[46]=fnv(words[:46]);active=page_bytes(pal,words);active_name=f'qa-source-depth-{len(rows)}-conditional-active.bin';(out/active_name).write_bytes(active)
    # prove integer word roundtrip on raw native packet map bytes, not symbol indexes
    reverse={b:i for i,(b,_)in enumerate(pal)}
    for k in range(48):
      x=0
      for b in active[k*8:k*8+8]:x=(x<<4)|reverse[b]
      assert x==words[k]
    rows.append({'sourceUUID':j['sourceUUID'],'sourceLifetime':j['sourceLifetime'],'inactiveRawFile':name,'inactiveSHA256':sha(raw),'conditionalActiveRawFile':active_name,'conditionalActiveSHA256':sha(active),'actualOriginalEarlierOpaqueBodyRequired':True,'nativeMapBytes':len(raw),'rawImmutableLocalVertices':len(coords),'indexedQuads':len(quads),'rawSourceHeldYawF32Bits':words[14],'mutableHalfOpenRanges':[[16,24],[56,120],[368,376]],'productionAdmission':False})
 return rows
def main():
 p=argparse.ArgumentParser();p.add_argument('stock',type=pathlib.Path);p.add_argument('base',type=pathlib.Path);p.add_argument('native_desc',type=pathlib.Path);p.add_argument('source_asset',type=pathlib.Path);p.add_argument('source_frames',type=pathlib.Path);p.add_argument('qualification',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);p.add_argument('--skip-common-links',action='store_true');a=p.parse_args()
 a.out.mkdir(parents=True,exist_ok=True)
 desc=json.load(open(a.native_desc));pal=digits(desc)
 s=zipfile.ZipFile(a.stock);b=zipfile.ZipFile(a.base)
 names=['assets/minecraft/shaders/core/text.vsh','assets/minecraft/shaders/core/text.fsh']
 result={}
 # Compose stock small independently, and latest exact common pack overlay.
 for label,z,common in [('stock',s,False),('common',b,True)]:
   dest=a.out/label;dest.mkdir(exist_ok=True)
   sources=[z.read(n).decode() for n in names]
   assert ('cimClusterMeta2' in sources[0])==common
   outputs=[patch(v,t,common,pal)for v,t in zip(sources,['vert','frag'])]
   for n,t in zip(names,outputs):(dest/pathlib.Path(n).name).write_text(t)
   meta=json.loads(b.read('pack.mcmeta'))
   outzip=dest/'CIM-GENERIC-NATIVE-DEPTH-QA.zip'
   with zipfile.ZipFile(outzip,'w',zipfile.ZIP_DEFLATED)as w:
      w.writestr('pack.mcmeta',json.dumps({'pack':meta['pack']}))
      for n,t in zip(names,outputs):w.writestr(n,t)
   def expand(x):
      return re.sub(r'^\s*#include\s+<minecraft:([^>]+)>\s*$',lambda m:expand(s.read('assets/minecraft/shaders/include/'+m.group(1)).decode()),x,flags=re.M)
   variants=[[],['IS_GUI'],['IS_SEE_THROUGH'],['IS_GRAYSCALE'],['IS_GUI','IS_GRAYSCALE'],
      ['OIT','OIT_ALPHA_ONLY','OIT_DEPTH_BOUNDS','OIT_WAVELET_RANK 2','OIT_COEFF_COUNT 8','OIT_COEFF_ATTACHMENT_COUNT 2'],
      ['OIT','OIT_ALPHA_ONLY','OIT_TRANSMITTANCE','OIT_WAVELET_RANK 2','OIT_COEFF_COUNT 8','OIT_COEFF_ATTACHMENT_COUNT 2'],
      ['OIT','OIT_ACCUMULATE','OIT_WAVELET_RANK 2','OIT_COEFF_COUNT 8','OIT_COEFF_ATTACHMENT_COUNT 2']]
   variants += [v+['RENDERPEARL_DEPTH_IS_ZERO_TO_ONE','RENDERPEARL_EXPLICIT_DEPTH_INVARIANCE'] for v in [variants[0],variants[5],variants[6],variants[7]]]
   links=[]
   if not(common and a.skip_common_links):
    for i,defs in enumerate(variants):
      files=[]
      for src,stage in zip(outputs,['vert','frag']):
         src=expand(src); src=src.replace('#version 330','#version 330\n'+'\n'.join('#define '+x for x in defs),1)
         f=dest/f'link{i}.{stage}';f.write_text(src);files.append(f)
      r=subprocess.run(['glslangValidator','-l',*map(str,files)],capture_output=True,text=True,timeout=60)
      (dest/f'link{i}.log').write_text(r.stdout+r.stderr);assert r.returncode==0,(label,defs,r.stdout,r.stderr)
      links.append(i)
   result[label]={'overlaySHA1':hashlib.sha1(outzip.read_bytes()).hexdigest(),'actualGLSLNativeInterfaceLinkedVariants':links,'sourceSHA256':[sha(v.encode())for v in sources],'outputSHA256':[sha(v.encode())for v in outputs]}
 rows=make_pages(json.load(open(a.source_asset)),json.load(open(a.source_frames)),json.load(open(a.qualification)),pal,a.out)
 result.update({'schema':'cim.native-depth-map-marker.v1','actualNativePalette':pal,'sourceGeometryPages':rows,'stockSHA1':hashlib.sha1(a.stock.read_bytes()).hexdigest(),'baseSHA1':hashlib.sha1(a.base.read_bytes()).hexdigest(),'productionAdmission':False,'graphicsLaunched':False})
 (a.out/'receipt.json').write_text(json.dumps(result,indent=2));print('PASS stock and common CIMZ marker staging',result['stock'],result['common'],'source pages',len(rows))
if __name__=='__main__':main()
