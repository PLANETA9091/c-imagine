#!/usr/bin/env python3
"""Validate generic immutable periodic native resource + raw item clock.
No generated source data is committed. Actual source original shader/world
render and portable trig rotation are separate certification steps.
"""
import argparse,json,pathlib,struct,hashlib,math
import numpy as np
F=np.float32
bits=lambda x:struct.unpack('<I',struct.pack('<f',F(x)))[0]
floatword=lambda x:F(struct.unpack('<f',struct.pack('<I',x))[0])
sha=lambda x:hashlib.sha256(x).hexdigest()
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=pathlib.Path);p.add_argument('ir',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 raw=(a.ir/'native-mth-sine-table.f32le').read_bytes();v=np.frombuffer(raw,dtype='<u4');assert len(v)==65536
 srcrows=json.loads((a.source/'actual-source-item-frames.json').read_text());rr=json.loads((a.ir/'item-raw-entities.json').read_text());programs=json.loads((a.ir/'item-programs.json').read_text());assert len(srcrows)==len(rr)>0
 quarter=v[:16385];seam=int(v[32768]);x=np.arange(65536,dtype=np.int64);q=x>>14;k=x&16383;sample=np.where(q%2==0,k,16384-k);decoded=quarter[sample]^np.where(q>=2,np.uint32(0x80000000),np.uint32(0));decoded[32768]=seam;assert np.array_equal(decoded,v)
 def rsin(i):return floatword(int(decoded[i&65535]))
 # Static math resource rectangular padded native integer texture, one seam word.
 payload=np.zeros((65,256),dtype='<u4');payload.flat[:len(quarter)]=quarter;data=payload.tobytes();(a.out/'quarter-lut-r32ui.bin').write_bytes(data)
 clocks=[];worst=0.;control=0
 for r,s in zip(rr,srcrows):
  assert r['sourceEntityUUID']==s['nativeEntityUuid'] and r['sourceClientAge']==s['actualClientAge']
  scale=floatword(programs[r['sourceProgram']]['sourceGroundScaleF32Bits'][1]);part=floatword(r['sourcePartialTickBits']);phase=floatword(r['sourceClientBobOffsBits']);ticks=F(F(r['sourceClientAge'])+part);cycle=F(ticks/F(10)+phase);ix=int(F(cycle*F(10430.378)))&65535
  bob=F(F(rsin(ix)*F(.1))+F(.1)) if r['sourceShouldBob'] else F(0);spin=F(ticks/F(20)+phase);y=F(bob+F(F(.25)*scale));assert ix==s['actualNativeBobLutIndex'] and bits(bob)==s['actualNativeBobYBits'] and bits(spin)==s['actualNativeSpinBits'] and bits(y)==s['actualNativeFinalYBits']
  # Native location interpolation anchors independently captured current/previous.
  a0=np.array(r['sourcePreviousPosition']);a1=np.array(r['sourceCurrentPosition']);native=np.array(s['actualNativeInterpolatedPos']);got=a0+(a1-a0)*float(part);worst=max(worst,float(np.max(np.abs(got-native))));assert np.allclose(got,native,rtol=0,atol=1e-12)
  # Independent deterministic raw clock advancement, no per-frame pose payload.
  for dt in (0,1,2,20,100):
   t=F(F(r['sourceClientAge']+dt)+part);idx=int(F(F(t/F(10)+phase)*F(10430.378)))&65535;assert bits(rsin(idx))==int(v[idx]);control+=1
  clocks.append({'uuid':r['sourceEntityUUID'],'localAge':r['sourceClientAge'],'partialBits':r['sourcePartialTickBits'],'lutIndex':ix})
 receipt={'scope':'Static exact source original native math resource and actual source raw item animation clock. CPU exact original bob, spin, height and interpolated positions. Native GPU source resource binding, GPU quaternion and source target actual framebuffer still unverified.','fullSourceLutBitsExact':65536,'quarterUniqueValues':16385,'seamIndex':32768,'seamSourceWord':seam,'sourceLutSha256':sha(raw),'quarterTextureDimensions':[256,65],'quarterTextureSha256':sha(data),'quarterTextureBytes':len(data),'sourceRowsAllClockResultsExact':len(rr),'rawClockAdvanceControls':control,'sourceInterpolatedPositionMaxError':worst,'nativeFinalPoseNotTransported':True}
 (a.out/'proof.json').write_text(json.dumps(receipt,indent=2));print(json.dumps(receipt,indent=2))
if __name__=='__main__':main()
