import numpy as np,json
from pathlib import Path
import argparse
a=argparse.ArgumentParser();a.add_argument("--output",type=Path,required=True);args=a.parse_args();p=args.output.resolve()
results={}
for name in ['before','after']:
 g=np.fromfile(p/f'gpu-{name}.f32',dtype='f4').reshape(-1,4);e=np.fromfile(p/f'expected-{name}.f64',dtype='f8').reshape(-1,4)
 hit=e[:,1]>=0; badmask=(g[:,1]>=0)!=hit; badquad=g[:,1]!=e[:,1]
 t=np.abs(g[hit,0]-e[hit,0]);uv=np.abs(g[hit,2:]-e[hit,2:]);r=dict(rays=len(g),hits=int(sum(hit)),hitMaskMismatches=int(sum(badmask)),quadMismatches=int(sum(badquad)),maxDistanceError=float(t.max()),maxUvError=float(uv.max()))
 print(name,r);results[name]=r
 assert not badquad.any(),np.where(badquad)[0]
 assert t.max()<2e-5 and uv.max()<1e-4
results['changedRayIdentity']=int(sum(np.fromfile(p/'gpu-before.f32',dtype='f4').reshape(-1,4)[:,1]!=np.fromfile(p/'gpu-after.f32',dtype='f4').reshape(-1,4)[:,1]))
(p/'gpu-comparison.json').write_text(json.dumps(results,indent=2)+'\n')
