#!/usr/bin/env python3
"""Stage private compact native source renderer on the actual owner HUD pack.

Keep every original non-text entry and original fallback vertex/fragment
operations byte-exact, moving only the matched HUD varying location to 15.
Use source pack inputs locally. No original resource is included in source
control. This is a staged candidate, not deployment or full visual parity.
"""
import argparse,hashlib,json,pathlib,re,subprocess,zipfile
P=pathlib.Path
V='assets/minecraft/shaders/core/text.vsh'
F='assets/minecraft/shaders/core/text.fsh'
WORLD='!defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(IS_GRAYSCALE)'
MAIN='void main() {'
sha=lambda b:hashlib.sha256(b).hexdigest()
def need(x,msg):
    if not x: raise ValueError(msg)
def once(s,a,b):
    need(s.count(a)==1,'source anchor drift: '+a[:120]);return s.replace(a,b)
def splice(legacy,generic,vertex):
    start=f'#if {WORLD}\n#include <minecraft:'+('globals.glsl>' if vertex else 'projection.glsl>')
    i=generic.index(start);j=generic.index(MAIN,i);module=generic[i:j]
    begin=j+len(MAIN)+1
    need(generic[begin:].startswith('#if '+WORLD+'\n'),'Missing compact marker branch')
    end=generic.index('\n#endif\n',begin)+len('\n#endif\n')
    branch=generic[begin:end]
    old=legacy
    direction='out' if vertex else 'in'
    a=f'layout(location = 4) {direction} vec3 cimWashAdd;'
    b=f'layout(location = 15) {direction} vec3 cimWashAdd;'
    legacy=once(legacy,a,b)
    # Reserve location15 only for the existing HUD, never for compact lanes.
    need(not re.search(r'layout\s*\(\s*location\s*=\s*15\s*\)',module),'Compact shader owns reserved legacy HUD varying')
    oit='#include <minecraft:oit.glsl>'
    selector=None
    if not vertex:
        m=re.search(re.escape(f'#if {WORLD}\n#include <cim:')+r'[a-z0-9_./-]+>'+re.escape(f'\n#else\n{oit}\n#endif'),generic)
        need(m is not None,'Missing original compact OIT selector');selector=m[0]
        legacy=once(legacy,oit,selector)
    # The old HUD wash is unused for the source renderer but always initialized.
    insertion=('    cimWashAdd = vec3(0.0);\n' if vertex else '')+branch
    result=once(legacy,MAIN,module+MAIN+'\n'+insertion)
    reverse=result.replace(module,'',1).replace('\n'+insertion,'',1)
    if not vertex:reverse=once(reverse,selector,oit)
    reverse=once(reverse,b,a)
    need(reverse==old,'Original legacy fallback changed')
    return result
