#!/usr/bin/env python3
"""Stage one isolated stock client session: source nine-root and source five actor witness,
then optional genuine opaque/depth scene. Never launch processes or touch the owner world.
All real source banks are locally supplied and digest pinned. Generated assets stay in QA.
"""
import argparse,hashlib,json,pathlib,shutil,subprocess,zipfile,re
P=pathlib.Path
sha=lambda x:hashlib.sha256(x).hexdigest()
def need(v,m):
 if not v:raise ValueError(m)
def read(p,expected=None):
 b=p.read_bytes();need(expected is None or sha(b)==expected,'source digest mismatch '+str(p));return b
def write(p,b):p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(b)
def jstr(x):return json.dumps(x,separators=(',',':')).replace('[','{').replace(']','}')
def pack_jar(out,classes,plugin,assets):
 with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED)as z:
  z.writestr('plugin.yml',plugin)
  for p in sorted(classes.rglob('*.class')):z.writestr(str(p.relative_to(classes)),p.read_bytes())
  for n,b in assets.items():z.writestr(n,b)
def clone_private(root,target):
 need((root/'.cim-private-animation-wire-qa').is_file(),'private world marker missing')
 props=(root/'server.properties').read_text();need('server-ip=127.0.0.1' in props and 'server-port=25581' in props and 'level-name=qa-world' in props,'source private world wrong listener')
 shutil.copytree(root,target,ignore=shutil.ignore_patterns('logs','session.lock','plugins','usercache.json','.paper'))
 (target/'plugins').mkdir();write(target/'.cim-combined-native-fixture',b'isolated source fixed combined private native QA, never owner\n')
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('qa',type=P);p.add_argument('out',type=P);p.add_argument('--opaque-depth',action='store_true');p.add_argument('--matched-source-floor',action='store_true');a=p.parse_args();Q=a.qa.resolve();D=a.out.resolve()
 need(D.is_relative_to(Q) and not D.exists(),'new isolated QA directory required');D.mkdir();
 T=Q/'client-random-render-audit-20261231/native-multi-root-cohort-v1/run-20261231-175321/private-native-nine-root-target-v1';A=Q/'client-animation-state-proof/native-gik-complete-actor-lit-native-smoke-v5';Z=Q/'native-resource-load-audit-v1/native-opaque-phase-v1/native-stock-fixture-final-v1'
 E=D/'private-server';G=D/'private-game';clone_private(T/'private-server',E);G.mkdir();(G/'resourcepacks').mkdir()
 opts=(T/'private-game/options.txt').read_text();opts,n=re.subn(r'^resourcePacks:.*$',r'resourcePacks:["vanilla","file/CIM-COMBINED-QA.zip"]',opts,flags=re.M);need(n==1,'private client options pack list');write(G/'options.txt',opts.encode())
 args=json.loads((T/'launch-args.json').read_text());need(args[args.index('--gameDir')+1]==str(T/'private-game') and args[args.index('--quickPlayMultiplayer')+1]=='127.0.0.1:25581','private existing client path drift');args[args.index('--gameDir')+1]=str(G);write(D/'launch-args.json',json.dumps(args).encode())
 # preserve independently captured native terrain plugin exactly. All 54 rank pages remain original.
 tj=read(T/'CimNativeNineRootPrivate.jar','3412ac18dd7cdaf86512a47787df877ccb7371adcec8d8ca56f970b6272d8f2f');write(E/'plugins/CimNativeNineRootPrivate.jar',tj)
 with zipfile.ZipFile(E/'plugins/CimNativeNineRootPrivate.jar')as zz:need(sha(zz.read('visible-raw-pages.bin'))=='5b291460be2e1a995cf1f456e38b0754d308d6e7732e24022754a0ac631814b0','terrain genuine source payload')
 if a.matched_source_floor:
  # The original native source fixture explicitly built this stone receiver,
  # while the old raw-material target only proved projected model pixels over
  # its partial flat floor. Match the actual source scene environment before
  # comparing source-baked AO/shadows; never put native custom models here.
  originalFixture=T.parent.parent/'v3-src/NativeLightingFixture.java'
  orig=read(originalFixture,'75383f0cbe7c075e7508258c8fce1376a5ddf7c880f71571c88413d28b1d0a9a').decode()
  need('for(int y=97;y<=104;y++)for(int z=-2;z<=8;z++)for(int x=-1;x<=6;x++)' in orig and 'y==99?Blocks.STONE.defaultBlockState():Blocks.AIR.defaultBlockState()' in orig,'original source receiver fixture drift')
  src=read(T/'src/GikPrivate.java','c5696d4fed618542e2f44bdc1700acbbb8815a4f98dea0b16dab5cd765be5447').decode()
  anchor='world.setTime(6000);p.teleport(new Location(world,7,101.4,0.5,65,10));'
  need(src.count(anchor)==1,'native target original camera anchor drift')
  src=src.replace(anchor,'world.setTime(6000);for(int y=97;y<=104;y++)for(int z=-2;z<=8;z++)for(int x=-1;x<=6;x++)world.getBlockAt(x,y,z).setType(y==99?Material.STONE:Material.AIR,false);p.teleport(new Location(world,7,101.4,0.5,65,10));')
  S=D/'terrain-source';C=D/'terrain-classes';S.mkdir();C.mkdir();write(S/'GikPrivate.java',src.encode());write(S/'Pages.java',read(T/'src/Pages.java','7ad26ea1079a5d00d2ef0814c09bb55ae10c68f37b7226e161bc78d5e984046c'))
  runtime=P('/mnt/data/cim-native-target-occlusion-audit');cp=':'.join([str(runtime/'versions/26.3/paper-26.3.jar'),*map(str,sorted((runtime/'libraries').rglob('*.jar')))]);subprocess.run(['/usr/lib/jvm/java-25-openjdk/bin/javac','-J-Xmx220m','-cp',cp,'-d',str(C),*map(str,S.glob('*.java'))],check=True)
  with zipfile.ZipFile(E/'plugins/CimNativeNineRootPrivate.jar')as zz:raw=zz.read('visible-raw-pages.bin');plugin=zz.read('plugin.yml')
  pack_jar(E/'plugins/CimNativeNineRootPrivate.jar',C,plugin,{'visible-raw-pages.bin':raw});tj=read(E/'plugins/CimNativeNineRootPrivate.jar')
 # Canonical original actor pages from yesterday; lossless ordinary ABI1 rank transport (no endpoint compression).
 original=read(A/'visible-raw-pages.bin','58b7ca5d0bc26b956f3418cc4ba854ef710458f0574a409f1eba471a11cad771');m=json.loads(read(A/'raw-transport-manifest.json','dd575b9ce589c6a43fb222ea2f7c229f389571c16877c3779b1051c3b2006a37'))
 need(m['rawPagesSha256']==sha(original) and len(m['groups'])==45 and len(original)==90*16384 and m['sourceFrames']==[0,5],'complete source actor bank')
 old=json.loads((Q/'client-map-state-proof/stock-map-state-proof.json').read_text());rank=json.loads((Q/'client-random-render-audit-20261231/gik-ct-scheduled-opaque-rank-stage-v1/rank-palette.json').read_text());op=bytes(old['packetBytes']);np=bytes(rank['packetBytes']);tail=bytes(rank['displacementPacketBytes']+rank['keyTablePacketBytes']);need(len(op)==len(np)==len(set(op))==len(set(np))==192 and set(op)==set(np) and len(tail)==320,'exact canonical rank generation')
 enc=dict(zip(op,np));dec=dict(zip(np,op));pages=[]
 for g in m['groups']:
  i=g['group'];canonical=[original[(2*i+j)*16384:(2*i+j+1)*16384]for j in range(2)]
  need([sha(b)for b in canonical]==g['pageShas'],'original per-actor source page digest');g['originalCanonicalPageShas']=g['pageShas'][:];g['originalCanonicalImmutableSha']=g['immutableSha']
  st,en=g['rawStateStart'],g['rawStateEnd'];allow=set(range(10130,10135))|set(range(10150,10160))|set(range(st,en))|set(range(15630,15635))|set(range(15785,15790))|set(range(15795,15800));encoded=[]
  for b in canonical:
   need(b[15800:]==bytes([op[0]])*584,'unqualified reserved raw rank tail');x=bytes(enc[v]for v in b[:15800])+tail+bytes([np[0]])*264;need(bytes(dec[v]for v in x[:15800])+bytes([op[0]])*584==b,'rank exact reverse source map');encoded.append(x)
  im=lambda b:bytes(v for i,v in enumerate(b)if i not in allow);need(im(canonical[0])==im(canonical[1]) and sha(im(canonical[0]))==g['immutableSha'] and im(encoded[0])==im(encoded[1]),'exact immutable original actor bank');g['pageShas']=[sha(x)for x in encoded];g['immutableSha']=sha(im(encoded[0]));pages+=encoded
 actor=D/'actor';actor.mkdir();src=actor/'src';src.mkdir();classes=actor/'classes';classes.mkdir();blob=b''.join(pages)
 m['originalCanonicalRawPagesSha256']=sha(original);m['rawPagesSha256']=sha(blob);m['actualPackSHA1']='supplied and verified at one client launch';m['rankPaletteSHA256']=sha(np);m['rankTailSHA256']=sha(tail);write(actor/'raw-transport-manifest.json',json.dumps(m,indent=2).encode());write(actor/'visible-raw-pages.bin',blob)
 for name,digest in [('NativeVisibleWireFixture.java','2b6c2e799e55f519be809f6d311aba961cea712741cecb7e0a373320ae27024e'),('SparseVisibleMapPatch.java','64a7f79a0c189ae57d8e7f33d3088fa9d929b3a57579078d652fa89ee0542d80')]:write(src/name,read(A/'src'/name,digest))
 code='''final class NativeVisiblePages {static final String PAGE_SHA="%s"; static final int SAMPLES=45,PHASES=2; static final String[] PHASE={"frame00","frame05"}; static final int[][] POS=%s; static final int[] PREFIX=%s, END=%s, PACKET=%s, RGB=%s; static final String[] PAGE_SHAS=%s; static final String[] SUFFIX_SHAS=%s;}\n'''%(sha(blob),jstr([g['carrierPos']for g in m['groups']]),jstr([g['rawStateStart']for g in m['groups']]),jstr([g['rawStateEnd']for g in m['groups']]),jstr(rank['packetBytes']),jstr(rank['rgb']),jstr([x for g in m['groups']for x in g['pageShas']]),jstr([g['immutableSha']for g in m['groups']]));write(src/'NativeVisiblePages.java',code.encode())
 runtime=P('/mnt/data/cim-native-target-occlusion-audit');cp=':'.join([str(runtime/'versions/26.3/paper-26.3.jar'),*map(str,sorted((runtime/'libraries').rglob('*.jar')))]);javac='/usr/lib/jvm/java-25-openjdk/bin/javac';subprocess.run([javac,'-J-Xmx220m','-cp',cp,'-d',str(classes),*map(str,src.glob('*.java'))],check=True)
 with zipfile.ZipFile(A/'CimVisibleRawMapPrivate.jar')as q:plugin=q.read('plugin.yml')
 pack_jar(E/'plugins/CimVisibleRawMapPrivate.jar',classes,plugin,{'visible-raw-pages.bin':blob})
 # Terrain sampler is first and toggles F1 once. Actor and opaque cameras run
 # afterward without another HUD change. Their actual original pixel masks and
 # previous genuine wire verifier remain intact; no screenshot reconstruction.
 write(actor/'sample-native-visible.py',read(A/'sample-native-visible.py'))
 sample=read(A/'sample-complete-actor-smoke.py','05489db004ccd052104492677e82c14147a02b5a06eb3210f8f4775a6e7f9b20').decode();before="subprocess.run(['xdotool','windowfocus',str(root)],check=False);time.sleep(.5);capture('stock-game-before.png',image());subprocess.run(['xdotool','key','Escape'],check=True);time.sleep(.5);capture('stock-pause-menu.png',image());subprocess.run(['xdotool','key','Escape'],check=True);subprocess.run(['xdotool','key','F1'],check=True)";need(sample.count(before)==1,'native actor screenshot sampler drift');sample=sample.replace(before,"subprocess.run(['xdotool','windowfocus',str(root)],check=False)")
 write(actor/'sample-complete-actor-smoke.py',sample.encode());write(actor/'verify-complete-actor-smoke-wire.py',read(A/'verify-complete-actor-smoke-wire.py','f0af98bae8eaa9acca3497e42f28e1829d57b28d3ddec3559db52a0573a20c1e'))
 if a.opaque_depth:
  O=D/'opaque';O.mkdir();s=O/'src';s.mkdir();c=O/'classes';c.mkdir();oldJar=read(Z/'CimPrivateOpaqueDepthFixture.jar','0d3bcc25e6434c9afbb0aa4d0c3eeb071254262f92389d1aa480beff2c57d972')
  with zipfile.ZipFile(Z/'CimPrivateOpaqueDepthFixture.jar')as q:raw=q.read('raw-depth-pages.bin');plugin=q.read('plugin.yml');need(sha(raw)=='db19beea680cbe29f258b6876f52b91a86919226994cc4c727cb2d6daaf84951','original opaque raw depth pages')
  write(s/'PrivateOpaqueDepthFixture.java',read(Z/'src/PrivateOpaqueDepthFixture.java'));ps=(Z/'src/PrivateOpaquePages.java').read_text();literal='PACK_SHA="af9e95549e5272b0996f50ff8061b170eb40f75c"';need(ps.count(literal)==1,'opaque fixture pack declaration');write(s/'PrivateOpaquePages.java',ps.replace(literal,'PACK_SHA=System.getProperty("cim.nativePrivatePackSha1")').encode());subprocess.run([javac,'-J-Xmx220m','-cp',cp,'-d',str(c),*map(str,s.glob('*.java'))],check=True);pack_jar(E/'plugins/CimPrivateOpaqueDepthFixture.jar',c,plugin,{'raw-depth-pages.bin':raw})
  write(O/'raw-transport-manifest.json',read(Z/'raw-transport-manifest.json'));write(O/'sample-native-visible.py',read(Z/'sample-native-visible.py'));sample=(Z/'sample-opaque-depth-smoke.py').read_text();old='Q=D.parent.parent.parent;';need(sample.count(old)==1,'opaque source path marker');sample=sample.replace(old,f'Q=pathlib.Path({str(Q)!r});');old="subprocess.run(['xdotool','windowfocus',str(root)],check=False);subprocess.run(['xdotool','key','F1'],check=True)";need(sample.count(old)==1,'opaque scene HUD marker');sample=sample.replace(old,"subprocess.run(['xdotool','windowfocus',str(root)],check=False)");write(O/'sample-opaque-depth-smoke.py',sample.encode())
 runtime_launch=T/'start-hardware-private-client-verified-pipewire.sh';write(D/'start-hardware-private-client-verified-pipewire.sh',runtime_launch.read_bytes());(D/'start-hardware-private-client-verified-pipewire.sh').chmod(0o755)
 receipt={'sourceOnly':True,'privateWorld':str(E),'privateProfile':str(G),'terrainRoot':str(T),'terrainSamplerSHA256':sha(read(T/'sample-native-nine-root.py','e113821a1c7ef12dd104b6ae7a3b8b6e95e760d579645842570871fe6129b80e')),'terrainJarSHA256':sha(tj),'matchedOriginalSourceStoneReceiver':a.matched_source_floor,'actorJarSHA256':sha((E/'plugins/CimVisibleRawMapPrivate.jar').read_bytes()),'actorRankPageSHA256':sha(blob),'actorCanonicalSourceSHA256':sha(original),'actorFullSourceMapsRoundtripExact':90,'opaqueDepth':a.opaque_depth,'pluginHashes':{p.name:sha(p.read_bytes())for p in (E/'plugins').glob('*.jar')}};write(D/'stage-receipt.json',json.dumps(receipt,indent=2).encode());print(json.dumps(receipt,indent=2))
if __name__=='__main__':main()
