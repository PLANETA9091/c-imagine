#!/usr/bin/env python3
"""Compare direct raw map GPU output against independently certified hierarchy output."""
import argparse,pathlib,json,numpy as np
p=argparse.ArgumentParser(description=__doc__);p.add_argument('direct',type=pathlib.Path);p.add_argument('hierarchical',type=pathlib.Path);a=p.parse_args()
g=np.fromfile(a.direct/'gpu-ray.rgba',np.uint8).reshape(-1,4);h=np.fromfile(a.hierarchical/'gpu-ray.rgba',np.uint8).reshape(-1,4);z=np.fromfile(a.direct/'gpu-depth.f32',np.float32);q=np.fromfile(a.hierarchical/'gpu-depth.f32',np.float32)
assert g.shape==h.shape==(65536,4) and z.shape==q.shape==(65536,);d=np.any(g[:,:3]!=h[:,:3],axis=1);err=float(np.max(np.abs(z-q)));report={'exactHitKeyType':int((~d).sum()),'rays':len(d),'depthMaxError':err,'rawCellReads':int(g[:,3].sum()),'hierarchyNodeReads':int(h[:,3].sum()),'unknownAndAirNoOcclusion':bool(np.all(z[g[:,2]!=1]==1.)),'visualParityClaim':False};print(json.dumps(report,indent=2));assert not d.any() and err<2e-6 and report['unknownAndAirNoOcclusion'];(a.direct/'direct-map-receipt.json').write_text(json.dumps(report,indent=2))
