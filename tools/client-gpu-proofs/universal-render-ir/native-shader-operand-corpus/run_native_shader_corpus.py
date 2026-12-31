#!/usr/bin/env python3
"""Run the original installed shader corpus CPU-only front-end.

Caller supplies authorized original native + installed resource/class archives
and exact JVM classpath (including original custom parser and ASM). No game or
GPU launch. Original preprocessed shader bytes and classes live only in a
temporary directory deleted at completion. Receipts contain source identifiers,
hashes, native compiler operation/ABI metadata and explicit unresolved paths.
"""
import argparse,pathlib,tempfile,subprocess,sys,json,shutil
P=argparse.ArgumentParser(description=__doc__);P.add_argument('--classpath-file',type=pathlib.Path,required=True);P.add_argument('--resource-jars',type=pathlib.Path,nargs='+',required=True);P.add_argument('--class-jars',type=pathlib.Path,nargs='+',required=True);P.add_argument('--out',type=pathlib.Path,required=True);P.add_argument('--java',default='java');P.add_argument('--javac',default='javac');a=P.parse_args();a.out=a.out.resolve();a.out.mkdir(parents=True,exist_ok=False);source=pathlib.Path(__file__).resolve().parent
cp=a.classpath_file.read_text().strip();assert cp and shutil.which('glslangValidator')
resource=list(map(str,[x.resolve(strict=True)for x in a.resource_jars]));classes=list(map(str,[x.resolve(strict=True)for x in a.class_jars]))
def run(args):subprocess.run(list(map(str,args)),check=True)
with tempfile.TemporaryDirectory(prefix='cim-native-source-shader-corpus-')as tmp:
 T=pathlib.Path(tmp);C=T/'classes';C.mkdir();N=T/'native-preprocessed'
 run([a.javac,'-proc:none','-cp',cp,'-d',C,*[source/x for x in ('NativeShaderPreprocessorOracle.java','NativeCustomShaderParseOracle.java','NativeRenderCommandCensus.java','NativeShaderOperandFlow.java')]])
 def java(cls,*args):run([a.java,'-Xmx512m','-Djava.awt.headless=true','-cp',str(C)+':'+cp,cls,*args])
 def py(name,*args):run([sys.executable,source/name,*args])
 java('NativeShaderPreprocessorOracle',N,*resource)
 java('NativeCustomShaderParseOracle',a.out/'native-custom-source-component-receipt.json',*resource)
 py('native_shaders_frontend.py',N,a.out/'pipeline-ir',*resource)
 py('native_shader_typed_ast.py',N,a.out/'typed-ast-v1')
 # Exact original config/linked names, not a per-mod shader name allowlist.
 j=json.loads((a.out/'pipeline-ir/native-program-bindings.json').read_text());known=set()
 for x in j:
  p=pathlib.PurePosixPath(x['sourceResource']);ns=p.parts[1];known.update((p.stem,ns+':'+p.stem))
  known.update(y['name']for y in x['activeLinkedUniformReflection']);known.update(y['name']for y in x['sourceUniformBindings']);known.update(y['name']for y in x['sourceSamplerBindings'])
 literals=T/'source-native-binding-names.txt';literals.write_text('\n'.join(sorted(known))+'\n')
 java('NativeRenderCommandCensus',a.out/'native-render-command-census-uniforms.json',literals,*classes)
 java('NativeShaderOperandFlow',a.out/'native-shader-operand-flow.json',*classes)
 py('compile_source_shader_command_abi.py',a.out,a.out/'source-command-abi')
 native=json.loads((N/'native-preprocess-receipt.json').read_text())
 for x in native['receipts']:x.pop('temporaryStageFile',None)
 (a.out/'native-preprocess-hashes.json').write_text(json.dumps(native,indent=2))
print('Original source shader corpus CPU-only receipt complete; temporary source shader bytes removed.')
