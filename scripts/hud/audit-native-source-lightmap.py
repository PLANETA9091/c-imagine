#!/usr/bin/env python3
"""Compare independently evaluated ordinary 1.21.1 overworld light transfer
against the actual raw source-client 16×16 RGBA texture. Special effects and
modded dimension adjustments are not assumed covered.
"""
import argparse,json,hashlib,pathlib,math
def predict(sky,flicker,gamma,darken=0,ambient=0):
 def brightness(level):
  t=level/15;return ambient+(1-ambient)*t/(4-3*t)
 def clamp(x):return max(0,min(1,x))
 def l(x,y,t):return x+(y-x)*t
 raw=bytearray()
 sky_rgb=(0.35+0.65*sky,0.35+0.65*sky,1.0);sf=0.05+0.95*sky
 for s in range(16):
  for b in range(16):
   v=brightness(b)*(1.5+flicker)
   block=(v,v*(0.64+0.36*v),v*(0.4+0.6*v*v))
   c=[l(block[i]+brightness(s)*sf*sky_rgb[i],0.75,0.04)for i in range(3)]
   c=[clamp(l(x,x*k,darken)) for x,k in zip(c,(.7,.6,.6))]
   raw.extend(int(clamp(l(l(x,1-(1-x)**4,gamma),0.75,0.04))*255)for x in c);raw.append(255)
 return bytes(raw)
def audit(path):
 grouped={};errors=[]
 for line in (path/'direct.jsonl').open():
  r=json.loads(line);q=r.get('sourceLighting',{});h=q.get('sourceLightmapSha256')
  if not h:continue
  if q.get('dimension')!='minecraft:overworld':continue
  raw=(path/'source-lightmaps'/(h+'.bin')).read_bytes();assert len(raw)==1024 and hashlib.sha256(raw).hexdigest()==h
  calc=predict(q['skyDarken'],q['blockLightRedFlicker'],q['gamma'],q['darkenWorld']);ds=[abs(a-b) for i,(a,b)in enumerate(zip(raw,calc))if i%4!=3]
  key=(h,q['dayTime']%24000)
  grouped[key]={'sourceLightmapSha256':h,'dayTimeMod':q['dayTime']%24000,'skyDarken':q['skyDarken'],'flicker':q['blockLightRedFlicker'],'meanAbsoluteRGB':sum(ds)/len(ds),'maxRGB':max(ds),'exactRGBChannels':sum(x==0 for x in ds),'nativeContextBlockLight':r.get('sourceContext',{}).get('blockLight')}
 return list(grouped.values())
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 rows=audit(a.source);assert rows
 report={'measurements':rows,'maxRGB':max(r['maxRGB']for r in rows),'averageMeanRGB':sum(r['meanAbsoluteRGB']for r in rows)/len(rows),'count':len(rows),'scope':'actual source lightmap bytes, ordinary Overworld only; exact target compatibility and world model lighting separate'}
 a.out.write_text(json.dumps(report,indent=2));print({k:v for k,v in report.items()if k!='measurements'})
if __name__=='__main__':main()
