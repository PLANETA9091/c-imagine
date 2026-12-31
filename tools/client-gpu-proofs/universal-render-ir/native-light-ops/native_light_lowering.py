"""Generic source-native ordinary terrain AO/flat operation CPU reference.
Inputs are authenticated raw state/optics, actual BakedQuad descriptor, exact
source dimension shade/tint. No source-specific block mapping. Explicit unknown
refusal, immutable geometry separate from context. Source float operation order.
"""
from dataclasses import dataclass
import json,pathlib,math,struct
P=pathlib.Path(__file__).resolve().parent
def f(x):return struct.unpack('<f',struct.pack('<f',float(x)))[0]
def addf(a,b):return f(f(a)+f(b))
def mulf(a,b):return f(f(a)*f(b))
def subf(a,b):return f(f(a)-f(b))
NAMES=['down','up','north','south','west','east']
N={'down':(0,-1,0),'up':(0,1,0),'north':(0,0,-1),'south':(0,0,1),'west':(-1,0,0),'east':(1,0,0)}
T={r['face']:r for r in json.loads((P/'native_light_tables.json').read_text())['tables']}
assert set(T)==set(NAMES)
def add(a,b):return tuple(x+y for x,y in zip(a,b))
class Gap(ValueError):pass
@dataclass(frozen=True)
class Optic:
    sky: int
    block: int
    shadeBrightness: float
    viewBlocking: bool
    lightBlock: int
    solidRender: bool
    emissiveRendering: bool
    emission: int
    fullCollision: bool|None=None
    def __post_init__(self):
        if not (type(self.sky)==type(self.block)==type(self.lightBlock)==type(self.emission)==int and all(0<=v<=15 for v in (self.sky,self.block,self.lightBlock,self.emission)) and math.isfinite(self.shadeBrightness) and 0<=self.shadeBrightness<=1 and all(type(v)==bool for v in (self.viewBlocking,self.solidRender,self.emissiveRendering)) and (self.fullCollision is None or type(self.fullCollision)==bool)):raise Gap('noncertified optical scalar')
    def packed(self):return 0xf000f0 if self.emissiveRendering else (self.sky<<20)|(max(self.block,self.emission)<<4)
    def open(self):return not self.viewBlocking or self.lightBlock==0
def quad_shape(pos,face,centerFullCollision):
    if len(pos)!=4 or any(len(v)!=3 or any(not math.isfinite(x) for x in v)for v in pos):raise Gap('quad geometry missing')
    q=[tuple(f(x)for x in v)for v in pos]
    mn=tuple(min(v[k]for v in q)for k in range(3));mx=tuple(max(v[k]for v in q)for k in range(3));n=N[face];axis=next(k for k in range(3)if n[k])
    a=[k for k in range(3)if k!=axis]
    partial=any(mn[k]>=f(0.0001)or mx[k]<=f(0.9999)for k in a)
    if mn[axis]!=mx[axis]:offset=False
    elif (mx[axis]>f(.9999) if n[axis]>0 else mn[axis]<f(.0001)):offset=True
    elif centerFullCollision is None:raise Gap('native contextual full-collision predicate unknown')
    else:offset=centerFullCollision
    shape=[mn[1],mx[1],mn[2],mx[2],mn[0],mx[0]]
    shape += [subf(1,x)for x in shape]
    return shape,offset,partial
def blend4(a,b,c,d):return (((a or d)+(b or d)+(c or d)+d)>>2)&0xff00ff
def weighted4(vals,w):
    def one(mask):return int(sum4([(v>>mask)&255 for v in vals],w))&255
    return (one(16)<<16)|one(0)
def sum4(vals,w):
    z=mulf(vals[0],w[0])
    for i in range(1,4):z=addf(z,mulf(vals[i],w[i]))
    return z
def avg4(a,b,c,d):
    return mulf(addf(addf(addf(a,b),c),d),.25)
def baked_merge(light,baked):
    if not all(0<=v<=0xffffffff for v in (light,baked)):raise Gap('invalid UV2')
    return max(light&65535,baked&65535)|(max(light>>16,baked>>16)<<16)
