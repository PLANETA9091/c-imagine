#!/usr/bin/env python3
"""Final composition-only dead private CIM helper pruning. Remove only
unreferenced source function definitions common to raw shader AND every
actual expanded native variant. All live branches, resource entries,
fallback and interface preserved. Do not run before capability composition.
"""
import argparse,collections,copy,hashlib,json,pathlib,re,subprocess,zipfile
P=pathlib.Path
VP='assets/minecraft/shaders/core/text.vsh';FP='assets/minecraft/shaders/core/text.fsh'
sha=lambda b:hashlib.sha256(b).hexdigest()
IDENT=re.compile(r'\b[A-Za-z_][A-Za-z_0-9]*\b')
FUNC=re.compile(r'\b[A-Za-z_][A-Za-z_0-9]*\s+(cim[A-Za-z_0-9]+)\s*\([^;{}]*\)\s*\{')
def need(x,msg):
 if not x:raise ValueError(msg)
def mask(s):
 # Keep every source offset/newline exactly while excluding comments.
 return re.sub(r'//[^\n]*|/\*[\s\S]*?\*/',lambda m:''.join('\n'if c=='\n'else ' 'for c in m.group()),s)
def defs(s):
 code=mask(s);need('##'not in code,'token concatenation may synthesize names; refuse source pruning')
 tokens=collections.Counter(IDENT.findall(code));out={}
 for m in FUNC.finditer(code):
  n=m.group(1)
  if tokens[n]!=1:continue # no prototype, other call, macro or reference
  a=m.end();b=1;end=a
  while b and end<len(code):
   b+=(code[end]=='{')-(code[end]=='}');end+=1
  need(b==0,'source function body unbalanced '+n)
  # Only private top-level helper definitions. A function preceded by
  # preprocessor branches can still be counted lexically; definitions are
  # verified on all actual expanded variants prior to removal.
  before=code[:m.start()];need(before.count('{')==before.count('}'),'private helper not top-level '+n)
  out[n]=(m.start(),end,re.sub(r'\s+','',code[m.start():end]))
 return out
def prune(sources):
 # Iteratively remove a helper only if it is definition-only in EVERY source
 # representation. Expanded sources include native imported shader code;
 # potential include-generated uses are preserved.
 original=list(sources);sources=list(sources);rounds=[]
 while True:
  d=[defs(s)for s in sources];common=set(d[0]).intersection(*(set(x)for x in d[1:]))
  common=sorted(n for n in common if all(x[n][2]==d[0][n][2]for x in d))
  if not common:break
  records=[]
  for n in common:
   ai,bi,normalized=d[0][n];records.append({'privateHelper':n,'normalizedTokenSHA256':sha(normalized.encode()),'rawSourceDefinitionSHA256':sha(sources[0][ai:bi].encode()),'rawSourceBytesRemoved':len(sources[0][ai:bi].encode()),'allActualExpandedVariantsDefinitionOnly':True})
  for si,x in enumerate(d):
   ss=sources[si]
   for ai,bi in sorted((x[n][0],x[n][1])for n in common)[::-1]:ss=ss[:ai]+ss[bi:]
   sources[si]=ss
  rounds.append(records)
 # Exact original native interface and legacy fallback must survive.
 for a,b in zip(original,sources):
  need(re.findall(r'layout\(location\s*=\s*\d+\)[^;]+;',a)==re.findall(r'layout\(location\s*=\s*\d+\)[^;]+;',b),'native shader interface changed')
  for prefix in ('void main() {','vec3 cimLegacyHudPlace('):
   if prefix=='vec3 cimLegacyHudPlace(' and prefix not in a:continue
   if prefix=='void main() {':
    m=a.index(prefix);n=b.index(prefix);need(a[m:]==b[n:],'native source live main changed')
   else:
    # The source legacy function is live in vertex and exact text retained.
    pattern=re.compile(r'vec3 cimLegacyHudPlace\([^;{}]*\)\s*\{');ma=pattern.search(a);mb=pattern.search(b);need(ma and mb,'native legacy helper missing')
    def body(s,m):
     j=m.end();d=1
     while d:d+=(s[j]=='{')-(s[j]=='}');j+=1
     return s[m.start():j]
    need(body(a,ma)==body(b,mb),'legacy HUD helper changed')
  need(all(n not in defs(b)for n in (r['privateHelper']for group in rounds for r in group)),'source deleted private definition still present')
 return sources,rounds
