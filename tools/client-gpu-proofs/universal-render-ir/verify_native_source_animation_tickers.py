#!/usr/bin/env python3
"""Independent actual original native ticker/atlas GPU byte verification.
Same-frame source ticker state and source local world clock were independently
read in the original client. No target world renderer claim. Exact original
JVM interpolation method separately exhaustively verified.
"""
import argparse,pathlib,json,hashlib,collections
import numpy as np
from compile_native_particle_material_binding import decode
sha=lambda x:hashlib.sha256(x).hexdigest()
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('capture',type=pathlib.Path);p.add_argument('atlas',type=pathlib.Path);p.add_argument('materials',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 c=json.loads((a.capture/'complete.json').read_text());assert c['actualSourceNativeReadback'] and not c['sourceWorldModified'];snap=[json.loads(f.read_text())for f in sorted(a.capture.glob('frame-*.json'))];assert len(snap)==c['snapshots']==8
 atlas={r['id']:r for l in a.atlas.open()if(r:=json.loads(l)).get('type')=='sprite' and r['atlas']=='minecraft:textures/atlas/blocks.png'};bank=(a.materials/'material-symbol-bank.bin').read_bytes();receipt=json.loads((a.materials/'receipt.json').read_text());assert sha(bank)==receipt['bankSha256'];materials={r['sourceSheetSha']:r for r in receipt['sheets']};decoded={};prior={};clockRows=clockExact=matched=total=pixels=exactPixels=0;bad=[];unsupported=[];seen=set();nonMatchingClock=[];sourceHashes=set()
 for s in snap:
  assert not s['sourceWorldModified'] and len(s['actualSourceRows'])==s['nativeTickerCount'];time=s['sourceWorldGameTime'];used=set()
  for r in s['actualSourceRows']:
   if 'refusal'in r:unsupported.append(r);continue
   name=r['sourceSprite'];assert name in atlas and name not in used;used.add(name);seen.add(name);orig=atlas[name];m=materials[r['sourceOriginalSheetSha256']];assert orig['sheetSha256']==r['sourceOriginalSheetSha256'];fw,fh=r['sourceFrameSize'];assert (fw,fh)==(orig['frameWidth'],orig['frameHeight']);w,h=orig['sheetWidth'],orig['sheetHeight'];key=m['sourceSheetSha'];sourceHashes.add(key)
   if key not in decoded:
    data=bank[m['offset']:m['offset']+m['compressedSymbols']];assert sha(data)==m['payloadSha256'];rgba=decode(data);assert sha(rgba.tobytes())==m['sourceDecodedRGBAHash'];decoded[key]=rgba
   rgba=decoded[key];cols=w//fw;seq=r['sourceNativeSequence'];native=orig.get('animation');assert native is not None;expectedSeq=native['explicitFrames']or [{'index':i,'time':native['defaultFrameTime']}for i in range(cols*h//fh)];assert seq==expectedSeq and r['sourceInterpolate']==native['interpolate'] and r['sourceFrameRowSize']==cols
   pos=r['sourceFramePosition'];sub=r['sourceSubFrame'];frame=seq[pos]['index'];nextframe=seq[(pos+1)%len(seq)]['index'];dur=seq[pos]['time'];assert 0<=sub<dur
   def src(i):return rgba[(i//cols)*fh:(i//cols+1)*fh,(i%cols)*fw:(i%cols+1)*fw]
   current=src(frame)
   if r['sourceInterpolate']and sub>0 and frame!=nextframe:
    q=1.-float(sub)/float(dur);mix=current.copy();mix[:,:,:3]=(q*current[:,:,:3].astype('f8')+(1.-q)*src(nextframe)[:,:,:3].astype('f8')).astype('u1');expect=mix
   else:expect=current
   actual=(a.capture/'pixels'/(r['actualSourceGpuAtlasFrameSha256']+'.rgba')).read_bytes();assert sha(actual)==r['actualSourceGpuAtlasFrameSha256'] and len(actual)==fw*fh*4==r['actualSourceGpuAtlasFrameBytes'];actual=np.frombuffer(actual,dtype='u1').reshape(fh,fw,4);total+=1;pixels+=fw*fh;ok=np.all(actual==expect,axis=2);exactPixels+=int(ok.sum());matched+=int(ok.all());
   if not ok.all():bad.append({'sourceSprite':name,'sourceWorldTick':time,'sourceFramePosition':pos,'sourceSubFrame':sub,'pixelMismatches':int((~ok).sum()),'maxChannelError':int(np.max(np.abs(actual.astype('i2')-expect.astype('i2'))))})
   phase=sum(q['time']for q in seq[:pos])+sub;cycle=sum(q['time']for q in seq);prev=prior.get(name)
   if prev is not None:
    clockRows+=1;delta=time-prev[0];same=(phase-prev[1])%cycle==delta%cycle;clockExact+=int(same)
    if not same:nonMatchingClock.append({'sourceSprite':name,'sourceTick':time,'deltaWorldTicks':delta,'deltaNativePhase':(phase-prev[1])%cycle,'cycle':cycle})
   prior[name]=(time,phase)
 proof={'scope':'Actual original native original atlas GPU frame captures vs independent exact source original sheet/native ticker interpolation; source world local ticker vs native source client gameTime transition observed, no target rendering or continuous source/target phase claim.','actualOriginalSourceSnapshots':len(snap),'nativeTickerCount':c['nativeTickerCount'],'actualSourceUniqueStandardAnimatedSprites':len(seen),'actualOriginalSheets':len(sourceHashes),'actualFrameReadbacks':total,'exactFrameReadbacks':matched,'actualSourceGpuAtlasPixels':pixels,'actualSourceGpuAtlasPixelsExact':exactPixels,'sourceClockTransitionControls':clockRows,'sourceClockTransitionsExact':clockExact,'sourceVisualRefusals':unsupported,'sourceMismatchingFrames':bad,'sourceClockMismatches':nonMatchingClock,'sourceMaterialBankSHA256':receipt['bankSha256']};(a.out/'proof.json').write_text(json.dumps(proof,indent=2));print({k:v for k,v in proof.items()if k not in ('sourceVisualRefusals','sourceMismatchingFrames','sourceClockMismatches')});print('first mismatches',bad[:4],nonMatchingClock[:4])
if __name__=='__main__':main()
