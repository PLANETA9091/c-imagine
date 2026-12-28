#!/usr/bin/env python3
"""World-coordinate destroy-stage candidate. Base UVs stay independent of
the source projected crack coordinates. Existing certified models/shaders
retain their original paths; source-authored static model faces only.
Explicit gaps: animated, tint-dependent, custom loaders, semitransparent
materials and source BERs. Actual vanilla rendering must certify the candidate.
"""
import argparse,collections,hashlib,importlib.util,io,json,math
from pathlib import Path
from zipfile import ZipFile,ZIP_DEFLATED
from PIL import Image
spec=importlib.util.spec_from_file_location('legacy',Path(__file__).with_name('native-crack-pack.py'))
legacy=importlib.util.module_from_spec(spec);spec.loader.exec_module(legacy)
spec=importlib.util.spec_from_file_location('partial',Path(__file__).with_name('native-partial-crack-pack.py'))
partial=importlib.util.module_from_spec(spec);spec.loader.exec_module(partial)

def power2(n):return n>0 and n<=256 and n&(n-1)==0
def dims(w,h):return 1<<(4*w+160-1).bit_length(),max(16,h)

def packed(base,masks):
    w,h=base.size;W,H=dims(w,h)
    im=Image.new('RGBA',(W,H))
    im.paste(base,(w,0))
    im.paste(base.crop((0,0,1,h)).resize((w,h)),(0,0))
    im.paste(base.crop((w-1,0,w,h)).resize((w,h)),(2*w,0))
    # Keep vertical filter padding if the original image is shorter than 16.
    if H>h:
        im.paste(im.crop((0,h-1,3*w,h)).resize((3*w,H-h)),(0,h))
    for stage,mask in enumerate(masks):
        coded=Image.new('RGBA',(16,16));coded.putdata([(r if a>=26 else 0,19,241,255) for r,g,b,a in mask.get_flattened_data()])
        im.paste(coded,(3*w+16*stage,0))
    # At any original base texel, p+(2*width+160,0) recovers its
    # local original x/y. This is data, never rendered as base color.
    meta=Image.new('RGBA',(w,h));meta.putdata([(x,y,173,251) for y in range(h) for x in range(w)])
    im.paste(meta,(3*w+160,0))
    return im

def resolve(z,model):
    rows=[];seen=set()
    while model:
        if model in seen:raise legacy.Gap('cyclic source model')
        seen.add(model);obj=legacy.js(z,legacy.resource(model,'models','.json'))
        if obj.get('loader'):raise legacy.Gap('custom source model loader')
        rows.append(obj);model=obj.get('parent')
        if model and ':' not in model:model='minecraft:'+model
    tex={}
    for o in reversed(rows):tex.update(o.get('textures',{}))
    es=next((x['elements'] for x in rows if 'elements' in x),[])
    if not es or len(es)>256:raise legacy.Gap('no bounded static elements')
    faces=[]
    for e in es:
        face={}
        for d,f in e.get('faces',{}).items():
            if d not in legacy.FACES or f.get('tintindex',-1)!=-1:raise legacy.Gap('source tint or unknown face')
            uv=f.get('uv',partial.face_uv(d,e['from'],e['to']))
            if len(uv)!=4 or not all(isinstance(x,(int,float)) and math.isfinite(x) and 0<=x<=16 for x in uv):raise legacy.Gap('out-of-range source UV')
            if f.get('rotation',0) not in (0,90,180,270):raise legacy.Gap('unsupported UV rotation')
            t=f['texture'];refs=set()
            while t.startswith('#'):
                if t in refs or t[1:] not in tex:raise legacy.Gap('source texture unresolved')
                refs.add(t);t=tex[t[1:]]
            if ':' not in t:t='minecraft:'+t
            path=legacy.resource(t,'textures','.png')
            if path+'.mcmeta' in z.namelist():raise legacy.Gap('animated source texture')
            raw=z.read(path);im=Image.open(io.BytesIO(raw)).convert('RGBA');w,h=im.size
            if not power2(w) or not power2(h):raise legacy.Gap('non-power-of-two or oversized texture')
            if set(im.getchannel('A').get_flattened_data())-{0,255}:raise legacy.Gap('semitransparent source texture')
            face[d]=(uv,raw,w,h)
        if not face:raise legacy.Gap('empty source element')
        faces.append(face)
    return es,faces

