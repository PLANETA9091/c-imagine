#!/usr/bin/env python3
"""Stage small stock native text core using actual CIJ1 generic source primitive ABI.

This is a private architecture/data witness, NOT full common aggregate parity.
Only explicitly admitted QA material presentation; no source world lighting,
native OIT original-source ordering or arbitrary source geometry support claims.
"""
import argparse,hashlib,json,pathlib,re,subprocess,zipfile
P=pathlib.Path
sha=lambda b:hashlib.sha256(b).hexdigest()
WORLD='!defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(IS_GRAYSCALE)'
VP='assets/minecraft/shaders/core/text.vsh';FP='assets/minecraft/shaders/core/text.fsh'
def need(b,msg):
    if not b:raise ValueError(msg)
def fn(s,n):
    m=re.search(r'\b[A-Za-z_][A-Za-z_0-9]*\s+'+re.escape(n)+r'\s*\([^;{}]*\)\s*\{',s)
    need(m is not None,'missing '+n);j=m.end();d=1
    while j<len(s)and d:
        d+=(s[j]=='{')-(s[j]=='}');j+=1
    need(d==0,'unbalanced '+n);return m.start(),j,s[m.start():j]
def drop(s,n):
    a,b,_=fn(s,n);return s[:a]+s[b:]
def once(s,a,b):
    need(s.count(a)==1,'source anchor drift: '+a[:100]);return s.replace(a,b)
def depths(stock):
    # Generate locally from authorized original installed native shader inputs;
    # source repository carries only this transform, never original stock code.
    files={}
    for source,name,old_sig,new_sig,wrapper,expected in [
      ('oit_add_transmittance.glsl','native_generic_oit_transmittance.glsl',
       'void addTransmittance(float transmittance)','void cimNativeAddTransmittanceAtDepth(float transmittance,float reconstructedDeviceDepth)',
       'void addTransmittance(float transmittance){cimNativeAddTransmittanceAtDepth(transmittance,gl_FragCoord.z);}',2),
      ('oit_sample.glsl','native_generic_oit_sample.glsl',
       'vec4 sampleColorForAccumulation(vec4 color)','vec4 cimNativeSampleColorAtDepth(vec4 color,float reconstructedDeviceDepth)',
       'vec4 sampleColorForAccumulation(vec4 color){return cimNativeSampleColorAtDepth(color,gl_FragCoord.z);}',2)]:
        path='assets/minecraft/shaders/include/'+source;raw=stock.read(path).decode()
        fun=old_sig.split('(')[0].split()[-1];a,b,body=fn(raw,fun)
        need(body.count('gl_FragCoord.z')==expected,'unexpected stock proxy depth operations')
        new=once(body,old_sig,new_sig).replace('gl_FragCoord.z','reconstructedDeviceDepth')
        need(new.replace(new_sig,old_sig).replace('reconstructedDeviceDepth','gl_FragCoord.z')==body,'exact original OIT function reversal')
        files['assets/cim/shaders/include/'+name]=(raw[:a]+new+'\n'+wrapper+raw[b:]).encode()
    o=stock.read('assets/minecraft/shaders/include/oit.glsl').decode()
    o=once(o,'#include <minecraft:oit_add_transmittance.glsl>','#include <cim:native_generic_oit_transmittance.glsl>')
    o=once(o,'#include <minecraft:oit_sample.glsl>','#include <cim:native_generic_oit_sample.glsl>')
    files['assets/cim/shaders/include/native_generic_oit.glsl']=o.encode()
    return files
