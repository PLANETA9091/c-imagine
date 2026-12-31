#!/usr/bin/env python3
"""Generic glslang source AST front-end on exact native preprocessed source.

Operation classification is based on actual compiler typed AST vocabulary, not
filename/mod list. Source literals, symbol values and AST raw bytes are held
only in local memory; output is structural category/types and integrity hashes.
This is a front-end/ABI inventory, not semantic target GPU code generation.
"""
import argparse,pathlib,json,re,subprocess,hashlib,collections
sha=lambda b:hashlib.sha256(b).hexdigest()
DIRECT=[
 ('sequence',r'^Sequence$'),('function_definition',r'^Function Definition:'),('function_parameters',r'^Function Parameters:'),('function_call',r'^Function Call:'),('symbol',r"^'"),('interface_table',r'^Linker Objects'),('constant_container',r'^Constant:'),('literal',r'^(?:-?(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][+-]?\d+)?[uUfF]?|true|false)(?:\s*\(|$)'),
 ('branch_return',r'^Branch: Return'),('branch_kill',r'^Branch: (?:Kill|Discard)'),('branch_break',r'^Branch: Break'),('branch_continue',r'^Branch: Continue'),('conditional',r'^Test condition and select'),('conditional_condition',r'^Condition$'),('conditional_true',r'^true case$'),('conditional_false',r'^false case$'),('loop',r'^Loop with condition'),('loop_condition',r'^Loop Condition$'),('loop_body',r'^Loop Body$'),('loop_step',r'^Loop Terminal Expression$'),
 ('store',r'^move second child to first child'),('store_add',r'^add second child into first child'),('store_subtract',r'^subtract second child into first child'),('store_multiply',r'^multiply second child into first child'),('store_divide',r'^divide second child into first child'),('store_vector_scale',r'^vector scale second child into first child'),
 ('index_direct',r'^(?:[\w]+:\s*)?direct index(?: for structure)?\b'),('index_indirect',r'^indirect index'),('swizzle',r'^vector swizzle'),('constructor',r'^Construct\b'),('conversion',r'^Convert\b'),
 ('compare_le',r'^Compare Less Than or Equal'),('compare_lt',r'^Compare Less Than'),('compare_ge',r'^Compare Greater Than or Equal'),('compare_gt',r'^Compare Greater Than'),('compare_eq',r'^Compare Equal'),('compare_ne',r'^Compare Not Equal'),
 ('arithmetic_add',r'^add\b'),('arithmetic_subtract',r'^subtract\b'),('arithmetic_multiply',r'^(?:component-wise multiply|multiply)\b'),('arithmetic_divide',r'^divide\b'),('arithmetic_mod',r'^mod\b'),('arithmetic_negate',r'^Negate value'),('vector_scale',r'^vector-scale'),('matrix_scale',r'^matrix-scale'),('matrix_times_vector',r'^matrix-times-vector'),('vector_times_matrix',r'^vector-times-matrix'),('matrix_times_matrix',r'^matrix-multiply'),('pre_increment',r'^Pre-Increment'),('post_increment',r'^Post-Increment'),('pre_decrement',r'^Pre-Decrement'),('post_decrement',r'^Post-Decrement'),
 ('logical_and',r'^logical-and'),('logical_or',r'^logical-or'),('logical_not',r'^Negate conditional'),('bitwise',r'^(?:bitwise|shift|and |or |xor |Complement)'),
 ('texture_sample',r'^texture\b'),('texture_project',r'^textureProj\b'),('texture_fetch',r'^(?:textureFetch|texelFetch)\b'),('texture_advanced',r'^texture(?:Lod|Grad|Offset|Gather|Size|QueryLod|QueryLevels)\b'),('derivative',r'^(?:dFdx|dFdy|fwidth)\b'),
 ('builtin_abs',r'^Absolute value'),('builtin_dot',r'^dot-product'),('builtin_cos',r'^cosine'),('builtin_sin',r'^sine'),('builtin_fract',r'^Fraction'),
]
for name in 'sign floor ceil fract round trunc sqrt inversesqrt pow exp log sin cos tan atan asin acos min max clamp mix step smoothstep length distance dot cross normalize reflect refract fma transpose inverse determinant radians degrees'.split():DIRECT.append(('builtin_'+name,r'^'+name+r'\b'))
OP=[(k,re.compile(v,re.I))for k,v in DIRECT]
LINE=re.compile(r'^(\d+):([\d?]+)(\s+)(\S.*)$')
def parse(ast):
 nodes=[];stack=[];unknown=[];counts=collections.Counter();typeCounts=collections.Counter()
 for l in ast.splitlines():
  m=LINE.match(l)
  if not m:continue
  indent=len(m[3].expandtabs(8));text=m[4].strip();op=next((k for k,p in OP if p.search(text)),None)
  # Raw compiler type phrase is semantic ABI, not source value. For functions
  # glslang prints source names before type suffix, excluded from receipts.
  typ=None
  for candidate in re.finditer(r'\(\s*(temp|global|uniform|in|out|const|varying|smooth|flat|gl_[A-Za-z0-9_]+)\s+([^)]*)\)',text):typ=candidate[1]+' '+candidate[2]
  if typ:typeCounts[typ]+=1
  if op is None:op='unknown';unknown.append(sha(text.encode()))
  counts[op]+=1
  while stack and stack[-1][0]>=indent:stack.pop()
  parent=stack[-1][1]if stack else -1
  # Internal source AST identity and original source text remain in memory
  # only. Source tree parent is represented positionally, not a draw result.
  nodes.append((op,typ,parent,sha(text.encode())))
  stack.append((indent,len(nodes)-1))
 assert all(p<i for i,(_,_,p,_)in enumerate(nodes))
 skeleton=[(op,typ,parent)for op,typ,parent,_ in nodes]
 return {'actualCompilerTypedAstNodes':len(nodes),'unclassifiedCompilerAstNodes':len(unknown),'unknownNodeSHA256':sorted(set(unknown)),'typedOperationCounts':dict(counts),'typedExpressionQualifiers':dict(typeCounts),'structuralTypedTreeSHA256':sha(json.dumps(skeleton,separators=(',',':')).encode()),'originalCompilerNodeIdentitySHA256':sha(json.dumps(nodes,separators=(',',':')).encode())}
