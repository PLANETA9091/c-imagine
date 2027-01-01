#!/usr/bin/env python3
"""Bind original initialized particle state (not source draw geometry) to stock
mode7 immutable rank pages. Same-frame original materials only; no live source
clock, collision/light authority, or automatic target activation."""
import argparse,collections,hashlib,json,pathlib,struct
sha=lambda b:hashlib.sha256(b).hexdigest()
stable=lambda x:sha(json.dumps(x,sort_keys=True,separators=(',',':')).encode())
def need(x,m):
    if not x:raise ValueError(m)
def bits(x):return struct.unpack('<I',struct.pack('<f',x))[0]
def f(v):return struct.unpack('<f',struct.pack('<I',v))[0]
def double(v):return struct.unpack('<d',struct.pack('<Q',int(v)))[0]
def fnv(ws):
    h=0x811c9dc5
    for w in ws:h=((h^w)*0x1000193)&0xffffffff
    return h
def u(v):return v&0xffffffff
def main():
    p=argparse.ArgumentParser(description=__doc__)
    for n in ('bridge','sourceFrames','rank','pack','previousDormant','out'):p.add_argument(n,type=pathlib.Path)
    a=p.parse_args()
    j=json.loads(a.bridge.read_bytes());r=json.loads(a.rank.read_bytes());old=a.previousDormant.read_bytes()
    need(j['schema']=='cim.native-particle-frame-input.v1' and j['sourceCaptureOnly'] and not j['productionActivationApproved'],'private verified bridge')
    palette=r['packetBytes'];rgb=r['rgb'];idx={b:i for i,b in enumerate(palette)};rgb_by_byte=dict(zip(palette,rgb))
    need(len(palette)==192 and len(idx)==192 and len(set(rgb))==192,'rank cardinality')
    need([r[x]for x in ('displacementAt','keyTableAt','tableEnd')]==[15800,15864,16120],'rank ABI')
    template=bytearray([palette[0]]*16384);template[15800:15864]=bytes(r['displacementPacketBytes']);template[15864:16120]=bytes(r['keyTablePacketBytes'])
    for s,c in enumerate(rgb):
        bucket=((c*3299126473)&0xffffffff)^(c>>12);dc=rgb_by_byte[template[15800+(bucket&63)]]
        slot=((((c*256696997)&0xffffffff)^(c>>18))+(((dc*57)^(dc>>9))&63))&255
        word,k=divmod(slot,32);occ=r['occupancyMasks'][word]
        need(occ&(1<<k) and rgb_by_byte[template[15864+slot]]==c and r['occupancyPrefixes'][word]+(occ&((1<<k)-1)).bit_count()==s,'rank inverse')
    def word(b,o):
        need(o+5<=len(b),'rank extent');w=0
        for x in b[o:o+5]:w=w*192+idx[x]
        need(w<=0xffffffff,'rank word');return w
    def put(b,o,w):
        need(0<=w<=0xffffffff,'raw word')
        for k in reversed(range(5)):b[o+k]=palette[w%192];w//=192
    hdr=[word(old,5*i)for i in range(24)]
    need(hdr[0]==0x43494d50 and hdr[1]==0 and hdr[-1]==fnv(hdr[:-1]),'old dormant mode7 ABI')
    need(old[15800:16120]==template[15800:16120],'same immutable rank keys')
    origin=[v if v<2**31 else v-2**32 for v in hdr[4:7]]
    draws=collections.defaultdict(list)
    for frame in j['frames']:
        for d in frame['orderedBillboardInputs']:draws[str(d['sourceLifetimeLocal'])].append(d)
    records=[];materials=[];material_keys={};refusals=[];clock=set();trace=[]
    for i,anchor in sorted(j['sourceNativeAgeZeroTickAnchors'].items(),key=lambda x:int(x[0])):
        ds=draws[i]
        if not ds or not anchor['sourceMotionNode'].startswith('original-inherited-base-tick/move;'):
            refusals.append({'sourceLifetimeLocal':int(i),'reason':'unsubmitted/no same-frame atlas or unadmitted original tick program'});continue
        raw=anchor['sourceRawAgeZeroPreTickFields'];need(stable(raw)==anchor['sourceRawStateSHA256'],'exact source raw state identity')
        s={k.split(':')[0].split('.')[-1]:v for k,v in raw.items()}
        need(s['age']==0 and not s['removed'] and not s['stoppedByCollision'] and not s['onGround'] and not s['speedUpWhenYMotionIsBlocked'],'initial mode7 world-state restriction')
        F=lambda key:s[key]['f32'];D=lambda key:double(s[key]['f64'])
        need(F('roll')==F('oRoll')==0 and F('alpha')==0x3f800000 and 0<s['lifetime']<=64,'mode7 binary alpha/roll/lifetime')
        keys={d['materialKey']for d in ds};need(len(keys)==1,'native material changed; no dynamic-material support')
        key=next(iter(keys));m=j['materials'][key];need((m['sourceAtlas'],m['sourceSprite'],m['sourceSpriteUvRawBits'])==(s['sprite']['sourceAtlas'],s['sprite']['sourceSprite'],s['sprite']['sourceUvRawBits']),'material versus actual anchor identity')
        lights={v[4]for d in ds for v in d['sourceRawCornerUvLightRgba']};need(len(lights)==1 and (next(iter(lights))&~0x00f000f0)==0,'native packed light changed/unknown')
        need(all(v[5:9]==[F(x)for x in ('rCol','gCol','bCol','alpha')] and d['sourceRawScaleF32']==F('quadSize') for d in ds for v in d['sourceRawCornerUvLightRgba']),'native tint/size differs from age-zero')
        if key not in material_keys:
            blob=(a.sourceFrames/'gpu-rgba'/(m['actualSourceAtlasPixelsSha256']+'.rgba')).read_bytes();w,h=m['sourcePixelSize']
            need(len(blob)==w*h*4 and sha(blob)==m['actualSourceAtlasPixelsSha256'] and all(x in (0,255)for x in blob[3::4]),'original native material refused')
            material_keys[key]=len(materials);materials.append((w,h,blob,key))
        mid=material_keys[key]; pos=[bits(D(c)-origin[k])for k,c in enumerate('xyz')]; prev=[bits(D(c+'o')-origin[k])for k,c in enumerate('xyz')]
        bb=[bits(double(v)-origin[k%3])for k,v in enumerate(s['bb']['aabbf64'])]
        row=[1,int(s['hasPhysics']),0,s['lifetime'],*pos,*prev,*[bits(D(c+'d'))for c in 'xyz'],*bb,*[F(x)for x in ('gravity','friction','quadSize','uo','vo','rCol','gCol','bCol','alpha')],next(iter(lights)),mid,0]
        need(len(row)==31,'mode7 record words');row.append(fnv(row));records.append(row)
        clock.add((anchor['sourceTickWorldClock'],anchor['sourceCatnipClock'],anchor['sourceCatnipLevelClock']))
        trace.append({'sourceLifetimeLocal':int(i),'sourceRawStateSHA256':anchor['sourceRawStateSHA256'],'sourceNativeClassSHA256':anchor['sourceNativeClassSHA256'],'sourceNativeLayerOperationsSHA256':ds[0]['sourceNativeLayerOperationsSHA256'],'sourceMaterialKey':key,'sourceOriginalDrawWitnesses':len(ds),'recordSHA256':stable(row)})
    need(len(clock)==1,'multiple original source clock cohorts require separate pages')
    need(len(records)==hdr[2] and len(materials)==hdr[16],'existing native mode7 witness scope changed')
    page=template.copy()
    for k,w in enumerate(hdr):put(page,k*5,w)
    for n,row in enumerate(records):
        for k,w in enumerate(row):put(page,hdr[13]+5*(n*hdr[14]+k),w)
        need([word(old,hdr[13]+5*(n*hdr[14]+k))for k in range(32)]==row,'prior exact raw lifetime record differs')
    off=hdr[17]
    for n,(w,h,blob,key) in enumerate(materials):
        for k,v in enumerate((w,h,off)):put(page,hdr[15]+15*n+5*k,v)
        for k in range(0,len(blob),4):put(page,off,int.from_bytes(blob[k:k+4],'little'));off+=5
    need(off==hdr[18] and bytes(page)==old,'full 16KiB prior mode7 raw page exact reconstruction')
    a.out.mkdir(parents=True,exist_ok=False)
    (a.out/'phase-dormant.map').write_bytes(page)
    report={'schema':'cim.native-particle-mode7-age-zero-rank-admission.v1','sourceFrameInputSHA256':sha(a.bridge.read_bytes()),'sourceRankSHA256':sha(a.rank.read_bytes()),'packSHA1':hashlib.sha1(a.pack.read_bytes()).hexdigest(),'packSHA256':sha(a.pack.read_bytes()),'rawPageSHA256':sha(page),'exactPriorDormantPageReconstruction':True,'exactNativeRawRecordWords':len(records)*32,'nativeAgeZeroLifetimes':len(records),'sourceObservedDraws':sum(x['sourceOriginalDrawWitnesses']for x in trace),'originalOpaqueMaterials':len(materials),'originalSourceClockCohorts':list(clock),'sourceClockNotTargetClock':True,'sourceInitialRngReplayed':False,'targetLiveCollisionLightClockAuthority':False,'productionActivationApproved':False,'rawRecordWitnesses':trace,'refusedLifetimes':refusals}
    (a.out/'receipt.json').write_text(json.dumps(report,indent=2)+'\n');print(json.dumps({k:v for k,v in report.items()if k not in ('rawRecordWitnesses','refusedLifetimes')}))
if __name__=='__main__':main()
