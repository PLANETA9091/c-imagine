#!/usr/bin/env python3
"""Generate bounded exact dry Copycat shape program from original native
1.21.1 registry census raw Double bits, never idealized shape dimensions."""
import argparse,hashlib,json,pathlib,struct,math
p=argparse.ArgumentParser(description=__doc__);p.add_argument('census',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);p.add_argument('receipt',type=pathlib.Path);a=p.parse_args();sha=lambda b:hashlib.sha256(b).hexdigest();bank_path=a.census/'shape-bank.jsonl';states_path=a.census/'state-shapes.jsonl';bank_sha=sha(bank_path.read_bytes());assert bank_sha=='025508d24233a335d4fc04f53c6194c7e2c02953e410eabab5136d44dfdea65e','unrecognized native shape dictionary';bank={}
for r in map(json.loads,bank_path.open()):
 boxes=r['boxesRawDoubleBits'];h=r['sha256'];assert sha(json.dumps(boxes,separators=(',',':')).encode())==h and h not in bank,'corrupt/duplicate original shape dictionary';bank[h]=boxes
assert len(bank)==2190
states_sha=hashlib.sha256();rows=[];registry=None;seen=0
with states_path.open('rb') as f:
 for line in f:
  states_sha.update(line);j=json.loads(line)
  if j.get('type')!='state':
   if 'registrySha256'in j:registry=j['registrySha256']
   continue
  seen+=1;native=j['nativeId'];name=j['canonical'];wire=native+1
  if wire<48307 or wire>48333 or wire%2==0:continue
  assert name.startswith(('create:copycat_panel[','create:copycat_step['))and 'waterlogged=false'in name and j['blockEntity']and not j['hasFluid'] and not j['hasOffsetFunction'],'wrong dry Copycat registry row'
  h=j['collision'];b=bank[h];assert len(b)==1 and len(b[0])==6,'unexpected dry Copycat shape cardinality';bits=b[0]
  floats=[struct.unpack('>d',struct.pack('>q',x))[0]for x in bits];assert all(math.isfinite(x)for x in floats)and all(floats[i]<floats[i+3]for i in range(3)),'invalid actual source AABB'
  rows.append({'wire':wire,'nativeId':native,'canonical':name,'shapeSha256':h,'boxesRawDoubleBits':b,'rawHexDouble':[x.hex()for x in floats]})
assert seen==77600 and len(rows)==14 and [r['wire']for r in rows]==list(range(48307,48334,2));assert states_sha.hexdigest()=='f1962f6eea054330e9d6a4e970b63d53c418ced0a76d6736b427b054ac57bb6c','unrecognized native state census';assert registry
java='''package dev.cim.f2v;
import java.util.*;
/** Generated only from exact original 1.21.1 shape census raw Double bits.
 * This certifies the existing CarrierCollision serialized marker, NOT a new
 * physical shape or change to Shulker collision. No ideal dimensions used.
 * Original dictionary SHA: '''+bank_sha+'''\n * Original state census SHA: '''+states_sha.hexdigest()+'''\n * Registry SHA: '''+registry+'''.
 */
final class RawCopycatCollisionCensus {
 private record Shape(String canonical,String sha,long[] bits){}
 private static final Map<Integer,Shape> SHAPES=Map.ofEntries(\n'''
entries=[]
for r in rows:
 bits=','.join(str(q)+'L'for q in r['boxesRawDoubleBits'][0]);entries.append(f'  Map.entry({r["wire"]},new Shape("{r["canonical"]}","{r["shapeSha256"]}",new long[]{{{bits}}}))')
java+=',\n'.join(entries)+''');
 static boolean matches(int wire,String canonical,String sha){Shape s=SHAPES.get(wire);return s!=null&&s.canonical.equals(canonical)&&s.sha.equals(sha);}
 static String marker(int wire){Shape s=SHAPES.get(wire);if(s==null)return null;var out=new StringJoiner(",");for(long bit:s.bits){double v=Double.longBitsToDouble(bit);String t=String.format(Locale.ROOT,"%.3f",v);if(t.indexOf('.')>=0){t=t.replaceAll("0+$","");if(t.endsWith("."))t=t.substring(0,t.length()-1);}if(t.equals("-0"))t="0";out.add(t);}return out.toString();}
}
'''
a.out.write_text(java);r={'scope':'exact original authorized native base shape census; all 14 dry Copycat orientations one AABB each. This certifies existing formatted PDC marker only; actual source and holder/proxy verification still required.','stateCensusSha256':states_sha.hexdigest(),'shapeBankSha256':bank_sha,'registrySha256':registry,'verifiedBankShapeHashes':len(bank),'stateRows':seen,'rows':rows,'generatedSourceSha256':sha(java.encode())};a.receipt.write_text(json.dumps(r,indent=2)+'\n');print('14 exact dry Copycat native shapes, 2190 verified shape fingerprints, 77600 source census rows; source SHA',r['generatedSourceSha256'])
