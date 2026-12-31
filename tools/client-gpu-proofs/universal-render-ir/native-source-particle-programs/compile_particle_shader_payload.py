#!/usr/bin/env python3
"""Lower admitted locally generated typed particle IR to bounded generic GLSL VM words.
Actual source program and field resource descriptors stay private. Float local-space
shader candidate does not claim IEEE-double world-state parity or native RNG binding.
"""
import argparse,pathlib,json,struct,hashlib
sha=lambda x:hashlib.sha256(x).hexdigest()
# JVM opcode subset normalized by compiler. Source-only enum identifiers.
LOAD={25,23,24,21};STORE={58,56,57,54};CONST={11:0.,12:1.,13:2.,14:0.,15:1.,3:0.,4:1.};SIMPLE={141:7,134:7,144:7,98:8,102:9,106:10,110:11,114:12,150:13,149:14,177:27};JUMP={153:15,154:16,156:17,155:18,167:19};CALLS={'rawClockI32':20,'axisVertical':21,'vecScale':22,'vecAdd':23,'axisRotateNativeLut':24}
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source_ir',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 raw=a.source_ir.read_bytes();x=json.loads(raw);fields=sorted(x['rawFields']);idx={v:i for i,v in enumerate(fields)};out=[]
 for i in x['instructions']:
  op=i['opcode'];v=i.get('operand');k=0
  if op in LOAD:kind=1;k=int(v)
  elif op in STORE:kind=2;k=int(v)
  elif op==18 or op in CONST:kind=3;k=struct.unpack('<I',struct.pack('<f',float(v if op==18 else CONST[op])))[0]
  elif op in (180,181):
   assert len(v)==3;owner,name,desc=v
   if owner=='net/minecraft/world/phys/Vec3':assert op==180 and name in ('x','y','z');kind=25;k=('x','y','z').index(name)
   else:kind=4 if op==180 else 5;k=idx[name+':'+desc]
  elif op in SIMPLE:kind=SIMPLE[op]
  elif op in JUMP:kind=JUMP[op];k=int(v);assert 0<=k<len(x['instructions'])
  elif op in (182,184):kind=CALLS[v]
  else:raise ValueError(('unadmitted typed source opcode',op))
  assert 0<kind<=27 and 0<=k<2**32;out.extend((kind,k))
 assert len(out)//2<=256 and len(fields)<=48
 payload=struct.pack('<'+'I'*len(out),*out);(a.out/'particle-program.u32le').write_bytes(payload)
 meta={'scope':'Generic float local-space shader VM candidate. Source typed JVM program independently exact native XYZ; shader f32, exact Mth LUT and actual native renderer binding unverified. No final source positions or particle-frame results transported.','sourceIrSHA256':sha(raw),'sourceClassSHA256':x['sourceClassSha256'],'programInstructions':len(out)//2,'sourceFieldSlots':[{'slot':i,'field':f}for i,f in enumerate(fields)],'rawPayloadSHA256':sha(payload),'rawPayloadBytes':len(payload),'rawPayloadWords':len(out)};(a.out/'receipt.json').write_text(json.dumps(meta,indent=2));print(meta)
if __name__=='__main__':main()
