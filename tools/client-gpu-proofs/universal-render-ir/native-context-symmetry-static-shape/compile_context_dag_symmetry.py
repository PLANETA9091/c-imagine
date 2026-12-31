#!/usr/bin/env python3
"""Lossless optional CID3 bytecode sharing by signed coordinate permutations.

Works on already certified CID2 program data. Never consults selected source
world geometry or modifies CID2. Generic original raw-offset queries are
relabelled under a signed axis permutation; all exact resource table indices,
root order, scalar rules, and original world-culling data remain unchanged.
Coordinate-value nodes (absolute coordinates) use only identity transform.
Unknown values preserve three-valued interpreter semantics.
"""
import argparse,collections,hashlib,itertools,json,random
from pathlib import Path
from compile_context_dag_payload import evaluate,i32,decode_value
MAGIC=0x434944
TRANSFORMS=tuple(tuple(zip(p,s)) for p in itertools.permutations(range(3)) for s in itertools.product((1,-1),repeat=3))
IDENTITY=tuple((a,1) for a in range(3))
def need(x,m):
    if not x:raise ValueError(m)
def transform(v,t):return tuple(v[a]*s for a,s in t)
def inverse(t):return tuple(next((j,s) for j,(a,s) in enumerate(t) if a==i)for i in range(3))
def encode_transform(t):return sum((a+4*(s<0))<<(j*3)for j,(a,s)in enumerate(t))
def decode_transform(q):
    need(0<=q<512,'coordinate transform encoding')
    t=tuple(((q>>(3*j))&3,1 if (q>>(3*j+2)&1)==0 else -1)for j in range(3))
    need({a for a,s in t}=={0,1,2},'coordinate transform must be bijective')
    return t

def source(w):
    need(w[:2]==[MAGIC,2] and w[2]==len(w) and w[4] in range(1,7),'CID2 source expected')
    rows=tuple(tuple(w[w[8]+6*i:w[8]+6*i+6])for i in range(w[4]))
    need(len({r[0]for r in rows})==len(rows),'duplicate native face')
    return rows

def exprs(w,row,t):
    _,code,n,roots,rc,rule=row
    vals=[]
    iT=inverse(t)
    for pc,word in enumerate(w[code:code+n]):
        op=word&31;a=(word>>5)&255;b=(word>>13)&255
        if op==0:
            z=word>>5;ofs=tuple((z>>(6*j)&63)-32 for j in range(3));q=transform(ofs,iT)
            if not all(-32<=v<32 for v in q):return None
            x=(op,q)
        elif op==1:
            need(a<pc and b<w[6],'source lookup register');x=(op,b,vals[a])
        elif op in (5,6,17):
            if op==17 and t!=IDENTITY:return None
            x=(op,word>>5)
        elif op in (4,16):
            need(a<pc and b==0,'source unary register');x=(op,vals[a])
        elif op in (2,3,7,8,9,10,11,12,13,14,15):
            need(a<pc and b<pc,'source binary register');A,B=vals[a],vals[b]
            if op in (2,3):
                # Native boolean and/or truth/unknown operations are associative
                # and commutative over unknown and known zero/nonzero values.
                items=sorted((A[1:]if A[0]==op else (A,))+(B[1:]if B[0]==op else (B,)))
                x=(op,*items)
            elif op in (7,10,12,13,14,15):x=(op,*sorted((A,B)))
            else:x=(op,A,B)
        else:raise ValueError('unsupported source bytecode opcode '+str(op))
        vals.append(x)
    return tuple(vals[i]for i in w[roots:roots+rc])