def shader_patch(v,f):
    # Existing stage branch remains byte-for-byte; independent marker
    # identifies new projection, width code in B and stage in G.
    v=v.replace('#include <minecraft:sample_lightmap.glsl>','#include <minecraft:sample_lightmap.glsl>\n#include <minecraft:globals.glsl>',1)
    v=v.replace('layout(location = 7) flat out int cimCrackStage;',
    '''layout(location = 7) flat out int cimCrackStage;
layout(location = 8) flat out int cimProjectedWidth;
layout(location = 9) out vec3 cimProjectedPosition;
layout(location = 10) flat out vec3 cimProjectedNormal;''',1)
    old='    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);'
    assert v.count(old)==1
    v=v.replace(old,'''    cimProjectedWidth = (mark.r == 17 && mark.g >= 97 && mark.g <= 106 && mark.b >= 220 && mark.b <= 228) ? (1 << (mark.b-220)) : 0;
    if (cimProjectedWidth != 0) cimCrackStage = mark.g - 97;
    // The entity meshes are submitted in camera-relative world coordinates.
    // Vanilla terrain uses local+(chunk-CameraBlockPos)+CameraOffset.
    cimProjectedPosition = Position - CameraOffset;
    cimProjectedNormal = Normal;
'''+old,1)
    f=f.replace('layout(location = 7) flat in int cimCrackStage;',
    '''layout(location = 7) flat in int cimCrackStage;
layout(location = 8) flat in int cimProjectedWidth;
layout(location = 9) in vec3 cimProjectedPosition;
layout(location = 10) flat in vec3 cimProjectedNormal;

vec2 cimNativeDecalUV(vec3 p, vec3 n) {
    // Source crumbling projection on the dominant transformed face.
    // Match the source 1.21.1 left/right face mirroring used by the
    // certified original cube and partial-face material paths.
    vec3 a=abs(n);
    if (a.y >= a.x && a.y >= a.z) return vec2(p.x,n.y>=0.0?p.z:-p.z);
    if (a.x >= a.z) return vec2(n.x>=0.0?p.z:-p.z,-p.y);
    return vec2(n.z>=0.0?p.x:-p.x,-p.y);
}''',1)
    old='    if (cimCrackStage >= 0 && cimCrackStage < 10) {'
    assert f.count(old)==1
    f=f.replace(old,'''    if (cimProjectedWidth > 0 && cimCrackStage >= 0 && cimCrackStage < 10) {
        ivec2 extent=textureSize(Sampler0,0);
        ivec2 p=ivec2(floor(texCoord0*vec2(extent)));
        ivec2 header=p+ivec2(2*cimProjectedWidth+160,0);
        if (all(greaterThanEqual(header,ivec2(0))) && all(lessThan(header,extent))) {
            ivec4 receipt=ivec4(round(texelFetch(Sampler0,header,0)*255.0));
            if (all(equal(receipt.ba,ivec2(173,251))) && receipt.r<cimProjectedWidth) {
                ivec2 origin=p-receipt.rg;
                ivec2 uv=ivec2(floor(fract(cimNativeDecalUV(cimProjectedPosition,cimProjectedNormal))*16.0));
                ivec2 q=origin+ivec2(2*cimProjectedWidth+16*cimCrackStage,0)+uv;
                if (all(greaterThanEqual(q,ivec2(0))) && all(lessThan(q,extent))) {
                    ivec4 mask=ivec4(round(texelFetch(Sampler0,q,0)*255.0));
                    if (all(equal(mask.gba,ivec3(19,241,255))) && (mask.r==0 || mask.r==61 || mask.r==155)) {
                        cimVertexColor.rgb *= 255.0/vec3(17.0,97.0+float(cimCrackStage),220.0+log2(float(cimProjectedWidth)));
                        if(mask.r!=0)cimCrackFactor=float(mask.r)*(2.0/255.0);
                    }
                }
            }
        }
    } else '''+old.strip(),1)
    return v.encode(),f.encode()

