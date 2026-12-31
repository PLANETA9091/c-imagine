#!/usr/bin/env python3
"""Independent grouped source admission: exact original geometry/program, complete forest and native carrier identities."""
import argparse,pathlib,json,hashlib,struct,collections
p=argparse.ArgumentParser();p.add_argument('root',type=pathlib.Path);p.add_argument('manifest',type=pathlib.Path);p.add_argument('actualNativeContext',type=pathlib.Path);p.add_argument('palette',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
pal=json.loads(a.palette.read_bytes())['packetBytes'];inv={b:i for i,b in enumerate(pal)}
def sha(x):return hashlib.sha256(x).hexdigest()
def get(b,o,n=5):
 x=0
 for d in b[o:o+n]:x=x*192+inv[d]
 return x
def words(b,o,n):return [get(b,o+5*i)for i in range(n)]
def fnv(ws):
 h=0x811c9dc5
 for x in ws:h=((h^x)*0x1000193)&0xffffffff
 return h
def I(x):return struct.unpack('<i',struct.pack('<I',x))[0]
D=a.root;G=D/'gik-actor-forest-native-carriers-v1';F=D/'gik-actor-forest-v1';P=D/'gik-native-original-pig-chicken'
grouped=json.loads((G/'receipt.json').read_text());static=json.loads((F/'receipt.json').read_text())['actualSourceActorDataPages'];parts=json.loads((P/'receipt.json').read_text())['receipts'];m=json.loads(a.manifest.read_text());ctx=json.loads(a.actualNativeContext.read_text());assert len(ctx)==2 and all(x['readoutRows']==45 for x in ctx)
actual={x['phase']:{r['sourceGroup']:r for r in x['rows']}for x in ctx}
pageRows=[];nnode=0;ntri=0;nvertexref=0;carrierChecks=0
for row in grouped['rows']:
 b=(G/row['nativeMapFile']).read_bytes();assert len(b)==16384 and sha(b)==row['nativeMapSHA256']
 foot=words(b,15600,40);h=words(b,0,34);assert foot[0]==0x4349474b and foot[1]==foot[33]==5 and foot[34]==1 and foot[39]==fnv(foot[:39]) and h[0]==0x43494a31 and h[33]==fnv(h[:33])
 old=sorted((r for r in parts if r['sourceUUID']==row['sourceUUID'] and r['sourceFrame']==row['sourceFrame']),key=lambda r:r['sourcePart']);assert len(old)==row['sourcePartCount']
 fs=next(x for x in static if x['sourceOriginalStaticAsset']==old[0]['sourceStaticBankSHA256']);fb=(F/fs['nativeMapFile']).read_bytes();assert sha(fb)==fs['nativeMapSHA256'] and all(r['sourceStaticBankSHA256']==fs['sourceOriginalStaticAsset']for r in old)
 assert b[:fs['staticEnd']]==fb[:fs['staticEnd']] and row['staticGeometryAndForestEnd']==fs['staticEnd']
 q=words(b,10000,32);assert q[0]==0x43494741 and q[2]==0xffffffff and q[3]==len(old) and q[27]==foot[4] and q[31]==fnv(q[:31])
 for r in old:
  ob=(P/r['nativeMapFile']).read_bytes();assert sha(ob)==r['nativeMapSHA256'];oh=words(ob,10000,32)
  assert oh[2]==r['sourcePart'] and q[:2]==oh[:2] and q[3:27]==oh[3:27] and q[28:31]==oh[28:31] and b[q[4]:q[15]]==ob[oh[4]:oh[15]]
 d=words(b,h[22],9);rr=[words(b,h[22]+45+i*75,15)for i in range(q[3])]
 assert d[:5]==[0x43494744,1,q[3],h[11],h[12]] and d[5:8]==[foot[4],foot[3],fs['staticEnd']] and d[8]==fnv(d[:8]+[v for r in rr for v in r]) and rr==fs['sourceForestParts']
 ords=[get(b,h[21]+i,1)for i in range(h[12])];assert sorted(ords)==list(range(h[3]))
 for i,r in enumerate(rr):
  pi,root,cnt,t0,tn,v0,vn,o0,on,*bounds=r;assert pi==i and tn==on and sorted(ords[o0:o0+on])==list(range(t0,t0+tn))
  visited=set();leafset=[]
  def walk(node):
   global nnode
   assert root<=node<root+cnt and node not in visited;visited.add(node)
   nd=words(b,h[20]+35*node,7);meta=nd[6]
   if node==root:assert nd[:6]==bounds
   if meta&0x80000000:
    n=((meta>>24)&3)+1;off=meta&0xffffff;assert o0<=off and off+n<=o0+on;leafset.extend(ords[off:off+n])
   else:assert node+1<meta<root+cnt;walk(node+1);walk(meta)
  walk(root);assert len(visited)==cnt and sorted(leafset)==list(range(t0,t0+tn));nnode+=cnt;ntri+=tn
  for t in range(t0,t0+tn):
   for j in range(3):
    vi=get(b,h[15]+(3*t+j)*h[7],h[7]);assert v0<=vi<v0+vn;nvertexref+=1
 table=words(b,15000,10);cellswords=words(b,15050,3*q[3]);crc=get(b,table[9]-5);cells=[list(map(I,cellswords[i:i+3]))for i in range(0,len(cellswords),3)]
 assert table==[0x43494750,1,q[3],foot[4],foot[36],*q[20:24],15055+15*q[3]] and crc==fnv(table+cellswords) and table[9]==row['sourceCarrierTableEnd']
 candidates=sorted((g for g in m['groups']if g['sourceUUID']==row['sourceUUID']),key=lambda x:x['sourcePart'])
 assert cells==row['nativeCarrierCells']==[g['carrierPos']for g in candidates] and len({tuple(c)for c in cells})==q[3]
 for g,cell in zip(candidates,cells):
  for phase in (0,1):
   observed=actual[phase][g['group']];assert observed['actualCarrierPos']==observed['expectedCarrierPos']==cell and observed['sourcePart']==g['sourcePart'] and observed['sourceActor']==row['sourceType'];carrierChecks+=1
 pageRows.append({'sourceOriginalActorUUID':row['sourceUUID'],'sourceFrame':row['sourceFrame'],'sourceOriginalStaticBankSHA256':fs['sourceOriginalStaticAsset'],'sourceOriginalGroupedMapSHA256':sha(b),'sourceModelSHA256':fs['sourceNativeModelSHA256'],'actualOriginalGeometryDirectorySHA256':sha(b[:fs['staticEnd']]),'nativeCarrierCells':cells,'nativeCarrierRelativeOffsetsFromFirst':[[x-y for x,y in zip(c,cells[0])]for c in cells]})
r={'schema':'cim.gik.original.grouped.source.admission.v1','scope':'Exact source-only grouped actor map; original geometry/program/lifetime, native source fixture carrier authority and actual native target context evidence; no actual grouped target game draw/packet claim','sourceActualOriginalPageCount':len(pageRows),'nativeSourceActorMaps':len({r['sourceOriginalActorUUID']for r in pageRows}),'independentNodeChecks':nnode,'originalTriangleChecks':ntri,'originalVertexReferenceChecks':nvertexref,'actualNativeCarrierAnchorReadbackChecks':carrierChecks,'sourceNativeContextReceiptSHA256':sha(a.actualNativeContext.read_bytes()),'sourceFixtureManifestSHA256':sha(a.manifest.read_bytes()),'rows':pageRows}
a.out.write_text(json.dumps(r,indent=2));print({k:v for k,v in r.items()if k!='rows'})