def normalized_code(w,row,t):
    # Use the smallest representative's ORIGINAL register graph, only
    # relabel its raw query offsets. No reassociated graph expansion and no
    # extra per-face work from synthetic canonical AST register scheduling.
    _,code,n,roots,rc,_=row;words=w[code:code+n];inv=inverse(t)
    for i,word in enumerate(words):
        if word&31==0:
            q=word>>5;o=tuple((q>>(6*j)&63)-32 for j in range(3));o=transform(o,inv)
            need(all(-32<=x<32 for x in o),'representative source offset range')
            words[i]=sum((x+32)<<(6*j+5)for j,x in enumerate(o))
    return words,w[roots:roots+rc]

def compress(w):
    rows=source(w);prefix=min(r[1]for r in rows)
    # CID2 canonical encoder stores header/direction/resource tables then all
    # program bodies then visibility block. Refuse noncanonical offset layout.
    need(w[12]+w[13]==len(w) and w[8]+6*w[4]<=prefix,'source CID2 layout')
    ranges=sorted((r[1],r[3]+r[4])for r in rows)
    need(ranges[0][0]==prefix and ranges[-1][1]==w[12] and all(a[1]==b[0]for a,b in zip(ranges,ranges[1:])) and all(r[1]+r[2]==r[3]for r in rows),'noncanonical CID2 code ranges')
    v=w[:prefix];groups=collections.defaultdict(list);byface=[];instructions=0;faceCanon={}
    for row in rows:
        opts=[]
        for t in TRANSFORMS:
            E=exprs(w,row,t)
            if E is not None:opts.append((E,encode_transform(t),t))
        need(opts,'no safe canonical transform')
        E,c,t=min(opts)
        # Rule index excluded only from code sharing; each face retains its
        # exact original finite rule index and roots order, same DAG output.
        groups[E].append((row,c,t));faceCanon[row[0]]=(E,c)
    body={}
    for E,options in groups.items():
        row,c,t=min(options,key=lambda k:(k[0][2],k[0][0],k[1]))
        code,roots=normalized_code(w,row,t);off=len(v);v.extend(code);ro=len(v);v.extend(roots)
        body[E]=(off,len(code),ro,len(roots));instructions+=len(code)
    for row in rows:
        E,c=faceCanon[row[0]];a,b,c0,d=body[E]
        byface.append([row[0]|(c<<3),a,b,c0,d,row[5]])
    for i,r in enumerate(byface):v[w[8]+6*i:w[8]+6*i+6]=r
    v[12]=len(v);v.extend(w[w[12]:]);v[1]=3;v[2]=len(v)
    need(len(v)<=16384 and all(type(x)is int and 0<=x<1<<24 for x in v),'CID3 payload cap')
    return v,{'uniquePrograms':len(groups),'originalPrograms':len(rows),'originalInstructionCount':sum(r[2]for r in rows),'sharedInstructionCount':instructions,'faceRows':byface}

def evaluation_as_cid1(w,face):
    # Independent existing reference decoder runs the same shared instructions,
    # after restoring the encoded source query offsets to native world axes.
    # This leaves visibility untouched and decouples tests from GLSL transform.
    need(w[:2]==[MAGIC,3] and w[2]==len(w),'CID3 header')
    rows=[w[w[8]+6*i:w[8]+6*i+6]for i in range(w[4])]
    r=next(r for r in rows if r[0]&7==face);t=decode_transform(r[0]>>3)
    v=w[:w[12]];v[1]=1;v[2]=len(v);v[12]=v[13]=0
    v[4]=1;v[w[8]:w[8]+6]=[face,*r[1:]]
    for i in range(r[1],r[1]+r[2]):
        word=v[i]
        if word&31==0:
            q=word>>5;ofs=tuple((q>>(6*j)&63)-32 for j in range(3));o=transform(ofs,t)
            need(all(-32<=x<32 for x in o),'source offset roundtrip range')
            v[i]=sum((x+32)<<(6*j+5)for j,x in enumerate(o))
    return v

