#!/usr/bin/env python3
"""Independent source fixture checks and refusal controls for generic raw draw contracts."""
import copy,importlib.util,json,pathlib,sys
P=pathlib.Path
code=P(__file__).with_name('compile_original_draw_command_contract.py')
spec=importlib.util.spec_from_file_location('contract',code);m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
rows=json.loads(P(sys.argv[1]).read_bytes());r=m.compile_frames(rows)
assert r['actualSourceFrames']==30 and len(r['actualSourceActors'])==5 and r['actualTypedBuffers']==54 and r['actualOriginalBufferRequests']==60
assert r['typedBufferOperationCounts']=={'textured-opaque-or-cutout':36,'textured-ordered-alpha':6,'depth-only':12}
assert not r['explicitUnknownSemanticRefusals'] and not r['productionVisualAdmission']
unknown=0;dynamic=0;depth=0
for row,compiled in zip(rows,r['frames']):
 # Source names can vary arbitrarily without affecting renderer capability.
 renamed=copy.deepcopy(row);renamed['sourceTypeId']='arbitrary_mod:custom_object'
 alternative=m.compile_frames([renamed])['frames'][0]
 assert compiled['sourceTypedBuffers']==alternative['sourceTypedBuffers']
 for oracle,buffer in zip(row['actualNativeSourceRendererOracles'],compiled['sourceTypedBuffers']):
  c=buffer['contract'];assert c['originalShaderProgramIdentityQualified']==False
  if c['operation']=='depth-only':
   assert not c['nativeWriteColor'] and c['nativeWriteDepth'] and c['nativeOffsets']=={'Position':0};depth+=1
  if c['sourceTexture']['sourceResourceBinding']=='generated-or-dynamic-source-binding':
   assert 'same-generation-generated-atlas-or-dynamic-source-resource' in c['sourceOperationPrerequisites'];dynamic+=1
  edited=copy.deepcopy(oracle);edited['actualNativeRenderStateShards'][8]='arbitrary_unqualified_custom_target'
  try:m.parse_state(edited)
  except ValueError:unknown+=1
  else:raise AssertionError('Unknown original draw state was guessed')
  edited=copy.deepcopy(oracle);edited['actualNativeRenderStateShards'][2]='unknown_custom_blend'
  try:m.parse_state(edited)
  except ValueError:unknown+=1
  else:raise AssertionError('Unknown blend was guessed')
assert depth==12 and dynamic==12 and unknown==108
# A repeated original source buffer request remains ordered, not deduplicated.
assert any(len(f['actualOriginalBufferRequests'])>len(f['sourceTypedBuffers'])for f in r['frames'])
print('PASS 5 actual source actor types, 30 original frames, 54 buffers/60 ordered requests; 12 generated-atlas and 12 depth-only gates; 108 unknown-state refusals; no type-based commands')