def main():
 P=argparse.ArgumentParser(description=__doc__);P.add_argument('native_preprocess',type=pathlib.Path);P.add_argument('out',type=pathlib.Path);a=P.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 native=json.loads((a.native_preprocess/'native-preprocess-receipt.json').read_text());rows=[];counts=collections.Counter();typeCounts=collections.Counter();unknown=[]
 for r in native['receipts']:
  assert r['nativePreprocessComplete'];f=a.native_preprocess/r['temporaryStageFile'];assert sha(f.read_bytes())==r['preprocessedSHA256'];p=subprocess.run(['glslangValidator','-i','-S',f.suffix[1:],str(f)],check=True,capture_output=True,text=True,timeout=20);result=parse(p.stdout+p.stderr);result['sourceResource']=r['sourceResource'];result['sourceSHA256']=r['sourceSHA256'];result['nativePreprocessedSHA256']=r['preprocessedSHA256'];counts.update(result['typedOperationCounts']);typeCounts.update(result['typedExpressionQualifiers']);unknown.extend(result['unknownNodeSHA256']);rows.append(result)
 result={'scope':'Actual original native shader compiler typed AST front-end; original source literal/symbol values retained in memory only, ABI/structural operation categories and digests emitted. Unknown AST nodes explicit; no target shader translation, renderer pixel equivalence, or graphics execution claim.','actualOriginalShaderStages':len(rows),'actualOriginalCompilerAstNodes':sum(x['actualCompilerTypedAstNodes']for x in rows),'unclassifiedActualCompilerAstNodes':sum(x['unclassifiedCompilerAstNodes']for x in rows),'unknownNodeSHA256':sorted(set(unknown)),'typedOperationCounts':dict(counts),'distinctTypedOperationKinds':len(counts),'typedExpressionQualifiers':dict(typeCounts),'graphicsInvocations':0};(a.out/'typed-ast-receipts.json').write_text(json.dumps(rows,indent=2));(a.out/'proof.json').write_text(json.dumps(result,indent=2));print(json.dumps({k:v for k,v in result.items()if k!='typedExpressionQualifiers'},indent=2))
if __name__=='__main__':main()
