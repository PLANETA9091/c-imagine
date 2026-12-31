#!/usr/bin/env python3
"""Append private native LOD diagnostic to original (or compatible extended) outline post graph.
Inputs are a locally supplied stock-client jar, an actual raw-state source texture,
and authored LOD shaders. Does not publish source data or modify an installed pack.
"""
import argparse, copy, hashlib, json, pathlib, zipfile
P=pathlib.Path
def main():
 p=argparse.ArgumentParser(description=__doc__)
 p.add_argument('client_jar',type=P);p.add_argument('proof_dir',type=P);p.add_argument('base_chain',type=P);p.add_argument('out',type=P);p.add_argument('--base-pack',type=P);a=p.parse_args()
 a.out.mkdir(parents=True,exist_ok=True)
 with zipfile.ZipFile(a.client_jar) as stock:
  original=json.loads(stock.read('assets/minecraft/post_effect/entity_outline.json'))
  screen=stock.read('assets/minecraft/shaders/core/screenquad.vsh')
 chain=json.loads(a.base_chain.read_text());assert chain['passes'][:len(original['passes'])]==original['passes']
 base_len=len(chain['passes'])
 targets={'cim_lod0':{'width':64,'height':64},'cim_lod1':{'width':32,'height':16},'cim_lod2':{'width':8,'height':8},'cim_lod3':{'width':4,'height':2},'cim_lod4':{'width':1,'height':1},'cim_lod_result':{'width':256,'height':256},'cim_lod_out':{}}
 assert not(set(targets)&set(chain['targets']));chain['targets'].update(targets)
 def inp(name,target):return {'sampler_name':name,'target':target,'bilinear':False}
 def run(shader,ins,out):return {'vertex_shader':'minecraft:core/screenquad','fragment_shader':shader,'inputs':ins,'output':out}
 entry={'sampler_name':'In','location':'c-imagine:native-lod-state','width':128,'height':128,'bilinear':False}
 for i in range(5):chain['passes'].append(run('c-imagine:post/lod'+str(i),[entry if i==0 else inp('In','cim_lod'+str(i-1))],'cim_lod'+str(i)))
 chain['passes'].append(run('c-imagine:post/ray',[inp('L'+str(i),'cim_lod'+str(i))for i in range(5)],'cim_lod_result'))
 chain['passes'].append(run('c-imagine:post/lod_stamp',[inp('Outline','minecraft:entity_outline'),inp('Lod','cim_lod_result')],'cim_lod_out'))
 last=copy.deepcopy(original['passes'][-1]);last['inputs'][0]['target']='cim_lod_out';last['inputs'][0]['bilinear']=False;chain['passes'].append(last)
 stamp='''#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D OutlineSampler;
uniform sampler2D LodSampler;
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;
void main(){
 ivec2 p=ivec2(gl_FragCoord.xy),q=p-ivec2(20);
 fragColor=texelFetch(OutlineSampler,p,0);
 if(all(greaterThanEqual(q,ivec2(0)))&&all(lessThan(q,ivec2(256))))fragColor=vec4(texelFetch(LodSampler,q,0).rgb,1.);
}
'''
 files={}
 if a.base_pack:
  with zipfile.ZipFile(a.base_pack) as z:files.update({n:z.read(n)for n in z.namelist()if not n.endswith('/')})
 files.update({'pack.mcmeta':json.dumps({'pack':{'description':'CIM isolated stock post LOD raw-state diagnostic','min_format':[97,1],'max_format':[97,1]}}).encode(),
 'assets/minecraft/post_effect/entity_outline.json':json.dumps(chain,indent=2).encode(),
 'assets/c-imagine/textures/effect/native-lod-state.png':(a.proof_dir/'native-section-state.png').read_bytes(),
 'assets/c-imagine/shaders/post/lod_stamp.fsh':stamp.encode()})
 for s in ['lod0','lod1','lod2','lod3','lod4','ray']:files['assets/c-imagine/shaders/post/'+s+'.fsh']=(a.proof_dir/(s+'.fsh')).read_bytes()
 pack=a.out/'CIM-NATIVE-POST-LOD-QA.zip'
 with zipfile.ZipFile(pack,'w',zipfile.ZIP_DEFLATED)as z:
  for n,b in sorted(files.items()):z.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),b)
 (a.out/'native-post-lod.json').write_bytes(files['assets/minecraft/post_effect/entity_outline.json'])
 (a.out/'stock-screenquad-link.vert').write_bytes(screen.replace(b'gl_VertexIndex',b'gl_VertexID'))
 (a.out/'lod_stamp.frag').write_text(stamp)
 receipt={'originalPassesPreserved':len(original['passes']),'existingPassesPreserved':base_len,'appendedPasses':8,'markerGLXYXY':[20,20,276,276],'rawDataSHA256':hashlib.sha256(files['assets/c-imagine/textures/effect/native-lod-state.png']).hexdigest(),'packSha1':hashlib.sha1(pack.read_bytes()).hexdigest(),'packSha256':hashlib.sha256(pack.read_bytes()).hexdigest(),'nativeExecutionVerified':False,'scope':'static authentic raw source data. Native post driver proof only, not live dynamic chunk streaming, world-depth/camera bridge, final shaded surface or DH/Voxy.'}
 (a.out/'stage-receipt.json').write_text(json.dumps(receipt,indent=2));print(json.dumps(receipt))
if __name__=='__main__':main()
