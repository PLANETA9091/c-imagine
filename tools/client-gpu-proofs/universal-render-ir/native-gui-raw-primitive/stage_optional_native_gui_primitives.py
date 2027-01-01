#!/usr/bin/env python3
"""Optional common rank-native GUI primitive session. Source API operands
and original direct PNG resource, never source screen output. Automatically
admit a source raw primitive PREFIX whose native opaque resource covers raw
carrier; unbound later 3D/font/atlas/interactive provider remains refused.
This is a reusable operator ABI, not a complete source menu or deployment."""
import sys,pathlib,json,hashlib,struct,zipfile,re,subprocess,io,math,collections
from PIL import Image
from concurrent.futures import ThreadPoolExecutor
P=pathlib.Path; Q=P(sys.argv[1]); stage=P(sys.argv[2]);out=P(sys.argv[3]);out.mkdir(exist_ok=True,parents=True)
base=stage/'CIM-GIK-RANK-ORIGINAL-VOXY-QA.zip';assert hashlib.sha1(base.read_bytes()).hexdigest()=='88c7df6d9a6aeae1a23a164857f30b247890b238'
D=P(__file__).parent;E=Q/'client-universal-gui-ir-v1/source-api-fixture/evidence'
sha=lambda b:hashlib.sha256(b).hexdigest(); U=lambda x:int(x)&0xffffffff; F=lambda x:struct.unpack('<f',struct.pack('<I',U(x)))[0]
rows=[json.loads(l)for l in (E/'source-api.jsonl').open()];ops=json.loads((D/'raw-primitive-admission.json').read_text());frames=collections.defaultdict(list);beg={};end={};resources={}
for r in rows:
 if 'order'in r:frames[r['frame']].append(r)
 if r['type']=='SOURCE_FRAME_BEGIN':beg[r['frame']]=r
 elif r['type']=='SOURCE_FRAME_END':end[r['frame']]=r
 elif r['type']=='SOURCE_RESOURCE':resources[r['args']['id']]=r['args']
