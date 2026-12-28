#!/usr/bin/env python3
"""Translate the native Ponder foreground GUI draw sequence into the shared
screen-space compositor. The world scene / shadow pass remains independent.
No rendered source frames are consumed: only native draw receipts and resource bytes.
This viewport-specific proof must not be used for unobserved menu layouts.
"""
import argparse
import collections
import importlib.machinery
import json
import math
from pathlib import Path
import zipfile

ROOT=Path(__file__).parent
surf=importlib.machinery.SourceFileLoader('native_surface',str(ROOT/'build-native-surface-postfx.py')).load_module()
prim=importlib.machinery.SourceFileLoader('native_primitive',str(ROOT/'build-native-primitive-postfx.py')).load_module()

def build(source,previous,base,out,receipt,report):
    work=report.parent;work.mkdir(parents=True,exist_ok=True)
    headers=[];old={}
    for line in previous.open():
        r=json.loads(line)
        if r['type']=='frame':old[r['sample']]={k:r[k] for k in ('scene','tick','title','nativePrimitiveEffect')}
        else:headers.append(r)
    if not any(r['type']=='index' for r in headers):raise ValueError('missing native tutorial index')
    sequence=[];pages={};particle_sequence=[];particle_pages={};counts=collections.Counter();dims=None;scene_particle_quads=0;scene_particle_frames=0
    shadow=work/'native-shadow-only.jsonl';target=work/'native-target-uncomposed.jsonl';clean=work/'native-ui-base.zip';under=work/'native-shadow-pack.zip';staged=work/'native-target-shadow.jsonl'
    with shadow.open('w')as sh,target.open('w')as tg:
        for r in headers:
            if r['type']!='end':tg.write(json.dumps(r,separators=(',',':'))+'\n')
        for line in source.open():
            r=json.loads(line)
            if r['type']=='end':
                if r.get('ticks')!=len(sequence):raise ValueError('incomplete source timeline')
                tg.write(json.dumps(r)+'\n');continue
            if r['type']!='frame':continue
            a=old.pop(r['sample']);
            if any(r[k]!=a[k]for k in ('scene','tick','title')):raise ValueError('scene timeline mismatch')
            view=r['guiWidth'],r['guiHeight']
            if dims is None:dims=view
            if view!=dims:raise ValueError('multiple viewport profiles require separate effects')
            if not r['complete']:raise ValueError('source scene receipt incomplete')
            d=r['nativeGuiDraws'];cached=d.pop('cachedMeshReceipt');
            if cached['gaps'] or cached['draws']!=len(cached['batches']):raise ValueError('native scene draw gaps')
            # Native scene shadow volumes follow the cached world draw and
            # precede the actual foreground GUI. Preserve their separate depth
            # relation to world geometry, rather than painting over it.
            shadows=[b for b in d['primitives']if max(v[2]for v in b['vertices'])<0]
            if not shadows:raise ValueError('no native scene shadow boundary')
            boundary=max(b['order']for b in shadows)
            if any(b['order']>=boundary for b in cached['batches']):raise ValueError('native scene/foreground order changed')
            particles=d['particleMeshReceipt'];orders=[b['order']for b in particles['batches']]
            if not particles['enabled'] or particles['gaps'] or particles['buffers']!=len(orders) or particles['vertices']!=sum(4*len(b['quads'])for b in particles['batches']):raise ValueError('incomplete native scene particle receipts')
            if any(order>=boundary for order in orders):raise ValueError('native particle outside scene layer')
            # Source Ponder particle meshes occur between genuine scene draws.
            # Their native ModelView agrees with Ponder scene space except for
            # the projection's Z translation. Reuse actual scene depth in the
            # target instead of placing particles in front of every block.
            scene_particle_quads+=particles['vertices']//4;scene_particle_frames+=bool(orders)
            pd=[]
            mat=r['nativeGuiTransform'];w0,h0=view
            for b in particles['batches']:
                mv=b['drawTransform']['modelView']
                if any(abs(x-y)>1e-5 for j,(x,y)in enumerate(zip(mat,mv)) if j!=14) or abs((mv[14]-mat[14])+11800)>0.01:
                    raise ValueError('native particle model-view differs from observed scene space')
                if b['shader']!='particle' or not b['cull'] or b['cullMode']!=1029 or b['frontFace']!=2305 or float(b['fogStart'])<1e6 or not b['depthTest'] or not b['drawState']['depthMask']:
                    raise ValueError('unsupported native scene particle shader state')
                for j,q in enumerate(b['quads']):
                    sha,w,h,data,_=surf.paint_page(source,q['page'],6);particle_pages[sha]=(w,h,data)
                    vertices=[]
                    for v in q['vertices']:
                        # Preserve the actual projected x/y and GUI-space native Z.
                        x,y,z=v[:3];native=[mat[i]*x+mat[4+i]*y+mat[8+i]*z+mat[12+i]for i in range(3)]
                        vertices.append([*native,*v[3:]])
                    trans={'modelView':[1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1], 'projection':[2/w0,0,0,0,0,-2/h0,0,0,0,0,1,0,-1,1,0,1], 'viewport':[0,0,w0,h0]}
                    pd.append((6,{**b,'subOrder':j,'page':q['page'],'vertices':vertices,'drawTransform':trans}))
            particle_sequence.append(({'_run':0,'sample':r['sample']},pd))
            draws=surf.batches(r, separate_draw_orders=orders)
            ui=[(kind,b)for kind,b in draws if b['order']>boundary]
            if not ui or any(kind in (4,5)and b['order']<=boundary for kind,b in draws):raise ValueError('native GUI item draw outside foreground')
            for kind,b in ui:
                if kind not in (0,11):
                    sha,w,h,data,_=surf.paint_page(source,b['page'],kind);pages[sha]=(w,h,data)
                counts[kind]+=1
            sequence.append(({'_run':0,'sample':r['sample']},ui))
            light={k:r[k]for k in ('type','sample','scene','tick','title','guiWidth','guiHeight','nativeGuiTransform','nativeProjectionBasis')}
            light['nativeGuiDraws']={'status':d['status'],'primitiveOverflow':d['primitiveOverflow'],'primitives':shadows}
            sh.write(json.dumps(light,separators=(',',':'))+'\n')
            r.pop('nativeGuiDraws');r['nativeTextMeshes']=True;r['nativeScreenPostfx']=True
            tg.write(json.dumps(r,separators=(',',':'))+'\n')
    if old or not sequence:raise ValueError('unmatched native timeline')
    with zipfile.ZipFile(base)as z,zipfile.ZipFile(clean,'w',zipfile.ZIP_DEFLATED)as dst:
        final=json.loads(z.read('assets/c-imagine/post_effect/ponder_ui/frame_0001.json'))['passes'][-1]
        if final['fragment_shader']!='c-imagine:post/ponder_crosshair_auto':raise ValueError('missing proven native HUD correction')
        for i in z.infolist():
            if i.filename.startswith('assets/c-imagine/post_effect/ponder_ui/frame_') or i.filename in ('assets/c-imagine/textures/effect/ponder_primitives.png','assets/c-imagine/shaders/post/menu_primitives.fsh'):continue
            dst.writestr(i,z.read(i))
    prim.build(shadow,clean,target,under,staged,work/'shadow-report.json',2048.,True,False)
    encoded=surf.encode_draw_sequence(sequence,[source],pages,*dims,8)
    dw,dh=encoded['geometry_dimensions'];aw,ah=encoded['texture_dimensions'];
    pe=surf.encode_draw_sequence(particle_sequence,[source],particle_pages,*dims,8)
    pw,ph=pe['geometry_dimensions'];tw,th=pe['texture_dimensions']
    name='ponder_native_full_ui';shader=(ROOT/'ponder-postfx/menu_surface.fsh').read_text().replace('floor(gui/16.0)','floor(gui/8.0)')
    # Separate shader lane for original scene particles: compare to the native
    # target's main depth, mapped by the same scene-depth transform as displays.
    ps=shader.replace('uniform sampler2D RawSampler;','uniform sampler2D RawSampler;\nuniform sampler2D DepthSampler;').replace('vec2 ResourceSize;','vec2 ResourceSize; vec2 DepthSize;').replace('float TileRows;','float TileRows; float Distance; float DepthCompression; float FarPlane;')
    ps=ps.replace('int count=int(number(list));float depth=1.0;','''int count=int(number(list));float depth=0.0;
    float worldDepth=texelFetch(DepthSampler,xy,0).r;
    // Only the private scene depth band belongs to the Ponder model.
    if(worldDepth>=0.05/Distance*0.96&&worldDepth<=0.05/Distance*1.04)depth=worldDepth;''')
    ps=ps.replace('if(((kind==4||kind==5)||(cached&&number(base+47)!=0u))','if(((kind==4||kind==5||kind==6)||(cached&&number(base+47)!=0u))')
    ps=ps.replace('if(depthTest&&z>depth+1e-7)continue;','''float d=Distance-(z-200.0)*DepthCompression;
        z=(0.05*FarPlane/d-0.05)/(FarPlane-0.05);
        if(depthTest&&z+0.000002<depth)continue;''')
    pn='ponder_native_scene_particles' 
    def u(n,k,v):return {'name':n,'type':k,'value':v}
    by_frame={f['sample']:encoded['tables'][i]for i,(f,_)in enumerate(sequence)}
    written=0
    with zipfile.ZipFile(under)as z,zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED)as dst:
        for info in z.infolist():
            data=z.read(info)
            if info.filename.startswith('assets/c-imagine/post_effect/ponder_ui/frame_'):
                idx=int(info.filename.rsplit('_',1)[1].split('.')[0]);chain=json.loads(data);prev=chain['passes'][-1]['inputs'][0]['target'];chain['targets']['native_foreground']={};chain['targets']['native_particles']={}
                chain['passes'].insert(-1,{'vertex_shader':'minecraft:core/screenquad','fragment_shader':'c-imagine:post/'+pn,'inputs':[{'sampler_name':'Raw','target':prev},{'sampler_name':'Geometry','location':'c-imagine:'+pn+'_geometry','width':pw,'height':ph},{'sampler_name':'Resource','location':'c-imagine:'+pn+'_resources','width':tw,'height':th},{'sampler_name':'Depth','target':'minecraft:main','use_depth_buffer':True}],'output':'native_particles','uniforms':{'SurfaceConfig':[u('GuiSize','vec2',list(map(float,dims))),u('FrameTable','float',float(pe['tables'][idx-1])),u('TileCols','float',float(pe['cols'])),u('TileRows','float',float(pe['rows'])),u('Distance','float',.35),u('DepthCompression','float',.00006*.35/4),u('FarPlane','float',2048.)]}})
                prev='native_particles'
                chain['passes'][-1]={'vertex_shader':'minecraft:core/screenquad','fragment_shader':'c-imagine:post/'+name,'inputs':[{'sampler_name':'Raw','target':prev},{'sampler_name':'Geometry','location':'c-imagine:'+name+'_geometry','width':dw,'height':dh},{'sampler_name':'Resource','location':'c-imagine:'+name+'_resources','width':aw,'height':ah}],'output':'native_foreground','uniforms':{'SurfaceConfig':[u('GuiSize','vec2',list(map(float,dims))),u('FrameTable','float',float(by_frame[idx])),u('TileCols','float',float(encoded['cols'])),u('TileRows','float',float(encoded['rows']))]}}
                finish=json.loads(json.dumps(final));finish['inputs'][0]['target']='native_foreground';chain['passes'].append(finish);data=json.dumps(chain,separators=(',',':')).encode();written+=1
            dst.writestr(info,data)
        dst.writestr('assets/c-imagine/shaders/post/'+name+'.fsh',shader)
        dst.writestr('assets/c-imagine/shaders/post/'+pn+'.fsh',ps)
        dst.writestr('assets/c-imagine/textures/effect/'+pn+'_geometry.png',pe['data'])
        dst.writestr('assets/c-imagine/textures/effect/'+pn+'_resources.png',pe['textures'])
        dst.writestr('assets/c-imagine/textures/effect/'+name+'_geometry.png',encoded['data'])
        dst.writestr('assets/c-imagine/textures/effect/'+name+'_resources.png',encoded['textures'])
    if written!=len(sequence):raise ValueError('missing native effect')
    receipt.write_bytes(staged.read_bytes())
    output={'source_frames':written,'source_gui_dimensions':dims,'source_gui_draws':dict(counts),'original_texture_pages':len(pages),'native_triangle_observations':encoded['observations'],'unique_triangles':encoded['unique_triangles'],'max_tile_triangles':encoded['peak'],'geometry_dimensions':encoded['geometry_dimensions'],'source_scene_particle_frames':scene_particle_frames,'source_scene_particle_quads':scene_particle_quads,'particle_triangle_observations':pe['observations'],'particle_resource_pages':len(particle_pages),'target_scene_particles_verified':False,'target_render_verified':False}
    report.write_text(json.dumps(output,indent=2));print(json.dumps(output,indent=2))

if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    for n in ('source','previous','base','out','receipt','report'):p.add_argument(n,type=Path)
    a=p.parse_args();build(a.source,a.previous,a.base,a.out,a.receipt,a.report)
