#!/usr/bin/env python3
"""Independent readback verification of bounded actual native-item GPU probe."""
import argparse,json,pathlib,re,hashlib
import numpy as np
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('fixture',type=pathlib.Path);a=p.parse_args();d=a.fixture;log=(d/'actual-gpu.log').read_text();assert 'Renderer: NVIDIA' in log,'actual hardware receipt required'
 out=np.fromfile(d/'gpu.u32',dtype='<u4').reshape(-1,4);lut=np.fromfile(d/'original-full-lut.bin',dtype='<u4');expect=np.fromfile(d/'expected.f32',dtype='<f4').reshape(-1,4);mode=np.array(json.loads((d/'modes.json').read_text()));assert len(out)==65536+len(expect) and np.array_equal(out[:65536,0],lut) and np.all(out[:65536,1:]==0)
 x=out[65536:].view('<f4');assert np.all(np.isfinite(x));rows={}
 for m in (0,1):
  mask=mode==m;got=x[mask];exp=expect[mask];dif=np.abs(got-exp);rows[str(m)]={'actualRows':int(mask.sum()),'exactRows':int(np.sum(np.all(got.view('u4')==exp.view('u4'),axis=1))),'exactComponents':int(np.sum(got.view('u4')==exp.view('u4'))),'maxAbsoluteError':float(np.max(dif)),'meanAbsoluteError':float(np.mean(dif))};assert np.max(dif)<1e-6
 assert rows['0']['exactRows']==rows['0']['actualRows']
 # Independent f32 division exact across all native item ages, including raw
 # random partial-tick values. Source GPU integer mantissa operation audited.
 rng=np.random.default_rng(42);ticks=(np.arange(6001,dtype=np.float32)[:,None]+rng.random((6001,32),dtype=np.float32)).ravel();ticks=np.concatenate((ticks,np.array([0,1,1.25,2,2.5,4,8,16,6000,6001],dtype=np.float32)));b=ticks.view('<u4');e=(b>>23)&255;m=(b&0x7fffff)|0x800000;upper=m>=10485760;scaled=m*np.where(upper,8,16).astype(np.uint32);q=scaled//10;r=scaled%10;q+=((r>5)|((r==5)&((q&1)!=0))).astype(np.uint32);ex=e-np.where(upper,3,4).astype(np.uint32);carry=q==0x1000000;q=np.where(carry,q>>1,q);ex+=carry.astype(np.uint32);v=((ex<<23)|(q&0x7fffff)).astype(np.uint32);v[b==0]=0;assert np.array_equal(v,(ticks/np.float32(10)).view('u4'));assert np.array_equal((v.view('f4')*np.float32(.5)).view('u4'),(ticks/np.float32(20)).view('u4'))
 result={'scope':'Actual RTX original source native periodic LUT and raw original item-clock diagnostic; actual stock game resource binding, original native item shader material/light and world framebuffer still separate. Rotation uses portable native GPU sin/cos, not exact JOML bits. GPU timer is bounded diagnostic, NOT game FPS.','gpuRenderer':re.search(r'Renderer: (.+)',log)[1],'actualFullSourceNativeLutBitsExact':65536,'actualOriginalRawClockRows':rows['0'],'actualOriginalSourceRenderedLocalVertexRows':rows['1'],'sourceFloatDivisionControlsExact':len(ticks)*2,'nativeGpuCompileLinkMilliseconds':float(re.search(r'compile\+link_ms=([0-9.]+)',log)[1]),'gpuDrawNanoseconds':[int(x)for x in re.findall(r'gpu_draw_ns=(\d+)',log)],'actualReadbackSha256':hashlib.sha256((d/'gpu.u32').read_bytes()).hexdigest()}
 (d/'proof.json').write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))
if __name__=='__main__':main()
