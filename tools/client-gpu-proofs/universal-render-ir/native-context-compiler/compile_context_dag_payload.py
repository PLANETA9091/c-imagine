#!/usr/bin/env python3
"""Compact generic source-IR DAG payload for stable client map transport.
Original source geometry/material choices are NOT payload inputs. Numeric
instructions, immutable state-resource profile, finite source selector facts.
Actual reachable source program currently Boolean/lookup ops; unknown typed
operations refuse. Generic GLSL source stays fixed as program corpus grows.
"""
import argparse,json,hashlib,random,collections,struct
from pathlib import Path
from test_symbolic_context_dag import dag,run as reference
from compile_context_rule_bank import compile_bank,evaluate as finite_eval
MAGIC=0x434944 # CID
VERSION=1;HEADER=14
OPS={'rawState':0,'lookup':1,'and':2,'or':3,'not':4,'unknown':5,'const':6,'eq':7,'lt':8,'le':9,'add':10,'sub':11,'mul':12,'band':13,'bor':14,'xor':15,'neg':16,'coord':17}
def need(c,m):
    if not c:raise ValueError(m)
def s19(v):
    need(-(1<<18)<=v<(1<<18),'constant out of payload signed19 range')
    return v&0x7ffff
def known_word(v):
    if v is None:return 0
    need(-(1<<22)<=v<(1<<22),'table value exceeds signed23')
    return 0x800000|(v&0x7fffff)
def decode_value(v):return None if v&0x800000==0 else ((v&0x7fffff)^0x400000)-0x400000
def i32(x):return ((x+2**31)%2**32)-2**31
def encode(d,faces,center,rules):
    from symbolic_context_compile import reachable
    used=sorted(set().union(*(reachable(d,f['roots'])for f in faces)))
    usedTables=sorted({d.nodes[i][2]for i in used if d.nodes[i][0]=='lookup'})
    for i in used:
        op,ar,data=d.nodes[i];need(op in OPS,'unsupported generic payload op '+op)
        if op=='lookup':need(d.nodes[ar[0]][0]=='rawState','generic profile lookup requires exact native raw-state query producer')
    # Only actual certified source state keys, every table must explicitly
    # cover/default each row; unsupported raw states fail closed.
    stateKeys=sorted(set().union(*(d.tables[t]['entries'].keys()for t in usedTables)))
    need(0<len(stateKeys)<=4096 and center in stateKeys,'invalid actual source state profile')
    tableSlot={t:i for i,t in enumerate(usedTables)}
    ruleSlots=sorted({f['ruleSlot']for f in faces});localRule={x:i for i,x in enumerate(ruleSlots)}
    w=[0]*HEADER;dirStart=len(w);w.extend([0]*(6*len(faces)))
    stateStart=len(w);w.extend(stateKeys)
    tableStart=len(w)
    for t in usedTables:
        a=d.tables[t]
        w.extend(known_word(a['entries'].get(k,a['default']))for k in stateKeys)
    ruleStart=len(w);w.extend([0]*(6*len(ruleSlots)))
    for i,rs in enumerate(ruleSlots):
        rule=rules[rs];n=len(rule['fields']);table=rule['numericTable'];need(rule['vmOracleMatchesInterpreterAndBdd'] and len(table)==1<<n and n<=12,'invalid source rule')
        # Original finite selector field order mapped by compiler-authoritative
        # producer schema, metadata passed separately in face program.
        f=next(f for f in faces if f['ruleSlot']==rs);remap=f['ruleFieldIndices'];need(len(remap)==n,'source field remap')
        rm=len(w);w.extend(remap)
        b=max(1,max(table).bit_length());need(b<=12,'source scalar values unsupported')
        per=24//b;start=len(w)
        for q in range(0,len(table),per):
            word=sum(x<<(j*b)for j,x in enumerate(table[q:q+per]));w.append(word)
        w[ruleStart+6*i:ruleStart+6*i+6]=[n,rm,len(table),start,b,per]
    dirRows=[]
    for f in sorted(faces,key=lambda f:f['faceOrdinal']):
        ordered=reachable(d,f['roots']);need(len(ordered)<=256,'source DAG register cap')
        remap={n:i for i,n in enumerate(ordered)};codeStart=len(w)
        for n in ordered:
            op,ar,data=d.nodes[n];opcode=OPS[op]
            if op=='rawState':
                need(all(-32<=x<=31 for x in data),'source raw offset packing range')
                raw=(data[0]+32)|((data[1]+32)<<6)|((data[2]+32)<<12);word=opcode|(raw<<5)
            elif op=='lookup':
                word=opcode|(remap[ar[0]]<<5)|(tableSlot[data]<<13)
            elif op=='const':word=opcode|(s19(data)<<5)
            elif op=='coord':
                axis,ofs=data;need(0<=axis<=2 and -65536<=ofs<=65535,'source coordinate packing range')
                word=opcode|(((ofs+65536)<<2|axis)<<5)
            elif op=='unknown':word=opcode
            else:
                need(len(ar)<=2 and all(remap[a]<remap[n]for a in ar),'nonforward generic DAG')
                word=opcode|(remap[ar[0]]<<5)|((remap[ar[1]] if len(ar)>1 else 0)<<13)
            need(0<=word<1<<24,'instruction overflow');w.append(word)
        rootStart=len(w);w.extend(remap[i]for i in f['roots'])
        dirRows.append([f['faceOrdinal'],codeStart,len(ordered),rootStart,len(f['roots']),localRule[f['ruleSlot']]])
    for i,row in enumerate(dirRows):w[dirStart+6*i:dirStart+6*i+6]=row
    w[:HEADER]=[MAGIC,VERSION,len(w),center,len(faces),len(stateKeys),len(usedTables),len(ruleSlots),dirStart,stateStart,tableStart,ruleStart,0,0]
    need(len(w)<=16384 and all(type(x)is int and 0<=x<1<<24 for x in w),'payload symbol range/cap')
    return w,{'stateProfileKeys':stateKeys,'tableCount':len(usedTables),'instructionCount':sum(x[2]for x in dirRows),'faceProgramRows':dirRows,'ruleCount':len(ruleSlots)}
