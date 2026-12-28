#!/usr/bin/env python3
"""Translate observed native GUI resource triangles for an arbitrary menu.

The manifest is an explicit proof gate: only matching captured live menu
identity, slot geometry, inventory state and hovered slot may select an effect.
No rendered screenshot or generated UI image is an input.
"""
import argparse
import collections
import hashlib
import io
import json
import math
from pathlib import Path
import struct
import zipfile
from PIL import Image
from importlib.machinery import SourceFileLoader

native_project=SourceFileLoader('native_draw_projection',str(Path(__file__).with_name('build-native-primitive-postfx.py'))).load_module().projected_shadow

def project(vertices,transform,width,height):
    projected=native_project(vertices,transform,width,height)
    if 'framebuffer' not in transform:return projected
    fw,fh=transform['framebuffer'];x,y,w,h=transform['viewport']
    return [[(x+v[0]*w/width)*width/fw,(fh-y-h+v[1]*h/height)*height/fh,*v[2:]]for v in projected]

def native_clip(transform,state,width,height):
    vx,vy,vw,vh=transform['viewport'];fw,fh=transform.get('framebuffer',[vw,vh]);
    clip=[vx*width/fw,(fh-vy-vh)*height/fh,(vx+vw)*width/fw,(fh-vy)*height/fh] if 'framebuffer'in transform else [0.,0.,float(width),float(height)]
    if state['scissor']:
        x,y,w,h=state['scissorBox']
        region=[x*width/fw,(fh-y-h)*height/fh,(x+w)*width/fw,(fh-y)*height/fh] if 'framebuffer'in transform else [(x-vx)*width/vw,(vy+vh-y-h)*height/vh,(x+w-vx)*width/vw,(vy+vh-y)*height/vh]
        clip=[max(clip[0],region[0]),max(clip[1],region[1]),min(clip[2],region[2]),min(clip[3],region[3])]
    return clip

def clear_batch(clear):
    x,y,w,h=clear['box'];fw,fh=clear['framebuffer'];top=fh-y-h;z=2*clear['depth']-1
    return {'order':clear['order'],'mode':'QUADS','vertices':[[x,top,z,0,0,0,0],[x,top+h,z,0,0,0,0],[x+w,top+h,z,0,0,0,0],[x+w,top,z,0,0,0,0]],'drawTransform':{'modelView':[1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1],'projection':[2/fw,0,0,0,0,-2/fh,0,0,0,0,1,0,-1,1,0,1],'viewport':[0,0,fw,fh],'framebuffer':[fw,fh]},'drawState':{'scissor':False,'depthMask':True,'depthFunc':515,'blendDstAlpha':0},'shaderColor':[1,1,1,1],'blend':False,'depthTest':False}

def u(n):return struct.pack('<I',n)
def f(n):
    if not math.isfinite(n):raise ValueError('invalid native scalar')
    return struct.pack('<f',n)
def rgba(n):
    if len(n)!=4 or any(int(v)!=v or not 0<=v<=255 for v in n):raise ValueError('invalid source RGBA')
    return bytes(int(v) for v in n)

def paint_page(source,page,kind):
    if page['internalFormat'] not in (6408,32856) or page['swizzle']!=[6403,6404,6405,6406] or page['minFilter']!=9728 or page['magFilter']!=9728:
        raise ValueError('unsupported source texture sampling')
    w,h=page['width'],page['height'];sha=page['sha256']
    folder='native-font-pages' if kind==3 else 'native-item-sprites' if kind in (4,5,6,7,8,9,10) else 'native-gui-textures'
    data=source.with_name(folder).joinpath(sha+'.rgba').read_bytes()
    if len(data)!=w*h*4 or hashlib.sha256(data).hexdigest()!=sha:raise ValueError('source texture hash mismatch')
    wrap=0
    if kind not in (3,4,5,6,7,8,9,10):
        for bit,key in enumerate(('wrapS','wrapT')):
            if page[key]==10497:wrap|=1<<bit
            elif page[key]!=33071:raise ValueError('unsupported source wrap mode')
    return sha,w,h,data,wrap