def visible(w,raw,face):
    if raw.get((0,0,0))!=w[3]:return None
    d=w[w[12]+2+face];off=tuple((d>>(2*j)&3)-1 for j in range(3));opp=(d>>6)&7
    keys=w[w[9]:w[9]+w[5]];x=raw.get(off)
    if x not in keys:return None
    p=w[w[12]+8+keys.index(x)]
    if not(p&1 and p&2):return None
    if p&4 and not p&8:return None
    return not(p&4 and (p>>4)&(1<<opp))

def main():
    a=argparse.ArgumentParser()
    for k in ('cid2','sourceRun','ssaReceipt','out'):a.add_argument(k,type=Path)
    p=a.parse_args();w=json.loads(p.cid2.read_text());v,stat=compress(w)
    r=json.loads(p.ssaReceipt.read_text());origin=tuple(r['sourcePosition'])
    # Full bytecode data from the original source witness remains immutable.
    base=w[:w[12]];base[1]=1;base[2]=len(base);base[12]=base[13]=0
    ref={f:evaluation_as_cid1(v,f)for f in range(6)}
    def compare(raw,sourceOracle=None):
        for f in range(6):
            expected=evaluate(base,raw,origin,f);actual=evaluate(ref[f],raw,origin,f)
            need(actual==expected,('known/boolean/index mismatch',f,actual,expected))
            ve=visible(w,raw,f);va=visible(v,raw,f);need(ve==va,'original native visibility changed')
            if sourceOracle is not None:
                native=-1 if va is False else actual[0] if va else None
                need(native==sourceOracle[f],'actual native source face changed')
    actual=0
    for stage in r['perStage']:
        x=json.loads((p.sourceRun/(stage['phase']+'-native-context.json')).read_text());s=next(s for s in x['samples']if tuple(s['sourcePosition'])==origin)
        raw={tuple(c['offset']):c['facts']['nativeStatePlusOne']for c in s['sourceOpticalContext']}
        compare(raw,[z['sourceOracle']for z in stage['faces']]);actual+=6
    rng=random.Random(0x35a71);keys=w[w[9]:w[9]+w[5]];offsets=[tuple(o)for o in r['sourceRawQueryOffsets']]
    # Raw direct neighbor offsets in visibility gate may exceed source producer
    # closure; include all actual queried points explicitly.
    for f in range(6):
        d=w[w[12]+2+f];q=tuple((d>>(2*j)&3)-1 for j in range(3))
        if q not in offsets:offsets.append(q)
    randomCount=0;unknown=0;notSupported=0
    for _ in range(1024):
        raw={q:rng.choice(keys)for q in offsets};raw[0,0,0]=w[3];compare(raw);randomCount+=6
        q=rng.choice([x for x in offsets if x!=(0,0,0)]);raw.pop(q);compare(raw);unknown+=6
        raw[q]=max(keys)+1;compare(raw);notSupported+=6
    p.out.mkdir(parents=True,exist_ok=True)
    (p.out/'context-dag-symmetry.u24').write_bytes(b''.join(x.to_bytes(3,'big')for x in v))
    (p.out/'context-dag-symmetry-symbols.json').write_text(json.dumps(v,separators=(',',':'))+'\n')
    rec={'schema':'cim.native-context-dag-u24-v3-symmetry','originalSymbols':len(w),'sharedSymbols':len(v),'wireBytes':len(v)*3,**stat,'actualOriginalFacesExact':actual,'completeRandomEquivalences':randomCount,'missingRawEquivalences':unknown,'unsupportedRawEquivalences':notSupported,'noSelectedSourceOutputs':True,'originalVisibilityDataExact':w[w[12]:]==v[v[12]:],'sourceCID2PayloadSha256':hashlib.sha256(b''.join(x.to_bytes(3,'big')for x in w)).hexdigest(),'payloadSha256':hashlib.sha256((p.out/'context-dag-symmetry.u24').read_bytes()).hexdigest()}
    (p.out/'receipt.json').write_text(json.dumps(rec,indent=2)+'\n');print(rec)
if __name__=='__main__':main()
