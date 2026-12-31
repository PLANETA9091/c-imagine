#!/usr/bin/env python3
import pathlib,sys,json,re,hashlib
D=pathlib.Path(__file__).resolve().parent;O=pathlib.Path(sys.argv[1]);M=json.loads((D/'source-program-manifest.json').read_text());raw=(D/'raw-gui-pages.bin').read_bytes();s=(O/'server.log').read_text();sha=lambda a:hashlib.sha256(a).hexdigest();assert 'CIM_VISIBLE_FAILED'not in s and 'CIM_MULTI_FRAME_REMOVE'not in s
r=re.findall(r'CIM_MULTI_ENQUEUE seq=(\d+) group=0 phase=([^ ]+) map=(\d+) frame=(\d+) uuid=([^ ]+) patches=(\d+) bytes=(\d+) fullPageSha=([^ ]+)',s);assert len(r)==4 and len({x[2:5]for x in r})==1
w=re.findall(r'CIM_MULTI_WIRE seq=(\d+) group=0 map=(\d+) frame=(\d+) rect=(\d+),(\d+),(\d+),(\d+) bytes=(\d+) sha=([0-9a-f]{64})',s);bank=bytearray(16384);tot=0
for k,e in enumerate(r):
 phase=raw[k*16384:(k+1)*16384];assert e[7]==sha(phase);q=[a for a in w if int(a[0])==k+1];assert len(q)==int(e[5]);n=0
 for a in q:
  x,y,W,H,N=map(int,a[3:8]);b=b''.join(phase[(y+j)*128+x:(y+j)*128+x+W]for j in range(H));assert len(b)==N and sha(b)==a[8];assert k==0 or (y==0 and H==1)
  for j in range(H):bank[(y+j)*128+x:(y+j)*128+x+W]=b[j*W:(j+1)*W]
  n+=N
 assert bank==phase and n==int(e[6]);tot+=n if k else 0
assert re.search(r'CIM_MULTI_FRAME_ADD group=0 .*exact=true',s)
x={'scope':'Actual native outbound map patches, one stable map/entity UUID, original raw viewport/pointer/counts only; no selected hover or rendered screenshot payload','map':r[0][2],'frame':r[0][3],'uuid':r[0][4],'fullFirstBytes':int(r[0][6]),'incrementalBytes':tot,'phases':4,'rawBankSHA256':M['rawBankSHA256'],'pass':True};(O/'actual-native-wire.json').write_text(json.dumps(x,indent=2));print(json.dumps(x,indent=2))
