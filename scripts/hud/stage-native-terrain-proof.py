#!/usr/bin/env python3
"""Private exact native source geometry using vanilla CHUNK terrain vertices,
not per-block display entities. Reuses coherent actual source base/direct
snapshot metadata. Collision, interaction, dynamic world light, and target
terrain performance are separate gates; no gameplay deployment.
"""
import argparse,copy,hashlib,json,pathlib,zipfile

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('base',type=pathlib.Path);p.add_argument('target_client',type=pathlib.Path);p.add_argument('source',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);p.add_argument('--state',required=True);a=p.parse_args();z=zipfile.ZipFile(a.base);native=zipfile.ZipFile(a.target_client);m=json.loads(a.base.with_suffix('.json').read_text());g=next(x for x in m['coherentSourceGroups'] if x['sourceBlockState']==a.state);assert not g['gaps']
 sourceModels={x['sourceMesh']:x for x in m['models']};textures={};elements=[];new={};partList=[]
 for i,part in enumerate(g['parts']):
  row=sourceModels[part['mesh']];assert row.get('carrierMode','static')=='static';ref=row['itemModel'];ns,name=ref.split(':');model=json.loads(z.read(f'assets/{ns}/models/{name}.json'));tex=model['textures']['data'];key='part'+str(i);textures[key]=tex
  for e in model['elements']:
   e=copy.deepcopy(e);face=e['faces']['south'];face['texture']='#'+key;face.pop('tintindex',None);assert 'cullface' not in face;elements.append(e)
  partList.append(row)
 # Actual original native source atlas pixel sheet for the base material,
 # only used as particle sprite of this visual fixture, not a breaking claim.
 row=next(x for x in g['parts'] if x['role']=='base');receipt=None
 for line in (a.source/'direct.jsonl').open():
  rr=json.loads(line)
  for l in rr.get('baseLayers',[]):
   if l['vertices']==row['mesh']:receipt=l;break
  if receipt:break
 assert receipt;binding=json.loads((a.source/'instance-atlas-bindings'/(receipt['atlasBinding']['bindingSha256']+'.bin')).read_bytes());sprite=binding['faces'][0]['originalSprite'];sha=sprite['sourceImageSha256'];raw=(a.source/'instance-textures'/(sha+'.bin')).read_bytes();assert hashlib.sha256(raw).hexdigest()==sha and 'animation' not in sprite
 textures['particle']='c-imagine:block/cim_terrain_proof/source_particle';new['assets/c-imagine/textures/block/cim_terrain_proof/source_particle.png']=raw
 new['assets/c-imagine/models/block/cim_terrain_proof.json']=json.dumps({'parent':'minecraft:block/block','ambientocclusion':False,'textures':textures,'elements':elements},separators=(',',':')).encode()
 # Private QA-only non-occluding carrier. The full note block's native
 # occlusion hid the floor under partial geometry, and appending a specific
 # state to its overlapping empty variant caused a loader warning. Glass
 # has no occlusion shape and only one native state. Do NOT ship this
 # private fixture override into a user world; collision is a separate gate.
 blockpath='assets/minecraft/blockstates/glass.json';key='';new[blockpath]=json.dumps({'variants':{'':{'model':'c-imagine:block/cim_terrain_proof'}}},separators=(',',':')).encode()
 vpath='assets/minecraft/shaders/core/terrain.vsh';shader=(z.read(vpath) if vpath in z.namelist() else native.read(vpath)).decode();assert 'uniform sampler2D Sampler0;' not in shader
 shader=shader.replace('void main() {','''uniform sampler2D Sampler0;
layout(location=5) flat out int cimNativeCutout;
uvec3 cimReadData(ivec2 p){return uvec3(round(texelFetch(Sampler0,p,0).rgb*255.0));}
float cimWord(uint a,uint b,uint c,uint d){return uintBitsToFloat(a|(b<<8u)|(c<<16u)|(d<<24u));}
void main() {''');old='    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);';assert old in shader
 shader=shader.replace(old,'''    bool cimNative=false; vec4 cimSourceColor=Color; ivec2 cimSourceLight=UV2; vec2 cimSourceUV=UV0; cimNativeCutout=0;
    ivec2 extent=textureSize(Sampler0,0);ivec2 p=ivec2(floor(UV0*vec2(extent)));
    // Every ordinary terrain vertex only needs one bounded signature probe.
    // Native source rows decode eleven distinct RGB records; no repeat
    // sampler loads for each scalar byte and no unused normal records.
    if(all(greaterThanEqual(p,ivec2(0)))&&p.x+15<extent.x&&p.y<extent.y&&all(equal(cimReadData(p),uvec3(249,57,197)))&&all(equal(cimReadData(p+ivec2(15,0)),uvec3(62,184,11)))){
        uvec3 b0=cimReadData(p+ivec2(1,0)),b1=cimReadData(p+ivec2(2,0)),b2=cimReadData(p+ivec2(3,0)),b3=cimReadData(p+ivec2(4,0));
        uvec3 b4=cimReadData(p+ivec2(5,0)),b5=cimReadData(p+ivec2(6,0)),b6=cimReadData(p+ivec2(7,0));
        uvec3 b10=cimReadData(p+ivec2(11,0)),b11=cimReadData(p+ivec2(12,0)),b12=cimReadData(p+ivec2(13,0)),b13=cimReadData(p+ivec2(14,0));
        vec3 local=vec3(cimWord(b0.r,b0.g,b0.b,b1.r),cimWord(b1.g,b1.b,b2.r,b2.g),cimWord(b2.b,b3.r,b3.g,b3.b));int corner=int(b12.b);
        vec3 carrier=vec3(corner>=2?0.5:-0.5,(corner==0||corner==3)?0.5:-0.5,0.5);
        pos+=local-carrier;
        cimSourceColor=vec4(b10.b,b11.r,b11.g,b11.b)/255.0;
        cimSourceLight=ivec2(b12.r,b12.g);cimSourceUV=(vec2(p)+vec2(cimWord(b4.r,b4.g,b4.b,b5.r),cimWord(b5.g,b5.b,b6.r,b6.g)))/vec2(extent);cimNative=true;cimNativeCutout=int(b13.r);
    }
    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);''');shader=shader.replace('vertexColor = Color * sample_lightmap(Sampler2, UV2);','vertexColor = cimNative ? cimSourceColor * texture(Sampler2,clamp(vec2(cimSourceLight)/256.0,vec2(0.5/16.0),vec2(15.5/16.0))) : Color * sample_lightmap(Sampler2, UV2);').replace('vertexColor = Color;','vertexColor = cimSourceColor;').replace('texCoord0 = UV0;','texCoord0 = cimSourceUV;');new[vpath]=shader.encode()
 fpath='assets/minecraft/shaders/core/terrain.fsh';shader=(z.read(fpath) if fpath in z.namelist() else native.read(fpath)).decode();shader=shader.replace('void main() {','layout(location=5) flat in int cimNativeCutout;\nvoid main() {');needle=' * vertexColor;';assert needle in shader;shader=shader.replace(needle,needle+'\n    if(cimNativeCutout!=0 && color.a<0.5)discard;',1);new[fpath]=shader.encode()
 with zipfile.ZipFile(a.out,'w',zipfile.ZIP_DEFLATED)as out:
  for k in z.namelist():
   if k not in new:out.writestr(k,z.read(k))
  for k,v in new.items():out.writestr(k,v)
 result={'sourceBlockState':a.state,'coherentSourceFrameGameTime':g['sourceGameTime'],'sourceParts':partList,'nativeTerrainFaces':len(elements),'terrainCarrier':'minecraft:glass','sourceFixtureParticleSprite':sprite['sprite'],'targetPackSha1':hashlib.sha1(a.out.read_bytes()).hexdigest(),'actualVanillaMeasured':False,'collisionAndInteractionMeasured':False,'dynamicLightMeasured':False};a.out.with_suffix('.json').write_text(json.dumps(result,indent=2));print(result)
if __name__=='__main__':main()
