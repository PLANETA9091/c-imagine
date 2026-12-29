#!/usr/bin/env python3
"""Encode the observed SOURCE native light section nibble arrays for a
private target packet test. No light propagation or inferred brightness.
Missing source samples stay explicitly absent (target does not overwrite).
"""
import argparse,json,struct,hashlib,pathlib
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=pathlib.Path);p.add_argument('column_hash');p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 def blob(folder,h):
  b=(a.source/folder/(h+'.bin')).read_bytes();assert hashlib.sha256(b).hexdigest()==h;return b
 r=json.loads(blob('source-light-columns',a.column_hash));lo=r['minLightSection'];hi=r['maxLightSectionExclusive'];assert 0<hi-lo<=64 and r['dimension']=='minecraft:overworld'
 cols=[c for c in r['columns']if 'gap' not in c];assert 0<len(cols)<=9
 out=bytearray(struct.pack('>IIiii',0x43494d4c,1,lo,hi,len(cols)));counts={'absent':0,'zero':0,'bytes':0}
 for col in cols:
  out+=struct.pack('>ii',col['chunkX'],col['chunkZ'])
  for lname in ('sky','block'):
   sections=col[lname];assert [s['sectionY']for s in sections]==list(range(lo,hi))
   for section in sections:
    state=section['state'];counts[state]+=1
    out.append({'absent':0,'zero':1,'bytes':2}[state])
    if state=='bytes':
     data=blob('source-light-sections',section['sha256']);assert len(data)==2048;out+=data
 a.out.write_bytes(out);report={'sourceColumnHash':a.column_hash,'targetPayloadSha256':hashlib.sha256(out).hexdigest(),'columns':len(cols),'minSection':lo,'maxSectionExclusive':hi,'sectionCounts':counts,'actualTargetMeasured':False}
 a.out.with_suffix('.json').write_text(json.dumps(report,indent=2));print(report)
if __name__=='__main__':main()
