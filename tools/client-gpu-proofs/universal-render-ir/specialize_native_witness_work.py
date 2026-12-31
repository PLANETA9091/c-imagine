#!/usr/bin/env python3
"""Lazily decode legacy exact witness context only for actual selected kind1.
Generic source CID2 already reads its own raw dependencies; redundant 5^3
legacy halo and crosswalk must not run for pure source rule instances.
Opt-in private candidate; legacy kind1 behavior remains exact when admitted.
"""
import argparse,pathlib,zipfile,hashlib,json,subprocess,re
sha=lambda x:hashlib.sha256(x).hexdigest()
OLD='''    // Current source raw local halo indexed once. Witness candidates only
    // fetch their own compact index row; no repeated live raw cell reads.
    uint localCells[125];uint k=0u;
    for(int y=-2;y<=2;y++)for(int z=-2;z<=2;z++)for(int x=-2;x<=2;x++){
        uint id;
        if(!cimResidentRawCellID(h,pos+ivec3(x,y,z),id))return true;
        localCells[int(k++)]=cimResidentActualToWitness[int(id)];
    }
'''
NEW='''    // CID2 consumes its exact raw dependencies directly. Legacy witness
    // halo is decoded once only if a matching kind1 program actually needs it.
    uint localCells[125];bool localReady=false,localComplete=false;
'''
INIT='''        if(!localReady){
            if(!cimResidentCrosswalkReady){if(!cimResidentCrosswalk(h,r))return false;cimResidentCrosswalkReady=true;}
            localReady=true;localComplete=true;uint k=0u;
            for(int y=-2;y<=2;y++)for(int z=-2;z<=2;z++)for(int x=-2;x<=2;x++){
                uint id;
                if(!cimResidentRawCellID(h,pos+ivec3(x,y,z),id)){localComplete=false;id=0u;}
                localCells[int(k++)]=cimResidentActualToWitness[int(id)];
            }
        }
        if(!localComplete)continue; // exact witness refuses; independent CID2 can still qualify
'''
def patch(s):
 assert s.count(OLD)==1 and s.count('        bool match=true;\n        for(uint a=0u;a<125u;a++){')==1
 assert s.count('uint cimResidentActualToWitness[192];')==1 and s.count('CimResident resident;if(!cimResidentHeader(h,resident)||!cimResidentCrosswalk(h,resident))return;')==1
 s=s.replace('uint cimResidentActualToWitness[192];','uint cimResidentActualToWitness[192];\nbool cimResidentCrosswalkReady;')
 s=s.replace(OLD,NEW).replace('        bool match=true;\n        for(uint a=0u;a<125u;a++){',INIT+'        bool match=true;\n        for(uint a=0u;a<125u;a++){')
 s=s.replace('CimResident resident;if(!cimResidentHeader(h,resident)||!cimResidentCrosswalk(h,resident))return;','CimResident resident;cimResidentCrosswalkReady=false;if(!cimResidentHeader(h,resident))return;')
 return s
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('stage',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=False)
 base=next(a.stage.glob('*.zip'));target=a.out/'CIM-NATIVE-CARRIER-LAZY-WITNESS-QA.zip'
 with zipfile.ZipFile(base)as src,zipfile.ZipFile(target,'w',compression=zipfile.ZIP_DEFLATED)as dst:
  for info in src.infolist():
   data=src.read(info.filename)
   if info.filename.endswith('/text.vsh'):data=patch(data.decode()).encode()
   dst.writestr(info,data)
 for i in range(8):
  old=a.stage/f'text-{i}.vert';s=old.read_text();(a.out/f'text-{i}.vert').write_text(patch(s));(a.out/f'text-{i}.frag').write_bytes((a.stage/f'text-{i}.frag').read_bytes());subprocess.check_call(['glslangValidator','-l',str(a.out/f'text-{i}.vert'),str(a.out/f'text-{i}.frag')],stdout=subprocess.DEVNULL)
 receipt={'scope':'Optional native vertex legacy witness deferred until matching kind1. CID2 own exact raw reads unaffected; missing legacy halo refuses that witness, not unrelated source rule. All8 GLSL linked. Native actual runtime and timing unverified.','basePackSha1':hashlib.sha1(base.read_bytes()).hexdigest(),'packSha1':hashlib.sha1(target.read_bytes()).hexdigest(),'legacyHaloCellsPerRawInstancePreviously':125,'legacyHaloReadsForPureSourceRuleNow':0,'rawKind2ContextVMUnchanged':True,'nativeFragmentByteExact':True};(a.out/'receipt.json').write_text(json.dumps(receipt,indent=2));print(json.dumps(receipt,indent=2))
if __name__=='__main__':main()
