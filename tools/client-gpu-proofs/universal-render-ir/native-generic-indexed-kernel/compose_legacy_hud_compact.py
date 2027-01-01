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
IV='assets/minecraft/shaders/core/item.vsh'
IF='assets/minecraft/shaders/core/item.fsh'
WORLD='!defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(IS_GRAYSCALE)'
MAIN='void main() {'
sha=lambda b:hashlib.sha256(b).hexdigest()
def need(x,msg):
    if not x: raise ValueError(msg)
def once(s,a,b):
    need(s.count(a)==1,'source anchor drift: '+a[:120]);return s.replace(a,b)
def splice(legacy,generic,vertex):
    start=f'#if {WORLD}\n#include <minecraft:'+('globals.glsl>' if vertex else 'projection.glsl>')
    i=generic.index(start)
    empty_prelude='#if defined(OIT_ALPHA_ONLY) && !defined(OIT_DEPTH_BOUNDS) && (defined(OIT_ADDITIVE) || !defined(OIT_TRANSMITTANCE))\n#define CIM_SOURCE_DROP_EMPTY_ALPHA_PHASE\n#endif\n#ifndef CIM_SOURCE_DROP_EMPTY_ALPHA_PHASE\n'
    scheduled=generic[:i].endswith(empty_prelude)
    if scheduled:i-=len(empty_prelude)
    j=generic.index(MAIN,i);module=generic[i:j];begin=j+len(MAIN)+1
    # Raw source terrain lighting uses the same native Sampler2 lightmap on
    # the fragment stage. It is already bound by stock text pipeline and
    # the original source candidate declares it before the source module.
    if not vertex and 'uniform sampler2D Sampler2;' in generic[:i] and 'uniform sampler2D Sampler2;' not in legacy:
        module=f'#if {WORLD}\nuniform sampler2D Sampler2;\n#endif\n'+module
    def take_guard(at):
        level=0
        for m in re.finditer(r'^[ \t]*#(if|ifdef|ifndef|endif)\b[^\n]*\n',generic[at:],re.M):
            level+=-1 if m[1]=='endif' else 1
            if level==0:return at+m.end()
        raise ValueError('Unterminated source marker branch')
    if scheduled:
        need(generic[begin:].startswith('#ifdef CIM_SOURCE_DROP_EMPTY_ALPHA_PHASE\n'),'Missing exact scheduled source branch');end=take_guard(begin)
    else:
        need(generic[begin:].startswith('#if '+WORLD+'\n'),'Missing compact marker branch');end=begin
        while generic.startswith('#if '+WORLD+'\n',end):end=take_guard(end)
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
def splice_opaque_item(legacy,candidate,vertex):
    old=legacy;direction='out' if vertex else 'in';vary=f'layout(location=12) flat {direction} float cimOpaqueActorFog;\n'
    need(vary in candidate and not re.search(r'layout\s*\(\s*location\s*=\s*12\s*\)',legacy),'Original item varying collision')
    changes=[(MAIN,vary+MAIN)]
    if vertex:
        start=candidate.index('// CIMQ generic original immutable fixed-branch opaque draw.')
        end=candidate.index('    cimCrackStage =',start)
        module=candidate[start:end]
        need('cimOpaqueActorFog=cimOpaqueActorFogStart;' in module,'Missing exact source opaque vertex hook')
        changes.extend([('    cimCrackStage =',module+'    cimCrackStage ='),
            ('if(cimSurface) vertexColor=cimColor*sample_lightmap(Sampler2,cimLight);','if(cimSurface && !cimOpaqueActor) vertexColor=cimColor*sample_lightmap(Sampler2,cimLight);'),
            ('lightMapColor = cimSurface ? vec4(1.0) :','lightMapColor = cimOpaqueActor ? vec4(cimOpaqueActorLight,1.0) : cimSurface ? vec4(1.0) :')])
    else:
        anchor='    vec4 color = texture(Sampler0, texCoord0);';start=candidate.index('    if(cimDirectCutout==259){');end=candidate.index(anchor,start);hook=candidate[start:end]
        need('cylindricalVertexDistance>cimOpaqueActorFog' in hook,'Missing exact source opaque fragment hook');changes.append((anchor,hook+anchor))
    out=legacy
    for a,b in changes:out=once(out,a,b)
    reverse=out
    for a,b in reversed(changes):reverse=once(reverse,b,a)
    need(reverse==old,'Original legacy item fallback changed');return out
