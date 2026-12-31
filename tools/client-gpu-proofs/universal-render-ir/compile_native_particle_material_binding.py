#!/usr/bin/env python3
"""Bind authentic source native block-particle sprite facts to the SAME shared
lossless source material bank and a freshly identified native registry.
Historical sprite-frame readback is independent oracle, not per-event output.
Source native particle motion/tint/time/UV sampling and target draw remain
separate. No particle sprite approximations or mod-specific texture rules.
"""
import argparse,pathlib,json,hashlib,collections
import numpy as np
from compile_native_material_compression import dec
from compile_scene_optical_field import checksum
sha=lambda x:hashlib.sha256(x).hexdigest()
def decode(data):
 h=list(map(int,dec(data[:80],5)));assert h[0:2]==[0x43494d54,1] and h[15]==checksum(h[:15]);_,_,w,H,mode,c,cw,po,bw,bh,bc,rw,di,io,end,_=h;assert len(data)==end
 if mode==0:out=dec(data[io:],5)
 else:
  palette=dec(data[po:po+5*c],5)
  if mode==1:out=palette[dec(data[io:],cw)]
  else:
   assert mode==2;blocks=dec(data[di:io],cw).reshape(bc,bw*bh);refs=dec(data[io:],rw);gw,gh=(w+bw-1)//bw,(H+bh-1)//bh;out=palette[blocks[refs].reshape(gh,gw,bh,bw).transpose(0,2,1,3).reshape(gh*bh,gw*bw)[:H,:w].reshape(-1)]
 return out.astype('<u4').view('u1').reshape(H,w,4)
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('catalog',type=pathlib.Path);p.add_argument('registry',type=pathlib.Path);p.add_argument('atlas',type=pathlib.Path);p.add_argument('materials',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 raw=a.catalog.read_bytes();rows=[json.loads(l)for l in raw.splitlines()];states=[x for x in rows if x.get('type')=='state'];assert rows[0]['states']==len(states)==rows[-1]['states']and rows[-1]['gaps']==0
 reg=json.loads(a.registry.read_text());native=reg['states'];assert len(native)==len({r['canonical']for r in native}) and sorted(r['nativeId']for r in native)==list(range(len(native)));by={r['canonical']:r['nativeId']for r in native}
 atlasrows=[x for l in a.atlas.open()if(x:=json.loads(l)).get('type')=='sprite'];atlas={(x['atlas'],x['id']):x for x in atlasrows};assert len(atlas)==len(atlasrows)
 mat=json.loads((a.materials/'receipt.json').read_text());bank=(a.materials/'material-symbol-bank.bin').read_bytes();assert sha(bank)==mat['bankSha256'];materials={x['sourceSheetSha']:x for x in mat['sheets']}
 descriptors=[];descriptorIDs={};frameOracle={};stateTable=[0]*len(native);known=0;animatedStates=0;nativeMissingStates=0;refused=[];uniqueFrameHashes=set()
 for r in states:
  assert r['state'] in by and r['spawns'];sp=r['sprite'];key=(sp['atlas'],sp['resource']);src=atlas.get(key)
  if src is None or src['sheetSha256']not in materials:refused.append((r['state'],'original typed material absent'));continue
  descKey=(key,src['sheetSha256']);m=materials[src['sheetSha256']];fw,fh=src['frameWidth'],src['frameHeight'];assert (sp['width'],sp['height'])==(fw,fh)
  if descKey not in descriptorIDs:
   data=bank[m['offset']:m['offset']+m['compressedSymbols']];assert sha(data)==m['payloadSha256'];rgba=decode(data);assert sha(rgba.tobytes())==m['sourceDecodedRGBAHash'];h,w=rgba.shape[:2];assert (w,h)==(src['sheetWidth'],src['sheetHeight']) and w%fw==h%fh==0
   frames={};cols=w//fw
   nativeFrameSlots=src['uniqueNativeFrames'] if src.get('animation') is not None and (w,h)!=(fw,fh) else [0]
   if src.get('animation') is None:assert (w,h)==(fw,fh)
   for i in nativeFrameSlots:
    x=(i%cols)*fw;y=(i//cols)*fh;assert y+fh<=h,(key,i,w,h,fw,fh,src);hh=sha(rgba[y:y+fh,x:x+fw].tobytes());frames.setdefault(hh,[]).append(i)
   frameOracle[descKey]=frames;descriptorIDs[descKey]=len(descriptors)+1;descriptors.append({'atlas':key[0],'sourceSprite':key[1],'sourceSheetSha256':src['sheetSha256'],'compressedMaterialOffset':m['offset'],'compressedMaterialSymbols':m['compressedSymbols'],'sourceSheetSize':[w,h],'sourceFrameSize':[fw,fh],'sourceNativeAnimation':src.get('animation'),'sourceNativeFrameIndices':src['uniqueNativeFrames'],'physicalFrameSlots':nativeFrameSlots})
  matches=frameOracle[descKey].get(sp['sha256'])
  if not matches:refused.append((r['state'],'actual original native particle frame not exact in current source sheet'));continue
  id=by[r['state']];assert stateTable[id]==0;known+=1;uniqueFrameHashes.add(sp['sha256']);animatedStates+=len(src['uniqueNativeFrames'])>1
  if key[1]=='minecraft:missingno':nativeMissingStates+=1;continue # original source placeholder, never admit as correct live visual
  stateTable[id]=descriptorIDs[descKey]
 # uint16 zero = unknown. Live renderer raw state ID+1 maps index n-1 after
 # original registry generation verified. Native runtime particle selection
 # must still qualify current original model/resource callback and clock.
 assert max(stateTable)<65536;wire=np.array(stateTable,dtype='<u2').tobytes();(a.out/'native-state-particle-material.u16').write_bytes(wire);(a.out/'source-particle-materials.json').write_text(json.dumps(descriptors,separators=(',',':')))
 result={'scope':'Historical actual original native block-particle typed sprite frame matched to independently current original native source atlas sheet; raw state ID via exact canonical keys and registry generation, not a particle animation simulation or actual native target appearance. Current original ModelData callback generation/clock still requires runtime admission. No per-event final particle sprite pixels uploaded.','historicalSourceCatalogSHA256':sha(raw),'sourceRegistrySha256':reg['registrySha256'],'sourceNativeStates':len(native),'sourceCatalogStates':len(states),'sourceParticleStatesBoundExactFrame':known,'sourceUniqueTypedMaterials':len(descriptors),'sourceUniqueOriginalFrameHashes':len(uniqueFrameHashes),'sourceAnimatedSheetStates':animatedStates,'originalSourceMissingSpriteStatesExplicit':nativeMissingStates,'usableRawStateMaterialBindings':known-nativeMissingStates,'otherSourceRegistryStatesExplicitUnbound':len(native)-known,'missingPlaceholderNotAdmittedToRuntimeTable':True,'refused':refused,'staticStateTableBytes':len(wire),'stateTableSHA256':sha(wire),'sourceMaterialBankSHA256':mat['bankSha256']};(a.out/'proof.json').write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))
if __name__=='__main__':main()
