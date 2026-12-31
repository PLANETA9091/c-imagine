#!/usr/bin/env python3
"""Emit safe CIMG viewer-scoped INACTIVE production registration and separate explicit private QA active fixture.
Actual exact final served pack identity and original native raw map bytes only. No owner deployment."""
import argparse,pathlib,json,hashlib,zipfile,re
P=argparse.ArgumentParser();P.add_argument('--served-pack',type=pathlib.Path,required=True);P.add_argument('--raw-bank',type=pathlib.Path,required=True);P.add_argument('--source-manifest',type=pathlib.Path,required=True);P.add_argument('--palette',type=pathlib.Path,required=True);P.add_argument('--out',type=pathlib.Path,required=True);P.add_argument('--qa-world',default='qa-world');P.add_argument('--qa-x',type=int,default=514);P.add_argument('--qa-y',type=int,default=157);P.add_argument('--qa-z',type=int,default=514);a=P.parse_args();D=a.out;D.mkdir(parents=True,exist_ok=True);sha=lambda b:hashlib.sha256(b).hexdigest();pack=hashlib.sha1(a.served_pack.read_bytes()).hexdigest();Z=zipfile.ZipFile(a.served_pack);m=json.loads(a.source_manifest.read_text());raw=a.raw_bank.read_bytes();assert len(raw)==4*16384 and sha(raw)==m['rawBankSHA256'];pal=json.loads(a.palette.read_text())['packetBytes'];assert len(pal)==192 and len(set(pal))==192;inv={n:k for k,n in enumerate(pal)}
v=Z.read('assets/minecraft/shaders/core/text.vsh').decode();assert 'const uint CIMG_GEN='+str(m['resourceGenerationPrefix24'])+'u;'in v and 'w[1]!=2u'in v and '(w[11]&1u)!=1u' in v and '4.*(1.-UV0.y)'in v;assert 'assets/c-imagine/post_effect/gui/raw_panel.json'in Z.namelist()and 'assets/cim/textures/effect/ui/item_program.png'in Z.namelist()
def word(b,off):
 n=0
 for q in b[off:off+5]:n=n*192+inv[q]
 assert n<=0xffffffff;return n
def put(b,off,n):
 q=[0]*5
 for i in range(4,-1,-1):q[i]=pal[n%192];n//=192
 assert not n;b[off:off+5]=bytes(q)
def fnv(v):
 h=0x811c9dc5
 for q in v:h=((h^q)*0x1000193)&0xffffffff
 return h
def flag(b,active):
 p=bytearray(b);w=[word(p,i*5)for i in range(13)];assert w[0]==0x43494d47 and w[1]==2 and w[2]==m['resourceGenerationPrefix24']and w[11]<=3
 assert w[12]==fnv(w[:12]+[inv[x]for x in p[65:387]])
 w[11]=(w[11]&2)|int(active);put(p,55,w[11]);put(p,60,fnv(w[:12]+[inv[x]for x in p[65:387]]))
 assert p[387:]==b[387:];return bytes(p)
pages=[raw[k*16384:(k+1)*16384]for k in range(4)];assert all(sha(p)==m['phaseRows'][k]['pageSHA256']and p[387:]==pages[0][387:] and word(p,55)==1 for k,p in enumerate(pages));inactive0=flag(pages[0],False);inactive3=flag(pages[3],False);assert flag(inactive0,True)==pages[0] and flag(inactive3,True)==pages[3]
def writeSet(sub,qa):
 O=D/sub;O.mkdir(exist_ok=True);key='cimg/gui/qa/modal'if qa else'cimg/gui/modal'
 files={f'phase-{k}.map':p for k,p in enumerate(pages)};files['inactive-initial.map']=inactive0;files['inactive-close.map']=inactive3
 for n,b in files.items():(O/n).write_bytes(b)
 r={'logicalKey':key,'scope':'viewer','rawFile':'phase-0.map'if qa else'inactive-initial.map','rawSHA256':sha(pages[0]if qa else inactive0),'mutableRanges':[0,387],'carriers':([{'carrierKey':'cimg/gui/qa/carrier','x':a.qa_x,'y':a.qa_y,'z':a.qa_z,'face':'SOUTH'}]if qa else[])}
 # Production viewer page has NO unverified fixed world carrier. The real modal source path must attach a visible private carrier only when admitted.
 if qa:r['world']=a.qa_world
 manifest={'schema':'cim.native-render-pages.v1','packSha1':pack,'pages':[r]};(O/'native-render-pages.json').write_text(json.dumps(manifest,indent=2))
 rev=0
 if not qa:
  (O/'update-open.json').write_text(json.dumps([{'logicalKey':key,'expectedRevision':rev,'rawFile':'phase-0.map','rawSHA256':sha(pages[0])}],indent=2));rev+=1
 for k in range(1,4):
  (O/f'update-{k}.json').write_text(json.dumps([{'logicalKey':key,'expectedRevision':rev,'rawFile':f'phase-{k}.map','rawSHA256':sha(pages[k])}],indent=2));rev+=1
 (O/'update-close.json').write_text(json.dumps([{'logicalKey':key,'expectedRevision':rev,'rawFile':'inactive-close.map','rawSHA256':sha(inactive3)}],indent=2))
 out={'scope':'Explicit private QA active with source-calibrated viewer camera+modal effect'if qa else'Safe inactive production registration ONLY, no fixed carrier; actual validated modal source input/camera-relative carrier/session post-effect authority required to open, no automatic owner deployment.','exactFinalServedPackSHA1':pack,'catalogSHA256':sha((O/'native-render-pages.json').read_bytes()),'sourceManifestSHA256':sha(a.source_manifest.read_bytes()),'nativeRawPageBytes':16384,'mutableRanges':[0,387],'immutableTailSHA256':sha(pages[0][387:]),'initialHeaderActive':qa,'initialHeaderFlags':word(pages[0]if qa else inactive0,55),'closeHeaderFlags':word(inactive3,55),'revisionAfterClose':rev+1,'nativeModalEffect':'c-imagine:gui/raw_panel','tooltipModulePresent':'assets/cim/textures/effect/ui/tooltip_program.png'in Z.namelist(),'sourceOnlyNoRuntimeLaunch':True}
 (O/'catalog-receipt.json').write_text(json.dumps(out,indent=2));print(sub,pack,'active=',qa,'close rev',rev+1)
writeSet('production-inactive',False);writeSet('private-qa-active',True)
