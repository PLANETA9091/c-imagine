#!/usr/bin/env python3
"""Lossless source affine samples, separate physics and render authorities.

Original server poseCreate() emits binary64 global basis endpoints. These
are NOT original renderer matrices: source renderers can use different
anchors, float operations, rider offsets and interpolation. The converter
therefore only proposes HELD source point evaluation, and never authorizes
render admission without an independent same-frame native renderer receipt.
"""
import dataclasses, math, struct, re, hashlib, json
from typing import Mapping
NAMES=('originF64','unitXF64','unitYF64','unitZF64')
W64=re.compile('[0-9a-f]{16}')
F32=lambda x:struct.unpack('<f',struct.pack('<f',x))[0]
def require(ok,why):
    if not ok: raise ValueError(why)
def f64(s):
    require(isinstance(s,str) and W64.fullmatch(s),'source f64 wire')
    x=struct.unpack('>d',bytes.fromhex(s))[0]
    require(math.isfinite(x),'nonfinite source affine input')
    return x
def determinant(c):
    a,b,d=c
    return a[0]*(b[1]*d[2]-b[2]*d[1])-a[1]*(b[0]*d[2]-b[2]*d[0])+a[2]*(b[0]*d[1]-b[1]*d[0])
@dataclasses.dataclass(frozen=True)
class Endpoint:
    raw:bytes
    @classmethod
    def from_source(cls,row:Mapping):
        require(set(row)==set(NAMES),'unexpected/missing native endpoint keys')
        vals=[]
        for key in NAMES:
            require(isinstance(row[key],list) and len(row[key])==3,'source point must have three coordinates')
            for n in row[key]:
                f64(n)
                vals.append(bytes.fromhex(n))
        return cls(b''.join(vals))
    @classmethod
    def decode(cls,b:bytes):
        require(len(b)==96,'96-byte original f64 endpoint')
        for x in struct.unpack('>12d',b):require(math.isfinite(x),'nonfinite binary64')
        return cls(bytes(b))
    def source(self):
        return {name:[self.raw[i*24+j*8:i*24+j*8+8].hex() for j in range(3)] for i,name in enumerate(NAMES)}
    def points(self):
        vals=struct.unpack('>12d',self.raw)
        return tuple(vals[i:i+3] for i in range(0,12,3))
    def matrix(self):
        o,*u=self.points()
        c=tuple(tuple(v[i]-o[i] for i in range(3)) for v in u)
        require(all(math.isfinite(x) for v in c for x in v),'affine column overflow')
        # Refuse near-singular, reflection and ill-conditioned candidate. Raw bits
        # are still retained even when this particular ray inversion is unadmitted.
        d=determinant(c)
        require(math.isfinite(d) and d>1e-8 and d<1e8,'unsupported determinant/reflection')
        return o,c
    def point(self,local):
        o,c=self.matrix()
        require(len(local)==3 and all(math.isfinite(x) for x in local),'invalid local point')
        return tuple(o[i]+sum(c[j][i]*local[j] for j in range(3)) for i in range(3))
    def gpu_split(self,local_origin=(0,0,0)):
        """Rebase in binary64 before float conversion; no large absolute f32 translation.
        This is a transform arithmetic candidate, not an original renderer witness."""
        o,c=self.matrix()
        require(len(local_origin)==3 and all(isinstance(x,int) and abs(x)<2**29 for x in local_origin),'invalid local integer origin')
        p=self.point(local_origin)
        pi=tuple(math.floor(x) for x in p)
        require(all(-2**30<=x<2**30 for x in pi),'absolute origin beyond shader integer domain')
        frac=tuple(F32(x-u) for x,u in zip(p,pi))
        # Float rounding to 1 is represented canonically as next integer anchor.
        pi=tuple(u+(f==1.) for u,f in zip(pi,frac))
        frac=tuple(0. if f==1. else f for f in frac)
        cc=tuple(tuple(F32(x) for x in v) for v in c)
        require(determinant(cc)>1e-8,'float32 basis singular')
        require(all(abs(x)<=256. for v in cc for x in v),'basis outside shader domain')
        return pi,frac,cc

