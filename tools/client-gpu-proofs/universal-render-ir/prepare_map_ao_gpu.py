#!/usr/bin/env python3
"""Build exact map-backed native-light GPU comparison inputs from private
actual source witness and raw optical-page fixture. GPU inputs contain no
source final color/light. Expected native output stays CPU-only.
"""
import argparse,pathlib,shutil,hashlib
from compile_resource_ir import load,write,file_sha
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source_gpu',type=pathlib.Path);p.add_argument('map_fixture',type=pathlib.Path);p.add_argument('native_operations',type=pathlib.Path);p.add_argument('shader_helpers',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 source=load(a.source_gpu/'comparison.json')
 maps=load(a.map_fixture/'extended-native-optical-receipt.json')
 assert maps['source_context_unique_cells']==3000 and maps['pages']==48
 assert (a.source_gpu/'raw-quads.u32').stat().st_size==208*8*16
 assert (a.source_gpu/'expected-native.u32').stat().st_size==832*8
 assert file_sha(a.map_fixture/'pages.rgb')==maps['raw_pages_sha']
 a.out.mkdir(parents=True,exist_ok=False)
 shutil.copyfile(a.source_gpu/'raw-quads.u32',a.out/'raw-quads.u32')
 shutil.copyfile(a.source_gpu/'expected-native.u32',a.out/'expected-native.u32')
 shutil.copyfile(a.map_fixture/'pages.rgb',a.out/'pages.rgb')
 shader='#version 330 core\n'+'\n'.join((a.shader_helpers/x).read_text()for x in ('native-map-palette-hash/native-map-palette-hash.glsl','scene_optical_decode.glsl','scene_extended_optical_decode.glsl'))+'\n'+a.native_operations.read_text()+'\n'+(a.shader_helpers/'scene_native_ao_adapter.glsl').read_text()+'\n'+(a.shader_helpers/'map_ao_fixture_main.glsl').read_text()
 (a.out/'light.frag').write_text(shader)
 write(a.out/'map-ao-input-receipt.json',{'scope':'Raw actual source optical map pages and original source quad data only; native reference is CPU-only.',
 'native_operation_shader_sha':file_sha(a.native_operations),'raw_context_sha':maps['raw_pages_sha'],'source_quad_sha':file_sha(a.out/'raw-quads.u32'),'native_expected_sha':file_sha(a.out/'expected-native.u32'),'shader_sha':file_sha(a.out/'light.frag'),'source_vertices':832,'encoded_modes':2})
if __name__=='__main__':main()
