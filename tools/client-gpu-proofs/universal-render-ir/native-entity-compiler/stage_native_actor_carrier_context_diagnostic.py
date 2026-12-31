#!/usr/bin/env python3
"""Private actual vanilla native carrier-context readback. Numeric only, not a game visual candidate."""
import argparse,pathlib,json,hashlib,zipfile,subprocess
p=argparse.ArgumentParser();p.add_argument('base',type=pathlib.Path);p.add_argument('fixture',type=pathlib.Path);p.add_argument('palette',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args();a.out.mkdir(parents=True,exist_ok=True)
pal=json.loads(a.palette.read_bytes())['packetBytes'];inv={b:i for i,b in enumerate(pal)}
def word(b,o):return sum(inv[x]*192**(4-j)for j,x in enumerate(b[o:o+5]))
m=json.loads((a.fixture/'raw-transport-manifest.json').read_text());raw=(a.fixture/'visible-raw-pages.bin').read_bytes();assert hashlib.sha256(raw).hexdigest()==m['rawPagesSha256'];keys=[]
for g in m['groups']:
 b=raw[g['group']*32768:g['group']*32768+16384];mode=word(b,15765);typ=word(b,15780);part=word(b,10010);kind=word(b,10075)if mode==6 else 0
 assert mode in(3,6) and part==g['sourcePart'] and kind==g['sourceAttachmentKind']
 keys.append((typ,part,kind,g['group']))
assert len({x[:3]for x in keys})==45
table='\n'.join('    if(typ==%du&&part==%du&&kind==%du)return %du;'%x for x in keys)
V='''
uint cimPrivateGroup(uint typ,uint part,uint kind){
'''+table+'''
    return 0xffffffffu;
}
void cimPrivateActualCarrierContext(){
    gk0=uvec4(0u);gk1=uvec4(0u);gk2=uvec4(0u);gk3=uvec4(0u);gk4=uvec4(0u);gk5=uvec4(0u);gk6=uvec4(0u);gk7=uvec4(0u);gk8=uvec4(0u);
    cimGenericIndexedVertex();
    uint actualAdmission=gk2.w;uint w[40],part,kind=0u;
    if(!cimGenericReadBinding(w)||(w[33]!=3u&&w[33]!=6u)||!cimOpticalWord(Sampler0,ivec2(0),10010u,5u,part))return;
    if(w[33]==6u&&!cimOpticalWord(Sampler0,ivec2(0),10075u,5u,kind))return;
    uint row=cimPrivateGroup(w[36],part,kind);if(row>=45u||any(notEqual(ScreenSize,vec2(720.,405.))))return;
    vec3 anchor=Position-CameraOffset-vec3(UV0.x-.5,.5-UV0.y,0.);
    ivec3 cell=ivec3(floor(anchor))+CameraBlockPos;
    gk0=uvec4(row,uvec3(CameraBlockPos));gk1=uvec4(floatBitsToUint(CameraOffset),actualAdmission);
    gk2=uvec4(uvec3(cell),36991u);
    vec2 px=vec2(20.+304.*UV0.x,20.+8.*float(row)+8.*(1.-UV0.y));
    gkNdc=px/ScreenSize*2.-1.;gl_Position=vec4(gkNdc,1.,1.);
}
'''
F='''
uint cimPrivateContextWord(uint index){
    if(index<4u)return gk0[int(index)];
    if(index<8u)return gk1[int(index-4u)];
    if(index<12u)return gk2[int(index-8u)];
    if(index<16u)return gk3[int(index-12u)];
    if(index<20u)return gk4[int(index-16u)];
    if(index<24u)return gk5[int(index-20u)];
    if(index<28u)return gk6[int(index-24u)];
    if(index<32u)return gk7[int(index-28u)];
    if(index<36u)return gk8[int(index-32u)];
    if(index<52u){uint k=index-36u;return floatBitsToUint(ModelViewMat[int(k/4u)][int(k%4u)]);}
    if(index<68u){uint k=index-52u;return floatBitsToUint(ProjMat[int(k/4u)][int(k%4u)]);}
    uint off=0u,raw=0u;
    if(index==68u)off=15620u;else if(index==69u)off=15780u;else if(index==70u)off=10010u;else if(index==71u)off=15765u;
    else if(index==72u)off=10075u;else if(index==73u)off=15630u;else if(index==74u)off=15785u;else off=15795u;
    if(!cimOpticalWord(Sampler0,ivec2(0),off,5u,raw))return 0xffffffffu;return raw;
}
void cimPrivateContextOutput(){
    int x=int(floor(gl_FragCoord.x))-20;int y=int(floor(gl_FragCoord.y))-20-8*int(gk0.x);
    if(x<0||x>=304||y<0||y>=8)discard;
    uint w=cimPrivateContextWord(uint(x/4));uvec3 bytes=(x%4)<2?uvec3(w&255u,(w>>8u)&255u,(w>>16u)&255u):uvec3(w>>24u,gk0.x,201u);
    gl_FragDepth=1.;fragColor=vec4(vec3(bytes)/255.,1.);
}
'''
def tx(s,v):
 if v:
  # Source-only diagnostic injected only in actual eligible world text branch.
  marker='void main() {'
  assert s.count(marker)==1;s=s.replace(marker,'#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(IS_GRAYSCALE)\n'+V+'\n#endif\n'+marker)
  old='cimGenericIndexedVertex();return;';assert s.count(old)==1
  return s.replace(old,'cimPrivateActualCarrierContext();return;')
 marker='void main() {';assert s.count(marker)==1
 s=s.replace(marker,'#if !defined(IS_GUI) && !defined(IS_SEE_THROUGH) && !defined(IS_GRAYSCALE) && !defined(OIT) && !defined(OIT_ALPHA_ONLY) && !defined(OIT_ACCUMULATE)\n'+F+'\n#endif\n'+marker)
 old='if(gk2.w==1u){cimGenericOutput();return;}';assert s.count(old)==1
 return s.replace(old,'#if !defined(OIT) && !defined(OIT_ALPHA_ONLY) && !defined(OIT_ACCUMULATE)\n    if(gk2.w==36991u){cimPrivateContextOutput();return;}\n#endif\n    '+old)
base=a.base/'CIM-GIK-EXTENDED-ORIGINAL-ACTOR-QA.zip';out=a.out/'CIM-NATIVE-ACTOR-CONTEXT-DIAGNOSTIC-QA.zip'
with zipfile.ZipFile(base)as z,zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED)as o:
 for n in z.namelist():
  b=z.read(n)
  if n=='assets/minecraft/shaders/core/text.vsh':b=tx(b.decode(),True).encode()
  if n=='assets/minecraft/shaders/core/text.fsh':b=tx(b.decode(),False).encode()
  o.writestr(zipfile.ZipInfo(n,date_time=(1980,1,1,0,0,0)),b)
links=[]
for vv in sorted(a.base.glob('text-*.vert')):
 ff=vv.with_suffix('.frag');ov=a.out/vv.name;of=a.out/ff.name;ov.write_text(tx(vv.read_text(),True));of.write_text(tx(ff.read_text(),False));r=subprocess.run(['glslangValidator','-l',str(ov),str(of)],capture_output=True,text=True);(a.out/(vv.stem+'.link.log')).write_text(r.stdout+r.stderr);assert r.returncode==0,r.stdout+r.stderr;links.append(vv.stem)
(a.out/'receipt.json').write_text(json.dumps({'scope':'Private numeric context diagnostic only, never production graphics','actualOriginalMapFixtureKeys':keys,'packSHA1':hashlib.sha1(out.read_bytes()).hexdigest(),'packSHA256':hashlib.sha256(out.read_bytes()).hexdigest(),'links':links,'expectedResolution':[720,405],'readout':[20,20,304,360]},indent=2))
print((a.out/'receipt.json').read_text()[-550:])
