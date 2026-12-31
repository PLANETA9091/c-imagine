#!/usr/bin/env python3
"""CFM3 exact original native JVM face-relation profile, same source native
scalar/type skip/hide rules and source live shape qualification as CFM2.
No coordinate raster approximation; local matrix is selected from original
source native JVM all-pair table. Unqualified world/source states refused.
"""
import argparse,json,struct,hashlib,itertools,random
from pathlib import Path
from compile_native_face_mask_v2 import evaluate as oldeval
AX=[1,1,2,2,0,0];ORDER=[2,3,4,5,0,1];OPP=[1,0,3,2,5,4];EMPTY='4f53cda18c2baa0c0354bb5f9a3ecbe5ed12ab4d8e11ba873c2f11161202b945';MAGIC=4408909;HEADER=15
L=lambda p:json.loads(p.read_text());sha=lambda b:hashlib.sha256(b).hexdigest()
def need(ok,msg):
 if not ok:raise ValueError(msg)
def readnative(bank):
 proof=L(bank/'proof.json');raw=(bank/'native-original-face-relation.bits').read_bytes();need(sha(raw)==proof['nativeRelationSha256'],'source relation hash');axes=[L(bank/f'source-face-shape-ids-axis{i}.json')for i in range(3)];n=[len(v)for v in axes];starts=[0,n[0]**2,n[0]**2+n[1]**2];need(sum(x*x for x in n)==proof['actualSourceNativeJvmOnlyFirstPairs'],'source original native pair count');state=(bank/'native-state-face-shape-ids.u16').read_bytes();need(len(state)==12*proof['sourceStates'],'source state directional shape IDs');actual=(bank/'actual-native-only-first.u8').read_bytes();need(sha(actual)==proof['sourceNativeOracleSha256']and len(actual)==proof['actualSourceNativeJvmOnlyFirstPairs'],'source native JVM oracle bytes');need(all(((raw[i>>3]>>(i&7))&1)==v for i,v in enumerate(actual)),'source packed full native oracle mismatch')
 def relation(axis,x,y):
  p=starts[axis]+x*n[axis]+y;return (raw[p>>3]>>(p&7))&1
 return proof,axes,state,relation

def compile_current(w,shapeProof,bank):
 proof,axes,state,rel=readnative(bank);need(shapeProof['sourceShapeCensusSha256']==proof['sourceStateShapeSha256']and shapeProof['sourceShapeBankSha256']==proof['sourceShapeBankSha256'],'source immutable shape census mismatch');need(w[:2]==[MAGIC,2] and len(w)==w[2],'CFM2 qualified source profile');keys=w[w[6]:w[6]+w[3]];rows={x['nativeStateId']+1:x for x in shapeProof['orderedProfile']};need(set(rows)==set(keys),'source live shape profile identity mismatch');localSets=[{axis.index(EMPTY)}for axis in axes];foreign={}
 for key in keys:
  old=rows[key];ids=struct.unpack_from('<6H',state,(key-1)*12);g=[ids[ORDER[d]]for d in range(6)];need(all(axes[AX[d]][g[d]]==old['sourceFaceHashes'][d]for d in range(6)),'source live native face resource hash mismatch');foreign[key]=g
  for d,id in enumerate(g):localSets[AX[d]].add(id)
 local=[sorted(v)for v in localSets];index=[{v:i for i,v in enumerate(q)}for q in local];empty=[index[a][axes[a].index(EMPTY)]for a in range(3)];n=[len(q)for q in local];need(all(0<x<=4096 for x in n),'local shape ID capacity');starts=[0,n[0]**2,n[0]**2+n[1]**2];shapeWords=3;factWords=w[11];stride=1+shapeWords+factWords
 out=[0]*HEADER;dirOff=len(out)
 for d in range(6):out.extend([w[w[5]+3*d],AX[d],empty[AX[d]]])
 keysOff=len(out);out.extend(keys);rowOff=len(out)
 for k,key in enumerate(keys):
  fromRow=w[7]+k*w[4];out.append(w[fromRow]);vals=[index[AX[d]][foreign[key][d]]for d in range(6)];out.extend(vals[j]|(vals[j+1]<<12)for j in range(0,6,2));out.extend(w[fromRow+1+w[8]:fromRow+w[4]])
 ruleOff=len(out);delta=ruleOff-w[9];ruleCount=w[10];out.extend(w[w[9]:]);
 for r in range(ruleCount):
  for field in (1,4,5):out[ruleOff+r*7+field]+=delta
 axisOff=len(out)
 for a in range(3):out.extend([n[a],starts[a]])
 relOff=len(out);bits=[]
 for a in range(3):
  for x in local[a]:
   for y in local[a]:bits.append(rel(a,x,y))
 words=(len(bits)+23)//24
 for j in range(words):out.append(sum(v<<b for b,v in enumerate(bits[j*24:j*24+24])))
 out[:HEADER]=[MAGIC,3,len(out),len(keys),stride,dirOff,keysOff,rowOff,shapeWords,ruleOff,ruleCount,factWords,axisOff,relOff,words];need(len(out)<=4096 and all(0<=x<1<<24 for x in out),'native CFM3 map payload bound');return out,{'keys':keys,'localSourceFaceIDs':local,'localShapeCounts':n,'localOriginalNativePairs':len(bits),'fullOriginalNativePairs':proof['actualSourceNativeJvmOnlyFirstPairs'],'sourceNativeRelationSHA256':proof['nativeRelationSha256'],'sourceLiveFaceHashBindings':6*len(keys),'sourcePackedRelationBitControlsExact':len(bits),'geometryMustRetainLiveSourceQualification':True,'sourceCoordinateApproximationUsed':False}