def select_held(previous:Endpoint,current:Endpoint,partial):
    # Two endpoint samples DO NOT identify nonlinear intermediate motion.
    # No interpolation unless source native renderer program independently compiled.
    require(partial in (0.,1.),'intermediate source affine not qualified')
    return previous if partial==0. else current

def source_event(row):
    require(row.get('event')=='scene-transform' and row.get('kind',row.get('sceneKind'))=='create-contraption','not source affine event')
    required=('sourceLifetime','worldUUID','registrySHA256','resourceGenerationSHA256','sourceTick','dimension','sceneUUID')
    require(all(k in row for k in required),'missing source lifetime/tick/registry authority')
    return Endpoint.from_source(row['previous']),Endpoint.from_source(row['current'])

def same_frame_render_admission(physics, render, *, input_scope):
    """Require distinct actual source native renderer matrix receipt before render use.

    Diagnostic comparison never treats a physics endpoint as a renderer. Passing
    the observed renderer matrix lives under its OWN source program/scene scope;
    no dynamic interpolation, backend dispatch or production scene approval here.
    """
    required=('sourceLifetime','worldUUID','dimension','sceneUUID','sourceTick','sourceRendererFrame','nativeRendererClass','nativeRendererClassSHA256','nativeMeshResourceSHA256','captureKind','partialF64','nativeDrawCompleted','modelWorldF32')
    require(all(k in render for k in required),'native renderer receipt incomplete')
    require(all(render.get(k)==input_scope.get(k) for k in ('sourceLifetime','worldUUID','dimension','sceneUUID','sourceTick')),'native renderer receipt mismatched authority')
    require(render['captureKind']=='native-renderer-model-world-matrix' and render['nativeDrawCompleted'] is True,'no actual completed source renderer draw')
    require(isinstance(render['sourceRendererFrame'],int) and render['sourceRendererFrame']>=0,'invalid source renderer frame')
    for k in ('nativeRendererClassSHA256','nativeMeshResourceSHA256'):
        require(isinstance(render[k],str) and re.fullmatch('[0-9a-f]{64}',render[k]),'invalid native resource digest')
    require(isinstance(render['nativeRendererClass'],str) and render['nativeRendererClass'],'renderer source class missing')
    q=f64(render['partialF64']);require(q in (0.,1.),'intermediate native endpoint comparison not qualified')
    m=render['modelWorldF32'];require(isinstance(m,list) and len(m)==16 and all(type(x)==int and 0<=x<2**32 for x in m),'native f32 matrix shape')
    require(m[3] in (0,0x80000000) and m[7] in (0,0x80000000) and m[11] in (0,0x80000000) and m[15]==0x3f800000,'native renderer matrix nonaffine')
    mv=struct.unpack('<16f',struct.pack('<16I',*m));require(all(math.isfinite(x) for x in mv),'native renderer matrix nonfinite')
    ep=select_held(*physics,q)
    phys_o,phys_c=ep.matrix()
    phys_f32=tuple(F32(x) for x in (*phys_c[0],*phys_c[1],*phys_c[2],*phys_o))
    ren_f32=tuple(mv[i] for i in range(16) if i%4!=3)
    # Exact numerical equality is merely a comparison, not source renderer proof
    # authenticity. Caller independently verifies original live source capture.
    return {'nativeRendererAuthority':'separate actual completed renderer draw receipt required from authenticated caller','pointEndpointMatchesNativeFloatMatrix':phys_f32==ren_f32,
            'rendererMatrixSHA256':hashlib.sha256(struct.pack('<16I',*m)).hexdigest(),
            'noDynamicInterpolation':True,'admission':'HELD_COMPARISON_ONLY'}