def batches(row, separate_draw_orders=()):
    d=row['nativeGuiDraws'];text=d['textMeshReceipt'];tex=d['textureMeshReceipt']
    if d['overflow'] or d['primitiveOverflow'] or d['textOverflow'] or text['gaps'] or tex['gaps'] or not text['enabled'] or not tex['enabled']:
        raise ValueError('source GUI receipt contains unsupported draw gaps')
    # Screen post occurs before the engine's final native buffer flush.
    # Reject translated text whose actual geometry is missing; a background-only
    # tooltip cannot masquerade as a supported state.
    mesh_z=[v[2] for b in text['batches'] for v in b['vertices']]
    for t in d['textDraws']:
        z=t['matrix'][14]
        if abs(z)>1 and any(not chr(g['codepoint']).isspace() for g in t['glyphs']) and not any(abs(m-z)<0.2 for m in mesh_z):
            raise ValueError('native deferred text was not uploaded before capture boundary')
    result=[(0,b)for b in d['primitives']]+[(3,b)for b in text['batches']]
    result += [(1 if b['shader']=='position_tex' else 2,b)for b in tex['batches']]
    item=d.get('itemBufferReceipt',{})
    item_batches=item.get('batches',[])
    if d['draws']:
        if item.get('gaps') or item.get('buffers')!=len(item_batches) or not item_batches:
            raise ValueError('native source item draw gap')
        models=row.get('nativeGuiItemMeshes',[])
        if len(models)!=len(d['draws']) or any('gap'in m or m['actual']['geometry']['status']!='captured' for m in models):
            raise ValueError('native source item model proof incomplete')
        if sum(m['actual']['geometry']['quads'] for m in models)!=sum(len(b['quads'])for b in item_batches):
            raise ValueError('source item model vs buffer quad count differs')
    elif item_batches:raise ValueError('unassociated native item buffer')
    original_orders=[b['order']for _,b in result]+[b['order']for b in item_batches]
    all_orders=original_orders+list(separate_draw_orders)
    if len(set(all_orders))!=len(all_orders) or sum(tex['formats'].values())!=len(all_orders):
        raise ValueError('native draw order or format coverage mismatch')
    for b in item_batches:
        if (b['shader'] not in ('rendertype_entity_translucent_cull','rendertype_entity_cutout') or not b['cull'] or b['cullMode']!=1029 or b['frontFace']!=2305
            or not math.isfinite(float(b['fogStart'])) and float(b['fogStart'])!=float('inf')):
            raise ValueError('unsupported native item shader state')
        if float(b['fogColor'][3])!=0.0 and any(math.sqrt(sum(v[i]*v[i] for i in range(3)))>float(b['fogStart'])for q in b['quads']for v in q['vertices']):
            raise ValueError('native item fog must be translated')
        kind=5 if b['shader']=='rendertype_entity_cutout' else 4
        # Native 1.21.1 OverlayTexture constructor sets white row V=10,
        # U=0, alpha=255 (NO_OVERLAY). Only that actual source UV1 is
        # currently translated; other overlays remain explicit gaps.
        if kind==5 and any(v[18:20]!=[0,10]for q in b['quads']for v in q['vertices']):raise ValueError('nonidentity native cutout overlay')
        for sub,q in enumerate(b['quads']):result.append((kind,{**b,'subOrder':sub,'page':q['page'],'vertices':q['vertices']}))
    cached=d.get('cachedMeshReceipt',{})
    if cached.get('enabled'):
        if cached['gaps'] or cached['draws']!=len(cached['batches']) or cached['triangles']!=sum(len(b['triangles'])for b in cached['batches']):raise ValueError('native cached draw receipt incomplete')
        cached_orders=[x['order']for x in cached['batches']]+[x['order']for x in cached['clears']]
        if len(set(original_orders+cached_orders))!=len(original_orders+cached_orders):raise ValueError('native cached draw order overlap')
        for b in cached['batches']:
            kind={'rendertype_solid':7,'rendertype_cutout':8,'rendertype_cutout_mipped':9,'rendertype_translucent':10}.get(b['shader'])
            if kind is None or b['samplerMin']!=9728 or b['samplerMag']!=9728 or b['fogColor'][3]!=0 or (b['cull'] and (b['cullMode']!=1029 or b['frontFace']!=2305)):
                raise ValueError('unsupported native cached material')
            light=bytes.fromhex(b['lightmapRGBA']);filter0=b['lightmapFilter']
            if len(light)!=1024 or filter0 not in (9728,9729):raise ValueError('unsupported cached native lightmap')
            def sampled(u,v):
                x=min(15.5,max(.5,u/16))-.5;y=min(15.5,max(.5,v/16))-.5;a=math.floor(x);bb=math.floor(y);fx=x-a;fy=y-bb
                if filter0==9728:return [light[(min(15,math.floor(y+.5))*16+min(15,math.floor(x+.5)))*4+c]/255 for c in range(4)]
                def at(xx,yy,c):return light[(min(15,yy)*16+min(15,xx))*4+c]/255
                return [(at(a,bb,c)*(1-fx)+at(a+1,bb,c)*fx)*(1-fy)+(at(a,bb+1,c)*(1-fx)+at(a+1,bb+1,c)*fx)*fy for c in range(4)]
            for i,t in enumerate(b['triangles']):
                if any(max(abs(x-y)for x,y in zip(sampled(v[9],v[10]),v[11:15]))>1e-6 for v in t['vertices']):raise ValueError('cached scene lightmap sample differs from native texture')
                # Preserve exact raw source texture in receipt; unused lightmap
                # texels may animate without changing any sampled vertex.
                effective={k:v for k,v in b.items() if k not in ('lightmapRGBA','triangles')}
                result.append((kind,{**effective,'subOrder':i,'page':t['page'],'vertices':t['vertices'],'mode':'TRIANGLES'}))
        for clear in cached['clears']:result.append((11,clear_batch(clear)))
    result.sort(key=lambda t:(t[1]['order'],t[1].get('subOrder',0)))
    return result

