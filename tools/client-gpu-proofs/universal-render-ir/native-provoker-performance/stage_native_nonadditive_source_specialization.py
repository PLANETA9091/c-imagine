#!/usr/bin/env python3
"""Known native source modes have opaque/cutout/limited ordinary translucent
contracts, never additive. Keep stock additive glyph rendering, use existing
source marker-only reject path for additive accumulation too. No source mode
removed from ordinary, nonadditive, or depth pipelines."""
import argparse,pathlib,subprocess,hashlib,zipfile,json,re
P=pathlib.Path
V='assets/minecraft/shaders/core/text.vsh';F='assets/minecraft/shaders/core/text.fsh'
old='#if defined(OIT_ALPHA_ONLY) && !defined(OIT_DEPTH_BOUNDS) && (defined(OIT_ADDITIVE) || !defined(OIT_TRANSMITTANCE))\n#define CIM_SOURCE_DROP_EMPTY_ALPHA_PHASE'
new='''// Admitted source pages are opaque/cutout/ordinary alpha only.
 // Original additive material/render programs require an explicit future ABI.
#if (defined(OIT_ADDITIVE) && (!defined(OIT_ALPHA_ONLY) || !defined(OIT_DEPTH_BOUNDS))) || (defined(OIT_ALPHA_ONLY) && !defined(OIT_DEPTH_BOUNDS) && !defined(OIT_TRANSMITTANCE))
#define CIM_SOURCE_DROP_EMPTY_ALPHA_PHASE'''
def need(ok,msg):
    if not ok:raise ValueError(msg)
def rewrite(s,vertex):
    need(s.count(old)==1,'native source marker-only phase anchor')
    need(('w[32]<1u||w[32]>3u' in s or not vertex),'source material policy must remain 1/2/3')
    need(('cimSourceEmptyAlphaMarker()' in s if vertex else 'gk2.w==0xfffffff1u)discard;' in s),'existing exact refusal path')
    return s.replace(old,new)
def pre(p):return subprocess.check_output(['glslangValidator','-E',str(p)],text=True)
def tokens(s):
    s=re.sub(r'/\*.*?\*/','',s,flags=re.S);s=re.sub(r'//[^\n]*','',s)
    return re.sub(r'\s+','',s)
def main():
    p=argparse.ArgumentParser(description=__doc__)
    for n in ('base','expanded','out'):p.add_argument(n,type=P)
    a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
    pack=a.out/'CIM-GIK-RANK-ORIGINAL-VOXY-QA.zip'
    with zipfile.ZipFile(a.base)as z,zipfile.ZipFile(pack,'w')as w:
        for i in z.infolist():
            b=z.read(i);w.writestr(i,rewrite(b.decode(),i.filename==V).encode() if i.filename in (V,F) else b)
    rows=[]
    for vv in sorted(a.expanded.glob('text-*.vert')):
        ff=vv.with_suffix('.frag');ov=a.out/vv.name;of=a.out/ff.name;i=int(vv.stem.split('-')[-1])
        ov.write_text(rewrite(vv.read_text(),True));of.write_text(rewrite(ff.read_text(),False))
        x=subprocess.run(['glslangValidator','-l',str(ov),str(of)],text=True,capture_output=True)
        (a.out/(vv.stem+'.link.log')).write_text(x.stdout+x.stderr);need(x.returncode==0,'native offline link '+str(i))
        before=[tokens(pre(k))for k in (vv,ff)];after=[tokens(pre(k))for k in(ov,of)]
        if i!=12:need(before==after,'unrelated native variant semantics changed '+str(i))
        else:
            need('voidcimGenericIndexedVertex(' in before[0] and 'voidcimGenericIndexedVertex(' not in after[0],'additive source geometry not stripped')
            need('voidcimGenericOutput(' in before[1] and 'voidcimGenericOutput(' not in after[1],'additive source fragments not stripped')
            need('boolcimSourceEmptyAlphaMarker(' in after[0] and 'if(gk2.w==0xfffffff1u)discard;' in after[1],'known source markers must refuse')
            # Stock fallback from cimColor assignment and native ordinary color
            # sample through original main end is exactly unchanged.
            need(before[0].split('cimColor=Color;')[-1]==after[0].split('cimColor=Color;')[-1],'native additive stock vertex fallback')
            need(before[1].split('vec4texColor=texture(Sampler0,texCoord0);')[-1]==after[1].split('vec4texColor=texture(Sampler0,texCoord0);')[-1],'native additive stock fragment fallback')
        rows.append({'variant':i,'beforeTokenBytes':[len(t)for t in before],'afterTokenBytes':[len(t)for t in after]})
    with zipfile.ZipFile(a.base)as z,zipfile.ZipFile(pack)as w:
        need([n for n in z.namelist()if z.read(n)!=w.read(n)]==[F,V] or set(n for n in z.namelist()if z.read(n)!=w.read(n))=={V,F},'unrelated pack entry changes')
    report={'schema':'cim.native-source-nonadditive-specialization.v1','baseSHA1':hashlib.sha1(a.base.read_bytes()).hexdigest(),'packSHA1':hashlib.sha1(pack.read_bytes()).hexdigest(),'packSHA256':hashlib.sha256(pack.read_bytes()).hexdigest(),'offlineAll13VariantsLinked':len(rows)==13,'other12NativeVariantsTokenExact':True,'nativeStockAdditiveGlyphFallbackTokenExact':True,'knownSourceAdditiveRenderTypesExplicitlyUnsupported':True,'noExistingKnownSourceMaterialContractRemoved':True,'actualDriverTimingMeasured':False,'variantTokenSizes':rows}
    (a.out/'receipt.json').write_text(json.dumps(report,indent=2)+'\n');print(json.dumps(report))
if __name__=='__main__':main()