def main():
    a=argparse.ArgumentParser(description=__doc__);a.add_argument('legacy',type=P);a.add_argument('compact',type=P);a.add_argument('stock',type=P);a.add_argument('out',type=P);a.add_argument('--allow-physical-opaque',action='store_true');a=a.parse_args()
    o=a.out;o.mkdir(parents=True,exist_ok=True)
    with zipfile.ZipFile(a.legacy) as old,zipfile.ZipFile(a.compact) as g,zipfile.ZipFile(a.stock) as stock:
        need(len(old.namelist())==len(set(old.namelist())),'Duplicate legacy paths')
        old_resources={n:old.read(n) for n in old.namelist()}
        resources=dict(old_resources)
        # Native ResourceLocation is lowercase; normalize both paths and
        # exact custom include declarations, never rewrite stock includes.
        def lower_imports(t):return re.sub(r'#include <cim:([^>]+)>',lambda m:'#include <cim:'+m[1].lower()+'>',t)
        item_pair={IV,IF};has_item=item_pair.issubset(g.namelist())
        need(not (item_pair.intersection(g.namelist()) and not has_item),'Partial source item shader pair')
        need(not has_item or a.allow_physical_opaque,'Physical opaque source requires explicit composition flag')
        for n in g.namelist():
            if n in (V,F,IV,IF,'pack.mcmeta'):continue
            if has_item and re.fullmatch(r'assets/c-imagine/(items|models|textures/block)/cim_opaque_actor/[a-f0-9]{24}\.(json|png)',n):
                need(n not in resources,'Original opaque immutable source resource collision');resources[n]=g.read(n);continue
            need(n.startswith('assets/cim/shaders/include/'),'Unexpected compact source pack entry')
            lower=n.lower();need(lower not in resources,'Compact native include collision')
            resources[lower]=lower_imports(g.read(n).decode()).encode()
        for n,vertex in ((V,True),(F,False)):
            resources[n]=splice(old_resources[n].decode(),lower_imports(g.read(n).decode()),vertex).encode()
        if has_item:
            for n,vertex in ((IV,True),(IF,False)):resources[n]=splice_opaque_item(old_resources[n].decode(),g.read(n).decode(),vertex).encode()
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
        item_links=0
        if has_item:
            item_variants=[('ALPHA_CUTOUT .1',),('ALPHA_CUTOUT .1','GLINT'),('ALPHA_CUTOUT .1','GLINT','GLINT_SPECIAL'),common+('OIT_ALPHA_ONLY','OIT_DEPTH_BOUNDS'),common+('OIT_ALPHA_ONLY','OIT_TRANSMITTANCE'),common+('OIT_ACCUMULATE',)]
            ive,ife=expand(resources[IV].decode()),expand(resources[IF].decode())
            for i,defs in enumerate(item_variants):
                vv=o/f'item-{i}.vert';ff=o/f'item-{i}.frag';vv.write_text(inject(ive,defs));ff.write_text(inject(ife,defs));p=subprocess.run(['glslangValidator','-l',str(vv),str(ff)],capture_output=True,text=True);(o/f'item-{i}.link.log').write_text(p.stdout+p.stderr);need(p.returncode==0,'Native original item link '+str(i));item_links+=1
        modified=(V,F,IV,IF) if has_item else (V,F)
        need(all(resources[n]==b for n,b in old_resources.items() if n not in modified),'Legacy resource loss')
        pack=o/'CIM-LEGACY-HUD-COMPACT-QA.zip'
        with zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED,compresslevel=3)as z:
            for n,b in sorted(resources.items()):z.writestr(n,b)
        with zipfile.ZipFile(pack)as z:
            need(all(z.read(n)==b for n,b in old_resources.items() if n not in modified),'Legacy ZIP entry movement')
        r={'schema':'cim.compact-native-legacy-hud-composition.v1','legacyPackSHA1':hashlib.sha1(a.legacy.read_bytes()).hexdigest(),
           'compactPackSHA1':hashlib.sha1(a.compact.read_bytes()).hexdigest(),'candidatePackSHA1':hashlib.sha1(pack.read_bytes()).hexdigest(),
           'unchangedLegacyEntries':len(old_resources)-len(modified),'totalEntries':len(resources),'originalLegacyFallbackExactReverse':True,
           'nativeLowercaseIncludes':True,'original13VariantOfflineLinks':len(variants),'actualNativeVisual':False,'productionVisualAdmission':False,
           'candidateVSBytes':len(resources[V]),'candidateFSBytes':len(resources[F]),'originalOpaqueItemVariantOfflineLinks':item_links,'physicalOpaqueItemSourceReversible':has_item}
        (o/'receipt.json').write_text(json.dumps(r,indent=2)+'\n');print(json.dumps(r,indent=2))
if __name__=='__main__':main()
