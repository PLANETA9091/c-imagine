#!/usr/bin/env python3
"""Follow actual stock 26.3 native TextureSlots semantics: face references
must have resolved resource slots. Original per-face unshaded programs have
no verified stock 26.3 source equivalent and stay in generic GPU lane."""
import argparse,pathlib,json,hashlib,zipfile,collections,io
P=pathlib.Path
def sha(x):return hashlib.sha256(x).hexdigest()
def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('source',type=P);a.add_argument('out',type=P);v=a.parse_args();v.out.mkdir(parents=True,exist_ok=False)
 r=json.load(open(v.source/'receipt.json'));src=v.source/'native-stock-block-leaves-data-only.zip';assert sha(src.read_bytes())==r['stockAssetZipSHA256'];assert sha((v.source/'source-leaf-route-index.jsonl').read_bytes())==r['sourceLeafRouteIndexSHA256']
 out=v.out/'native-stock-block-leaves-data-only.zip';denied={};n=faces=0;packed=io.BytesIO()
 with zipfile.ZipFile(io.BytesIO(src.read_bytes()))as z,zipfile.ZipFile(packed,'w',zipfile.ZIP_DEFLATED,compresslevel=3)as dst:
  names=set(z.namelist());used=set()
  for name in z.namelist():
   if not name.startswith('assets/cim_native_leaf/models/block/'):continue
   model=json.loads(z.read(name));key=P(name).stem
   if any(e.get('shade') is False for e in model['elements']):
    denied[key]=len(model['elements']);continue
   slots={}
   for elem in model['elements']:
    for d,face in elem['faces'].items():
     resource=face['texture'];assert resource.startswith('cim_native_leaf:block/')
     texture='assets/cim_native_leaf/textures/block/'+resource.split('/')[-1]+'.png';assert texture in names
     slot=slots.setdefault(resource,'t'+str(len(slots)));face['texture']='#'+slot;used.add(texture);faces+=1
   model['textures']={slot:resource for resource,slot in slots.items()}
   dst.writestr(name,json.dumps(model,separators=(',',':')));n+=1
  for texture in sorted(used):dst.writestr(texture,z.read(texture))
 out.write_bytes(packed.getvalue());index=v.out/'source-leaf-route-index.jsonl';count=0;rows=[]
 for line in (v.source/'source-leaf-route-index.jsonl').read_text().splitlines():
  row=json.loads(line);key=row['sourceGeometrySHA256'];count+=1
  if key in denied:row={'sourceGeometrySHA256':key,'route':'generic_source_gpu_or_unbound','sourceReason':'original unshaded quad lacks qualified native target stock override','nativeWorldAdmission':False}
  rows.append(json.dumps(row,separators=(',',':'))+'\n')
 index.write_text(''.join(rows))
 assert count==r['allSourceProgramsAccounted'] and n+len(denied)==r['stockLeafGeometryCandidatePrograms'] and faces+sum(denied.values())==r['stockLeafCandidateQuads']
 r.update({'sourceGeometricRectangleCandidatePrograms':r['stockLeafGeometryCandidatePrograms'],'stockLeafGeometryCandidatePrograms':n,'stockLeafCandidateQuads':faces,'otherProgramsRequireGenericSourceOperations':count-n,'exactStaticNativeTextureSheets':len(used),'stockTextureSlotsResolvedSourceResources':True,'unshadedSourceProgramsRefused':len(denied),'stockAssetZipSHA256':sha(out.read_bytes()),'sourceLeafRouteIndexSHA256':sha(index.read_bytes())})
 r['explicitReasonCounts']['original unshaded quad lacks qualified native target stock override']=len(denied)
 (v.out/'receipt.json').write_text(json.dumps(r,indent=2));print(json.dumps(r))
if __name__=='__main__':main()
