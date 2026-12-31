#!/usr/bin/env python3
"""Merge one authored common native renderer into an authorized existing CIM
pack, preserving the legacy HUD/text fallback exactly and ALL other stable
resources. No pack is changed in place. A later source catalog binds exact
new SHA only after all runtime integrations are ready.
"""
import argparse,hashlib,json,pathlib,re,subprocess,zipfile
P=pathlib.Path
VS='assets/minecraft/shaders/core/text.vsh';FS='assets/minecraft/shaders/core/text.fsh'
def sha(b):return hashlib.sha256(b).hexdigest()
def one(s,a,b):
 if s.count(a)!=1:raise ValueError('legacy/common ABI replacement not unique: '+a[:90])
 return s.replace(a,b,1)
def merge_shaders(oldv,oldf,v,f):
 # Preserve exact authorized legacy fallback function + constants; use only
 # an otherwise-unused smooth varying, native selectors retain locations0–14.
 assert 'layout(location = 4) out vec3 cimWashAdd;' in oldv and 'layout(location = 4) in vec3 cimWashAdd;' in oldf
 assert 'layout(location=15)' not in v and 'layout(location = 15)' not in v and 'layout(location=15)' not in f and 'layout(location = 15)' not in f
 helper=oldv[oldv.index('vec4 cimColor;'):oldv.index('void main() {')]
 def rename(s):
  for a,b in [('cimColor','cimLegacyHudColor'),('CIM_WASHES','CIM_LEGACY_WASHES'),('cimHudPlace','cimLegacyHudPlace'),('cimWashAdd','cimLegacyWashAdd')]:s=s.replace(a,b)
  return s
 helper=rename(helper)
 # Declare the legacy varying and source helper before native main. All active
 # native branches initialize it to zero; only old fallback invokes legacy.
 v=one(v,'void main() {','layout(location=15) out vec3 cimLegacyWashAdd;\n'+helper+'\nvoid main() {\n    cimLegacyWashAdd=vec3(0.0);')
 oldmain=oldv[oldv.index('void main() {'):]
 oldfallback=rename(oldmain[oldmain.index('    cimColor = Color;'):oldmain.rindex('\n}')])
 # The common fallback is stock core original, retained byte-for-byte before
 # replacing with original legacy HUD fallback. No native mode changes.
 plain='''    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);

#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH)
    sphericalVertexDistance = fog_spherical_distance(Position);
    cylindricalVertexDistance = fog_cylindrical_distance(Position);
    vertexColor = Color * sample_lightmap(Sampler2, UV2);
#else
    vertexColor = Color;
#endif
    texCoord0 = UV0;'''
 v=one(v,plain,oldfallback)
 f=one(f,'void main() {','layout(location=15) in vec3 cimLegacyWashAdd;\nvoid main() {')
 oldcolor='    vec4 color = texColor * vertexColor * ColorModulator;\n    color.rgb += cimWashAdd * color.a;'
 assert oldcolor in oldf
 f=one(f,'    vec4 color = texColor * vertexColor * ColorModulator;',rename(oldcolor))
 # Exact equivalence proof of the fallback SOURCE operation sequence,
 # separately from pixel test. The complete stable helper and fallback are
 # identical after consistent renaming, location relocation only.
 assert helper in v and oldfallback in v and rename(oldcolor) in f
 return v,f,{'legacyHelperSHA256':sha(helper.encode()),'legacyVertexFallbackSHA256':sha(oldfallback.encode()),'legacyFragmentColorSHA256':sha(rename(oldcolor).encode()),'legacySmoothVaryingLocation':15}