def source_rgba(baked,brightness,tint,alpha=1.):
    if len(baked)!=4 or len(tint)!=3 or any(type(v)!=int or not 0<=v<=255 for v in (*baked,*tint)):raise Gap('missing color/tint')
    # Native VertexConsumer.putBulkData uses original baked UINT8 channels
    # directly, multiplies source float AO*direction and channel tint /255,
    # truncates to integer once. Alpha is separately scaled.
    rgb=[int(mulf(mulf(baked[k],brightness),f(tint[k]/255.))) for k in range(3)]
    ac=int(mulf(f(mulf(alpha,baked[3])/255.),255))
    # Native FastColor.ARGB32.color(int,int,int,int) bitwise ORs shifts
    # without clamp. Out-of-cell partial geometry can extrapolate; reproduce
    # actual packed Java bits instead of clipping/faking a brightness value.
    packed=((ac<<24)|(rgb[0]<<16)|(rgb[1]<<8)|rgb[2])&0xffffffff
    return [(packed>>16)&255,(packed>>8)&255,packed&255,(packed>>24)&255]
def shade_quad(ctx,center,face,positions,*,shadeFactor,mode,quadHasAO,modelHasAO,sourceAOEnabled,cullBucket=None,bakedRGBA=None,bakedLight=None,tintRGB=None,flatSamplePacked=None):
    if mode not in ('terrain','flat') or type(quadHasAO)!=bool or type(modelHasAO)!=bool or type(sourceAOEnabled)!=bool or shadeFactor is None or not math.isfinite(shadeFactor):raise Gap('native AO/render path not witnessed')
    def need(p):
        c=ctx.get(p)
        if c is None:raise Gap('source optical dependency unknown:'+str(p))
        return c
    n=N[face];table=T[face];shape,offset,partial=quad_shape(positions,face,need(center).fullCollision)
    centerFact=need(center);ahead=add(center,n)
    # Native model flat or NeoForge per-quad AO bypass uses directional shade
    # and effective source getLightColor(centerState, actual sample position).
    # If global model AO bypass selects explicit culled-face location, it may
    # differ from calculateShape selection. Require independently captured
    # effective sample/light rather than assume center-state emission on neighbor.
    if mode=='flat' or not(sourceAOEnabled and modelHasAO and quadHasAO):
        if flatSamplePacked is None:raise Gap('native flat effective state+sample-light unknown')
        shades=[f(shadeFactor)]*4;light=[flatSamplePacked]*4
    else:
        q=ahead if offset else center
        dirs=[N[nm] for nm in table['directions']]
        sides=[need(add(q,v))for v in dirs]
        # Installed patched NeoForge AmbientOcclusionFace bytecode at 244..446
        # tests q+adj directly, not q+adj+face normal (other versions differ).
        openness=[s.open() for s in sides]
        front=need(ahead)
        baseAO=need(q).shadeBrightness
        baseLight=(front if offset or not front.solidRender else centerFact).packed()
        rawShade=[];rawLight=[]
        # Native adjacent side order and fallback: first native A-side is retained
        # per corner if both forward side tests close.
        for ai,bi in ((0,3),(0,2),(1,2),(1,3)):
            diagonal=need(add(add(q,dirs[ai]),dirs[bi])) if openness[ai] or openness[bi] else sides[ai]
            rawShade.append(avg4(sides[bi].shadeBrightness,sides[ai].shadeBrightness,diagonal.shadeBrightness,baseAO))
            rawLight.append(blend4(sides[bi].packed(),sides[ai].packed(),diagonal.packed(),baseLight))
        shades=[None]*4;light=[None]*4
        for corner,idx in enumerate(table['vertexRemap']):
            if partial and table['doNonCubicWeight']:
                ws=table['weights'][corner];w=[mulf(shape[ws[i]],shape[ws[i+1]])for i in range(0,8,2)]
                s=sum4(rawShade,w);l=weighted4(rawLight,w)
            else:s=rawShade[corner];l=rawLight[corner]
            shades[idx]=mulf(s,shadeFactor);light[idx]=l
    if bakedRGBA is None or bakedLight is None or tintRGB is None:raise Gap('baked rgba/UV2/tint unknown')
    return [dict(brightness=s,rgba=source_rgba(c,s,tintRGB),packedUV2=baked_merge(l,b))for s,l,c,b in zip(shades,light,bakedRGBA,bakedLight,strict=True)]