def eval3(w,center,neighbor,face):
 if len(w)<HEADER or w[:2]!=[MAGIC,3]or w[2]!=len(w)or not 0<=face<6:return None
 n=w[3];keys=w[w[6]:w[6]+n]
 if center not in keys or neighbor not in keys:return None
 A=w[7]+keys.index(center)*w[4];B=w[7]+keys.index(neighbor)*w[4];af,bf=w[A],w[B];r=af>>4
 if not af&2 or r>=w[10]or bf>>4>=w[10]:return None
 cnt,rm,ternary,per,di,truth,nt=w[w[9]+7*r:w[9]+7*r+7];idx=0
 for k in range(cnt):
  m=w[rm+k];row=B if m&1 else A;col=m>>1
  if col>=w[11]*12:return None
  trit=(w[row+1+w[8]+col//12]>>(2*(col%12)))&3
  if trit>2:return None
  idx+=trit*3**k
 table=w[di+face]
 if idx>=ternary or table>=nt:return None
 skip=(w[truth+table*per+idx//12]>>(2*(idx%12)))&3
 if skip==1:return False
 if skip!=0 or not bf&4:return None
 if not bf&8:return True
 if not af&1 or not bf&1:return None
 direction,axis,empty=w[w[5]+face*3:w[5]+face*3+3];opp=(direction>>6)&7
 if axis>=3 or opp>=6:return None
 direction2,axis2,empty2=w[w[5]+opp*3:w[5]+opp*3+3]
 if axis!=axis2 or empty!=empty2 or (direction2>>6)&7!=face:return None
 nn,bitStart=w[w[12]+axis*2:w[12]+axis*2+2];aa=(w[A+1+face//2]>>(12*(face&1)))&4095;bb=(w[B+1+opp//2]>>(12*(opp&1)))&4095
 if not 0<nn<=4096 or max(aa,bb,empty)>=nn:return None
 if aa==empty:return True
 bit=bitStart+aa*nn+bb
 if bit>=w[14]*24:return None
 return bool((w[w[13]+bit//24]>>(bit%24))&1)

def main():
 p=argparse.ArgumentParser(description=__doc__)
 for k in ('oldPayload','liveShapeProfile','nativeFullRelation','actualOriginal','out'):p.add_argument(k,type=Path)
 a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True);w=L(a.oldPayload);w3,m=compile_current(w,L(a.liveShapeProfile),a.nativeFullRelation);old=0;bad=0;facts=0
 for x,y,d in itertools.product(m['keys'],m['keys'],range(6)):
  need(eval3(w3,x,y,d)==oldeval(w,x,y,d),'source native current profile different from original CFM2 exact controls');old+=1
 act=L(a.actualOriginal);actual=0
 for q in act['cases']:
  for f in q['faces']:
   need(eval3(w3,q['nativeStateId']+1,f['neighborNativeState']+1,f['sourceDirection'])==f['visible'],'actual original native visibility mismatch');actual+=1
 for d in range(6):
  for x in m['keys']:
   for y,z in ((x,0),(0,x),(x,99999),(99999,x)):
    need(eval3(w3,y,z,d) is None,'unqualified raw state accepted');bad+=1
 for i,x in enumerate(m['keys']):
  for col in range(w3[11]*12):
   q=w3.copy();r=q[7]+i*q[4]+1+q[8]+col//12;q[r]=(q[r]&~(3<<(2*(col%12))))|(2<<(2*(col%12)));o=w.copy();r=o[7]+i*o[4]+1+o[8]+col//12;o[r]=(o[r]&~(3<<(2*(col%12))))|(2<<(2*(col%12)))
   for y,d in itertools.product(m['keys'],range(6)):
    need(eval3(q,x,y,d)==oldeval(o,x,y,d)and eval3(q,y,x,d)==oldeval(o,y,x,d),'missing raw source property changed qualified completion behavior');facts+=2
 wire=b''.join(x.to_bytes(3,'big')for x in w3);(a.out/'native-face-relation-v3.u24').write_bytes(wire);(a.out/'native-face-relation-v3-symbols.json').write_text(json.dumps(w3,separators=(',',':')));m.update({'schema':'cim.native-source-face-relation-CFM3','sourceCFM2PayloadSHA256':sha(a.oldPayload.read_bytes()),'sourceLiveProfileSHA256':sha(a.liveShapeProfile.read_bytes()),'sourceNativeRelationV3PayloadSHA256':sha(wire),'oldCFM2Words':len(w),'newCFM3Words':len(w3),'sourceLegacyExactPairControls':old,'actualOriginalFaceVisibilityExact':actual,'unqualifiedRawControlsRefused':bad,'missingSourceFactCompletionControlsExact':facts,'sourceSelectedWorldOutputUsed':False,'wireByteOrder':'big'});(a.out/'receipt.json').write_text(json.dumps(m,indent=2)+'\n');print(json.dumps(m,indent=2))
if __name__=='__main__':main()
