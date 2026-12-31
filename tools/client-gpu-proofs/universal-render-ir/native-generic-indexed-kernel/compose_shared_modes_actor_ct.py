#!/usr/bin/env python3
"""Compose the proven original actor VM and source CT into ONE GIK kernel.
No server-selected geometry, no duplicated triangle traversal. Source mode1,
GKL2, actor3 and CT4 share the same primitive/material/depth path, with
explicit capability guards. Exact source-only private composition; not a
production parity or driver performance claim.
"""
import argparse,hashlib,json,pathlib,re,subprocess,zipfile
P=pathlib.Path
V='assets/minecraft/shaders/core/text.vsh'
F='assets/minecraft/shaders/core/text.fsh'
ANCHOR='bool cimGenericReadBinding(out uint w[40]){'
def need(x,msg):
    if not x:raise ValueError(msg)
def once(s,a,b):
    need(s.count(a)==1,'Shared source anchor drift '+a[:120]);return s.replace(a,b,1)
def sha(b):return hashlib.sha256(b).hexdigest()
def sha1(b):return hashlib.sha1(b).hexdigest()
def construct(v,helper):
    # The actor's independently witnessed source VM runs once per proxy
    # vertex. Other source modes use their existing raw transform unchanged.
    v=once(v,ANCHOR,helper+ANCHOR)
    v=once(v,'(w[1]==4u&&w[33]==4u&&w[38]>0u));','(w[1]==4u&&w[33]==4u&&w[38]>0u)||(w[1]==3u&&w[33]==3u&&w[38]==10000u));')
    v=once(v,'bool ct=w[1]==4u&&w[33]==4u;','bool ct=w[1]==4u&&w[33]==4u;bool actor=w[1]==3u&&w[33]==3u;')
    v=once(v,'if((!lit&&!ct&&w[33]!=1u)||','if((!lit&&!ct&&!actor&&w[33]!=1u)||')
    start='    ivec3 cell=ivec3(w[11],w[12],w[13])-CameraBlockPos;'
    end='    vec3 origin=vec3(cell)+sub+CameraOffset+translation;'
    i=v.index(start);j=v.index(end,i)+len(end);old=v[i:j]
    old=once(old,'mat3 m=mat3(','m=mat3(');old=once(old,'vec3 origin=vec3(cell)','origin=vec3(cell)')
    new='    mat3 m;vec3 origin;\n    if(actor){if(!cimGenericActorTransform(w,h.end,m,origin))return;}\n    else{\n'+old+'\n    }'
    return v[:i]+new+v[j:]
def main():
    a=argparse.ArgumentParser(description=__doc__);a.add_argument('material_base',type=P);a.add_argument('actual_actor',type=P);a.add_argument('ct_stage',type=P);a.add_argument('lit_base',type=P);a.add_argument('out',type=P);a=a.parse_args()
    o=a.out;o.mkdir(exist_ok=True,parents=True)
    with zipfile.ZipFile(a.material_base) as mb,zipfile.ZipFile(a.actual_actor) as actor,zipfile.ZipFile(a.lit_base) as lit:
        base=mb.read(V).decode();ac=actor.read(V).decode()
        bp=base[:base.index(ANCHOR)];ap=ac[:ac.index(ANCHOR)]
        need(ap.startswith(bp),'Actual actor source helper prefix differs from witnessed compact base')
        helper=ap[len(bp):]
        need('bool cimGenericActorTransform(' in helper and 'cimNativeEntityEvaluateRawPose' in helper,'Original native actor VM missing')
        def normalized_actor_path(b):
            # Two actual successful native packs used equivalent lowercase
            # path spelling with/without underscores. Strip underscores only
            # in the three original custom OIT include identifiers.
            return re.sub(rb'(?<=<cim:)[a-z_]+(?=\.glsl>)',lambda m:m[0].replace(b'_',b''),b)
        need(normalized_actor_path(actor.read(F))==normalized_actor_path(mb.read(F)),'Actor fragment different from witnessed common GIK')
        a_includes={n.replace('_',''):normalized_actor_path(actor.read(n)) for n in actor.namelist() if n.startswith('assets/cim/shaders/include/')}
        b_includes={n.replace('_',''):normalized_actor_path(mb.read(n)) for n in mb.namelist() if n.startswith('assets/cim/shaders/include/')}
        need(a_includes==b_includes,'Actor original OIT include bodies differ')
        vv=(a.ct_stage/'text.vsh').read_text();ff=(a.ct_stage/'text.fsh').read_text()
        # CT compilation predates native ResourceLocation correction. Exact
        # lower-case alias used by the already loaded GKL source input.
        ff=ff.replace('<cim:nativeGenericOit.glsl>','<cim:native_generic_oit.glsl>')
        merged=construct(vv,helper)
        # One original indexed geometry traversal shared by all admitted modes.
        for sig in ('bool cimIndexedTriangle(', 'bool cimIndexedNearest(', 'bool cimGenericFragment('):
            need(ff.count(sig)==1,'Duplicate source geometry traversal '+sig)
        # Keep CT/GKL fragment byte exact. Material-only actor is a standard
        # nearest raw indexed mode after original vertex pose evaluation.
        resources={n:lit.read(n) for n in lit.namelist()}
        resources[V]=merged.encode();resources[F]=ff.encode()
        # Canonical resource identifiers; reject accidental camelCase.
        for n,b in resources.items():
            need(n==n.lower(),'Noncanonical native resource path')
            if n.endswith(('.fsh','.vsh','.glsl')):
                for m in re.finditer(r'#include <([^>]+)>',b.decode()):
                    need(m[1]==m[1].lower(),'Illegal native resource location '+m[1])
        links=[]
        for v in sorted(a.ct_stage.glob('text-*.vert')):
            f=v.with_suffix('.frag');ov=o/v.name;of=o/f.name;ov.write_text(construct(v.read_text(),helper));of.write_bytes(f.read_bytes())
            r=subprocess.run(['glslangValidator','-l',str(ov),str(of)],capture_output=True,text=True)
            (o/(v.stem+'.link.log')).write_text(r.stdout+r.stderr);need(r.returncode==0,'Shared native offline link '+v.stem)
            links.append({'variant':v.stem,'vshSHA256':sha(ov.read_bytes()),'fshSHA256':sha(of.read_bytes())})
        pack=o/'CIM-GIK-SHARED-SOURCE-MODES-QA.zip'
        with zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED)as z:
            for n,b in sorted(resources.items()):z.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),b)
        (o/'text.vsh').write_text(merged);(o/'text.fsh').write_text(ff)
        r={'schema':'cim.gik-shared-source-modes.v1','packSHA1':sha1(pack.read_bytes()),'actualActorPackSHA1':sha1(a.actual_actor.read_bytes()),
           'litBasePackSHA1':sha1(a.lit_base.read_bytes()),'rawNativeModeIds':[1,2,3,4],'oneSharedTriangleRayKernel':True,
           'exactCTGKLFragmentPreservedExceptCanonicalIncludeAlias':True,'exactReachedOriginalActorVMSourcePreserved':True,'vertexBytes':len(merged.encode()),
           'fragmentBytes':len(ff.encode()),'offlineLinks':links,'actualTargetNativeGraphics':False,'productionVisualAdmission':False}
        (o/'receipt.json').write_text(json.dumps(r,indent=2)+'\n');print(json.dumps({k:v for k,v in r.items()if k!='offlineLinks'},indent=2))
if __name__=='__main__':main()