def crosshair_mask(jar):
    with zipfile.ZipFile(jar)as z:raw=z.read('assets/minecraft/textures/gui/sprites/hud/crosshair.png')
    img=Image.open(io.BytesIO(raw)).convert('RGBA');w,h=img.size
    if (w,h)!=(15,15) or any(px not in ((0,0,0,0),(255,255,255,255))for px in (img.getpixel((x,y))for y in range(h)for x in range(w))):
        raise ValueError('native crosshair is not a binary invert mask')
    mask=[sum(1<<x for x in range(w)if img.getpixel((x,y))[3])for y in range(h)]
    return {'size':[w,h],'rows':mask,'sha256':hashlib.sha256(raw).hexdigest(),'scope':'expected first-person native HUD, matching GUI dimensions'}

def encode_draw_sequence(sequence,sources,allpages,width,height,tile_size):
    """Shared native GPU resource geometry transport for verified draw sequences."""
    # Pack original resource pages by shelf. Alpha is pasted without blending.
    positions={};aw=2048;px=py=rh=0
    for sha,(w,h,data)in sorted(allpages.items(),key=lambda kv:(-kv[1][1],-kv[1][0],kv[0])):
        if w>aw:raise ValueError('source resource exceeds atlas width')
        if px+w>aw:py+=rh;px=rh=0
        positions[sha]=(px,py,w,h);px+=w;rh=max(rh,h)
    ah=py+rh
    if ah<1 or ah>4096:raise ValueError('source texture atlas extent')
    atlas=Image.new('RGBA',(aw,ah))
    for sha,(w,h,raw)in allpages.items():
        x,y,_,_=positions[sha];atlas.paste(Image.frombytes('RGBA',(w,h),raw),(x,y))
        assert atlas.crop((x,y,x+w,y+h)).tobytes()==raw
    texture_png=io.BytesIO();atlas.save(texture_png,format='PNG')
    cols,rows=math.ceil(width/tile_size),math.ceil(height/tile_size)
    words=[];triangles={};bins={};observations=0;peak=0;tables=[]
    def append(block):o=len(words);words.extend(block);return o
    for row,draws in sequence:
        tile=[[]for _ in range(cols*rows)]
        for kind,b in draws:
            ds=b['drawState'];flags=(int(b['depthTest']) | int(ds['depthMask'])<<1 | int(b['blend'])<<2 | int(ds['blendDstAlpha']==0)<<3 | kind<<4)
            if b['mode'] not in ('QUADS','TRIANGLES') or len(b['vertices'])%(4 if b['mode']=='QUADS' else 3) or (b['depthTest'] and ds['depthFunc']!=515):raise ValueError('unsupported native geometry/depth')
            if b['blend'] and (ds['blendSrcRGB'],ds['blendDstRGB'],ds['blendSrcAlpha'],ds['blendDstAlpha']) not in [(770,771,1,0),(770,771,1,771)]:raise ValueError('unsupported native blend state')
            clip=native_clip(b['drawTransform'],ds,width,height)
            v=project(b['vertices'],b['drawTransform'],width,height)
            rect=(0,0,1,1);wrap=0
            if kind not in (0,11):
                sha,_,_,_,wrap=paint_page(sources[row['_run']],b['page'],kind);rect=positions[sha]
            stride=4 if b['mode']=='QUADS' else 3
            for i in range(0,len(v),stride):
                quad=v[i:i+stride]
                for order in ([(0,1,2),(2,3,0)] if stride==4 else [(0,1,2)]):
                    corners=[quad[j]for j in order];payload=[u(flags)]
                    for vert in corners:
                        uv=vert[7:9] if kind not in (0,11) else (0.,0.)
                        light=vert[11:15] if kind in (3,4,5,6) else (255,255,255,255)
                        payload.extend([f(vert[0]),f(vert[1]),f(vert[2]),rgba(vert[3:7]),f(uv[0]),f(uv[1]),rgba(light)])
                    payload.extend(f(c)for c in clip);payload.extend(u(c)for c in rect);payload.append(u(wrap));payload.extend(f(c)for c in b['shaderColor'])
                    if kind in (4,5):
                        payload.extend(f(c)for vertex in corners for c in vertex[15:18])
                        payload.extend(f(c)for direction in b['lightDirections']for c in direction)
                    if kind in (7,8,9,10):
                        payload.extend(f(c)for vertex in corners for c in vertex[11:15]);payload.append(u(int(b['cull'])))
                    key=b''.join(payload);observations+=1
                    if key not in triangles:triangles[key]=append(payload)
                    address=triangles[key]
                    x1=max(0,math.floor(max(clip[0],min(v[0]for v in corners))/tile_size));x2=min(cols-1,math.floor(min(clip[2],max(v[0]for v in corners))/tile_size))
                    y1=max(0,math.floor(max(clip[1],min(v[1]for v in corners))/tile_size));y2=min(rows-1,math.floor(min(clip[3],max(v[1]for v in corners))/tile_size))
                    for yy in range(y1,y2+1):
                        for xx in range(x1,x2+1):tile[yy*cols+xx].append(address)
        table=[]
        for hits in tile:
            key=tuple(hits);peak=max(peak,len(hits))
            if len(hits)>128:raise ValueError(f'native tile capacity {len(hits)} at size {tile_size} cell {len(table)}')
            if key not in bins:bins[key]=append([u(len(hits)),*(u(i)for i in hits)])
            table.append(bins[key])
        tables.append(append([u(i)for i in table]))
    if len(words)>=2**24:raise ValueError('native data texture index precision')
    dw=1024;dh=math.ceil(len(words)/dw);raw=b''.join(words)+b'\0'*(dw*dh*4-len(words)*4);page=io.BytesIO();Image.frombytes('RGBA',(dw,dh),raw).save(page,format='PNG')
    if Image.open(io.BytesIO(page.getvalue())).tobytes()!=raw:raise ValueError('native geometry bytes differ')
    return dict(data=page.getvalue(),textures=texture_png.getvalue(),geometry_dimensions=[dw,dh],texture_dimensions=[aw,ah],tables=tables,cols=cols,rows=rows,observations=observations,unique_triangles=len(triangles),peak=peak)