def evaluate(w,raw,origin,face):
    need(w[:2]==[MAGIC,VERSION] and w[2]==len(w),'payload header mismatch')
    if raw.get((0,0,0))!=w[3]:return None,0,0
    row=None
    for i in range(w[4]):
        d=w[w[8]+6*i:w[8]+6*i+6]
        if d[0]==face:row=d;break
    if row is None:return None,0,0
    _,code,n,roots,rc,rule=row
    keys=w[w[9]:w[9]+w[5]];reg=[]
    for i in range(n):
        word=w[code+i];op=word&31;a=(word>>5)&255;b=(word>>13)&255
        if op==0:
            z=word>>5;p=((z&63)-32,((z>>6)&63)-32,((z>>12)&63)-32);state=raw.get(p);value=keys.index(state) if state in keys else None
        elif op==1:
            need(a<i and b<w[6],'source lookup operand')
            value=None if reg[a] is None else decode_value(w[w[10]+b*w[5]+reg[a]])
        elif op==5:value=None
        elif op==6:value=((word>>5)^0x40000)-0x40000
        elif op==17:
            z=word>>5;value=i32(origin[z&3]+(z>>2)-65536)
        else:
            need(a<i and (op in (4,16) or b<i),'source DAG operand')
            x=reg[a];y=None if op in (4,16)else reg[b]
            if op==2:value=0 if 0 in (x,y)else (None if None in (x,y)else int(bool(x)and bool(y)))
            elif op==3:value=1 if 1 in (x,y)else (None if None in (x,y)else int(bool(x)or bool(y)))
            elif op==4:value=None if x is None else int(not x)
            elif op==16:value=None if x is None else i32(-x)
            elif x is None or y is None:value=None
            else:value={7:lambda:int(x==y),8:lambda:int(x<y),9:lambda:int(x<=y),10:lambda:i32(x+y),11:lambda:i32(x-y),12:lambda:i32(x*y),13:lambda:x&y,14:lambda:x|y,15:lambda:x^y}[op]()
        reg.append(value)
    k=m=0
    for j in range(rc):
        x=reg[w[roots+j]]
        if x is not None:k|=1<<j;m|=int(x!=0)<<j
    n,remap,count,start,b,per=w[w[11]+6*rule:w[11]+6*rule+6]
    mask=0
    for j in range(n):
        bit=w[remap+j]
        if not (k>>bit&1):return None,k,m
        mask|=(m>>bit&1)<<j
    return (w[start+mask//per]>>((mask%per)*b))&((1<<b)-1),k,m
def main():
    a=argparse.ArgumentParser()
    for k in ('dag','receipt','rules','producer','sourceRun','out'):a.add_argument(k,type=Path)
    p=a.parse_args();d,faces=dag(p.dag);r=json.loads(p.receipt.read_text());rules=json.loads(p.rules.read_text());prods=json.loads(p.producer.read_text());_,_,meta,words,_=compile_bank(rules,prods)
    for f in faces:f['ruleFieldIndices']=meta[f['ruleSlot']]['fieldIndices']
    payload,stats=encode(d,faces,r['sourceCenterNativeStatePlusOne'],rules)
    p.out.mkdir(parents=True,exist_ok=True)
    (p.out/'context-dag.u24').write_bytes(b''.join(x.to_bytes(3,'big')for x in payload))
    (p.out/'context-dag-symbols.json').write_text(json.dumps(payload,separators=(',',':'))+'\n')
    origin=tuple(r['sourcePosition']);actual=0;oracle=0
    for stage in r['perStage']:
        f=p.sourceRun/(stage['phase']+'-native-context.json');x=json.loads(f.read_text());s=next(s for s in x['samples']if tuple(s['sourcePosition'])==origin)
        raw={tuple(c['offset']):c['facts']['nativeStatePlusOne']for c in s['sourceOpticalContext']}
        for i,face in enumerate(faces):
            val,k,m=evaluate(payload,raw,origin,i);z=stage['faces'][i];need((val,k,m)==(z['selected'],z['knownMask'],z['contextMask']),'encoded DAG actual source mismatch')
            actual+=1
            if z['sourceOracle']>=0:need(val==z['sourceOracle'],'encoded DAG original source oracle mismatch');oracle+=1
    rand=random.Random(0x71aa);synthetic=unknown=0;keys=stats['stateProfileKeys'];offsets=[tuple(x)for x in r['sourceRawQueryOffsets']]
    for _ in range(256):
        raw={p:rand.choice(keys)for p in offsets};raw[0,0,0]=r['sourceCenterNativeStatePlusOne']
        for face in faces:
            val,k,m=evaluate(payload,raw,origin,face['faceOrdinal']);k0,m0=reference(d,face,raw,origin);expected=finite_eval(meta,words,face['ruleSlot'],face['contextSlot'],k0,m0)
            need((k,m,val)==(k0,m0,expected),'encoded complete raw control mismatch');synthetic+=1
        q=rand.choice([p for p in offsets if p!=(0,0,0)]);raw.pop(q)
        for face in faces:
            val,k,m=evaluate(payload,raw,origin,face['faceOrdinal']);k0,m0=reference(d,face,raw,origin);expected=finite_eval(meta,words,face['ruleSlot'],face['contextSlot'],k0,m0)
            need((k,m,val)==(k0,m0,expected),'encoded missing raw control mismatch');unknown+=1
    rec={'schema':'cim.native-context-dag-u24-v1','format':'CID1','symbolCount':len(payload),'wireBytes':len(payload)*3,**stats,'actualIndependentClientFaceCallsExact':actual,'actualOriginalCalledFacesExact':oracle,'syntheticCompleteRawFaceEquivalences':synthetic,'missingRawFaceEquivalences':unknown,'sourceVisibilityGateLowered':False,'sourceDerivedOutputsNotTransported':True,'payloadSha256':hashlib.sha256((p.out/'context-dag.u24').read_bytes()).hexdigest()}
    (p.out/'receipt.json').write_text(json.dumps(rec,indent=2)+'\n');print(rec)
if __name__=='__main__':main()
