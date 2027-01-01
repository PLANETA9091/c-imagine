#!/usr/bin/env python3
"""Compile independently observed original native shadow receiver facts to a
CISH logical-word page, with no source shadow vertices/colors/radius output.
Requires native original draw completion and batch/caster count coherence.
No target route admission; an absent native capture emits no page. The caller
must bind exact source class radius program, target ordered color-only pass,
source projection/receiver depth authority, and source/recipient lifetime."""
import argparse,pathlib,json,math,struct,hashlib
P=pathlib.Path
F=lambda v:struct.unpack('<f',struct.pack('<I',v&0xffffffff))[0]
W=lambda v:struct.unpack('<I',struct.pack('<f',v))[0]
D=lambda v:struct.unpack('>d',bytes.fromhex(v))[0]
U=lambda v:v&0xffffffff
SHA=lambda b:hashlib.sha256(b).hexdigest()
def need(x,m):
 if not x:raise ValueError(m)
def fnv(w):
 h=0x811c9dc5
 for v in w:h=U((h^U(v))*0x1000193)
 return h
def split(x):
 need(math.isfinite(x)and abs(x)<30000000,'source position capacity')
 n=math.floor(x);f=F(W(x-n));need(0<=f<1 and abs((x-n)-f)<2**-23,'source split precision')
 return U(n),W(f)
def word(v):
 a=[0]*5
 for i in range(4,-1,-1):a[i]=v%192;v//=192
 need(v==0,'source logical word width');return bytes(a)
def jsonlines(p):return [json.loads(x)for x in p.read_text().splitlines()if x.strip()]
def compiler(r,b,entry):
 need(r['actualNativeMethodCompleted'] and b['actualNativeBufferDrawReturned'] and b['sourceCasterVertexCountMatchesActualBatch'],'source native draw incomplete')
 need(r['sourceObserverLifetime']==b['sourceObserverLifetime'] and r['sourceGameTime']==b['sourceGameTime'] and r['sourceLocalPlayerTick']==b['sourceLocalPlayerTick'],'source batch identity mismatch')
 need(not r['sourceEntityInvisible'] and r['sourceNativeRendererClass']==entry['sourceRendererClass'],'source caster visibility/class')
 need(r['sourceSequence'] in [v['sourceSequence']for v in b['actualSourceCasterOrder'] if v['sourceEntityUUID']==r['sourceEntityUUID'] and v['vertexCount']==r['shadowVertexCount']],'source caster order/vertex count')
 need(r['sourceRawRendererRadiusF32']&0xffffffff==entry['rawStaticRadiusF32'] and r['sourceRawRendererStrengthF32']&0xffffffff==W(1.),'source native raw radius/strength mismatch')
 rec=r['sourceRawReceiverFacts'];need(len(rec)==r['receiverCount'] and 0<len(rec)<=284,'raw receiver page capacity')
 need(len({tuple(v['cellAbove'])for v in rec})==len(rec),'duplicate source receiver')
 prev=[split(D(x))for x in r['sourcePreviousPositionF64']];cur=[split(D(x))for x in r['sourceCurrentPositionF64']]
 need(all(abs(a[0]-b[0])<64 or abs((a[0]-b[0])&0xffffffff)<64 for a,b in zip(prev,cur)),'unbounded source movement interval')
 # source runtime shadow strength is raw field, not computed actualDispatcherStrength.
 # original actual vertices are used only for batch-count coherence above.
 life=int(SHA(r['sourceObserverLifetime'].encode())[:8],16);rev=int(SHA((str(r['sourceSequence'])+r['sourceEntityUUID']).encode())[:8],16)
 w=[0x43495348,1,entry['program'],entry['rawStaticRadiusF32'],entry['rawScaleF32'],int(entry['rawBaby']),U(r['sourceRawRendererStrengthF32']),U(r['sourceDimensionAmbientF32']),U(r['sourcePartialF32']),len(rec)]
 for a in (prev,cur):w += [n for n,f in a]+[f for n,f in a]
 w += [life,rev];need(len(w)==24 and life and rev,'source header');w += [fnv(w)]
 for v in rec:
  xyz=v['cellAbove'];need(all(isinstance(x,int)and abs(x)<30000000 for x in xyz),'receiver raw cell')
  shape=[D(x)for x in v.get('sourceShapeBoundsF64',["0000000000000000"]*6)]
  need(len(shape)==6 and all(0<=x<=1 and F(W(x))==x for x in shape),'source original receiver bounds not exact f32')
  sky,block,darken=[v[n]for n in ('sourceRawSky','sourceRawBlock','sourceSkyDarken')];need(all(0<=v<=15 for v in (sky,block,darken)),'source raw optics')
  flags=sky|(block<<4)|(darken<<8)|(int(v['sourceRenderVisible'])<<12)|(int(v['sourceCollisionFull'])<<13)|(int(v['sourceShapeKnown'])<<14)
  row=list(map(U,xyz))+list(map(W,shape))+[flags];w+=row+[fnv(row)]
 need(len(w)*5<=15800,'raw symbol capacity')
 return b''.join(word(U(x))for x in w)
def main():
 p=argparse.ArgumentParser(description=__doc__);[p.add_argument(n,type=P)for n in ('capture','sourceRows','radius','out')];a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
 rf=a.capture/'native-shadow-original.jsonl';bf=a.capture/'native-shadow-batch-draw.jsonl'
 if not rf.is_file()or not bf.is_file():
  report={'scope':__doc__,'sourceNativeReceiverBatchCaptured':False,'rawPages':0,'activeRenderAdmission':False,'refusal':'Missing both required actual original native dispatcher/receiver and completed shadow batch captures'}
 else:
  rows=json.loads(a.sourceRows.read_text());radius=json.loads(a.radius.read_text())['rows'];receivers=jsonlines(rf);batches=jsonlines(bf);report={'scope':__doc__,'sourceNativeReceiverBatchCaptured':True,'rawPages':0,'activeRenderAdmission':False,'records':[]}
  for r in receivers:
   try:
    # Join raw actor scale/baby program to exact source lifetime and tick, not position/type guesses.
    matches=[v for v in rows if v['sourceUUID']==r['sourceEntityUUID'] and v['actualSourceLocalPlayerTickCount']==r['sourceLocalPlayerTick'] and v['sourceClientGameTime']==r['sourceGameTime']]
    need(len(matches)==1,'source actor tick/identity not unique');row=matches[0]
    entry=next(v for v in radius if v['sourceUUID']==row['sourceUUID'] and v['sourceFrame']==row['sourceFrame'])
    bs=[b for b in batches if r['sourceSequence'] in [v['sourceSequence']for v in b['actualSourceCasterOrder']]]
    need(len(bs)==1,'native exact completed caster batch not unique')
    raw=compiler(r,bs[0],entry);f='CISH-'+str(r['sourceSequence'])+'.base192';(a.out/f).write_bytes(raw)
    report['rawPages']+=1;report['records'].append({'sourceSequence':r['sourceSequence'],'file':f,'SHA256':SHA(raw),'sourceReceiverCount':r['receiverCount'],'activeRenderAdmission':False})
   except (ValueError,KeyError,StopIteration)as e:report['records'].append({'sourceSequence':r['sourceSequence'],'refusal':str(e)})
 (a.out/'receipt.json').write_text(json.dumps(report,indent=2)+'\n');print({k:v for k,v in report.items()if k!='records'})
if __name__=='__main__':main()