def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('--base',type=P,required=True);a.add_argument('--expect-sha1',required=True);a.add_argument('--linked-dir',type=P,required=True);a.add_argument('--out',type=P,required=True);a=a.parse_args();need(hashlib.sha1(a.base.read_bytes()).hexdigest()==a.expect_sha1,'unexpected final base pack identity');a.out.mkdir(parents=True,exist_ok=False)
 z=zipfile.ZipFile(a.base);base_v=z.read(VP).decode();base_f=z.read(FP).decode();variants=[]
 for pattern in ('text-*.vert','shared-text-*.vert','link-*.vert'):
  matches=sorted(a.linked_dir.glob(pattern))
  if len(matches)==8:variants=matches;break
 need(len(variants)==8 and all(v.with_suffix('.frag').is_file()and 'cimClusterMeta2' in v.read_text()and 'cimClusterMeta2'in v.with_suffix('.frag').read_text()for v in variants),'all 8 actual expanded common text variants required')
 vs,rv=prune([base_v]+[p.read_text()for p in variants]);fs,rf=prune([base_f]+[p.with_suffix('.frag').read_text()for p in variants]);(a.out/'text.vsh').write_text(vs[0]);(a.out/'text.fsh').write_text(fs[0]);out=a.out/'CIM-LIVE-NATIVE-RENDERER-DEAD-HELPERS-PRUNED-QA.zip'
 with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED)as dst:
  for i in z.infolist():dst.writestr(copy.copy(i),vs[0].encode()if i.filename==VP else fs[0].encode()if i.filename==FP else z.read(i.filename))
 zz=zipfile.ZipFile(out);need(zz.namelist()==z.namelist(),'source archive entry identity');n=0
 for name in z.namelist():
  if name in (VP,FP):continue
  need(z.read(name)==zz.read(name),'unrelated native resource changed '+name);n+=1
 links=[]
 for i,p in enumerate(variants,1):
  v=a.out/p.name;f=v.with_suffix('.frag');v.write_text(vs[i]);f.write_text(fs[i]);r=subprocess.run(['glslangValidator','-l',str(v),str(f)],capture_output=True,text=True,timeout=60);(a.out/(p.stem+'.log')).write_text(r.stdout+r.stderr);links.append(r.returncode);need(r.returncode==0,r.stdout+r.stderr)
 proof={'scope':__doc__,'basePackSha1':a.expect_sha1,'candidatePackSha1':hashlib.sha1(out.read_bytes()).hexdigest(),'candidatePackSha256':sha(out.read_bytes()),'all8NativeVariantsLinked':True,'exactNonTextResourceEntries':n,'vertexBytesBefore':len(base_v.encode()),'vertexBytesAfter':len(vs[0].encode()),'fragmentBytesBefore':len(base_f.encode()),'fragmentBytesAfter':len(fs[0].encode()),'vertexRemovedRounds':rv,'fragmentRemovedRounds':rf,'nativeMainAndLegacyFallbackByteExactInRawAndEveryExpandedVariant':True,'nativeStockVisualVerified':False,'nativeColdCompileMeasured':False,'runtimeFPSMeasured':False}
 (a.out/'proof.json').write_text(json.dumps(proof,indent=2)+'\n')
 print({k:v for k,v in proof.items()if not k.endswith('Rounds')},'removed functions',sum(map(len,rv)),sum(map(len,rf)))
if __name__=='__main__':main()
