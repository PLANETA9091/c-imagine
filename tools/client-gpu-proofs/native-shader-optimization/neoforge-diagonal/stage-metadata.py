#!/usr/bin/env python3
"""Stage compatibility sidecars only for exact verified text shader-only migration.

The six current pack-bound dictionaries store native inputs / item assets, NOT
a new shader execution proof. Historical explicit manifest/pack pairs remain
unaltered and must fail closed where their original verifier would refuse.
"""
import pathlib,sys,hashlib,zipfile,json,re
OLD='532930f59497ef3a20a0ae2eeb3abab9d0c79856'
NEW='c9f425211a00d0f31f9fcfad0878a6bef6103200'
PREV256='c6863f9e491b509a79f932a694d0e39b2ab11cd1e8a34b9a85fa48c33d69118c'
SHADERS={
 'assets/minecraft/shaders/core/text.fsh':(PREV256,'e0a4d1938f67c83699c80f1039064885ca6923d4ad4a91a258ec7c0fda904dfa'),
 'assets/minecraft/shaders/core/text.vsh':('7bbc37d166c85a1facb40ff3c410d5ec82690de056517377cd7d1a70fc172d89','f2aefad6c996c7216f0e98a94ee31b33d98b0a0726b4e25c1c5494a725cf1e93')
}
NAMES=('bank.json','fragment-bank.json','fragment-receiver.json','native-material-visual-catalog.json','native-client-rect-bank.json','native-surface-witnesses.json')
def sha(b):return hashlib.sha256(b).hexdigest()
def fail(v,msg):
 if not v:raise RuntimeError(msg)
def main():
 source,newzip,out=map(lambda p:pathlib.Path(p).resolve(),sys.argv[1:])
 fail(source!=out and not out.exists(),'output must be new separate directory')
 oldzip=source/'pack.zip'
 fail(hashlib.sha1(oldzip.read_bytes()).hexdigest()==OLD,'old pack SHA1')
 fail(hashlib.sha1(newzip.read_bytes()).hexdigest()==NEW,'new pack SHA1')
 fail((source/'pack.sha1').read_text().strip()==OLD,'old pack binding')
 with zipfile.ZipFile(oldzip) as old,zipfile.ZipFile(newzip) as new:
  a,b=old.namelist(),new.namelist()
  fail(len(a)==len(set(a))==len(b)==len(set(b)) and set(a)==set(b),'ZIP entry universe changed')
  for n in a:
   x,y=old.read(n),new.read(n)
   if n in SHADERS:fail((sha(x),sha(y))==SHADERS[n],f'shader {n} unexpectedly changed')
   else:fail(x==y,f'nonshader resource changed: {n}')
  fail(set(SHADERS).issubset(a),'missing text shaders')
  count=len(a)-len(SHADERS)
  itemShader=sha(old.read('assets/minecraft/shaders/core/item.vsh'))
 oldbytes={}
 for p in source.iterdir():
  if p.is_file() and p.suffix in ('.json','.sha1'):
   data=p.read_bytes()
   if OLD.encode() in data:oldbytes[p.name]=data
 fail(set(oldbytes)==set(NAMES)|{'pack.sha1'},'unexpected current-pack pins')
 changed={}
 for n in NAMES:
  data=oldbytes[n]; value=json.loads(data)
  fail(value['packSha1']==OLD and data.count(OLD.encode())==1,'unknown current pack pin: '+n)
  output=data.replace(OLD.encode(),NEW.encode())
  expected=dict(value);expected['packSha1']=NEW
  fail(json.loads(output)==expected and output.replace(NEW.encode(),OLD.encode())==data,'only top-level pack binding may change')
  changed[n]=(data,output,{'oldSha256':sha(data),'newSha256':sha(output),'untouchedFields':sorted(set(value)-{'packSha1'})})
 data=oldbytes['pack.sha1']; output=data.replace(OLD.encode(),NEW.encode());changed['pack.sha1']=(data,output,{'oldSha256':sha(data),'newSha256':sha(output)})
 # Record only historical manifest identities, not new certification.
 historic={p.name:{'sha256':sha(p.read_bytes()),'packSha1':json.loads(p.read_bytes()).get('packSha1')} for p in source.iterdir() if p.is_file() and p.suffix=='.json' and p.name not in NAMES}
 out.mkdir()
 for n,(old,new,_) in changed.items():(out/n).write_bytes(new)
 receipt={'oldPackSha1':OLD,'newPackSha1':NEW,'unchangedZipEntries':count,'unchangedNativeItemVertexShader':itemShader,'changedZipEntries':SHADERS,'changedSidecars':{n:t[2] for n,t in changed.items()},'historicalSidecarsReadOnly':historic,'scope':'Only current pack identity repinned. Every input witness, resource digest and item shader byte preserved. Historical explicit manifest pairs retain original hashes, no previous GPU/stock receipt promoted to new shader validation. New text rendering requires actual native stock verification.'}
 (out/'metadata-receipt.json').write_text(json.dumps(receipt,indent=2)+'\n')
 print(json.dumps(receipt,indent=2))
if __name__=='__main__':main()
