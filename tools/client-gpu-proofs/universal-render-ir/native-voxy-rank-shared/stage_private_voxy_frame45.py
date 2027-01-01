#!/usr/bin/env python3
"""Prepare exact native source frame45 map bank and private Paper fixture.
Never launches game or server. Output contains private source raw maps;
keep outside source repository."""
import argparse,pathlib,json,hashlib,subprocess,shutil
P=pathlib.Path
def main():
 p=argparse.ArgumentParser(description=__doc__);[p.add_argument(n,type=P)for n in ('rank','frameCatalog','paperRoot','out')];p.add_argument('--source-helpers',type=P);a=p.parse_args()
 sha=lambda b:hashlib.sha256(b).hexdigest();r=json.loads(a.rank.read_bytes());cat=json.loads((a.frameCatalog/'source-native-rank-pages.json').read_text());rows=cat['rows']
 assert cat['sourceNativeViewportFrameId']==45 and cat['sourceFixtureLifetime']=='b5857638-4979-4220-b93c-9184167794c9'
 assert len(rows)==9 and sum(x['sourceQuadCount']for x in rows)==333 and not cat['uncoveredDrawCommands']
 raw=b''.join((a.frameCatalog/x['rawFile']).read_bytes()for x in rows)
 assert all(sha((a.frameCatalog/x['rawFile']).read_bytes())==x['rankNativeMapSHA256']for x in rows)
 a.out.mkdir(parents=True,exist_ok=False)
 for d in ('src','classes','resources'):(a.out/d).mkdir()
 s=P(__file__).parent
 shutil.copyfile(s/'CimVoxyFrame45Private.java',a.out/'src/CimVoxyFrame45Private.java');shutil.copyfile(s/'plugin.yml',a.out/'resources/plugin.yml')
 for n in ('sample-voxy-frame45.py','verify_voxy_frame45_visibility.py'):shutil.copyfile(s/n,a.out/n)
 if a.source_helpers:(a.out/'source-root.txt').write_text(str(a.source_helpers.resolve())+'\n')
 (a.out/'resources/voxy-frame45-rank-pages.bin').write_bytes(raw)
 j=lambda v:','.join(str(x)for x in v)
 code='final class VoxyFixturePages {static final String SHA="'+sha(raw)+'",LIFE="'+cat['sourceFixtureLifetime']+'";static final int[] PACKET={'+j(r['packetBytes'])+'},RGB={'+j(r['rgb'])+'};static final String[] SHAS={'+','.join('"'+x['rankNativeMapSHA256']+'"'for x in rows)+'};}\n'
 (a.out/'src/VoxyFixturePages.java').write_text(code)
 cp=':'.join(str(f)for sub in ('versions','libraries')for f in (a.paperRoot/sub).rglob('*.jar'))
 assert cp
 subprocess.run(['/usr/lib/jvm/java-25-openjdk/bin/javac','--release','21','-cp',cp,'-d',str(a.out/'classes'),*[str(f)for f in (a.out/'src').glob('*.java')]],check=True)
 jar=a.out/'CimVoxyFrame45Private.jar';subprocess.run(['jar','--create','--file',str(jar),'-C',str(a.out/'classes'),'.','-C',str(a.out/'resources'),'.'],check=True)
 print(sha(jar.read_bytes()),jar)
if __name__=='__main__':main()