def build(base,source,looks,out):
    with ZipFile(base) as z,ZipFile(source) as src:
        manifest=json.loads(z.read('assets/cimhud/native-crack.json'))
        old=manifest['items'].copy();items=old.copy();world=set(manifest.get('worldProjected',[]))
        masks=[Image.open(io.BytesIO(src.read(f'assets/minecraft/textures/block/destroy_stage_{i}.png'))).convert('RGBA') for i in range(10)]
        if any(im.size!=(16,16) or any(a>=26 and (r!=g or r!=b or r not in (61,155)) for r,g,b,a in im.get_flattened_data()) for im in masks):raise ValueError('unexpected original crack material')
        candidates={}
        for line in looks.read_text().splitlines():
            if not line or line.startswith('#'):continue
            block,state,weight,item,rx,ry=line.split('\t');candidates[item]=block
        generated={};textures={};added={};reasons=collections.Counter()
        for item,b in sorted(candidates.items()):
            if item in old:continue
            try:
                definition=legacy.js(z,legacy.resource(item,'items','.json'))['model']
                if definition.get('type')!='minecraft:model' or definition.get('tints'):raise legacy.Gap('complex source model definition')
                model=definition['model'];es,faces=resolve(z,model)
            except (legacy.Gap,KeyError,ValueError,TypeError) as ex:reasons[str(ex)]+=1;continue
            h=hashlib.sha256(('world:'+model).encode()).hexdigest()[:20];prefix=f'cim-mining:crack/{h}/s';items[item]=prefix;world.add(item);added[item]=b
            if h in generated:continue
            mesh=json.loads(json.dumps(es));bindings={};widths=[]
            for i,res in enumerate(faces):
                for d,(uv,raw,w,hgt) in res.items():
                    key=hashlib.sha256(b'world:'+raw).hexdigest()[:20]
                    name='cim_'+str(i)+'_'+d;bindings[name]='cim-mining:block/world_crack/'+key
                    if key not in textures:textures[key]=legacy.png(packed(Image.open(io.BytesIO(raw)).convert('RGBA'),masks))
                    if w not in widths:widths.append(w)
                    W,H=dims(w,hgt);u,v,U,V=uv
                    mesh[i]['faces'][d].update(texture='#'+name,uv=[((16+u)*w)/W,v*hgt/H,((16+U)*w)/W,V*hgt/H],tintindex=widths.index(w))
            generated[h]=({'parent':model,'textures':bindings,'elements':mesh},widths)
        vs='assets/minecraft/shaders/core/item.vsh';fs='assets/minecraft/shaders/core/item.fsh';v,f=shader_patch(z.read(vs).decode(),z.read(fs).decode())
        dump=lambda x:json.dumps(x,separators=(',',':'))
        if not added:raise ValueError('no eligible new models')
        with ZipFile(out,'w',ZIP_DEFLATED) as w:
            for info in z.infolist():
                if info.filename in (vs,fs,'assets/cimhud/native-crack.json'):continue
                w.writestr(info,z.read(info))
            for key,raw in textures.items():w.writestr(f'assets/cim-mining/textures/block/world_crack/{key}.png',raw)
            for key,(mesh,widths) in generated.items():
                path=f'crack/{key}/mesh';w.writestr(f'assets/cim-mining/models/{path}.json',dump(mesh))
                for i in range(10):
                    name=f'crack/{key}/s{i}'
                    tints=[{'type':'minecraft:constant','value':(255<<24|17<<16|(97+i)<<8|(220+int(math.log2(width))))-2**32} for width in widths]
                    w.writestr(f'assets/cim-mining/items/{name}.json',dump({'model':{'type':'minecraft:model','model':'cim-mining:'+path,'tints':tints}}))
            w.writestr(vs,v);w.writestr(fs,f);w.writestr('assets/cimhud/native-crack.json',dump({'version':1,'items':items,'worldProjected':sorted(world)}))
        return {'old_variants':len(old),'new_variants':len(added),'unique_meshes':len(generated),'new_materials':len(textures),'schematic_table':[k for k,b in added.items() if b=='create:schematic_table'],'withheld':dict(reasons),'native_verified':False}
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    for n in ('base','source','looks','output'):p.add_argument(n,type=Path)
    a=p.parse_args()
    if a.base.resolve()==a.output.resolve():raise ValueError('separate output required')
    print(json.dumps(build(a.base,a.source,a.looks,a.output),indent=2))
