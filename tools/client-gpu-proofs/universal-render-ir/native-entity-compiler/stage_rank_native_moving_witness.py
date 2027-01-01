#!/usr/bin/env python3
"""Bind a genuine original source moving mode2 + native opaque mode1 witness
to the shared rank transport, preserving all logical original source words.
Only private fixture plugin/sampler; no synthetic model and no launch."""
import argparse,pathlib,json,hashlib,re,subprocess,zipfile
P=pathlib.Path
sha=lambda b:hashlib.sha256(b).hexdigest()
def need(x,m): 
 if not x:raise ValueError(m)
def replace(s,a,b):
 s,n=re.subn(a,b,s);need(n==1,'native source fixture anchor '+a);return s
def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('old',type=P);a.add_argument('rank',type=P);a.add_argument('paper',type=P);a.add_argument('out',type=P);v=a.parse_args();o=v.out;o.mkdir(exist_ok=False,parents=True);src=o/'src';src.mkdir();classes=o/'classes';classes.mkdir()
 manifest=json.load(open(v.old/'raw-transport-manifest.json'));raw=(v.old/'visible-raw-pages.bin').read_bytes();need(len(raw)==32768 and sha(raw)==manifest['twoNativeRawMapPagesSHA256'],'original native map receipt')
 r=json.load(open(v.rank));rank=bytes(r['packetBytes']);perm=r['originalPalettePermutation'];old=bytearray(192)
 need(sorted(perm)==list(range(192)) and len(set(rank))==192,'rank permutation')
 for i,j in enumerate(perm):old[j]=rank[i]
 fixed=bytes(r['displacementPacketBytes']+r['keyTablePacketBytes']);need(len(fixed)==320,'native rank fixed tail')
 inv={x:i for i,x in enumerate(old)};rev={x:i for i,x in enumerate(rank)};pages=[]
 for i,expected in enumerate((manifest['originalMode2NativeSourceMapSHA256'],manifest['unchangedRawMode1SecondPageSHA256'])):
  page=raw[i*16384:(i+1)*16384];need(sha(page)==expected and all(x==old[0] for x in page[15800:]),'original native page authority')
  def word(off):
   n=0
   for x in page[off:off+5]:n=n*192+inv[x]
   return n
  words=[word(15600+5*j)for j in range(40)];h=0x811c9dc5
  for x in words[:-1]:h=((h^x)*0x01000193)&0xffffffff
  need(words[0]==0x4349474b and words[1]==2-i and words[-1]==h,'actual original GIK moving/occlusion footer')
  coded=bytes(rank[inv[x]]for x in page[:15800])+fixed+bytes([rank[0]])*264
  restored=bytes(old[rev[x]]for x in coded[:15800])+bytes([old[0]])*584
  need(restored==page and len(coded)==16384,'entire original logical source transport exact');pages.append(coded)
 bank=b''.join(pages);(o/'visible-raw-pages.bin').write_bytes(bank)
 orig=(v.old/'plugin-src/Pages.java').read_text();need(bytes(map(int,re.search(r'PACKET=\{([^}]+)\}',orig)[1].split(',')))==bytes(old),'exact old native packet palette')
 p=replace(orig,r'SHA="[a-f0-9]{64}"',f'SHA="{sha(bank)}"')
 p=replace(p,r'PACKET=\{[^}]+\}', 'PACKET={'+','.join(map(str,rank))+'}')
 p=replace(p,r'RGB=\{[^}]+\}', 'RGB={'+','.join(map(str,r['rgb']))+'}')
 p=replace(p,r'SHAS=\{[^}]+\}', 'SHAS={'+','.join('"'+sha(b)+'"'for b in pages)+'}')
 p=re.sub(r'\bPages\b','MovingPages',p);(src/'MovingPages.java').write_text(p)
 j=(v.old/'plugin-src/GikPrivate.java').read_text().replace('GikPrivate','GikMovingPrivate').replace('CIM_GIK','CIM_GIK_MOVING')
 j=re.sub(r'\bPages\b','MovingPages',j);(src/'GikMovingPrivate.java').write_text(j)
 cp=':'.join(str(p)for p in sorted(set((v.paper/'libraries').rglob('*.jar'))|set((v.paper/'versions').rglob('*.jar'))))
 subprocess.run(['/usr/lib/jvm/java-25-openjdk/bin/javac','-J-Xmx220m','-cp',cp,'-d',str(classes),*map(str,src.glob('*.java'))],check=True)
 jar=o/'CimGikMovingPrivate.jar';plugin='name: CimGikMovingPrivate\nversion: 1.0\nmain: GikMovingPrivate\napi-version: "26.3"\ncommands:\n  cimmoving:\n    description: private exact source generic moving kernel QA\n'
 with zipfile.ZipFile(jar,'w',zipfile.ZIP_DEFLATED)as z:
  z.writestr('plugin.yml',plugin);z.writestr('visible-raw-pages.bin',bank)
  for p in classes.glob('*.class'):z.writestr(p.name,p.read_bytes())
 sample=(v.old/'sample-gik-smoke.py').read_text().replace('cimgik ','cimmoving ').replace('CIM_GIK','CIM_GIK_MOVING')
 sample=sample.replace("subprocess.run(['xdotool','key','F1'],check=True)","None") # combined already hides HUD
 sample=sample.replace("D.parent/'actual-source-lit-numeric-reference'",f"pathlib.Path({str(v.old.parent/'actual-source-lit-numeric-reference')!r})")
 (o/'sample-moving.py').write_text(sample)
 rec={'scope':'Exact original source moving mode2 plus actual opaque depth occluder mode1, source only rank transcode; no new native target claim','originalReceiptSHA256':sha((v.old/'raw-transport-manifest.json').read_bytes()),'rankPaletteSHA256':sha(rank),'rankTailSHA256':sha(fixed),'sourceLogicalBytesExact':32768,'nativeMapSHA256':[sha(x)for x in pages],'jarSHA256':sha(jar.read_bytes()),'nativeTargetVisualVerified':False}
 (o/'receipt.json').write_text(json.dumps(rec,indent=2));print(json.dumps(rec))
if __name__=='__main__':main()
