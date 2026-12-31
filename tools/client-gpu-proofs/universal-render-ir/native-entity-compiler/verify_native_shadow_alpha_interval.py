#!/usr/bin/env python3
"""CPU check tentative source shadow alpha interval.
Uses actual prior source renderer raw camera/actor samples for two residual
controls, plus independent synthetic stress. Not original source draw capture.
"""
import argparse,json,pathlib,math,struct,numpy as np
F=np.float32
def original(current,interp_y,cell_y,strength0,brightness,ambient):
 d2=sum(float(x)*float(x) for x in current)
 strength=F((1-d2/256)*float(F(strength0)));raw=F(strength-F(F(interp_y-cell_y)*F(.5)))
 f=F(brightness)/F(15);b=F(f/F(F(4)-F(F(3)*f)));b=F(b+F(F(ambient)*F(F(1)-b)))
 return float(F(F(F(raw*F(.5))*b)*F(255)))
def candidate(current,interp_y,cell_y,strength0,brightness,ambient):
 # source GPU input actual camera-relative split is narrowed to f32 here
 c=F(current);d2=F(F(c[0]*c[0])+F(F(c[1]*c[1])+F(c[2]*c[2])))
 strength=F(F(F(1)-F(d2/F(256)))*F(strength0))
 raw=F(strength-F(F(F(interp_y)-F(cell_y))*F(.5)))
 f=F(brightness)/F(15);b=F(f/F(F(4)-F(F(3)*f)));b=F(b+F(F(ambient)*F(F(1)-b)))
 return float(F(F(F(raw*F(.5))*b)*F(255)))
def admitted(s):return .01<s<254.99 and abs(s-round(s))>.01
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=pathlib.Path);p.add_argument('radius',type=pathlib.Path);p.add_argument('prior_residual',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 rows=json.loads((a.source/'actual-source-entity-frames.json').read_text());fps=json.loads((a.source/'actual-source-presented-frame-receipts.json').read_text());prior=json.loads(a.prior_residual.read_text());radius=json.loads(a.radius.read_text())["rows"]
 actual=[]
 for prev in prior['rows']:
  r=next(r for r in rows if r['sourceFrame']==prev['frame'] and r['sourceTypeId']==prev['sourceTypeId'])
  rr=next(x for x in radius if x["sourceFrame"]==prev["frame"] and x["sourceUUID"]==r["sourceUUID"]);assert struct.unpack("<f",struct.pack("<I",rr["sourceEffectiveRadiusPredictionF32"]))[0]==prev["sourceActualRendererRadiusFromOriginalCtor"]
  fp=next(x for x in fps if x['sourceFrame']==prev['frame']);camera=fp['actualSourceCameraXYZ'];d=np.array(r['sourceCurrentPosition'])-np.array(camera)
  # Original existing fixture world source stone plane at y100. Receiver
  # actual shadow batch readback is not available in v4, prior residual oracle
  # established source alpha113. This is diagnostic only.
  c_y=math.floor(camera[1]);iy=r['sourceInterpolatedPosition'][1]-c_y;cy=100-c_y
  q=original(d,iy,cy,1,15,0);s=candidate(d,iy,cy,1,15,0)
  actual.append({'sourceFrame':prev['frame'],'sourceTypeId':prev['sourceTypeId'],'actualPriorResidualAlpha':prev['nativeOriginalShadowVertexAlpha'],'originalSourceArithmeticAlphaFloor':math.floor(q),'candidateAlphaFloor':math.floor(s),'candidateAdmitted':admitted(s),'rawF32ErrorBytes':abs(q-s)})
 rng=np.random.default_rng(42);n=100000
 d=rng.uniform(-16,16,(n,3));iy=rng.uniform(-32,32,n);cy=np.floor(iy)-rng.integers(0,3,n);s0=rng.random(n);b=rng.integers(4,16,n);ambient=rng.random(n)
 # 100k source ordinary raw camera-relative synthetic controls.
 accepted=0;bad=0;maxerr=0.
 for j in range(n):
  q=original(d[j],iy[j],cy[j],s0[j],b[j],ambient[j]);s=candidate(d[j],iy[j],cy[j],s0[j],b[j],ambient[j]);maxerr=max(maxerr,abs(q-s))
  if admitted(s):accepted+=1;bad+=math.floor(q)!=math.floor(s)
 report={'scope':'Prior actual original source body residual raw camera/actor controls using known source fixture ground plane and 100000 synthetic ordinary bounded numeric cases. Actual original source shadow draw receiver/batch, native device shader and post-depth composition remain unqualified.','actualPriorSourceResidualControls':actual,'syntheticControls':n,'candidateAlphaAdmitted':accepted,'admittedWrongAlpha':bad,'maximumAlphaByteInputError':maxerr}
 a.out.write_text(json.dumps(report,indent=2)+'\n');print(json.dumps(report));assert bad==0
if __name__=='__main__':main()
