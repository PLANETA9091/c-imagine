"""Compile an immutable native root graph to a bounded WTP candidate-resource program."""
FLAG=1<<23;DIRECT=1<<22;NAMED=1<<21
def digits4(x):
 out=bytearray(4)
 for j in range(3,-1,-1):out[j]=x%192;x//=192
 assert not x;return out

def profile(graph,leaves,raw):
 nodes={int(k):v for k,v in graph['sourceObjectNodes'].items()};r=graph['sourceNativeStateRoots'][str(raw)];root=r['sourceRootResourceId'];leafMap={x['sourceChildId']:x for x in leaves};assert all(x['sourceNeutralLeafComplete']for x in leaves)
 leafIds={};weightForms={};orderedForms={};fallback=set();mask=[];policy=[]
 def leaf(id):
  assert nodes[id]['operator']=='childUnbound'and id in leafMap;return leafIds.setdefault(id,len(leafIds)+1)
 def weighted(id):
  n=nodes[id];assert n['operator']=='ordered_weighted_child';items=tuple((leaf(c['sourceChildId']),c['weight'])for c in n['orderedChildren']);assert sum(w for _,w in items)==n['totalWeight'];return weightForms.setdefault(items,len(weightForms)+1)
 def ordered(id):
  n=nodes[id];op=n['operator'];assert op in ('ordered_selector_children_reseed','ordered_named_children_shared_rng');child=[]
  for x in n['orderedChildren']:
   q=x['sourceChildId'];k=nodes[q]['operator'];child.append((FLAG|weighted(q))if k=='ordered_weighted_child'else leaf(q))
  return orderedForms.setdefault(tuple(child),len(orderedForms)+1)
 op=nodes[root]['operator']
 if op=='childUnbound':rootForm=DIRECT|leaf(root)
 elif op=='ordered_weighted_child':rootForm=FLAG|weighted(root)
 elif op=='ordered_named_children_shared_rng':rootForm=NAMED|ordered(root)
 elif op=='ordered_selector_children_reseed':
  rootForm=ordered(root);nativeMask=sum((v&((1<<64)-1))<<(64*j)for j,v in enumerate(r['sourceStaticNativeSelectorCacheMasks'][str(root)]));mask=[(nativeMask>>(24*j))&0xffffff for j in range((nativeMask.bit_length()+23)//24)]
 else:raise ValueError('source root operator unbound')
 assert len(leafIds)==len(leaves)<=255;orderedIds=[id for id,i in sorted(leafIds.items(),key=lambda x:x[1])]
 for id in orderedIds:
  l=leafMap[id];layer=sum(1<<int(x['nativeChunkLayerOrdinal'])for x in l['sourceRepresentativeNativeLayers']);assert layer and layer<=15
  if l['sourceRenderLayerPolicy']=='nativeStateRenderLayerFallback':fallback.add(layer);policy.append(0)
  elif l['sourceRenderLayerPolicy']=='fixedOriginalSourceResource':policy.append(layer)
  else:raise ValueError('unknown source original static layer policy')
 assert len(fallback)<=1,'source same raw state fallback layer disagreement';default=next(iter(fallback),0)
 # If all leaves use fixed source layer, default policy not consumed. Preserve
 # explicit unused status; renderer must not infer dynamic fallback from it.
 if not default:default=1
 H=12;stateOff=H;leafOff=H+4;weightOff=leafOff+len(leafIds);orderedOff=weightOff+len(weightForms);dataOff=orderedOff+len(orderedForms);out=[0]*dataOff
 out[leafOff:weightOff]=orderedIds
 for items,i in weightForms.items():out[weightOff+i-1]=len(out);out.extend([len(items),sum(w for _,w in items)]+[v for pair in items for v in pair])
 for items,i in orderedForms.items():out[orderedOff+i-1]=len(out);out.extend([len(items),*items])
 maskOff=len(out);out.extend(mask);out[stateOff:stateOff+4]=[raw,rootForm,maskOff,len(mask)]
 out[:H]=[0x575450,1,1,len(leafIds),len(weightForms),len(orderedForms),stateOff,leafOff,weightOff,orderedOff,dataOff,len(out)]
 data=b''.join(digits4(x)for x in out)+bytes(policy)+bytes([default])
 return data,{'sourceRootOperator':op,'sourceRootResourceId':root,'sourceRawStatePlusOne':raw,'profileWords':len(out),'actualLocalLeafIdentityOrder':orderedIds,'leafPolicyRelativeSymbolOffset':4*len(out),'leafPolicySymbols':len(policy),'rawStatePolicyRelativeSymbolOffset':4*len(out)+len(policy),'rawStatePolicySymbols':1,'originalSourceRawFallbackLayerMask':default,'originalSourceRawFallbackLayerUsed':bool(fallback),'sourceNeutralRootNamedChildNames':[x.get('sourceChildName')for x in nodes[root].get('orderedChildren',[])if x.get('sourceChildName')is not None],'sourceLeafPolicyMasks':policy}