def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('stable',type=P);ap.add_argument('aggregate',type=P);ap.add_argument('client_jar',type=P);ap.add_argument('out',type=P);ap.add_argument('--expected-stable-sha1',required=True);a=ap.parse_args();a.out.mkdir(parents=True,exist_ok=True)
 ssha=hashlib.sha1(a.stable.read_bytes()).hexdigest();assert ssha==a.expected_stable_sha1
 with zipfile.ZipFile(a.stable)as stable,zipfile.ZipFile(a.aggregate)as new,zipfile.ZipFile(a.client_jar)as stock:
  assert len(stable.namelist())==len(set(stable.namelist())) and len(new.namelist())==len(set(new.namelist()))
  base={n:stable.read(n)for n in stable.namelist()if not n.endswith('/')};overlay={n:new.read(n)for n in new.namelist()if not n.endswith('/')}
  m=json.loads(base['pack.mcmeta']);n=json.loads(overlay['pack.mcmeta']);assert m['pack']['min_format']==n['pack']['min_format']==[97,1] and m['pack']['max_format']==n['pack']['max_format']==[97,1]
  v,f,proof=merge_shaders(base[VS].decode(),base[FS].decode(),overlay[VS].decode(),overlay[FS].decode())
  entries=base.copy();changed=[];added=[]
  for name,b in overlay.items():
   if name=='pack.mcmeta':continue
   if name in (VS,FS):continue
   if name in entries:
    if entries[name]!=b:raise ValueError('Unapproved existing stable resource conflict: '+name)
   else:entries[name]=b;added.append(name)
  entries[VS]=v.encode();entries[FS]=f.encode();changed=[VS,FS]
  assert all(entries[n]==b for n,b in base.items()if n not in changed)
  def expand(t,seen=()):
   def sub(match):
    ns,p=match[1].split(':',1);name='assets/'+ns+'/shaders/include/'+p
    assert name not in seen;raw=entries[name]if name in entries else stock.read(name)
    return expand(raw.decode(),seen+(name,))
   return re.sub(r'^\s*#include\s+<([^>]+)>\s*$',sub,t,flags=re.M)
  v1=expand(v);f1=expand(f)
  variants=[(),('IS_GUI',),('IS_SEE_THROUGH',),('IS_GRAYSCALE',),('OIT_ALPHA_ONLY',),('IS_GUI','IS_GRAYSCALE'),('IS_SEE_THROUGH','IS_GRAYSCALE'),('RENDERPEARL_DEPTH_IS_ZERO_TO_ONE',)]
  for i,defs in enumerate(variants):
   def variant(s):l=s.splitlines(keepends=True);return l[0]+''.join('#define '+d+' 1\n'for d in defs)+''.join(l[1:])
   vv=a.out/f'text-{i}.vert';ff=a.out/f'text-{i}.frag';vv.write_text(variant(v1));ff.write_text(variant(f1));p=subprocess.run(['glslangValidator','-l',str(vv),str(ff)],capture_output=True,text=True);(a.out/f'link-{i}.log').write_text(p.stdout+p.stderr);assert p.returncode==0,(i,p.stdout,p.stderr)
  out=a.out/'CIM-LIVE-NATIVE-RENDERER-CANDIDATE.zip'
  with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED,compresslevel=5)as z:
   for name,b in sorted(entries.items()):z.writestr(zipfile.ZipInfo(name,date_time=(1980,1,1,0,0,0)),b,compress_type=zipfile.ZIP_DEFLATED,compresslevel=5)
  result={**proof,'stablePackSHA1':ssha,'commonAggregateSHA1':hashlib.sha1(a.aggregate.read_bytes()).hexdigest(),'candidatePackSHA1':hashlib.sha1(out.read_bytes()).hexdigest(),'stableResourcesRetainedExact':len(base)-2,'replacedStableResources':changed,'addedNewRendererResources':added,'all8NativeTextVariantsLinked':True,'nativeLegacyFallbackVisualVerified':False,'nativeAggregateVisualVerified':False,'ownerPackChanged':False}
  (a.out/'receipt.json').write_text(json.dumps(result,indent=2));print(json.dumps(result))
if __name__=='__main__':main()
