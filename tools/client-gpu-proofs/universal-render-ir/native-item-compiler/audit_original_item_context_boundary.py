#!/usr/bin/env python3
"""Verify immutable existing source context mesh receipts, not target visuals.
Check actual allocated stock ITEM_MODEL root/resource references on the current
pack. Existing source GUI/right-hand mesh observations do not bind original
context raw model/pose providers and do not authorize actual hand/inventory.
"""
import argparse,json,hashlib,zipfile,struct
from pathlib import Path
P=Path;H=lambda p:hashlib.sha256(p.read_bytes()).hexdigest();J=lambda p:json.loads(p.read_bytes())
def need(b,m):
 if not b:raise ValueError(m)
def main():
 a=argparse.ArgumentParser(description=__doc__)
 for name in ('manifest','source','pack','out'):a.add_argument(name,type=P)
 a.add_argument('--pack-sha1',required=True);a=a.parse_args();need(hashlib.sha1(a.pack.read_bytes()).hexdigest()==a.pack_sha1,'exact current item shader pack')
 manifest=J(a.manifest);ids=manifest['items'];rows=J(a.source/'actual-source-item-frames.json');sourceComplete=J(a.source/'complete.json');need(len(ids)==len(rows)==20 and sourceComplete['actualSourceRandomItems']==20 and sourceComplete['actualSourceHandFrames']==20 and sourceComplete['actualSourceNativeInventory'],'full fixed original item source receipt')
 context_fields=('actualNativeSingleGroundMesh','actualNativeGuiModelOracle','actualNativeStaticHandModelOracle')
 results=[]
 with zipfile.ZipFile(a.pack)as z:
  names=set(z.namelist());v=z.read('assets/minecraft/shaders/core/item.vsh');f=z.read('assets/minecraft/shaders/core/item.fsh')
  need(b'cimDirectByte' in v and b'cimDirectCutout' in v and b'texelFetch(Sampler0' in v,'native existing stock item vertex metadata route absent')
  for i,key in enumerate(ids):
   r=rows[i];need(r['sourceRandomSampleIndex']==i and r['sourceItemId']==key and r['actualClientStackCount']==1,'exact original sample identity')
   ctx={}
   for field in context_fields:
    layers=r[field];count=0;ref=[]
    for layer in layers:
     p=a.source/layer['meshFile'];need(H(p)==layer['sha256'] and layer['stride']==36 and p.stat().st_size==layer['vertexCount']*36==layer['bytes'],'actual native item context mesh integrity')
     need(layer['sourceFormatOffsets']=={'Position':0,'Color':12,'UV0':16,'UV1':24,'UV2':28,'Normal':32},'original native item 36-byte vertex ABI')
     count+=layer['vertexCount'];ref.append({'meshSHA256':layer['sha256'],'nativeVertices':layer['vertexCount'],'sourceLayer':layer['renderType'].split(':CompositeState')[0]})
    ctx[field]={'nativeVertices':count,'actualSourceContextMeshReceipts':ref}
   root='assets/c-imagine/items/'+key.replace(':','/')+'.json';stock=None;ref=None
   if root in names:
    d=json.loads(z.read(root));model=d.get('model',{});ref=model.get('model');need(isinstance(ref,str) and model['type']=='minecraft:model','unexpected original allocated item root')
    ns,mp=ref.split(':',1);p='assets/'+ns+'/models/'+mp+'.json';need(p in names,'allocated native model root absent');stock={'itemModelAliasPath':root,'modelRootPath':p,'modelRootSHA256':hashlib.sha256(z.read(p)).hexdigest()}
   results.append({'index':i,'sourceItemId':key,'nativeModelClass':r['nativeModelClass'],'nativeActualGroundModelClass':r['actualNativeGroundModelClass'],'sourceOriginalCustomRenderer':r['nativeCustomModelRenderer'],'sourceActualContextMeshes':ctx,'stockItemModelAlias':stock,'rawGuiAndHandContextProviderCaptured':False,'targetHandOrInventoryPresentationAdmitted':False})
 receipt={'schema':'cim.native-item-context-boundary-audit.v1','scope':__doc__,'packSHA1':a.pack_sha1,'sourceManifestSHA256':H(a.manifest),'actualNativeItemContextReceipts':20,'exactOriginalNativeMeshVertices':{k:sum(r['sourceActualContextMeshes'][k]['nativeVertices']for r in results)for k in context_fields},'stockNativeAllocatedItemAliasRoots':sum(r['stockItemModelAlias'] is not None for r in results),'missingStockNativeAllocatedItemAliasRoots':sum(r['stockItemModelAlias'] is None for r in results),'originalGUIAndHandRawProvidersAdmitted':0,'targetHandInventoryVisualAdmitted':0,'items':results}
 a.out.write_text(json.dumps(receipt,indent=2)+'\n');print({k:v for k,v in receipt.items()if k!='items'})
if __name__=='__main__':main()
