"""Build the stock-validated palette-index shader from exact native-safe shader inputs. No anchor changes."""
import argparse, hashlib, re, math
from pathlib import Path
HASHES = {'native-safe': ('dbff1166a9207d3b5bfba235ea724a771308cd82f73f38339609b5ac441cefef', 'bc8a5790653e628d4d6760d344dac08dd021179cfdf4a88b2e0a21805d6820c1'), 'palette-index': ('ea26bd634411a3da9932d82b3339ef1aabe7b0363a5209de871cbc52367aa8f2', 'df24e7cac9e3d8f6171b5155c4afdf83d93b278c73f82479c8f5d590aabd46f9')}

def resident(s, ext):
    dr = 'out' if ext == 'vsh' else 'in'
    s = s.replace(f'flat {dr} int cimProxy;', f'flat {dr} ivec4 omegaProxy;\n#define cimProxy omegaProxy.x')
    s = s.replace(f'flat {dr} ivec2 cimPage;', f'flat {dr} ivec4 cimPage;')
    if ext == 'vsh':
        s = s.replace('cimPage=ivec2(-1);', 'cimPage=ivec4(-1);').replace('cimProxy=0;', 'omegaProxy=ivec4(0);')
        b = s.index('uint omegaResident(int id) {')
        e = s.index('\n}', b) + 2
        s = s[:b] + 'uint omegaResident(int id) {\n int at=3600+10*id; int x=cvRead(at,3),w=cvRead(at+3,2),y=cvRead(at+5,3),z=cvRead(at+8,2);\n if(x<1||x>65535||y<0||y>65535||w<0||w>8191||z<0||z>65535)return 0x80000000u;\n uint profile=uint(y)|(uint(z)<<16u);int k=0;\n if(profile==0u){k=0;}else if(profile==uint(24575)<<16u){k=1;}\n else if(cimPage.z==-1||uint(cimPage.z)==profile){cimPage.z=int(profile);k=2;}\n else if(cimPage.w==-1||uint(cimPage.w)==profile){cimPage.w=int(profile);k=3;}\n else{return 0x80000000u;}\n // -1 is the empty profile sentinel; never claim it as a valid cached profile.\n if(profile==0xffffffffu)return 0x80000000u;\n return uint(x)|(uint(w)<<16u)|(uint(k)<<29u);\n}' + s[e:]
        old = 'for(int i=1;i<min(cimVarTile.x,9);i++){uint r=omegaResident(i);if(i<=4)omegaResidentLo[i-1]=r;else omegaResidentHi[i-5]=r;}'
        assert old in s
        s = s.replace(old, 'cimPage.y=int(0x80000000u);omegaProxy.yzw=ivec3(int(0x80000000u));\n      int omegaStart=max(1,cimVarTile.x-12);\n      for(int i=omegaStart;i<cimVarTile.x;i++){int j=i-omegaStart;uint r=omegaResident(i);if(j<4)omegaResidentLo[j]=r;else if(j<8)omegaResidentHi[j-4]=r;else if(j<11)omegaProxy[j-7]=int(r);else cimPage.y=int(r);}')
    else:
        b = s.index('if(idx<=8){')
        e = s.index('\n int at=3600', b)
        s = s[:b] + 'int slot=idx-max(1,cimVarTile.x-12);\n if(slot>=0&&slot<12){uint rw=slot<4?omegaResidentLo[slot]:slot<8?omegaResidentHi[slot-4]:slot<11?uint(omegaProxy[slot-7]):uint(cimPage.y);if((rw&0x80000000u)==0u){int k=int(rw>>29u);uint yz=k==0?0u:k==1?(24575u<<16u):k==2?uint(cimPage.z):uint(cimPage.w);return ivec4(int(rw&65535u),int(yz&65535u),int(yz>>16u),int((rw>>16u)&8191u));}}' + s[e:]
    return s

def index(s, v):
    m = re.search('const uvec4 omegaPCimRgbSymbol\\[64\\]=([^;]+);', v)
    if not m:
        raise ValueError('native-safe RGB table absent')
    entries0 = [int(n) for n in re.findall('(\\d+)u', m[1])]
    if len(entries0) != 256:
        raise ValueError('unexpected palette table')
    rgb = {v & 255: v >> 8 for v in entries0 if v != 4294967295}
    mul = 3375993733
    bits = 5
    idx = [(rgb[i] * mul & 4294967295) >> 32 - bits for i in range(16)]
    if len(set(idx)) != 16:
        raise ValueError('quick-index collision')
    entries = [4294967295] * 2 ** bits
    for j, id in enumerate(idx):
        entries[id] = rgb[j] << 8 | j
    src = re.search('int cimSymbol\\(int p\\)\\{uint rgb=cimMapRgb\\(ivec2\\(p&127,p>>7\\)\\);(.*?)\\}', s)
    assert src
    gl = 'int omegaFullSymbol(uint rgb){' + src[1] + '}\nint cimSymbol(int p){return omegaFullSymbol(cimMapRgb(ivec2(p&127,p>>7)));}\n'
    gl += 'const uvec4 omegaQuick[' + str(len(entries) // 4) + ']=uvec4[](' + ','.join(('uvec4(' + ','.join((str(v) + 'u' for v in entries[j:j + 4])) + ')' for j in range(0, len(entries), 4))) + ');\n'
    gl += f'int omegaPairedIndex(int p){{\n ivec2 at=ivec2(p&127,p>>7);uint hi=cimMapRgb(at),lo=cimMapRgb(at+ivec2(1,0)); \n if(hi=={rgb[0]}u&&lo<={rgb[15]}u){{int h=int((lo*{mul}u)>>{32 - bits}u);uint v=omegaQuick[h>>2][h&3];return (v>>8u)==lo?int(v&255u):-1;}}\n int a=hi=={rgb[0]}u?0:omegaFullSymbol(hi),b=omegaFullSymbol(lo);return a<0||b<0?-1:192*a+b;\n}}\n'
    s = s[:src.start()] + gl + s[src.end():]
    q = 'int idx=ccRead(144+2*((p.y*12+p.z)*12+p.x),2);'
    assert q in s
    s = s.replace(q, 'int idx=omegaPairedIndex(144+2*((p.y*12+p.z)*12+p.x));')
    q = 'if(!ccInit()||ccRead(143,1)!=1||cimSourceLight2.y!=1.)discard;'
    assert q in s
    s = s.replace(q, 'if(cimSourceLight2.y!=1.)discard;ccDirections=cimVarPage.w*2;ccDictUsed=cimVarTile.x;ccDictWidth=ccDirections+2;')
    return s

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('vertex', type=Path)
    p.add_argument('fragment', type=Path)
    p.add_argument('out', type=Path)
    args = p.parse_args()
    sha = lambda seq: tuple((hashlib.sha256(z).hexdigest() for z in seq))
    raw = [args.vertex.read_bytes(), args.fragment.read_bytes()]
    if sha(raw) != HASHES['native-safe']:
        p.error('input hashes do not match previous native-safe output')
    if args.out.exists():
        p.error('output already exists')
    v, f = [s.decode('utf-8') for s in raw]
    f = index(resident(f, 'fsh'), v)
    v = resident(v, 'vsh')
    res = [z.encode() for z in (v, f)]
    if sha(res) != HASHES['palette-index']:
        p.error('incorrect transformed output')
    args.out.mkdir(parents=True, exist_ok=False)
    for n, data, h in zip(('text.vsh', 'text.fsh'), res, sha(res)):
        (args.out / n).write_bytes(data)
        print(h, n)
if __name__ == '__main__':
    main()
