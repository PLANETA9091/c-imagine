#!/usr/bin/env python3
"""Actual 1.21.1 crumbling material on certified original axis-aligned cubes.
Pack original 16px base color + original 16px projected destroy-stage material
in one opaque atlas sprite. The stock 26.3 item shader applies the original
DST_COLOR/SRC_COLOR RGB product *after* normal lighting/fog, only under the
explicit vertex tint and independently checked atlas signature. No screenshots,
no change to any original texture or vanilla blockstate.
"""
import argparse, io, json, hashlib, collections
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED
from PIL import Image, ImageOps

MARK=(13,97,211)
SIGN=(19,241,255)
FACES=('down','up','north','south','west','east')
MASK_CODES={0,61,155}
class Gap(ValueError): pass
def resource(key,folder,ext):
    n,p=key.split(':',1)
    return f'assets/{n}/{folder}/{p}{ext}'
def js(zip,key):return json.loads(zip.read(key))
def png(im):
    stream=io.BytesIO();im.save(stream,format='PNG');return stream.getvalue()
def tintint(stage):return (255<<24|MARK[0]<<16|(MARK[1]+stage)<<8|MARK[2])-2**32

def resolve(z,model):
    chain=[];seen=set()
    while model:
        if model in seen: raise Gap('cyclic model')
        seen.add(model)
        try: d=js(z,resource(model,'models','.json'))
        except (KeyError,ValueError) as e:raise Gap('unavailable model parent') from e
        chain.append(d);model=d.get('parent')
        if model and ':' not in model: model='minecraft:'+model
    tex={}
    for d in reversed(chain):tex.update(d.get('textures',{}))
    elements=next((d['elements'] for d in chain if 'elements' in d),[])
    if len(elements)!=1:raise Gap('not one source cube')
    elem=elements[0]
    if elem.get('from')!=[0,0,0] or elem.get('to')!=[16,16,16] or 'rotation' in elem or not elem.get('shade',True) or elem.get('light_emission',0)!=0:
        raise Gap('nonstandard cube geometry')
    if set(elem.get('faces',{}))!=set(FACES):raise Gap('incomplete source cube faces')
    textures={}
    for direction,f in elem['faces'].items():
        if f.get('uv',[0,0,16,16])!=[0,0,16,16] or f.get('rotation',0)!=0 or f.get('tintindex',-1)!=-1:
            raise Gap('nondefault source face UV/rotation/tint')
        if f.get('cullface',direction)!=direction:raise Gap('unusual source cull orientation')
        t=f['texture']; ss=set()
        while t.startswith('#'):
            if t in ss or t[1:] not in tex:raise Gap('unresolved source face texture')
            ss.add(t);t=tex[t[1:]]
        if ':' not in t:t='minecraft:'+t
        file=resource(t,'textures','.png')
        if file+'.mcmeta' in z.namelist():raise Gap('animated source texture')
        try: raw=z.read(file)
        except KeyError as e:raise Gap('missing source texture') from e
        im=Image.open(io.BytesIO(raw)).convert('RGBA')
        if im.size!=(16,16) or im.getchannel('A').getextrema()!=(255,255):raise Gap('not opaque static 16px texture')
        textures[direction]=(t,raw)
    return elem,textures

def packed(base,masks,mirror):
    # Stage-independent packed material: one base tile and ten original
    # projected decals. A stage is just the item tint marker (no repeated base).
    # All tiles aligned to 16px; base x16..31 with edge padding either side.
    im=Image.new('RGBA',(256,16))
    im.paste(base,(16,0))
    im.paste(base.crop((0,0,1,16)).resize((16,16)),(0,0))
    im.paste(base.crop((15,0,1+15,16)).resize((16,16)),(32,0))
    for stage,mask in enumerate(masks):
        if mirror:mask=ImageOps.mirror(mask)
        coded=Image.new('RGBA',(16,16))
        coded.putdata([(r if a>=26 else 0,*SIGN) for r,g,b,a in mask.get_flattened_data()])
        im.paste(coded,(48+16*stage,0))
    im.paste(base.crop((15,0,16,16)).resize((48,16)),(208,0))
    return im

def shader_patch(v,f):
    # Keep every ordinary original code path untouched. The only modified
    # material carries both the constant vertex tint AND verified texel signature.
    v=v.replace('void main() {','layout(location = 7) flat out int cimCrackStage;\n\nvoid main() {\n    ivec3 mark = ivec3(round(Color.rgb * 255.0));\n    cimCrackStage = (mark.r == 13 && mark.b == 211 && mark.g >= 97 && mark.g <= 106) ? mark.g - 97 : -1;',1)
    f=f.replace('void main() {','''layout(location = 7) flat in int cimCrackStage;

void main() {''',1)
    old='    color *= vertexColor * ColorModulator;'
    assert f.count(old)==1
    f=f.replace(old,'''    vec4 cimVertexColor = vertexColor;
    float cimCrackFactor = 1.0;
    // The packed original atlas material uses a second opaque 16px lane
    // +32 native texels. Ordinary items are not sampled or altered.
    #if !defined(OIT_ALPHA_ONLY) && !defined(OIT_ACCUMULATE) && !defined(GLINT)
    if (cimCrackStage >= 0 && cimCrackStage < 10) {
        ivec2 extent = textureSize(Sampler0, 0);
        ivec2 p = ivec2(floor(texCoord0 * vec2(extent))) + ivec2(32 + 16 * cimCrackStage, 0);
        if (all(greaterThanEqual(p, ivec2(0))) && all(lessThan(p, extent))) {
            ivec4 receipt = ivec4(round(texelFetch(Sampler0, p, 0) * 255.0));
            if (all(equal(receipt.gba, ivec3(19,241,255))) &&
                    (receipt.r == 0 || receipt.r == 61 || receipt.r == 155)) {
                cimVertexColor.rgb *= 255.0 / vec3(13.0,97.0+float(cimCrackStage),211.0);
                if (receipt.r != 0) cimCrackFactor = float(receipt.r) * (2.0 / 255.0);
            }
        }
    }
    #endif
    color *= cimVertexColor * ColorModulator;''')
    old='    fragColor = calculateFinalColor(color);'
    assert f.count(old)==1
    f=f.replace(old,old+'\n    // Native source crumbling blend: src*dst + dst*src after world shading.\n    fragColor.rgb *= cimCrackFactor;')
    return v.encode(),f.encode()

