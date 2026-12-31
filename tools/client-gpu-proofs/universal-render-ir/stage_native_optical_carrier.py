#!/usr/bin/env python3
"""Stage isolated native stock light-occlusion carrier QA pack.
Use an already qualified one-state native opaque cube reservation. Its empty
visual model leaves native block properties/light engine/neighbor AO intact.
No changes to owner pack/server, no collision proxy removal. This is native
full-opaque profile only; partial shape classes require separate certification.
"""
import argparse,json,pathlib,zipfile,hashlib
def main():
 ap=argparse.ArgumentParser(description=__doc__);ap.add_argument('base_pack',type=pathlib.Path);ap.add_argument('stock_carrier_selectors',type=pathlib.Path);ap.add_argument('out',type=pathlib.Path);a=ap.parse_args()
 variants=json.loads(a.stock_carrier_selectors.read_text());key='instrument=harp,note=0,powered=true'
 assert len(variants['variants'])==52 and variants['variants'][key]['model']=='cim-local-ct:block/row_full_x'
 assert all(r['model']=='minecraft:block/note_block' for k,r in variants['variants'].items()if k!=key)
 variants['variants'][key]={'model':'cim-optical-carrier:block/empty'}
 empty={'ambientocclusion':True,'textures':{'particle':'minecraft:block/note_block'},'elements':[]}
 a.out.mkdir(parents=True,exist_ok=False);dest=a.out/'CIM-NATIVE-FULL-OPAQUE-CARRIER-QA.zip'
 additions={'assets/minecraft/blockstates/note_block.json':json.dumps(variants,separators=(',',':')).encode(),'assets/cim-optical-carrier/models/block/empty.json':json.dumps(empty,separators=(',',':')).encode()}
 with zipfile.ZipFile(a.base_pack) as inz,zipfile.ZipFile(dest,'w',zipfile.ZIP_DEFLATED)as out:
  assert not set(inz.namelist())&set(additions)
  for n in inz.namelist():out.writestr(n,inz.read(n))
  for n,data in additions.items():out.writestr(n,data)
 with zipfile.ZipFile(dest)as z,zipfile.ZipFile(a.base_pack)as base:
  assert all(z.read(n)==base.read(n)for n in base.namelist())
 source_qualified={'profile':'full opaque native cube; source raw flags23, shade f32(0.2), lightBlock15, emission0; original stock note native physical proof 10884 controls, no new actual visible validation yet','sourceCarrier':'minecraft:note_block[instrument=harp,note=0,powered=true]','reservedNativeId':680,'shulker_policy':'Preserve all existing Shulkers. No changes to owner server.','targetNativeLightEngine':'Actual stock authoritative physical carrier via private setblock and native light updates; target ordinary neighbor meshing must see carrier native facts.','pack_sha1':hashlib.sha1(dest.read_bytes()).hexdigest(),'pack_sha256':hashlib.sha256(dest.read_bytes()).hexdigest(),'base_pack_sha256':hashlib.sha256(a.base_pack.read_bytes()).hexdigest(),'stock_selector_count':52,'actual_world_test':'PENDING'}
 (a.out/'receipt.json').write_text(json.dumps(source_qualified,indent=2)+'\n');print(json.dumps(source_qualified,indent=2))
if __name__=='__main__':main()