# General source-authority predicate. Require contiguous native original draw
# prefix, exact raw native rectangle geometry and known direct resource.
IDENT=[1065353216,0,0,0,0,1065353216,0,0,0,0,1065353216,0,0,0,0,1065353216]
selected=None
for frame,events in frames.items():
 admitted={o['nativeMeshOrder']:o for o in ops if o['frame']==frame}
 prefix=[]
 for i,r in enumerate(events):
  if r['type']!='NATIVE_RAW_MESH':continue
  o=admitted.get(r['order'])
  if o is None:break
  a=o['sourceRawApi'];v=a['args'];op=a['operation']
  if a['poseF32']!=IDENT or v.get('z',0)!=0:break
  applied=next((x for x in events[i+1:]if x['type']=='NATIVE_SHADER_APPLIED'),None)
  if applied is None or applied['args']['name']!=o['sourceNativeShader']:break
  st=applied['args']['actualState']
  if st['shaderColor']!=[1065353216]*4 or st['scissor'] or st['depthFunc']!=515:break
  if st['blend'] and st['blendFactors']!=[770,771,1,771]:break
  o=dict(o);o['sourceAppliedBlendMode']=int(st['blend']);prefix.append(o)
  if op!='BLIT':continue
  rid=v['resource'];resource=resources.get(rid)
  if resource is None:break
  units=applied['args']['actualSamplerUnits'];assert any(rid in x['sourceRegisteredTextureResourceKeys'] for x in units)
  image=(E/'raw'/(resource['rawSHA256']+'.bin')).read_bytes();assert sha(image)==resource['rawSHA256']
  im=Image.open(io.BytesIO(image)).convert('RGBA');w,h=beg[frame]['logicalGui'];fw,fh=beg[frame]['actualFramebuffer'];scale=beg[frame]['guiScale']
  if fw!=w*scale or fh!=h*scale:break
  x1,x2,y1,y2=v['xxyy'];u1,u2,v1,v2=map(F,v['uuvvF32']);gy=(fh-1-fh//2+.5)/scale
  covered=0
  for x in range((fw-128)//2,(fw-128)//2+128):
   gx=(x+.5)/scale
   if x1<=gx<x2 and y1<=gy<y2:
    u=u1+(gx-x1)/(x2-x1)*(u2-u1);vv=v1+(gy-y1)/(y2-y1)*(v2-v1)
    if im.getpixel((min(im.width-1,max(0,int(u*im.width))),min(im.height-1,max(0,int(vv*im.height)))))[3]==255:covered+=1
  if covered==128 and all(x['sourceRawApi']['operation']!='BLIT' for x in prefix[:-1]) and len(prefix)<=16:
   selected=(frame,prefix,resource,image,im.size,(w,h,fw,fh),scale);break
 if selected:break
assert selected,'No actual source original opaque primitive prefix qualifies'
frame,prefix,resource,image,(tw,th),(w,h,fw,fh),scale=selected
screen=end[frame]['nativeScreenState'];widgets=[x for x in screen['nativeWidgets']if 'bounds'in x];slots=screen.get('slots',[]);ox,oy=screen.get('guiOrigin',[0,0])
assert len(widgets)<=64 and len(slots)<=256
program=[0x43475031,1,0,w,h,fw,fh,len(prefix),len(widgets),len(slots),U(ox),U(oy),16,16+29*len(prefix),16+29*len(prefix)+7*len(widgets),16+29*len(prefix)+7*len(widgets)+4*len(slots)]
for o in prefix:
 a=o['sourceRawApi'];v=a['args'];op=a['operation'];mode={'FILL':1,'GRADIENT_NATIVE':2,'BLIT':3}[op];coord=v['xyxy']if mode<3 else [v['xxyy'][0],v['xxyy'][2],v['xxyy'][1],v['xxyy'][3]]
 program += [mode,*map(U,coord),U(v.get('z',0)),U(v.get('argb',v.get('argbA',0))),U(v.get('argbB',0)),*map(U,v.get('uuvvF32',[0]*4)),*map(U,a['poseF32']),o['sourceAppliedBlendMode']]
for a in widgets:program += [a['ordinal'],*map(U,a['bounds']),int(a['active']),int(a['visible'])]
for a in slots:program += [a['index'],U(a['x']),U(a['y']),int(a['active'])]
assert len(program)==program[15]
gen=int(sha(struct.pack('<'+'I'*len(program),*program)+image)[:6],16);program[2]=gen
# Two opaque RGB24 texels per exact uint32 avoids alpha-zero PNG loss.
def rgbword(v):return bytes((v>>16&255,v>>8&255,v&255,255))
prog=bytearray(b''.join(rgbword(x&0xffffff)+rgbword(x>>24)for x in program));pw=128;ph=math.ceil(len(prog)/(pw*4));prog+=bytes([0,0,0,255])*(pw*ph-len(prog)//4)
pic=Image.frombytes('RGBA',(pw,ph),bytes(prog));pbuf=io.BytesIO();pic.save(pbuf,format='PNG');programPNG=pbuf.getvalue()
# Current shared rank native map symbol domain.
rank=json.loads((Q/'client-random-render-audit-20261231/gik-ct-rank-palette-source-stage-v1/rank-palette.json').read_text());pal=rank['packetBytes'];colors=rank['rgb']
def digits(v):
 r=[0]*5
 for i in range(4,-1,-1):r[i]=v%192;v//=192
 assert not v;return r
def fnv(words):
 h=0x811c9dc5
 for x in words:h=((h^x)*0x01000193)&0xffffffff
 return h
magic=0x43494750;sentinel='0xffffffe8u';pointer=beg[frame]['mouseLogical'];hdr=[magic,1,gen,1,w,h,fw,fh,int(pointer[0]),int(pointer[1]),1];hdr.append(fnv(hdr))
page=bytearray([pal[0]]*16384);page[:60]=bytes(pal[d]for v in hdr for d in digits(v));page[15800:16120]=bytes(rank['displacementPacketBytes']+rank['keyTablePacketBytes']);(out/'raw-primitives-source-calibration.map').write_bytes(page)
marker='&&'.join(f'cimOpticalRGB(Sampler0,ivec2(0),{i}u)=={colors[d]}u'for i,d in enumerate(digits(magic)))
markerFunc=f'''bool cimGuiPrimitiveMarker(){{return textureSize(Sampler0,0)==ivec2(128)&&{marker};}}
'''
headerFunc=f'''bool cimGuiPrimitiveHeader(){{
 uint w[12],h=0x811c9dc5u;
 for(uint i=0u;i<12u;i++){{if(!cimOpticalWord(Sampler0,ivec2(0),i*5u,5u,w[i]))return false;if(i<11u)h=(h^w[i])*0x01000193u;}}
 return w[0]==0x{magic:08x}u&&w[1]==1u&&w[2]=={gen}u&&w[3]!=0u&&w[4]=={w}u&&w[5]=={h}u&&w[6]=={fw}u&&w[7]=={fh}u&&w[8]<w[4]&&w[9]<w[5]&&w[10]==1u&&w[11]==h&&all(equal(ScreenSize,vec2(w[6],w[7])));
}}
'''
# Add separate optional carrier branch to exact shared source world pipeline.
# Keep all existing geometry/terrain/Voxy/ground/legacy GUI source untouched.
def vertex(s):
 token='bool cimSourceEmptyAlphaMarker(){'
 assert token in s
 s=s.replace(token,markerFunc+token,1)
 token='if(cimPMarker()||cimGikRawMarker(Sampler0)||cimVoxyRankMarker())return true;'
 assert token in s;s=s.replace(token,'if(cimGuiPrimitiveMarker())return true;\n    '+token,1)
 # Header belongs to normal generic shader scope; empty alpha variant does
 # not have ScreenSize or full raw decoder.
 token='void main() {'
 assert s.count(token)==1;s=s.replace(token,'#if !defined(CIM_SOURCE_DROP_EMPTY_ALPHA_PHASE) && !defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(IS_GRAYSCALE)\n'+markerFunc+headerFunc+'#endif\n'+token,1)
 token='    if(textureSize(Sampler0,0)==ivec2(128)){'
 assert s.count(token)==1
 branch=f'''    if(cimGuiPrimitiveMarker()){{
        gk2.w=0xfffffff2u;gkNdc=vec2(2.);gl_Position=vec4(2.,2.,2.,1.);vertexColor=vec4(1.);texCoord0=UV0;sphericalVertexDistance=0.;cylindricalVertexDistance=0.;
#if !defined(OIT) && !defined(OIT_ALPHA_ONLY)
        if(cimDirectRankTailKnown(Sampler0)&&cimGuiPrimitiveHeader()){{
            gk2.w={sentinel};vec2 base=vec2((int(ScreenSize.x)-128)/2,int(ScreenSize.y)/2);
            vec2 p=base+vec2(UV0.x*128.,1.-UV0.y);gl_Position=vec4((p/ScreenSize)*2.-1.,1.,1.);
        }}
#endif
        return;
    }}
'''
 return s.replace(token,branch+token,1)
def fragment(s):
 token='    if(gk2.w==0xfffffff2u)discard; // Invalid immutable key source page, no raw fallback.'
 assert s.count(token)==1
 branch=f'''\n    if(gk2.w=={sentinel}){{
#if !defined(OIT) && !defined(OIT_ALPHA_ONLY)
        int x=int(gl_FragCoord.x)-({fw}-128)/2;if(x<0||x>=128||int(gl_FragCoord.y)!={fh}/2)discard;
        fragColor=vec4(texelFetch(Sampler0,ivec2(x,0),0).rgb,1.);gl_FragDepth=1.;return;
#else
        discard;
#endif
    }}'''
 return s.replace(token,token+branch,1)
SH='#version 330\n#extension GL_ARB_separate_shader_objects : require\nlayout(location=0) in vec2 texCoord;\nlayout(location=0) out vec4 fragColor;\n'
extract=SH+'''uniform sampler2D MainSampler;
void main(){ivec2 sz=textureSize(MainSampler,0),p=ivec2((sz.x-128)/2+int(gl_FragCoord.x),sz.y/2);fragColor=all(greaterThanEqual(p,ivec2(0)))&&all(lessThan(p,sz))?texelFetch(MainSampler,p,0):vec4(0);}
'''
# Frozen same exact native rank mapping used by world. Post state strip has
# no immutable map tail; use equivalent literal exact native RGB keys and
# original rank index, not approximate RGB or a separate palette generation.
with zipfile.ZipFile(base)as zb:rankSource=zb.read('assets/minecraft/shaders/core/text.vsh').decode()
bounds=[re.search(r'const uvec4 cimDirectRankD\[4\]=.*?;',rankSource,re.S),re.search(r'uint cimDirectRankDisplacement\(uint bucket\)\{[^}]+\}',rankSource),re.search(r'const uvec4 cimDirectRankK\[64\]=.*?;',rankSource,re.S),re.search(r'uint cimDirectRankEntry\(uint slot\)\{[^}]+\}',rankSource)]
assert all(bounds)
palLUT='\n'.join(x.group()for x in bounds)+'\n'
rawDecoder=palLUT+'''uint rgb24(vec4 c){uvec3 u=uvec3(round(clamp(c.rgb,0.,1.)*255.));return (u.r<<16u)|(u.g<<8u)|u.b;}
vec4 rgbWord(uint n){return vec4(vec3((n>>16u)&255u,(n>>8u)&255u,n&255u)/255.,1.);}
bool rawSymbol(int pos,out uint s){uint c=rgb24(texelFetch(StateSampler,ivec2(pos,0),0));uint bucket=((c*3299126473u)^(c>>12u))&63u;uint slot=((((c*256696997u)^(c>>18u))&255u)+cimDirectRankDisplacement(bucket))&255u;uint e=cimDirectRankEntry(slot);s=e&255u;return s<192u&&(e>>8u)==c;}
bool rawWord(int k,out uint v){v=0u;for(int j=0;j<5;j++){uint s;if(!rawSymbol(k*5+j,s)||v>(0xffffffffu-s)/192u)return false;v=v*192u+s;}return true;}
uint programWord(int k){ivec2 s=textureSize(ProgramSampler,0);int p=2*k;return rgb24(texelFetch(ProgramSampler,ivec2(p%s.x,p/s.x),0))|(rgb24(texelFetch(ProgramSampler,ivec2((p+1)%s.x,(p+1)/s.x),0))<<24u);}
'''
primitive=(D/'native_gui_raw_primitive.glsl').read_text()
meta=SH+'uniform sampler2D StateSampler,ProgramSampler;\n'+rawDecoder+primitive+f'''
void main(){{
 fragColor=vec4(0);uint w[12],hash=0x811c9dc5u;
 for(int k=0;k<12;k++){{if(!rawWord(k,w[k]))return;if(k<11)hash=(hash^w[k])*0x01000193u;}}
 if(w[0]!=0x{magic:08x}u||w[1]!=1u||w[2]!={gen}u||w[3]==0u||w[4]!={w}u||w[5]!={h}u||w[6]!={fw}u||w[7]!={fh}u||w[8]>=w[4]||w[9]>=w[5]||w[10]!=1u||w[11]!=hash)return;
 if(programWord(0)!=0x43475031u||programWord(1)!=1u||programWord(2)!=w[2]||programWord(3)!=w[4]||programWord(4)!=w[5]||programWord(5)!=w[6]||programWord(6)!=w[7]||programWord(7)>16u||programWord(8)>64u||programWord(9)>256u||programWord(15)>uint(textureSize(ProgramSampler,0).x*textureSize(ProgramSampler,0).y/2))return;
 vec2 pointer=vec2(w[8],w[9]);ivec2 origin=ivec2(programWord(10),programWord(11));uint hoverLo=0u,hoverHi=0u,slot=0xffffffu;
 for(uint i=0u;i<programWord(8);i++){{int b=int(programWord(13)+7u*i);ivec4 bounds=ivec4(programWord(b+1),programWord(b+2),programWord(b+3),programWord(b+4));if(cimGuiWidgetHovered(pointer,bounds,programWord(b+5)!=0u,programWord(b+6)!=0u)){{if(i<32u)hoverLo|=1u<<i;else hoverHi|=1u<<(i-32u);}}}}
 for(uint i=0u;i<programWord(9);i++){{int b=int(programWord(14)+4u*i);if(cimGuiSlotHovered(pointer,origin,ivec2(programWord(b+1),programWord(b+2)),programWord(b+3)!=0u)){{slot=programWord(b);break;}}}}
 int i=int(gl_FragCoord.x);if(i==0)fragColor=rgbWord(0x474950u);else if(i==1)fragColor=rgbWord(hoverLo&0xffffffu);else if(i==2)fragColor=rgbWord(hoverLo>>24u);else if(i==3)fragColor=rgbWord(hoverHi&0xffffffu);else if(i==4)fragColor=rgbWord(hoverHi>>24u);else if(i==5)fragColor=rgbWord(slot);
}}
'''
# Source admitted prefix flat native 2D only. Keep original common primitive
# source op code; no precomputed output positions. Original resource sampled
# in source logical UV and nearest filter. No synthetic hover styling.
comp=SH+'uniform sampler2D MainSampler,MetaSampler,ProgramSampler,SourceSampler;\n'+rawDecoder[rawDecoder.index('uint rgb24'):].split('bool rawSymbol')[0]+'''uint programWord(int k){ivec2 s=textureSize(ProgramSampler,0);int p=2*k;return rgb24(texelFetch(ProgramSampler,ivec2(p%s.x,p/s.x),0))|(rgb24(texelFetch(ProgramSampler,ivec2((p+1)%s.x,(p+1)/s.x),0))<<24u);}
'''+primitive+'''
void main(){
 ivec2 px=ivec2(gl_FragCoord.xy),sz=textureSize(MainSampler,0);fragColor=texelFetch(MainSampler,px,0);
 if(rgb24(texelFetch(MetaSampler,ivec2(0),0))!=0x474950u)return;
 vec2 logical=(vec2(float(px.x)+.5,float(sz.y-1-px.y)+.5))*vec2(programWord(3),programWord(4))/vec2(sz);
 uint n=programWord(7);if(n>16u)return;
 vec4 result=fragColor;
 for(uint i=0u;i<n;i++){
  int o=int(programWord(12)+29u*i);uint mode=programWord(o);
  ivec4 xy=ivec4(programWord(o+1),programWord(o+2),programWord(o+3),programWord(o+4));mat4 pose;
  for(int c=0;c<4;c++)for(int j=0;j<4;j++)pose[c][j]=uintBitsToFloat(programWord(o+12+4*c+j));
  CimGuiPrimitive p=CimGuiPrimitive(mode,xy,int(programWord(o+5)),programWord(o+6),programWord(o+7),uintBitsToFloat(uvec4(programWord(o+8),programWord(o+9),programWord(o+10),programWord(o+11))),pose);
  CimGuiRawVertex v0,v1,v2,v3;if(!cimGuiRawPrimitiveVertex(p,0u,v0)||!cimGuiRawPrimitiveVertex(p,1u,v1)||!cimGuiRawPrimitiveVertex(p,2u,v2)||!cimGuiRawPrimitiveVertex(p,3u,v3))return;
  vec2 lo=min(v0.p.xy,v2.p.xy),hi=max(v0.p.xy,v2.p.xy);
  if(any(lessThanEqual(hi,lo))||any(lessThan(logical,lo))||any(greaterThanEqual(logical,hi)))continue;
  uint blend=programWord(o+28);if(blend>1u)return;vec4 c=v0.rgba;
  if(mode==CIM_GUI_BLIT){vec2 t=(logical-lo)/(hi-lo);vec2 uv=mix(p.uuvv.xz,p.uuvv.yw,t);c=texture(SourceSampler,uv);}
  else if(mode==CIM_GUI_GRADIENT)c=mix(v0.rgba,v1.rgba,(logical.y-lo.y)/(hi.y-lo.y));
  if(c.a==0.)continue;
  result=blend==0u?c:vec4(c.rgb*c.a+result.rgb*(1.-c.a),c.a+result.a*(1.-c.a));
 }
 fragColor=result;
}
'''
# Color blend is original source simple separate alpha blend. Keep same
# operation for source texture; no final output palette.
comp=comp.replace('result=c+result*(1.-c.a);if(c.a<1.)result.rgb=c.rgb*c.a+result.rgb-c.rgb;','result=vec4(c.rgb*c.a+result.rgb*(1.-c.a),c.a+result.a*(1.-c.a));')
copy=SH+'''uniform sampler2D InSampler;void main(){fragColor=texelFetch(InSampler,ivec2(gl_FragCoord.xy),0);}
'''
def target(name,wh=None):return {name:({'width':wh[0],'height':wh[1]}if wh else {})}
def inp(s,t):return {'sampler_name':s,'target':t}
def tex(s,loc,d):return {'sampler_name':s,'location':loc,'width':d[0],'height':d[1],'bilinear':False}
def pas(name,inputs,out):return {'vertex_shader':'minecraft:core/screenquad','fragment_shader':'cim:post/'+name,'inputs':inputs,'output':out}
chain={'targets':{**target('cim:raw_gui_state',(128,1)),**target('cim:raw_gui_meta',(6,1)),**target('cim:raw_gui_out')},'passes':[
 pas('raw_gui_extract',[inp('Main','minecraft:main')],'cim:raw_gui_state'),
 pas('raw_gui_meta',[inp('State','cim:raw_gui_state'),tex('Program','cim:ui/raw_gui_program',(pw,ph))],'cim:raw_gui_meta'),
 pas('raw_gui_composite',[inp('Main','minecraft:main'),inp('Meta','cim:raw_gui_meta'),tex('Program','cim:ui/raw_gui_program',(pw,ph)),tex('Source','cim:ui/raw_gui_resource',(tw,th))],'cim:raw_gui_out'),
 pas('raw_gui_copy',[inp('In','cim:raw_gui_out')],'minecraft:main')]}
add={'assets/c-imagine/post_effect/gui/raw_primitives.json':json.dumps(chain,indent=2).encode(),'assets/cim/textures/ui/raw_gui_program.png':programPNG,'assets/cim/textures/ui/raw_gui_resource.png':image}
for k,s in [('raw_gui_extract',extract),('raw_gui_meta',meta),('raw_gui_composite',comp),('raw_gui_copy',copy)]:add['assets/cim/shaders/post/'+k+'.fsh']=s.encode()
pack=out/'CIM-GIK-VOXY-OPTIONAL-GUI-PRIMITIVES-QA.zip'
with zipfile.ZipFile(base)as z,zipfile.ZipFile(pack,'w',compression=zipfile.ZIP_DEFLATED)as dst:
 for item in z.infolist():
  b=z.read(item.filename)
  if item.filename=='assets/minecraft/shaders/core/text.vsh':b=vertex(b.decode()).encode()
  elif item.filename=='assets/minecraft/shaders/core/text.fsh':b=fragment(b.decode()).encode()
  dst.writestr(item,b)
 assert not set(z.namelist())&set(add)
 for k,v in sorted(add.items()):dst.writestr(k,v)
# Native expanded stock variants from the exact base; existing includes and
# legacy wrapper preserved. Offline link only, no target session.
def link(n):
 v=out/f'text-{n}.vert';f=out/f'text-{n}.frag';v.write_text(vertex((stage/v.name).read_text()));f.write_text(fragment((stage/f.name).read_text()))
 r=subprocess.run(['glslangValidator','-l',str(v),str(f)],text=True,capture_output=True);(out/f'text-{n}.link.log').write_text(r.stdout+r.stderr);return n,r.returncode
with ThreadPoolExecutor(max_workers=2)as ex:links=list(ex.map(link,range(13)))
assert all(x[1]==0 for x in links),links
stockVert=Q/'client-universal-gui-ir-v1/native-stock-gui-tooltip-common-root-v1/ui_meta.vert';postLinks=[]
for name,source in [('extract',extract),('meta',meta),('composite',comp),('copy',copy)]:
 p=out/f'raw_gui_{name}.frag';p.write_text(source);r=subprocess.run(['glslangValidator','-l',str(stockVert),str(p)],text=True,capture_output=True);(out/f'raw_gui_{name}.link.log').write_text(r.stdout+r.stderr);postLinks.append((name,r.returncode))
assert all(x[1]==0 for x in postLinks),postLinks
with zipfile.ZipFile(base)as z,zipfile.ZipFile(pack)as p:
 diff=[n for n in z.namelist()if z.read(n)!=p.read(n)]
 assert set(diff)=={'assets/minecraft/shaders/core/text.vsh','assets/minecraft/shaders/core/text.fsh'}
receipt=dict(scope='Optional generic GUI raw primitive/hover source prefix capability only; exact calibrated source layout, opaque transport strip, direct source resource, no full menu or stock target native claim. Legacy source GUI/post resources and other world branches preserved.',baseSHA1=hashlib.sha1(base.read_bytes()).hexdigest(),packSHA1=hashlib.sha1(pack.read_bytes()).hexdigest(),packSHA256=sha(pack.read_bytes()),sourceFrame=frame,sourceRawCaptureSHA256=sha((E/'source-api.jsonl').read_bytes()),sourceOriginalResource=resource,sourceRawPrimitiveCount=len(prefix),actualSourceOpaqueTransportPixels=128,sourceRawViewport=[w,h,fw,fh],sourceRawWidgetCount=len(widgets),sourceRawSlotCount=len(slots),sourceProgramGeneration=gen,sourceRawMarkerSHA256=sha(page),sourceRawMutableRange=[0,60],sourceRawCarrierMode='CIGP independent source native rank marker',nativeTextLinks=links,nativePostLinks=postLinks,changedBaseEntries=diff,addedEntries=sorted(add),nativeActualTargetClaim=False,sourceFramebufferPixelsTransported=False,explicitMissing=['Original source runtime provider layout lowering', '3D preview/atlas dynamic/font/unknown renderer semantics', 'Arbitrary GUI input action authority', 'Actual target native source-equivalent visual proof'])
(out/'receipt.json').write_text(json.dumps(receipt,indent=2));print(receipt)