def build(source,basepack,outpack,report,additional=(),crosshair_jar=None,standalone=False,tile_size=16,native_blur_jar=None):
    if tile_size not in (2,4,8,16,32):raise ValueError("unsupported native tile size")
    frames=[];sources=[source,*additional];menu=screen=None
    for run,path in enumerate(sources):
        rows=[json.loads(line)for line in path.read_text().splitlines()]
        observed=[r for r in rows if r['type']=='frame'];op=rows[0];end=rows[-1]
        if not observed or op['type']!='open' or end.get('frames')!=len(observed):raise ValueError('source coverage incomplete')
        if menu is None:menu=op['menu'];screen=op['screen']
        elif (menu,screen)!=(op['menu'],op['screen']):raise ValueError('source menu identity changed')
        for f0 in observed:f0['_run']=run;frames.append(f0)
    screen_state=None;observed_frame_count=len(frames);stable_frames=None
    if standalone:
        if menu or not screen or additional:raise ValueError('standalone source must be a single real noncontainer screen')
        screen_state=frames[0].get('nativeScreenState');
        if not screen_state or 'providerGap'in screen_state or any(f.get('nativeScreenState')!=screen_state for f in frames):raise ValueError('standalone native state identity changed')
        # A stable document view is a state, not a fabricated still. Require
        # repeated identical actual geometry/resource batches before serving;
        # alternate observed frames remain outside this first static profile.
        signatures=collections.Counter();indexed=[]
        for f0 in frames:
            bs=batches(f0);signature=hashlib.sha256(json.dumps(bs,sort_keys=True,separators=(',',':')).encode()).hexdigest()
            signatures[signature]+=1;indexed.append((signature,f0))
        sig,stable_frames=signatures.most_common(1)[0]
        if stable_frames<3:raise ValueError('native screen is not stable; requires animated transport')
        frames=[f0 for h,f0 in indexed if h==sig]
        menu='screen:'+hashlib.sha256(json.dumps(screen_state,sort_keys=True,separators=(',',':')).encode()).hexdigest()[:24]
        for f0 in frames:
            f0['menu']=menu;f0['slots']=[];f0['guiOrigin']=[0,0];f0['hoveredSlot']=-1
    width,height=frames[0]['guiWidth'],frames[0]['guiHeight'];origin=frames[0]['guiOrigin']
    if not menu or not screen:raise ValueError('source menu identity missing')
    def slotmap(row):return [(s['index'],s['x'],s['y'],s['active'])for s in row['slots']]
    slots=slotmap(frames[0]);byidx={s[0]:s for s in slots}
    # The source live menu identity is distinct from a mod-specific layout API.
    # Old receipts retain their declarative fallback; new source profiles can
    # be matched directly against verified authority-side native slot identity.
    def raw_identity(row):
        if 'menuClass' not in row or not all('slotClass' in x and 'owner' in x for x in row['slots']):return None
        return {'menuClass':row['menuClass'],'slots':[[x['index'],x['slot'],x['owner'],x['slotClass']]for x in row['slots']if x['active']]}
    identity=raw_identity(frames[0])
    if identity is not None and (len(identity['slots'])!=len(slots) or any(raw_identity(r)!=identity for r in frames)):
        raise ValueError('native source identity changed or inactive slots require a separate profile')

    selected={};allpages={};counts=collections.Counter();observed_hover=set()
    for row in frames:
        if row['menu']!=menu or row['screen']!=screen or [row['guiWidth'],row['guiHeight']]!=[width,height] or row['guiOrigin']!=origin or slotmap(row)!=slots:
            raise ValueError('native layout changed; separate profiles required')
        if 'hoveredSlot' not in row:raise ValueError('actual native hover receipt absent')
        hovered=row['hoveredSlot'];observed_hover.add(hovered)
        # Empty stacks have no component patch; any occupied state needs the
        # exact observed native codec JSON (not merely the item registry ID).
        if any(s['count'] and 'components' not in s for s in row['slots']):continue
        carried=row.get('carried',{'item':'minecraft:air','count':0,'components':{}})
        if carried['count'] and 'components' not in carried:continue
        state=tuple((s['index'],s['item'],s['count'],json.dumps(s.get('components',{}),sort_keys=True,separators=(',',':')))for s in row['slots'])
        carry=(carried['item'],carried['count'],json.dumps(carried.get('components',{}),sort_keys=True,separators=(',',':')))
        if hovered!=-1 and hovered not in byidx:continue
        # Item tooltip and carried object positions depend on the exact native
        # source pointer. Never reuse their coordinates for an unobserved pointer.
        sensitive=carry[1]!=0 or any(s[0]==hovered and s[2]>0 for s in state)
        mouse=tuple(row['nativeGuiDraws']['mouse']) if sensitive else None
        widgets=row.get('nativeChrome',{}).get('widgets',[])
        if not standalone and any(w.get('hovered') for w in widgets):continue
        try:draws=batches(row)
        except ValueError:continue
        candidate=(hovered,state,carry,mouse)
        if candidate in selected:continue
        selected[candidate]=(row,draws)
        for kind,b in draws:
            if kind not in (0,11):
                sha,w,h,data,wrap=paint_page(sources[row['_run']],b['page'],kind);allpages[sha]=(w,h,data)
            counts[kind]+=1
    if not selected or -1 not in {k[0]for k in selected}:raise ValueError('no source empty pointer baseline')
    encoded=encode_draw_sequence(list(selected.values()),sources,allpages,width,height,tile_size)
    prefix='surface/'+hashlib.sha256(menu.encode()).hexdigest()[:16]
    tables=[]
    for idx,((hover,state,carry,mouse),(row,draws)) in enumerate(selected.items()):
        effect=f'c-imagine:{prefix}/frame_{idx:04d}'
        tables.append({'hoveredSlot':hover,'slots':[[s[0],s[1],s[2],json.loads(s[3])]for s in state],'carried':[carry[0],carry[1],json.loads(carry[2])],'mouse':mouse,'effect':effect,'frameTable':encoded['tables'][idx],'sourceSample':row['sample'],'sourceRun':row['_run']})
    dw,dh=encoded['geometry_dimensions'];aw,ah=encoded['texture_dimensions'];cols,rows=encoded['cols'],encoded['rows']
    with zipfile.ZipFile(basepack)as z:entries={i.filename:z.read(i)for i in z.infolist()if not i.is_dir()}
    old=dict(entries);data_name=prefix.replace('/','_')+'_geometry';tex_name=prefix.replace('/','_')+'_resources'
    manifest_path='assets/cimhud/native-screens.json' if standalone else 'assets/cimhud/native-surfaces.json'
    try:manifest=json.loads(entries[manifest_path])
    except KeyError:manifest=[]
    if any(p['menu']==menu for p in manifest):raise ValueError('surface registered twice')
    observed_widgets=[w for w in frames[0]['nativeChrome']['widgets'] if w.get('visible') and w.get('active')]
    widgets=[w['bounds'] for w in observed_widgets]
    profile={'menu':menu,'screen':screen,'gui':[width,height],'origin':origin,'slots':[list(s)for s in slots],'widgets':widgets,'widgetIdentities':[{k:w[k]for k in ('ordinal','class','bounds')}for w in observed_widgets],'states':tables,'tileSize':tile_size}
    if identity is not None:profile['nativeIdentity']=identity
    if standalone:profile['nativeScreenState']=screen_state;profile['observedFrames']=observed_frame_count;profile['stableFrames']=stable_frames;profile['sourceMouse']=frames[0]['nativeGuiDraws']['mouse']
    cancellation=crosshair_mask(crosshair_jar) if crosshair_jar else None
    if cancellation:
        viewport=frames[0]['nativeGuiDraws']['primitives'][0]['drawTransform']['viewport']
        physical=viewport[2:4];scale=round(physical[1]/height)
        if scale<1 or [math.ceil(x/scale)for x in physical]!=[width,height]:raise ValueError('native crosshair scale cannot be certified')
        cancellation['guiScale']=scale;cancellation['sourceFramebuffer']=physical
        profile['crosshairCompensation']=cancellation
    blur_chain=None
    if native_blur_jar:
        if not standalone:raise ValueError('native background blur must be source-screen scoped')
        with zipfile.ZipFile(native_blur_jar)as z:blur_bytes=z.read('assets/minecraft/post_effect/blur.json')
        blur_chain=json.loads(blur_bytes)
        if not blur_chain['passes'] or any(p['fragment_shader']!='minecraft:post/box_blur'for p in blur_chain['passes']):raise ValueError('unexpected native blur chain')
        profile['nativeBackgroundBlur']={'source':'original vanilla target blur chain','sha256':hashlib.sha256(blur_bytes).hexdigest(),'passes':len(blur_chain['passes'])}

    manifest.append(profile)
    entries[manifest_path]=json.dumps(manifest,separators=(',',':')).encode()
    entries[f'assets/c-imagine/textures/effect/{data_name}.png']=encoded['data'];entries[f'assets/c-imagine/textures/effect/{tex_name}.png']=encoded['textures']
    shader_name=('menu_surface_crosshair' if cancellation else 'menu_surface')+(f'_t{tile_size}' if tile_size!=16 else '')
    shader=Path(__file__).with_name('ponder-postfx').joinpath('menu_surface.fsh').read_text().replace('floor(gui/16.0)',f'floor(gui/{tile_size}.0)')
    if cancellation:
        pattern=','.join(str(v)+'u'for v in cancellation['rows'])
        hook='''    // Stock native crosshair is an opaque binary-white INVERT sprite.
    // Pre-invert the same original mask only inside this modal effect.
    // The following native HUD invert restores the intended scene pixels.
    const uint crosshairRows[15]=uint[15](MASK);
    // Native HUD vertices snap to physical GUI-scale pixels, not the
    // normalized source projection (e.g. 427 logical x 1280 physical).
    const int nativeScale=SCALE;
    ivec2 nativeGui=(rawSize+nativeScale-1)/nativeScale;
    ivec2 q=ivec2(xy.x,rawSize.y-1-xy.y)/nativeScale-(nativeGui-ivec2(15))/2;
    if(q.x>=0&&q.x<15&&q.y>=0&&q.y<15&&((crosshairRows[q.y]>>uint(q.x))&1u)!=0u)result.rgb=vec3(1.0)-result.rgb;
'''.replace('MASK',pattern).replace('SCALE',str(cancellation['guiScale']))
        assert shader.count('    fragColor=result;')==1
        shader=shader.replace('    fragColor=result;',hook+'    fragColor=result;')
    entries[f'assets/c-imagine/shaders/post/{shader_name}.fsh']=shader.encode()
    # A single main color copy and the source-specific primitive/texture raster pass.
    # Keep vanilla main target and do not touch global shader or texture assets.
    template=json.loads(entries['assets/c-imagine/post_effect/ponder_menu.json'])
    copy=json.loads(json.dumps(template['passes'][-1]));copy['inputs'][0]['target']='minecraft:main';copy['output']='surface_raw'
    def uni(n,k,v):return {'name':n,'type':k,'value':v}
    for frame in tables:
        pass2={'vertex_shader':'minecraft:core/screenquad','fragment_shader':'c-imagine:post/'+shader_name,'inputs':[{'sampler_name':'Raw','target':'surface_raw'},
                 {'sampler_name':'Geometry','location':'c-imagine:'+data_name,'width':dw,'height':dh},
                 {'sampler_name':'Resource','location':'c-imagine:'+tex_name,'width':aw,'height':ah}],'output':'minecraft:main',
                 'uniforms':{'SurfaceConfig':[uni('GuiSize','vec2',[float(width),float(height)]),uni('FrameTable','float',float(frame['frameTable'])),uni('TileCols','float',float(cols)),uni('TileRows','float',float(rows))]}}
        chain={'targets':{'surface_raw':{}},'passes':[copy,pass2]}
        if blur_chain:chain={'targets':{**blur_chain['targets'],**chain['targets']},'passes':[*blur_chain['passes'],*chain['passes']]}
        key='assets/c-imagine/post_effect/'+frame['effect'].split(':',1)[1]+'.json'
        if key in entries:raise ValueError('surface effect collision')
        entries[key]=json.dumps(chain,separators=(',',':')).encode()
    for k,v in old.items():
        if k not in ('assets/cimhud/native-surfaces.json','assets/cimhud/native-screens.json','assets/c-imagine/shaders/post/menu_surface.fsh','assets/c-imagine/shaders/post/menu_surface_crosshair.fsh') and entries[k]!=v:raise ValueError('base pack changed')
    with zipfile.ZipFile(outpack,'w',compression=zipfile.ZIP_DEFLATED)as z:
        for k,v in sorted(entries.items()):z.writestr(k,v)
    result={'menu':menu,'actual_source_frames':len(frames),'observed_hover_slots':sorted(observed_hover),'gated_states':len(tables),'actual_selected_source_draws':dict(counts),'original_texture_pages':len(allpages),'native_triangle_observations':encoded['observations'],'unique_triangles':encoded['unique_triangles'],'max_tile_triangles':encoded['peak'],'geometry_dimensions':[dw,dh],'texture_dimensions':[aw,ah],'target_render_verified':False}
    if standalone:result.update({'nativeScreenState':screen_state,'totalActualSourceFrames':observed_frame_count,'stableFrames':stable_frames})
    report.write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))

if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--standalone-screen',action='store_true');p.add_argument('--native-background-blur-from',type=Path);p.add_argument('--tile-size',type=int,default=16);p.add_argument('--cancel-crosshair-from',type=Path);p.add_argument('--additional-source',type=Path,action='append',default=[])
    for n in ('source','basepack','outpack','report'):p.add_argument(n,type=Path)
    a=p.parse_args();build(a.source,a.basepack,a.outpack,a.report,a.additional_source,a.cancel_crosshair_from,a.standalone_screen,a.tile_size,a.native_background_blur_from)