def main():
    a=argparse.ArgumentParser(description=__doc__);a.add_argument('legacy',type=P);a.add_argument('compact',type=P);a.add_argument('stock',type=P);a.add_argument('out',type=P);a=a.parse_args()
    o=a.out;o.mkdir(parents=True,exist_ok=True)
    with zipfile.ZipFile(a.legacy) as old,zipfile.ZipFile(a.compact) as g,zipfile.ZipFile(a.stock) as stock:
        need(len(old.namelist())==len(set(old.namelist())),'Duplicate legacy paths')
        old_resources={n:old.read(n) for n in old.namelist()}
        resources=dict(old_resources)
        # Native ResourceLocation is lowercase; normalize both paths and
        # exact custom include declarations, never rewrite stock includes.
        def lower_imports(t):return re.sub(r'#include <cim:([^>]+)>',lambda m:'#include <cim:'+m[1].lower()+'>',t)
        for n in g.namelist():
            if n in (V,F,'pack.mcmeta'):continue
            need(n.startswith('assets/cim/shaders/include/'),'Unexpected compact source pack entry')
            lower=n.lower();need(lower not in resources,'Compact native include collision')
            resources[lower]=lower_imports(g.read(n).decode()).encode()
        for n,vertex in ((V,True),(F,False)):
            resources[n]=splice(old_resources[n].decode(),lower_imports(g.read(n).decode()),vertex).encode()
        def expand(t,stack=()):
            def inc(m):
                n='assets/'+m[1]+'/shaders/include/'+m[2]
                need(n==n.lower() and n not in stack,'Native ResourceLocation or include recursion')
                return expand((resources[n] if n in resources else stock.read(n)).decode(),stack+(n,))
            return re.sub(r'^\s*#include\s+<([^:>]+):([^>]+)>\s*$',inc,t,flags=re.M)
        ve,fe=expand(resources[V].decode()),expand(resources[F].decode())
        standard=[(),('IS_GUI',),('IS_SEE_THROUGH',),('IS_GRAYSCALE',),('OIT_ALPHA_ONLY',),('IS_GUI','IS_GRAYSCALE'),('IS_SEE_THROUGH','IS_GRAYSCALE'),('RENDERPEARL_DEPTH_IS_ZERO_TO_ONE',)]
        common=('OIT','OIT_WAVELET_RANK 2','OIT_COEFF_COUNT 8','OIT_COEFF_ATTACHMENT_COUNT 2','RENDERPEARL_DEPTH_IS_ZERO_TO_ONE','RENDERPEARL_EXPLICIT_DEPTH_INVARIANCE')
        variants=standard+[common+('OIT_ALPHA_ONLY','OIT_DEPTH_BOUNDS'),common+('OIT_ALPHA_ONLY','OIT_TRANSMITTANCE'),common+('OIT_ACCUMULATE',),common+('OIT_ALPHA_ONLY','OIT_TRANSMITTANCE','OIT_ADDITIVE'),common+('OIT_ACCUMULATE','OIT_ADDITIVE')]
        def inject(t,defs):return t.replace('#version 330\n','#version 330\n'+''.join('#define '+d+('' if ' 'in d else ' 1')+'\n'for d in defs),1)
        for i,defs in enumerate(variants):
            vv=o/f'text-{i}.vert';ff=o/f'text-{i}.frag';vv.write_text(inject(ve,defs));ff.write_text(inject(fe,defs))
            p=subprocess.run(['glslangValidator','-l',str(vv),str(ff)],capture_output=True,text=True)
            (o/f'text-{i}.link.log').write_text(p.stdout+p.stderr);need(p.returncode==0,'Native offline link '+str(i))
        need(all(resources[n]==b for n,b in old_resources.items() if n not in (V,F)),'Legacy resource loss')
        pack=o/'CIM-LEGACY-HUD-COMPACT-QA.zip'
        with zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED,compresslevel=3)as z:
            for n,b in sorted(resources.items()):z.writestr(n,b)
        with zipfile.ZipFile(pack)as z:
            need(all(z.read(n)==b for n,b in old_resources.items() if n not in (V,F)),'Legacy ZIP entry movement')
        r={'schema':'cim.compact-native-legacy-hud-composition.v1','legacyPackSHA1':hashlib.sha1(a.legacy.read_bytes()).hexdigest(),
           'compactPackSHA1':hashlib.sha1(a.compact.read_bytes()).hexdigest(),'candidatePackSHA1':hashlib.sha1(pack.read_bytes()).hexdigest(),
           'unchangedLegacyEntries':len(old_resources)-2,'totalEntries':len(resources),'originalLegacyFallbackExactReverse':True,
           'nativeLowercaseIncludes':True,'original13VariantOfflineLinks':len(variants),'actualNativeVisual':False,'productionVisualAdmission':False,
           'candidateVSBytes':len(resources[V]),'candidateFSBytes':len(resources[F])}
        (o/'receipt.json').write_text(json.dumps(r,indent=2)+'\n');print(json.dumps(r,indent=2))
if __name__=='__main__':main()
