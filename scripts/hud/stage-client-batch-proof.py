#!/usr/bin/env python3
"""One native display, shared original mesh/data texture, independently tinted
parts. The private pair fixture proves the group metadata channel without
streaming per-vertex data or requiring one entity for every part. Actual
arbitrary assembly packing and source-defined pivot transforms remain gates.
"""
import argparse,copy,hashlib,json,pathlib,zipfile

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('base',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();z=zipfile.ZipFile(a.base);m=json.loads(z.read('assets/c-imagine/models/cim_client_exact/geometry.json'));model=copy.deepcopy(m);model['elements']=[]
 for j,offset in enumerate((-16,16)):
  for original in m['elements']:
   e=copy.deepcopy(original);e['from'][0]+=offset;e['to'][0]+=offset;e['faces']['south']['tintindex']=j;assert -16<=e['from'][0]<=32 and -16<=e['to'][0]<=32;model['elements'].append(e)
 r=json.loads(a.base.with_suffix('.json').read_text());speed=r['tintColor'];idle=(173<<16)|(128<<8)|(speed&255);node={'model':{'type':'minecraft:model','model':'c-imagine:cim_client_exact/batch','tints':[{'type':'minecraft:custom_model_data','index':i,'default':c} for i,c in enumerate([speed,idle])]}}
 n={'assets/c-imagine/models/cim_client_exact/batch.json':json.dumps(model,separators=(',',':')).encode(),'assets/c-imagine/items/cim_client_exact/batch.json':json.dumps(node,separators=(',',':')).encode()}
 with zipfile.ZipFile(a.out,'w',zipfile.ZIP_DEFLATED)as w:
  for k in z.namelist():w.writestr(k,z.read(k))
  for k,v in n.items():w.writestr(k,v)
 r.update({'batchOriginalMeshCount':2,'batchFaces':len(model['elements']),'nativeDisplayCount':1,'batchTintColors':[speed,idle],'targetPackSha1':hashlib.sha1(a.out.read_bytes()).hexdigest()});a.out.with_suffix('.json').write_text(json.dumps(r,indent=2));print(r['batchFaces'],r['targetPackSha1'])
if __name__=='__main__':main()
