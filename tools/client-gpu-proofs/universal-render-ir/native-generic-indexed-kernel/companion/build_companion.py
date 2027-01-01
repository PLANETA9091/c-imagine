#!/usr/bin/env python3
"""Build a separate compact source receiver using exact local Paper API.
Relocate ONLY the authored source transport/admission classes into
the companion's private namespace, not any original mod/game code or data.
No live install action. No external dependencies bundled.
"""
import argparse,hashlib,json,pathlib,subprocess,zipfile
P=pathlib.Path
def sha(b):return hashlib.sha256(b).hexdigest()
def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('repo',type=P);a.add_argument('paper_runtime',type=P);a.add_argument('java_home',type=P);a.add_argument('out',type=P);a=a.parse_args()
 out=a.out;out.mkdir(parents=True,exist_ok=True);sources=out/'source';sources.mkdir(exist_ok=True);classes=out/'classes';classes.mkdir(exist_ok=True)
 d=P(__file__).parent;src=a.repo/'gallery-plugin/src/main/java/dev/cim/f2v'
 files=[]
 for f in ('NativeRenderPageSession.java','NativeCompactIndexedBank.java','NativeCompactActorCohort.java','NativeGikRankPaletteTransport.java','NativeGikEndpointGeometryAdmission.java','NativeGikRawPoseAdmission.java','NativeGikPoseEndpointMirror.java','NativeGikConnectedContextCohort.java','NativeGikExtendedActorAdmission.java','NativeOriginalSceneCohort.java','NativeSourceFramePlan.java','NativeUniversalSourceFrame.java','NativeParticleSourceCohort.java','NativeAuthenticatedRawOperationCohort.java','NativeGikGroupedActorCohort.java','NativeBundlePatchPlanner.java','NativeRawNeighborOperation.java','NativeRawNeighborFactCache.java','NativeRawOpticalSidebandOperation.java','NativeRawSourceRecipeOperation.java','NativeDisplayShadowAdmission.java'):
  t=(src/f).read_text();assert t.startswith('package dev.cim.f2v;')
  p=sources/f;p.write_text(t.replace('package dev.cim.f2v;','package dev.cim.compact;',1));files.append(p)
 for f in ('CompactRendererCompanion.java','NativeCompactPacketAccess.java','NativeCompactShadowPackets.java'):
  p=sources/f;p.write_bytes((d/f).read_bytes());files.append(p)
 jars=sorted(set((a.paper_runtime/'libraries').rglob('*.jar'))|set((a.paper_runtime/'versions').rglob('*.jar')))
 assert jars
 cmd=[str(a.java_home/'bin/javac'),'-J-Xmx300m','-cp',':'.join(map(str,jars)),'-d',str(classes),*map(str,files)]
 p=subprocess.run(cmd,capture_output=True,text=True);(out/'build.log').write_text(p.stdout+p.stderr);print(p.stdout+p.stderr,end='');assert p.returncode==0
 result=out/'cim-compact-renderer-companion.jar'
 with zipfile.ZipFile(result,'w',zipfile.ZIP_DEFLATED)as z:
  for f in sorted(classes.rglob('*.class')):z.writestr(str(f.relative_to(classes)),f.read_bytes())
  z.writestr('plugin.yml',(d/'plugin.yml').read_bytes())
 with zipfile.ZipFile(result)as z:
  entries=z.namelist();assert all(x=='plugin.yml'or x.startswith('dev/cim/compact/')for x in entries)
 r={'schema':'cim.native-compact-companion.source-built.v1','jarSHA256':sha(result.read_bytes()),'entries':len(entries),
    'exactPaperClasspathJars':len(jars),'authoredSourceFiles':{f.name:sha(f.read_bytes())for f in files},
    'legacyPluginReplaced':False,'nativeResourcePackOfferPerformed':False,'sourcePrivateDiagnosticOnly':True,'nativeServerRuntimeVerified':False}
 (out/'receipt.json').write_text(json.dumps(r,indent=2)+'\n');print(json.dumps(r,indent=2))
if __name__=='__main__':main()
