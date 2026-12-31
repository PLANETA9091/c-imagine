#!/usr/bin/env python3
"""Native stock map carrier pipeline specialization, source proof first.
Only ordinary native map-text path runs the scene shader; grayscale text
never supplies map textures. Authored candidate resource pack, no deployment.
"""
import argparse,pathlib,zipfile,hashlib,json,subprocess,re
OLD='#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(OIT) && !defined(OIT_ALPHA_ONLY)'
NEW=OLD+' && !defined(IS_GRAYSCALE)'
sha=lambda x:hashlib.sha256(x).hexdigest()
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('stage',type=pathlib.Path);p.add_argument('native_audit',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 m=(a.native_audit/'stock-map-renderer.javap').read_text();r=(a.native_audit/'stock-render-types.javap').read_text();p0=(a.native_audit/'stock-pipelines.javap').read_text();assert 'RenderTypes.text:(Lnet/minecraft/resources/Identifier;)'in m and re.search(r'String text\s+\d+: getstatic\s+#\d+\s+// Field net/minecraft/client/renderer/RenderPipelines.TEXT:',r);idx=p0.index('String pipeline/text\n');textPipeline=p0[idx:p0.index('Field TEXT:',idx)];assert 'IS_GRAYSCALE'not in textPipeline;assert 'String IS_GRAYSCALE' in p0
 base=next(a.stage.glob('*.zip'));target=a.out/'CIM-NATIVE-CARRIER-TEXT-SPECIALIZED-QA.zip';n=0
 with zipfile.ZipFile(base)as src,zipfile.ZipFile(target,'w',compression=zipfile.ZIP_DEFLATED)as dst:
  for info in src.infolist():
   data=src.read(info.filename)
   if info.filename.endswith(('/text.vsh','/text.fsh')):
    s=data.decode();assert s.count(OLD)>=2;n+=s.count(OLD);data=s.replace(OLD,NEW).encode()
   dst.writestr(info,data)
 rows=[]
 for i in range(8):
  row={'variant':i,'stages':{}}
  for suffix in ('vert','frag'):
   old=a.stage/f'text-{i}.{suffix}';s=old.read_text();new=a.out/f'text-{i}.{suffix}';new.write_text(s.replace(OLD,NEW));assert NEW in new.read_text()
   def pp(f):return subprocess.check_output(['glslangValidator','-E','-S',suffix,str(f)],text=True)
   src=pp(old);out=pp(new);normalize=lambda x:re.sub(r'\s+','',x)
   same=normalize(src)==normalize(out);isGray=bool(re.search(r'^#define IS_GRAYSCALE(?:\s|$)',s,re.M));assert same or isGray,'non-grayscale native pipeline changed'
   if isGray:assert 'bool cimVis'not in out and 'cimResidentSelected'not in out
   row['stages'][suffix]={'unchangedPreprocessed':same,'grayscale':isGray,'oldBytes':len(normalize(src)),'newBytes':len(normalize(out))}
  subprocess.check_call(['glslangValidator','-l',str(a.out/f'text-{i}.vert'),str(a.out/f'text-{i}.frag')],stdout=subprocess.DEVNULL);rows.append(row)
 receipt={'scope':'Native bytecode map uses ordinary TEXT pipeline, never grayscale text; only grayscale scene shader excluded, native non-grayscale preprocessed programs byte-equivalent ignoring whitespace. All8 stock variant GLSL link; actual native runtime and hardware compile timing separate.','originalPackSHA1':hashlib.sha1(base.read_bytes()).hexdigest(),'specializedPackSHA1':hashlib.sha1(target.read_bytes()).hexdigest(),'sourceNativeMapRendererHash':sha(m.encode()),'sourceNativeRenderTypesHash':sha(r.encode()),'sourceNativePipelinesHash':sha(p0.encode()),'guardOccurrences':n,'variants':rows};(a.out/'receipt.json').write_text(json.dumps(receipt,indent=2));print(json.dumps(receipt,indent=2))
if __name__=='__main__':main()