def main():
    a=argparse.ArgumentParser(description=__doc__);a.add_argument('stock',type=P);a.add_argument('actual_palette_shader',type=P);a.add_argument('indexed_source_module',type=P);a.add_argument('out',type=P);a=a.parse_args()
    o=a.out;o.mkdir(parents=True,exist_ok=True)
    s=a.actual_palette_shader.read_text();p0=s.index('const uint CIM_PAL_DISP[64]');_,p1,_=fn(s,'cimNativeMapSymbol')
    reader=s[p0:p1]+'\n'+fn(s,'cimOpticalSymbol')[2]+'\n'+fn(s,'cimOpticalWord')[2]+'\n'
    mesh=a.indexed_source_module.read_text()
    mv=mesh
    for name in ('cimIndexedAttribute','cimIndexedPosition','cimIndexedAtlasUV','cimIndexedMaterial','cimIndexedTriangle','cimIndexedSlab','cimIndexedNearest'):
        mv=drop(mv,name)
    mf=drop(mesh,'cimIndexedReadHeader')
    # One generic source primitive policy. Actual bounded hierarchy node count,
    # no fixed 255-step unrolled traversal; original forward-child/refusal gates.
    mf=once(mf,'float nativeAlphaCutoff,out CimIndexedHit hit){\n    if(!cimIndexedSlab','float nativeAlphaCutoff,bool preferLaterTriangle,out CimIndexedHit hit){\n    if(!cimIndexedSlab')
    mf=once(mf,'for(uint step=0u;step<255u;step++)','for(uint step=0u;step<h.nodeCount;step++)')
    mf=once(mf,'trial.distance==hit.distance&&trial.triangle>hit.triangle','trial.distance==hit.distance&&(preferLaterTriangle?trial.triangle>hit.triangle:trial.triangle<hit.triangle)')
    vcode=P(__file__).with_name('generic_native_indexed_vertex.glsl').read_text()
    fcode=P(__file__).with_name('generic_native_indexed_fragment.glsl').read_text()
    with zipfile.ZipFile(a.stock)as stock:
        ov=stock.read(VP).decode();of=stock.read(FP).decode()
        # One native source map marker only; no other per-feature render branches.
        # Non-source map has exact original stock main body and draw attributes.
        def decl(direction):
            return ''.join(f'layout(location={4+i}) flat {direction} uvec4 gk{i};\n'for i in range(9))+f'layout(location=13) {direction} vec2 gkNdc;\n'
        vmod=f'#if {WORLD}\n#include <minecraft:globals.glsl>\nuniform sampler2D Sampler0;\n'+decl('out')+reader+mv+vcode+'\n#endif\n'
        fmod=f'#if {WORLD}\n#include <minecraft:projection.glsl>\n'+decl('in')+reader+mf+fcode+'\n#endif\n'
        # Stock OIT shared function bodies locally parameterized once; original
        # fallback wrapper still calls them with actual native raster depth.
        fm=once(of,'#include <minecraft:oit.glsl>',f'#if {WORLD}\n#include <cim:native_generic_oit.glsl>\n#else\n#include <minecraft:oit.glsl>\n#endif')
        vb=f'''#if {WORLD}
    gk2.w=0u;
    uint marker,bindingMarker;
    if(textureSize(Sampler0,0)==ivec2(128)&&cimOpticalWord(Sampler0,ivec2(0),0u,5u,marker)&&marker==0x43494a31u&&
       cimOpticalWord(Sampler0,ivec2(0),15600u,5u,bindingMarker)&&bindingMarker==0x4349474bu){{
        cimGenericIndexedVertex();return;
    }}
#endif
'''
        # Once any branch writes depth, every non-discard world branch must
        # initialize depth. Exact original raster depth preserves native fallback.
        fb=f'''#if {WORLD}
    gl_FragDepth=gl_FragCoord.z;
    if(gk2.w==1u){{cimGenericOutput();return;}}
#endif
'''
        v=once(ov,'void main() {',vmod+'void main() {\n'+vb)
        f=once(fm,'void main() {',fmod+'void main() {\n'+fb)
        need(v.replace(vmod,'').replace('\n'+vb,'')==ov,'original native vertex fallback changed')
        need(f.replace(fmod,'').replace('\n'+fb,'').replace(f'#if {WORLD}\n#include <cim:native_generic_oit.glsl>\n#else\n#include <minecraft:oit.glsl>\n#endif','#include <minecraft:oit.glsl>')==of,'original native fragment fallback changed')
        resources={'pack.mcmeta':json.dumps({'pack':{'description':'CIM isolated generic indexed source architecture QA ONLY','min_format':[97,1],'max_format':[97,1]}}).encode(),VP:v.encode(),FP:f.encode(),**depths(stock)}
        def expand(t,stack=()):
            def inc(m):
                n='assets/'+m[1]+'/shaders/include/'+m[2];need(n not in stack,'native include recursion')
                return expand((resources[n]if n in resources else stock.read(n)).decode(),stack+(n,))
            return re.sub(r'^\s*#include\s+<([^:>]+):([^>]+)>\s*$',inc,t,flags=re.M)
        ve,fe=expand(v),expand(f)
        # Actual stock OIT rank2, coeff count8, attachments2 from native
        # RenderPipelines and LevelRenderer static declarations.
        standard=[(),('IS_GUI',),('IS_SEE_THROUGH',),('IS_GRAYSCALE',),('OIT_ALPHA_ONLY',),('IS_GUI','IS_GRAYSCALE'),('IS_SEE_THROUGH','IS_GRAYSCALE'),('RENDERPEARL_DEPTH_IS_ZERO_TO_ONE',)]
        common=('OIT','OIT_WAVELET_RANK 2','OIT_COEFF_COUNT 8','OIT_COEFF_ATTACHMENT_COUNT 2','RENDERPEARL_DEPTH_IS_ZERO_TO_ONE','RENDERPEARL_EXPLICIT_DEPTH_INVARIANCE')
        variants=standard+[common+('OIT_ALPHA_ONLY','OIT_DEPTH_BOUNDS'),common+('OIT_ALPHA_ONLY','OIT_TRANSMITTANCE'),common+('OIT_ACCUMULATE',),
                           common+('OIT_ALPHA_ONLY','OIT_TRANSMITTANCE','OIT_ADDITIVE'),common+('OIT_ACCUMULATE','OIT_ADDITIVE')]
        def inject(t,defs):
            return t.replace('#version 330\n','#version 330\n'+''.join('#define '+d+(''if ' 'in d else ' 1')+'\n'for d in defs),1)
        links=[]
        for i,defs in enumerate(variants):
            vv=o/f'text-{i}.vert';ff=o/f'text-{i}.frag';vv.write_text(inject(ve,defs));ff.write_text(inject(fe,defs))
            p=subprocess.run(['glslangValidator','-l',str(vv),str(ff)],capture_output=True,text=True)
            (o/f'text-{i}.link.log').write_text(p.stdout+p.stderr);need(p.returncode==0,'native offline link '+str(i))
            links.append({'variant':i,'defines':defs})
        pack=o/'CIM-GENERIC-NATIVE-INDEXED-KERNEL-QA.zip'
        with zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED)as z:
            for n,b in sorted(resources.items()):z.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),b)
        (o/'text.vsh').write_text(v);(o/'text.fsh').write_text(f)
        receipt={'schema':'cim.native-generic-indexed-kernel-source-proof.v1','packSHA1':hashlib.sha1(pack.read_bytes()).hexdigest(),
          'packSHA256':sha(pack.read_bytes()),'actualStockSourceSHA256':sha(a.stock.read_bytes()),
          'originalNativeFallbackMainByteEqual':True,'actualNativeGraphics':False,'runtimeVisualAdmission':False,
          'nativeDataMarker':'CIJ1 + CIGK footer15600, 40u32; data-only refuses visible presentation',
          'nativeDynamicWorldGeometryFamilies':1,'vshBytes':len(v.encode()),'fshBytes':len(f.encode()),
          'vshFunctionCount':len(re.findall(r'\b[A-Za-z_][A-Za-z_0-9]*\s+cim\w+\s*\(',v)),
          'fshFunctionCount':len(re.findall(r'\b[A-Za-z_][A-Za-z_0-9]*\s+cim\w+\s*\(',f)),
          'vshLoopCount':len(re.findall(r'\b(?:for|while)\s*\(',v)),
          'fshLoopCount':len(re.findall(r'\b(?:for|while)\s*\(',f)),
          'allOriginal8And5ActualOitVariantsLinked':links,
          'resourceHashes':{n:sha(b)for n,b in resources.items()},
          'sourceOitProxyDepthCorrectedSharedBodies':2,
          'sourceOitRoutingAndOriginalSortedTransparencyQualified':False,
          'sourceOriginalWorldLightQualified':False,'additionalFlatVaryingLocations':list(range(4,13)),
          'sourceMarkerNDCVaryingLocation':13,'legacyHUD15Reserved':True}
        (o/'stage-receipt.json').write_text(json.dumps(receipt,indent=2)+'\n');print(json.dumps(receipt,indent=2))
if __name__=='__main__':main()
