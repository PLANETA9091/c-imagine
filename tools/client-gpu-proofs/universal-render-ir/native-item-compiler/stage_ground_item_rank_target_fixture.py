#!/usr/bin/env python3
"""Stage private native ground item carrier QA from full fixed original20 bank.
Test ONLY the first four original sample IDs in this short warmed target
session (no replacements); all remaining source sample IDs and refusals retained
in manifest for later full audit. No launch, no owner/test-server changes.
"""
import argparse,json,hashlib,pathlib,re,shutil,subprocess,zipfile
P=pathlib.Path;sha=lambda b:hashlib.sha256(b).hexdigest();H=lambda p:sha(p.read_bytes());J=lambda p:json.loads(p.read_bytes())
def need(b,m):
 if not b:raise ValueError(m)
def main():
 a=argparse.ArgumentParser(description=__doc__)
 for name in ('rankStage','sourceItemBank','sourceCapture','sourceMasks','nativeRank','targetPack','originalFixture','serverClasses','out'):a.add_argument(name,type=P)
 a.add_argument('--pack-sha1',required=True);a.add_argument('--sample-timeout-seconds',type=int,default=12);a=a.parse_args();need(1<=a.sample_timeout_seconds<=30,'bounded native source target first-group timeout');a.out.mkdir(parents=True,exist_ok=False)
 need(hashlib.sha1(a.targetPack.read_bytes()).hexdigest()==a.pack_sha1,'exact private target aggregate pack')
 with zipfile.ZipFile(a.targetPack)as z:
  vs=z.read('assets/minecraft/shaders/core/text.vsh');fs=z.read('assets/minecraft/shaders/core/text.fsh')
  need(b'cimRankGroundItemVertex' in vs and b'cimRankGroundItemFragment' in fs and b'cimDirectRankK' in vs and b'0x43494d49u' in vs,'target native rank ground-item source route absent')
 r=J(a.rankStage/'receipt.json');old=J(a.sourceItemBank/'random-item-page-receipt.json');rank=J(a.nativeRank)
 need(r['sourceManifestSHA256']==old['sourceManifestSHA256'] and len(r['items'])==len(old['items'])==20,'fixed original full sample')
 palette=bytes(rank['packetBytes']);per=rank['originalPalettePermutation'];oldP=bytes(palette[per.index(i)]for i in range(192));inv={k:i for i,k in enumerate(oldP)};tail=bytes(rank['displacementPacketBytes']+rank['keyTablePacketBytes'])
 items=[];pages=[]
 for i,(ref,o)in enumerate(zip(r['items'],old['items'])):
  need(ref['index']==o['index']==i and ref['sourceItemId']==o['sourceItemId'],'original source item order mismatch')
  if ref['heldSourceCandidate']:
   b=(a.rankStage/ref['rawFile']).read_bytes();need(H(a.rankStage/ref['rawFile'])==ref['rawSHA256'] and b[15800:16120]==tail,'exact new shared-rank item page')
  else:
   need(not o['admitted'] and o['refusal'],'no refused placeholder fabrication')
   b0=(a.sourceItemBank/o['file']).read_bytes();need(H(a.sourceItemBank/o['file'])==o['sha256'],'exact source refusal marker')
   symbols=bytes(inv[k]for k in b0);b=bytearray(palette[x]for x in symbols);b[15800:16120]=tail;b=bytes(b)
  need(len(b)==16384,'native exact raw map size');pages.append(b);items.append({**o,'rankRawSHA256':sha(b)})
 data=[];rows=[]
 for slot in range(4):
  for group in range(5):
   x=items[group*4+slot];b=pages[x['index']];data.append(b);rows.append({'slot':slot,'group':group,'index':x['index'],'item':x['sourceItemId'],'admitted':x['admitted'],'pageSha':sha(b),'immutableSourceModelBankSha':sha(b[2048:])})
 raw=b''.join(data);(a.out/'visible-raw-pages.bin').write_bytes(raw)
 d=a.out/'src';d.mkdir()
 template=(a.originalFixture/'src/NativeVisiblePages.java.template').read_text()
 template=template.replace('__RAW_SHA__',sha(raw)).replace('__PAGE_SHAS__',','.join(json.dumps(sha(b))for b in data)).replace('__SUFFIX_SHAS__',','.join(json.dumps(sha(b[2048:]))for b in data))
 template=re.sub(r'static final int\[\] PACKET=\{[^}]+\};','static final int[] PACKET={'+','.join(map(str,palette))+'};',template)
 template=re.sub(r'static final int\[\] RGB=\{[^}]+\};','static final int[] RGB={'+','.join(map(str,rank['rgb']))+'};',template)
 def unique(s):
  for old,new in (('NativeVisibleWireFixture','GroundItemWireFixture'),('NativeVisiblePages','GroundItemPages'),('SparseVisibleMapPatch','GroundItemSparseMapPatch'),('CimVisibleRawMapPrivate','CimGroundItemPrivate'),('cimvisible','cimgrounditem'),('cim_native_visible_private','cim_ground_item_private'),('CIM_MULTI_','CIM_GROUND_MULTI_'),('CIM_VISIBLE_','CIM_GROUND_VISIBLE_')):s=s.replace(old,new)
  return s
 (d/'GroundItemPages.java').write_text(unique(template))
 for n in ('NativeVisibleWireFixture.java','SparseVisibleMapPatch.java'):(d/unique(n)).write_text(unique((a.originalFixture/'src'/n).read_text()))
 classes=a.out/'classes';classes.mkdir();cp=':'.join([str(a.serverClasses/'versions/26.3/paper-26.3.jar'),*(str(p)for p in (a.serverClasses/'libraries').rglob('*.jar'))])
 subprocess.run(['/usr/lib/jvm/java-25-openjdk/bin/javac','-cp',cp,'-d',str(classes),*(str(p)for p in d.glob('*.java'))],check=True)
 with zipfile.ZipFile(a.originalFixture/'CimVisibleRawMapPrivate.jar')as z:(classes/'plugin.yml').write_text(unique(z.read('plugin.yml').decode()))
 shutil.copyfile(a.out/'visible-raw-pages.bin',classes/'visible-raw-pages.bin')
 plugin=a.out/'CimGroundItemPrivate.jar';subprocess.run(['/usr/lib/jvm/java-25-openjdk/bin/jar','cf',str(plugin),'.'],cwd=classes,check=True)
 # Existing original native sampler, first full original group only.
 for n in ('sample-native-visible.py','launch-args.json'):shutil.copyfile(a.originalFixture/n,a.out/n)
 sample=(a.originalFixture/'sample-native-random-item.py').read_text();need(sample.count('for group in range(5):')==1,'original sampler anchor');sample=sample.replace('for group in range(5):','for group in range(1):');need(sample.count('(120 if not compiled and chosenIds else 4)')==1,'original sampler timeout anchor');sample=sample.replace('(120 if not compiled and chosenIds else 4)',f'({a.sample_timeout_seconds})');sample=unique(sample).replace("assert os.environ.get('DISPLAY')==':78'","display=(out/'private-display').read_text().strip();assert display.startswith(':');os.environ['DISPLAY']=display").replace("(b':78');assert d","(display.encode());assert d");(a.out/'sample-native-random-item.py').write_text(sample)
 verify=(a.originalFixture/'verify-native-random-item-wire.py').read_text().replace('list(range(1,6))','[1]').replace('for seq in range(1,6):','for seq in range(1,2):').replace('len(visual)==5','len(visual)==1').replace('list(range(20))','list(range(4))').replace("'actualFixedRandomItems':20","'actualTestedOriginalRandomItems':4,'fullOriginalRandomSampleItems':20").replace('Four stable native carriers across five independent groups','Four native carriers in first original sample group only')
 (a.out/'verify-native-random-item-wire.py').write_text(unique(verify).replace('actual-random-item-native-wire-proof.json','actual-native-random-item-wire-proof.json'))
 manifest={'scope':__doc__,'exactTargetPackSHA1':a.pack_sha1,'rawPagesSha256':sha(raw),'sourceRandomSample':str(a.sourceCapture),'sourceProjectedMasks':str(a.sourceMasks),'sourceItemPageBank':str(a.rankStage),'rows':rows,'items':items,'testedGroupCount':1,'boundedVisualSampleSeconds':a.sample_timeout_seconds,'testedOriginalIndices':[0,1,2,3],'allOriginalSourceItems':20,'nativeActualGraphics':False}
 (a.out/'raw-transport-manifest.json').write_text(json.dumps(manifest,indent=2))
 runner=(a.originalFixture/'run-private-native-random-item.sh').read_text()
 runner=runner.replace(str(a.originalFixture),str(a.out)).replace(H(a.originalFixture/'CimVisibleRawMapPrivate.jar'),H(plugin)).replace(H(a.originalFixture/'visible-raw-pages.bin'),sha(raw))
 runner=re.sub(r'^SOURCE_PACK=.*$', 'SOURCE_PACK='+str(a.targetPack),runner,flags=re.M).replace('CIM-NATIVE-RANDOM-ITEM-MATERIAL-SOURCE-ERA-QA','CIM-GIK-RANK-GROUND-FIRST4-QA')
 # Exact existing private server guard and prescribed root authorization remain.
 runner=unique(runner).replace('DISPLAY=:78 xdotool key F1;sleep 1','printf :78 > "$O/private-display";DISPLAY=:78 xdotool key F1;sleep 1')
 (a.out/'run-private-native-rank-first4.sh').write_text(runner);(a.out/'run-private-native-rank-first4.sh').chmod(0o755)
 proof={'schema':'cim.private-native-rank-ground-first4-stage.v1','exactPackSHA1':a.pack_sha1,'privatePluginSHA256':H(plugin),'rawNativePagesSHA256':sha(raw),'fixedOriginalSourceItems':20,'exactPreparedRawPages':20,'shortNativeTargetFirstGroup':[0,1,2,3],'boundedVisualSampleSeconds':a.sample_timeout_seconds,'fullGroundSourceCandidateCount':18,'sourceRefusals':2,'actualNativeTargetLaunched':False,'actualTargetVisualAdmitted':False}
 (a.out/'stage-proof.json').write_text(json.dumps(proof,indent=2));print(proof)
if __name__=='__main__':main()
