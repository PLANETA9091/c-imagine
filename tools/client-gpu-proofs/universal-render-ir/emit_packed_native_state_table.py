#!/usr/bin/env python3
"""One RGB24 fetch for observed base-state candidate; sparse sampled alternatives.

No world program is activated. Version 3 is eligible only when EVERY previous
world program is UNBOUND; otherwise preserve v2 or devise a separate bound table.
The geometry sentinel reserves 131071; impossible growth fails closed.
"""
import argparse, pathlib, hashlib, json, math, collections
from PIL import Image
from emit_compact_ir import encode,decode,UNBOUND
from compile_resource_ir import load,write
from compile_native_state_binding import BASE,SEED_VARIANT,WORLD_CONTEXT_UNPROVEN
MAGIC=0xc14955; ABI=3; W=256; MASK=(1<<17)-1; H=12
def packed_word(g,flags,models):
    assert 0<=flags<128 and flags&WORLD_CONTEXT_UNPROVEN
    assert (0<=g<models) if flags&BASE else g==UNBOUND
    return ((flags<<17)|(MASK if g==UNBOUND else g))
def unpack_word(word):
    g=word&MASK
    return (UNBOUND if g==MASK else g,word>>17)
def find_variant(sparse,state):
    lo=0; hi=len(sparse); steps=0
    while lo<hi:
        steps+=1; mid=(lo+hi)//2
        if sparse[mid][0]<state:lo=mid+1
        else:hi=mid
    return (sparse[lo][1] if lo<len(sparse) and sparse[lo][0]==state else None),steps
def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('direct',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
    prior=load(a.direct/'state-direct-receipt.json')
    raw=(a.direct/'state-direct.u24').read_bytes()
    assert hashlib.sha256(raw).hexdigest()==prior['table_sha256']
    v=decode(raw); magic,abi,n,nv,nb,ro,vo,end,stride,unbound=v[:10]
    assert (magic,abi,ro,stride,unbound)==(0xc14954,2,10,3,UNBOUND)
    assert 0<nb<MASK and vo==ro+n*3 and end==vo+nv==len(v)
    primary=[]; sparse=[]
    for state in range(n):
        base,packed,world=v[ro+state*3:ro+state*3+3]
        assert world==UNBOUND, 'bound world program cannot be represented'
        vi,flags=packed>>8,packed&255
        primary.append(packed_word(base,flags,nb))
        if flags&SEED_VARIANT:
            assert flags&BASE and vi<len(v)-vo and v[vo+vi]!=base
            second=v[vo+vi];assert 0<=second<nb
            sparse.append((state,second))
        else: assert vi==65535
    assert len(sparse)==nv
    so=H+n; e=so+nv*2
    words=[MAGIC,ABI,n,nb,H,so,nv,e,MASK,UNBOUND,2,0]+primary+[x for row in sparse for x in row]
    assert len(words)==e
    # Every old row re-expands; nonvariants perform no sparse-table lookup.
    steps=collections.Counter(); negative=0
    for s in range(n):
        g,flags=unpack_word(words[H+s]);old,pk,world=v[ro+s*3:ro+s*3+3]
        assert (g,flags,world)==(old,pk&255,UNBOUND)
        if flags&SEED_VARIANT:
            second,k=find_variant(sparse,s);assert second==v[vo+(pk>>8)]
            steps[k]+=1
        else:
            assert find_variant(sparse,s)[0] is None;negative+=1
    raw3=encode(words); assert decode(raw3)==words
    h=math.ceil(len(words)/W)
    a.out.mkdir(parents=True,exist_ok=False)
    (a.out/'state-packed.u24').write_bytes(raw3)
    Image.frombytes('RGB',(W,h),raw3+b'\0'*((W*h-len(words))*3)).save(a.out/'state-packed.png')
    assert Image.open(a.out/'state-packed.png').tobytes()[:len(raw3)]==raw3
    # These are compiler-verified page constants; callers require matching
    # manifest/atlas origin and explicitly certified context before any draw.
    glsl=f"""// Candidate-only ABI v3; world binding is ALWAYS unbound.
const uint CIM_STATE_COUNT={n}u, CIM_STATE_MODELS={nb}u;
const uint CIM_STATE_BASE_OFFSET={H}u, CIM_STATE_ALT_OFFSET={so}u, CIM_STATE_ALT_COUNT={nv}u;
const uint CIM_STATE_HEIGHT={h}u, CIM_STATE_MASK={MASK}u;
uint cimStateWord(sampler2D atlas, ivec2 origin, uint p) {{
    uvec3 b=uvec3(round(texelFetch(atlas,origin+ivec2(int(p&255u),int(p>>8u)),0).rgb*255.0));
    return b.x|(b.y<<8u)|(b.z<<16u);
}}
bool cimStateBase(sampler2D atlas,ivec2 origin,uint state,out uint geom,out uint flags) {{
    ivec2 size=textureSize(atlas,0);
    if(state>=CIM_STATE_COUNT || any(lessThan(origin,ivec2(0))) || any(greaterThan(origin+ivec2(256,int(CIM_STATE_HEIGHT)),size)))return false;
    uint row=cimStateWord(atlas,origin,CIM_STATE_BASE_OFFSET+state);
    geom=row&CIM_STATE_MASK;flags=row>>17u;
    return (flags&64u)!=0u && (((flags&1u)!=0u)?geom<CIM_STATE_MODELS:geom==CIM_STATE_MASK);
}}
bool cimStateSecondObservedSample(sampler2D atlas,ivec2 origin,uint state,uint flags,out uint second) {{
    // Caller passes a verified state and flags from cimStateBase; no seed inference.
    if((flags&8u)==0u || state>=CIM_STATE_COUNT)return false;
    uint lo=0u,hi=CIM_STATE_ALT_COUNT;
    while(lo<hi) {{
        uint mid=(lo+hi)>>1u;
        uint key=cimStateWord(atlas,origin,CIM_STATE_ALT_OFFSET+2u*mid);
        if(key<state)lo=mid+1u;else hi=mid;
    }}
    if(lo>=CIM_STATE_ALT_COUNT)return false;
    uint p=CIM_STATE_ALT_OFFSET+2u*lo;
    if(cimStateWord(atlas,origin,p)!=state)return false;
    second=cimStateWord(atlas,origin,p+1u);return second<CIM_STATE_MODELS;
}}
"""
    (a.out/'state-packed.glsl').write_text(glsl)
    report={'scope':'Observed base geometry candidates only; generation default independent world bindings all UNBOUND; no runtime shader activation or FPS claim.',
      'registry_sha256':prior['registry_sha256'],'geometry_bank_sha256':prior['geometry_bank_sha256'],
      'prior_table_sha256':prior['table_sha256'],'table_sha256':hashlib.sha256(raw3).hexdigest(),
      'states':n,'exact_rows':n,'sparse_seed_sample_rows':len(sparse),'nonvariant_negative_checks':negative,
      'gpu_base_fetches_per_candidate':1,'previous_base_record_words':3,'previous_words':len(v),'packed_words':len(words),
      'reduction_vs_direct_words':1-len(words)/len(v),'binary_bytes':len(raw3),'png_dimensions':[W,h],
      'rgba8_gpu_upper_bound_bytes':W*h*4,'max_sparse_key_search_iterations':max(steps,default=0),'search_histogram':dict(steps),
      'world_programs_bound':0}
    write(a.out/'state-packed-receipt.json',report);print(json.dumps(report,indent=2))
if __name__=='__main__':main()
