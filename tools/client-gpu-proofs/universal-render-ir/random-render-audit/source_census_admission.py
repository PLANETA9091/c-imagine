#!/usr/bin/env python3
"""Pre-register sampled source capabilities without falsely passing visual tests.
An actual source render and independent stock target visual comparison are
required for each immutable sample row. Source metadata only is not a pass.
"""
import json,pathlib,collections,argparse
P=pathlib.Path
p=argparse.ArgumentParser(description=__doc__);p.add_argument('sample',type=P);p.add_argument('base_states',type=P);p.add_argument('items',type=P);p.add_argument('out',type=P);a=p.parse_args()
s=json.loads(a.sample.read_text());selected=set(s['blocks']);rows=collections.defaultdict(list)
for l in a.base_states.open():
 j=json.loads(l)
 if j.get('type')=='state':
  bid=j['canonical'].split('[',1)[0]
  if bid in selected:rows[bid].append(j)
ir={j['item']:j for l in a.items.open()if(j:=json.loads(l)).get('type')=='item'}
allrows=[]
for bid in s['blocks']:
 rs=rows[bid];assert rs
 allrows.append({'kind':'block','id':bid,'allNativeStateCount':len(rs),'nativeSourceModelClasses':dict(collections.Counter(j.get('modelClass','NO_BASE_MODEL')for j in rs)),'statesWithSourceBlockEntity':sum(j.get('blockEntity') is True for j in rs),'statesWithSourceFluid':sum(j.get('fluid') is True for j in rs),'sourceBaseModelStates':sum(j.get('baseModel') is True for j in rs),'actualSourceVisual':'pending','actualStockVisual':'pending','verdict':'UNTESTED'})
for iid in s['items']:
 j=ir[iid];allrows.append({'kind':'item','id':iid,'actualSourceRegistryNativeId':j['nativeId'],'nativeSourceModelClass':j.get('resolvedModelClass',j.get('modelClass')),'nativeCustomRenderer':j.get('customRenderer'),'nativeDefaultSpriteStatus':j.get('status'),'actualSourceVisual':'pending','actualStockVisual':'pending','verdict':'UNTESTED'})
a.out.write_text(json.dumps({'sampleCount':40,'actualSourceVisualPassed':0,'actualStockVisualPassed':0,'untested':40,'sourceMetadataRows':allrows,'scope':'existing actual native source metadata only; not visual tests'},indent=2))
for r in allrows:
 print(r['kind'],r['id'],r.get('nativeSourceModelClasses',r.get('nativeSourceModelClass')), 'BE',r.get('statesWithSourceBlockEntity'),'custom',r.get('nativeCustomRenderer'))
