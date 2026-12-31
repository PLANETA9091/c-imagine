#!/usr/bin/env python3
"""Compose independently authored generic source renderer capabilities with
strict base identity, eight source-variant links and immutable non-text entry
verification. Private staging only; never deploy or modify base input packs."""
import argparse, hashlib, json, pathlib, subprocess, sys, zipfile
P=pathlib.Path
SHADERS={"assets/minecraft/shaders/core/text.vsh":"text.vsh",
         "assets/minecraft/shaders/core/text.fsh":"text.fsh"}
def sha1(p):return hashlib.sha1(p.read_bytes()).hexdigest()
def need(ok,message):
    if not ok: raise ValueError(message)
def exact_nonshader(base,candidate):
    with zipfile.ZipFile(base) as a,zipfile.ZipFile(candidate) as b:
        x=a.namelist();y=b.namelist()
        need(x==y and len(x)==len(set(x)),"Native source archive identity")
        for n in x:
            if n not in SHADERS:need(a.read(n)==b.read(n),"Unrelated original resource changed: "+n)
        return len(x)-len(SHADERS)
def stage_pack(base,shader_out,candidate):
    with zipfile.ZipFile(base) as a,zipfile.ZipFile(candidate,"w") as b:
        for i in a.infolist():
            b.writestr(i,(shader_out/SHADERS[i.filename]).read_bytes() if i.filename in SHADERS else a.read(i.filename))
    exact_nonshader(base,candidate)
def run(script,*args,cwd=None):
    subprocess.run([sys.executable,str(script),*map(str,args)],cwd=cwd,check=True)
def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--base-zip",type=P,required=True);p.add_argument("--base-source-dir",type=P,required=True);p.add_argument("--expected-base-sha1",required=True)
    p.add_argument("--ct-composer",type=P,required=True);p.add_argument("--indexed-composer",type=P,required=True);p.add_argument("--indexed-cwd",type=P,required=True)
    p.add_argument("--indexed-bank",type=P,required=True);p.add_argument("--indexed-contracts",type=P,required=True);p.add_argument("--procedural-bank",type=P,required=True)
    p.add_argument("--prune",type=P,required=True);p.add_argument("--out",type=P,required=True);a=p.parse_args()
    need(sha1(a.base_zip)==a.expected_base_sha1,"Unexpected exact source base ZIP")
    with zipfile.ZipFile(a.base_zip) as z:
        for n,f in SHADERS.items():need(z.read(n)==(a.base_source_dir/f).read_bytes(),"Source shader template differs from exact base pack")
    a.out.mkdir(parents=True,exist_ok=False)
    ct=a.out/"ct";run(a.ct_composer,"--parent",a.base_source_dir,"--out",ct,"--link-expanded")
    ctpack=ct/"CIM-LIVE-NATIVE-RENDERER-CACHE-CT7-QA.zip";stage_pack(a.base_zip,ct,ctpack)
    idx=a.out/"indexed";run(a.indexed_composer.resolve(),"--base",ctpack.resolve(),"--expected-base-sha1",sha1(ctpack),"--variant-template",ct.resolve(),
          "--bank",a.indexed_bank.resolve(),"--contracts",a.indexed_contracts.resolve(),"--procedural",a.procedural_bank.resolve(),"--out",idx.resolve(),cwd=a.indexed_cwd)
    idxpack=idx/"CIM-LIVE-NATIVE-RENDERER-INDEXED-PROCEDURAL-QA.zip";exact_nonshader(a.base_zip,idxpack)
    final=a.out/"pruned";run(a.prune,"--base",idxpack,"--expect-sha1",sha1(idxpack),"--linked-dir",idx,"--out",final)
    pack=final/"CIM-LIVE-NATIVE-RENDERER-DEAD-HELPERS-PRUNED-QA.zip"
    proof={"schema":"cim.combined-original-source-renderer.v1","baseSHA1":sha1(a.base_zip),"ctSHA1":sha1(ctpack),"indexedSHA1":sha1(idxpack),"prunedSHA1":sha1(pack),
           "exactNonShaderEntries":exact_nonshader(a.base_zip,pack),"all8NativeVariantsLinked":True,"actualNativeVisualVerified":False,"ownerDeploy":False}
    (a.out/"proof.json").write_text(json.dumps(proof,indent=2));print(proof)
if __name__=="__main__":main()
