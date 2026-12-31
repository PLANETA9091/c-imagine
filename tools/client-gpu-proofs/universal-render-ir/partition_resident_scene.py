#!/usr/bin/env python3
"""Capacity-bounded spatial partition of authentic resident scene programs.
Split actual source instance positions on the largest spatial axis only when
native map capacity would overflow. Every original instance and all source
phase variants retained, raw optical halo overlaps validated independently.
No hidden model dropping; a single instance exceeding one map explicitly
requires a paged immutable program cache.
"""
import argparse,json,pathlib,subprocess,tempfile,sys,hashlib
def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('source',type=pathlib.Path);ap.add_argument('palette',type=pathlib.Path);ap.add_argument('out',type=pathlib.Path);ap.add_argument('--common-words',type=pathlib.Path);ap.add_argument('--optical-capacity',type=int,default=192);ap.add_argument('--max-instances',type=int,default=6);a=ap.parse_args()
 src=json.loads((a.source/'visible-map-page-receipt.json').read_text());rows=src['page_receipts'];byid={}
 for p in rows:
  pos=tuple(p['source_position']);assert byid.setdefault(p['sample'],pos)==pos
 a.out.mkdir(parents=True,exist_ok=False);tiles=[];refused=[]
 with tempfile.TemporaryDirectory(prefix='cim-native-resident-')as tmp:
  root=pathlib.Path(tmp)
  def compile_group(ids):
   if len(ids)>a.max_instances:
    axis=max(range(3),key=lambda j:max(byid[i][j]for i in ids)-min(byid[i][j]for i in ids));ordered=sorted(ids,key=lambda i:(byid[i][axis],i));mid=len(ids)//2
    compile_group(ordered[:mid]);compile_group(ordered[mid:]);return
   name=f'tile-{len(tiles):03d}';d=root/name;d.mkdir(exist_ok=True)
   selected=[p for p in rows if p['sample']in ids]
   rec=dict(src,page_receipts=selected,pages=len(selected),actual_source_quad_occurrences=sum(p['quad_count']for p in selected),max_used_symbols=max(p['used_end']for p in selected))
   (d/'visible-map-page-receipt.json').write_text(json.dumps(rec))
   for p in selected:
    n=f"{p['capture']}-sample{p['sample']}.map";link=d/n
    if not link.exists():link.symlink_to((a.source/n).resolve())
   out=a.out/name
   cmd=[sys.executable,str(pathlib.Path(__file__).with_name('compile_visible_cluster_page.py')),str(d),str(a.palette),str(out),'--resident','--optical-capacity',str(a.optical_capacity)]
   if a.common_words:cmd+=['--common-words',str(a.common_words)]
   r=subprocess.run(cmd,capture_output=True,text=True)
   if r.returncode==0:
    receipt=json.loads((out/'cluster-page-receipt.json').read_text());tiles.append({'tile':name,'source_samples':ids,'source_positions':[byid[i]for i in ids],'resident_programs':receipt['resident_programs'],'used_symbols':receipt['used_symbols'],'receipt_sha256':hashlib.sha256((out/'cluster-page-receipt.json').read_bytes()).hexdigest()});return
   if 'scene exceeds native map capacity' not in r.stderr and 'optical dictionary full' not in r.stderr:raise RuntimeError(r.stderr)
   if len(ids)==1:refused.append({'source_sample':ids[0],'source_position':byid[ids[0]],'reason':'single instance resident variants exceed native page; requires immutable program paging'});return
   axis=max(range(3),key=lambda j:max(byid[i][j]for i in ids)-min(byid[i][j]for i in ids));ordered=sorted(ids,key=lambda i:(byid[i][axis],i));mid=len(ids)//2
   # Temporary subset paths must not be reused across recursive attempts.
   for f in d.iterdir():f.unlink()
   d.rmdir()
   compile_group(ordered[:mid]);compile_group(ordered[mid:])
  compile_group(sorted(byid))
 assert sorted([i for t in tiles for i in t['source_samples']]+[x['source_sample']for x in refused])==sorted(byid)
 result={'scope':'Actual source resident scene program capacity partition; CPU source wire proof only.','tiles':tiles,'explicitly_refused':refused,'source_instances':len(byid),'all_original_instances_accounted_for':True}
 (a.out/'resident-partition-receipt.json').write_text(json.dumps(result,indent=2)+'\n');print(json.dumps(result,indent=2))
if __name__=='__main__':main()
