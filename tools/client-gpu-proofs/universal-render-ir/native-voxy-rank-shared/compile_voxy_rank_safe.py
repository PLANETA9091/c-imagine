#!/usr/bin/env python3
"""Repartition exact original native Voxy output for current immutable rank
tail. No native LOD generation: invoke existing original packed source page
compiler with narrower data extent and independent source verification."""
import argparse,pathlib,json,sys,hashlib,subprocess
P=pathlib.Path
def sha(x):return hashlib.sha256(x).hexdigest()
def main():
 p=argparse.ArgumentParser(description=__doc__);[p.add_argument(n,type=P)for n in ('existingBridge','actualSource','originalCatalog','rank','out')];a=p.parse_args()
 rank=json.loads(a.rank.read_bytes());old=[0]*192
 for i,j in enumerate(rank['originalPalettePermutation']):old[j]=rank['packetBytes'][i]
 assert sha(bytes(old))=='1fec6ca1621d28eb1009cf105c9620563aaa66d0093b1c656c130e55f02bcbe5'
 inv={v:i for i,v in enumerate(old)}
 def rd(xs):
  v=0
  for x in xs:v=v*192+x
  return v
 count=0
 for f in a.originalCatalog.glob('gpu-*/source-native-pages.json'):
  for row in json.loads(f.read_text())['pages']:
   raw=(f.parent/row['mapFile']).read_bytes();d=bytes(inv[v]for v in raw);w=[rd(d[i:i+5])for i in range(0,160,5)];h=0x811c9dc5
   for x in w[:31]:h=((h^x)*0x1000193)&0xffffffff
   assert w[0]==0x43495658 and w[31]==h and sha(d[4096:])==row['sourceBankSHA'];count+=1
 assert count==121
 a.out.mkdir(parents=True,exist_ok=False);pal=a.out/'canonical-old-palette.json';pal.write_text(json.dumps({'packetBytes':old,'observedOldVoxyHeaderAndBankExactPages':count})+'\n')
 b=a.existingBridge/'v2' if (a.existingBridge/'v2').exists()else a.existingBridge
 sys.path.insert(0,str(b));import compile_voxy_face_bank_pages as c;c.END=15800
 pages=a.out/'canonical-rank-safe-pages';sys.argv=['compile',str(a.actualSource),str(pages),'--pack-sha1','0'*40,'--palette',str(pal)];c.main()
 subprocess.run([sys.executable,str(b/'verify_voxy_face_bank_pages.py'),str(a.actualSource),str(pages),str(pal),str(a.out/'independent-original-repartition-proof.json')],check=True)
if __name__=='__main__':main()