def build(pack,source,target,looks,out):
    with ZipFile(pack) as base, ZipFile(source) as src, ZipFile(target) as dst:
        names=set(base.namelist())
        # Exact source material palette; reject a foreign texture edition.
        masks=[]
        for i in range(10):
            im=Image.open(io.BytesIO(src.read(f'assets/minecraft/textures/block/destroy_stage_{i}.png'))).convert('RGBA')
            if im.size!=(16,16) or any((a>=26 and (r!=g or r!=b or r not in (61,155))) for r,g,b,a in im.get_flattened_data()):
                raise ValueError('unexpected original crumbling palette')
            masks.append(im)
        # Native look ledger: unrotated original source models only.
        candidates={}
        for line in looks.read_text().splitlines():
            if line.startswith('#') or not line:continue
            block,state,weight,item,rx,ry=line.split('\t')
            if rx=='0' and ry=='0': candidates[item]=block
        # The default display route may be selected before repair/adoption.
        for n in names:
            if n.startswith('assets/c-imagine/items/_display/') and n.endswith('.json'):
                key='c-imagine:'+n[len('assets/c-imagine/items/'):-5]
                ns,block=key[len('c-imagine:_display/'):].split('/',1)
                candidates[key]=ns+':'+block
        manifest={};reasons=collections.Counter();generated={};textures={}
        for item,block in sorted(candidates.items()):
            try:
                definition=js(base,resource(item,'items','.json'))['model']
                if definition.get('type')!='minecraft:model' or definition.get('tints'):raise Gap('complex source item definition')
                model=definition['model'];elem,faces=resolve(base,model)
            except (Gap,KeyError,ValueError,TypeError) as e:
                reasons[str(e)]+=1;continue
            model_hash=hashlib.sha256(model.encode()).hexdigest()[:20]
            manifest[item]=f'cim-mining:crack/{model_hash}/s'
            if model_hash in generated:continue
            element=json.loads(json.dumps(elem));bindings={}
            for direction,(source_key,raw) in faces.items():
                mirror=direction in ('west','east')
                digest=hashlib.sha256(raw).hexdigest()[:20]
                texture=f'{digest}_{int(mirror)}'
                if texture not in textures:
                    im=Image.open(io.BytesIO(raw)).convert('RGBA')
                    textures[texture]=png(packed(im,masks,mirror))
                name='cim_'+direction;bindings[name]=f'cim-mining:block/crack/{texture}'
                element['faces'][direction].update(texture='#'+name,uv=[1,0,2,16],tintindex=0)
            generated[model_hash]={'parent':model,'textures':bindings,'elements':[element]}
        if not manifest:raise ValueError('no eligible original cubes')
        vs='assets/minecraft/shaders/core/item.vsh';fs='assets/minecraft/shaders/core/item.fsh'
        if vs in names or fs in names:raise ValueError('refuse existing item shader override')
        v,f=shader_patch(dst.read(vs).decode(),dst.read(fs).decode())
        with ZipFile(out,'w',ZIP_DEFLATED) as z:
            for n in base.infolist():z.writestr(n,base.read(n))
            for n,data in textures.items():z.writestr(f'assets/cim-mining/textures/block/crack/{n}.png',data)
            for key,model in generated.items():
                mesh=f'crack/{key}/mesh'
                z.writestr(f'assets/cim-mining/models/{mesh}.json',json.dumps(model,separators=(',',':')))
                for i in range(10):
                    path=f'crack/{key}/s{i}'
                    z.writestr(f'assets/cim-mining/items/{path}.json',json.dumps({'model':{'type':'minecraft:model','model':'cim-mining:'+mesh,'tints':[{'type':'minecraft:constant','value':tintint(i)}]}},separators=(',',':')))
            z.writestr('assets/cimhud/native-crack.json',json.dumps({'version':1,'items':manifest},separators=(',',':')))
            z.writestr(vs,v);z.writestr(fs,f)
        return {'candidates':len(candidates),'eligible_item_models':len(manifest),'eligible_unique_meshes':len(generated),'source_derived_packed_materials':len(textures),'withheld':dict(reasons),'old_entries_unchanged':len(names),'source_stage_texture_hashes':[hashlib.sha256(src.read(f'assets/minecraft/textures/block/destroy_stage_{i}.png')).hexdigest() for i in range(10)],'actual_target_verified':False}
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    for n in ['pack','source','target','looks','out']:p.add_argument(n,type=Path)
    a=p.parse_args();print(json.dumps(build(a.pack,a.source,a.target,a.looks,a.out),indent=2))
