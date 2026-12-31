"""Pack exact original source raw fact and BE palette operands, not appearance outputs."""
from compile_gik_ct_source_banks import enc,need,dec

def compile_facts(facts,lut):
    need(facts[:2]==[0x434354,4],'original raw source fact ABI')
    n,m,b=facts[2:5];rows=[facts[10+11*j:21+11*j]for j in range(n)]
    need(0<n<191,'raw source fact palette capacity')
    header=[dec(lut[i:i+4])for i in range(0,48,4)]
    need(header[4]==n,'source immutable raw relation row map')
    byid={r[0]:i for i,r in enumerate(rows)};body=bytearray()
    for i,r in enumerate(rows):
        state,block,flags,outline,casing,sides,copycat,custom,height,roof,cog=r
        rel=lut[header[6]+i];need(0<state<131072 and 0<block<65536 and 0<=flags<=3 and 0<=outline<=63 and 0<=copycat<=63 and 0<=custom<65536 and 0<=roof<16 and rel<192,'source raw fact packed operand bounds')
        a=state|(flags<<17)|(outline<<19)|(copycat<<25)
        b0=block|(custom<<16);c=rel|(roof<<8)
        body.extend(enc(a,5)+enc(b0,5)+enc(c,2))
    mats=bytearray()
    for j in range(m):
        key,state=facts[facts[6]+2*j:facts[6]+2*j+2];need(state in byid and key<1<<18,'source raw material palette reference')
        mats.extend(enc(key*192+byid[state],4))
    bes=bytearray()
    for j in range(facts[4]):
        key,state,kind,flags,a,b,c=facts[facts[7]+7*j:facts[7]+7*j+7]
        need(state in byid and key<1<<18 and kind<=3 and flags<=255,'source original raw BE operand')
        bes.extend(enc(key*192+byid[state],4)+enc(kind*256+flags,2)+enc(a,4)+enc(b,4)+enc(c,4))
    matoff=40+len(body);beoff=matoff+len(mats);end=beoff+len(bes)
    head=[0x434643,1,n,m,facts[4],matoff,beoff,end]
    blob=b''.join(enc(x,5)for x in head)+body+mats+bes
    need(len(blob)==end,'source compact fact offset layout')
    # Exact raw operand roundtrip. Unused source opaque roof/outline facts
    # are represented in authenticated immutable source relation rows.
    for i,r in enumerate(rows):
        at=40+12*i;a=dec(blob[at:at+5]);b0=dec(blob[at+5:at+10]);c=dec(blob[at+10:at+12])
        need((a&131071,a>>17&3,a>>19&63,a>>25&63,b0&65535,b0>>16,c>>8,c&255)==(r[0],r[2],r[3],r[6],r[1],r[7],r[9],lut[header[6]+i]),'exact compact raw source fact round trip')
    return blob
