#!/usr/bin/env python3
"""Fast source dialect guard for known stock RenderPearl failures before a
native client start. A pass is NOT a native link or visual parity proof.
Use with all actual pipeline-preprocessed shader variants when available."""
import argparse,pathlib,re,zipfile,json
P=pathlib.Path
def strip_comments(s):
 return re.sub(r'//[^\n]*|/\*.*?\*/','',s,flags=re.S)
def check(path):
 errors=[]
 with zipfile.ZipFile(path) as z:
  for n in ('assets/minecraft/shaders/core/text.vsh','assets/minecraft/shaders/core/text.fsh'):
   s=strip_comments(z.read(n).decode())
   # Native RenderPearl's actual shader compiler rejected desktop GL names
   # (gl_VertexID) in OIT text variants before GPU backend creation.
   for name in ('gl_VertexID','gl_InstanceID'):
    for m in re.finditer(r'\b'+name+r'\b',s):errors.append({'entry':n,'identifier':name,'lineInCommentStrippedSource':s.count('\n',0,m.start())+1})
 return errors
def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('pack',type=P);a=ap.parse_args()
 errors=check(a.pack);print(json.dumps({'knownNativeRenderPearlDialectRefusals':errors,'actualNativeCompilerVerified':False}));raise SystemExit(bool(errors))
if __name__=='__main__':main()
