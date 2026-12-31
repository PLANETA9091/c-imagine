#!/usr/bin/env python3
"""Independent actual source multi-root direct CT edit oracle. Decodes raw source page, executes
compact relation action and source native LUT on client-style raw context, then
compares original native source q order and original shifted native UV.
"""
import argparse,json,pathlib,struct
from compile_gik_ct_source_banks import sha,need,dec,decode_texel
from compile_gik_ct_candidate_pages import fnv
from verify_gik_ct_compact_relation import tile_lookup
P=pathlib.Path
F=lambda v:struct.unpack('<f',struct.pack('<I',v&0xffffffff))[0]
FACES=['down','up','north','south','west','east']
DIRS=((0,-1,0),(0,1,0),(0,0,-1),(0,0,1),(-1,0,0),(1,0,0))
OFFSET=((0,1),(0,-1),(-1,0),(1,0),(-1,1),(1,1),(-1,-1),(1,-1))
def load(p):return json.loads(p.read_bytes())
def at(b,o,w=5):return dec(b[o:o+w])
def words(b,o,n,w=5):return [at(b,o+i*w,w)for i in range(n)]
def main():
 p=argparse.ArgumentParser(description=__doc__)
 for x in ('pages','source-run','native-run','root-profiles','static-materials','atlas','palette','out'):p.add_argument('--'+x,type=P,required=True)
 a=p.parse_args();inv={v:i for i,v in enumerate(load(a.palette)['packetBytes'])};result=[]
 receipt=load(a.pages/'receipt.json');raw=receipt['sourceRootProgramNativeStatePlusOne'];roots={x['raw']:x for x in load(a.root_profiles/'source-root-program-directory.json')};root=roots[raw]
 leafs={x['sourceChildId']:x for l in (a.native_run/'source-current-original-ct-inner-leaves.jsonl').open()if(x:=json.loads(l))}
 links={(x['sourceLeafIdentity'],x['sourceShiftRecipeIndex']):x for l in (a.static_materials/'source-neutral-leaf-material-programs.jsonl').open()if(x:=json.loads(l))}
 leaf=leafs[root['leafIDs'][0]];link=links[(root['leafIDs'][0],root['recipe'])]
 qq=[q for b in sorted(leaf['sourceNeutralBuckets'],key=lambda x:6 if x['sourceDirectionOrdinal']<0 else x['sourceDirectionOrdinal'])for q in b['quads']]
 atlas={x['id']:x for l in (a.atlas/'atlas.jsonl').open()if(x:=json.loads(l)).get('type')=='sprite'}
 baseline=None
 for rootResult in receipt['rootResults']:
  rootPosition=rootResult['root'];baseline=None
  for row in rootResult['phases']:
   phase=row['phase'];data=(a.pages/row['nativeMapFile']).read_bytes();need(sha(data)==row['sha256'],'source exact original raw page hash');b=bytes(inv[x]for x in data)
   f=words(b,15600,40);r=words(b,f[38],20);need(r[:2]==[0x43475434,3]and fnv(r[:19])==r[19],'source scheduled raw page ABI')
   rootWords=words(b,r[10],12,4);need(rootWords[3]==3,'actual original source casing connected root')
   cf=words(b,r[11],8,5);pal=[]
   for i in range(cf[2]):
    z=r[11]+40+12*i;x=at(b,z,5);y=at(b,z+5,5);q=at(b,z+10,2)
    pal.append({'state':x&131071,'flags':x>>17&3,'outline':x>>19&63,'copycat':x>>25&63,'block':y&65535,'custom':y>>16,'roof':q>>8,'row':q&255})
   H=b[r[13]:r[14]];need(len(H)==125,'raw source halo')
   coord={(x,y,z):pal[H[(x+2)+5*(z+2)+25*(y+2)]]for y in range(-2,3)for z in range(-2,3)for x in range(-2,3)}
   lut=b[r[18]:r[15]];head=words(lut,0,12,4);center=coord[0,0,0]
   ctx=load(a.source_run/(phase+'-native-context.json'));sample=next(x for x in ctx['samples']if x['sourcePosition']==rootPosition);native=sample['sourceLayers'][0]['sourceBakedQuads'] if sample['sourceLayers'] else []
   need(all(coord[tuple(x['offset'])]['state']==x['facts']['nativeStatePlusOne']for x in sample['sourceOpticalContext']),'actual source raw halo bytes')
   mats={}
   for idx in range(cf[3]):
    key,pidx=divmod(at(b,r[11]+cf[5]+4*idx,4),192);q=((key>>12)-34,((key>>6)&63)-34,(key&63)-34);mats[q]=pal[pidx]
   if not row['rootPresent']:
    need(center['state']!=raw and not native,'native removed root has visible source geometry');result.append({'root':rootPosition,'phase':phase,'sourceRootAbsent':True,'sourceNativeVisibleQOrderExact':0,'sourceNativeNonUVWordsExact':0,'sourceNativeUVControlsExact':0,'sourceRawPairControls':0,'actualOriginalSourceOpaqueTexels':0});continue
   add=lambda a,b:tuple(x+y for x,y in zip(a,b))
   mul=lambda a,n:tuple(v*n for v in a)
   def appearance(x,other,delta,face,apos):
    if x['flags']&1:return x
    mode=x['copycat']&3;sf=x['copycat']>>2&7;of=other['copycat']>>2&7;sh=x['copycat']>>5&1;oh=other['copycat']>>5&1
    need(mode in (1,2)and sf<6,'source appearance known')
    same=x['block']==other['block']
    if mode==1 and not same:return x
    if mode==2 and not same:
     return x if sf!=(face^1) else mats[apos]
    ax=1 if sf<2 else 2 if sf<4 else 0;sgn=1 if sf&1 else -1;opposed=sf==(of^1);value=delta[ax]
    ignored=(delta[1]==0 if sh!=oh else opposed and value in (0,sgn))if mode==1 else opposed and value!=sgn
    return x if ignored else mats[apos]
   def tri(at0):v=lut[at0];need(v in (1,2),'source native raw ternary unknown');return v==2
   rowbase=lambda b:head[7]+73*b['row']
   pairChecks=0
   def pair(face,j,pos):
    nonlocal pairChecks
    b=coord[pos];ap=appearance(b,center,pos,face,pos);idx=2*(face*8+j)+int(bool(b['copycat']&3));v=at(lut,rowbase(ap)+2*(idx//3),2);op=v>>((2-idx%3)*4)&15;pairChecks+=1
    if op in (1,2):return op==2
    need(3<=op<12,'source original casing blocker continuation')
    blocked=False
    if head[10]&(1<<face):
     front=add(pos,DIRS[face]);ff=coord[front];need(ff['flags']&2,'source original blocker outline authority')
     if ff['outline']&(1<<(face^1)):
      centerFront=DIRS[face];fa=appearance(ff,coord[centerFront],pos,face^1,front);blocked=tri(rowbase(fa)+64+face)
    v=(op-3)//3 if blocked else (op-3)%3;need(v in (1,2),'source actual casing continuation known');return v==2
   cfmn=at(b,r[14]);cfm=dict(zip(words(b,r[14]+5,2*cfmn)[::2],words(b,r[14]+5,2*cfmn)[1::2]))
   visible=[];tiles=[]
   for face,d in enumerate(DIRS):
    m=cfm[coord[d]['state']];need(m&(1<<(face+6)),'source exact original current direct face authority');v=bool(m&(1<<face));visible.append(v)
    if not v:tiles.append(None);continue
    w=rootWords[6+face];req=w>>4&255;ty=(w&15)-1;up=DIRS[w>>12&7];right=DIRS[w>>15&7]
    if face&1:right=mul(right,-1)
    if face==0:right=mul(right,-1);up=mul(up,-1)
    if w&(1<<18):right=mul(right,-1)
    if w&(1<<19):up=mul(up,-1)
    bits=0;gates=[5,9,6,10]
    for j,(x,y)in enumerate(OFFSET):
     if not req&(1<<j)or(j>=4 and bits&gates[j-4]!=gates[j-4]):continue
     if pair(face,j,add(mul(right,x),mul(up,y))):bits|=1<<j
    tiles.append(tile_lookup(lut,head,ty,req,bits))
   selected=[(i,q,m)for i,(q,m)in enumerate(zip(qq,link['sourceQMaterialBinding']))if q['bucket']=='unculled'or visible[FACES.index(q['bucket'])]]
   need(len(selected)==len(native),'actual original source visible q count')
   geom=words(b,0,34);static=words(b,geom[22],16);uv=0;nonuv=0;alpha=0
   for (i,q,m),actual in zip(selected,native):
    need(q['bucket']==actual['bucket']and q['face']==actual['face'],'actual original native visible q order')
    for j in range(32):
     if j%8 not in (4,5):need(q['rawPackedVertices'][j]==actual['rawPackedVertices'][j],'original native q nonUV exact');nonuv+=1
    sourceTile=tiles[q['faceOrdinal']]
    need(sourceTile is not None,'source actual visible CT nominal face')
    mat=link['sourceNativeMaterialRows'][m['sourceCTEligibleLocalMatQ44']];grid=mat['sourceNativeCTSheetSize'];target=atlas[mat['sprite']]['bounds'];orig=list(map(F,q['atlasBoundsBits']))
    for k in range(4):
     for j in range(2):
      unit=(F(q['rawPackedVertices'][8*k+4+j])-orig[j])/(orig[j+2]-orig[j])
      expected=(unit+(sourceTile%grid if j==0 else sourceTile//grid))/grid
      measured=(F(actual['rawPackedVertices'][8*k+4+j])-target[j])/(target[j+2]-target[j])
      need(abs(expected-measured)<1e-5,'actual original source shifted native UV');uv+=1
    qp=b[static[6]+6*i:static[6]+6*i+6];need(qp[1]==1 and qp[2]>0,'source actual static shift binding')
    sh=words(b,static[7]+25*(qp[2]-1),5);tex=b[sh[1]:sh[1]+sh[2]];hdr=words(tex,0,16,4);mask=sh[3]|sh[4]<<32
    need(mask&(1<<sourceTile),'source selected original casing tile wholly opaque')
    for y in range(hdr[4]):
     for x in range(hdr[3]):need(decode_texel(tex,sourceTile,x,y,hdr)[3]==255,'actual source selected alpha255');alpha+=1
   if baseline is None:baseline=tiles
   if phase=='restore':need(tiles==baseline,'actual original source CT restore exact')
   result.append({'root':rootPosition,'phase':phase,'sourceComputedSixTiles':tiles,'sourceNativeVisibleQOrderExact':len(selected),'sourceNativeNonUVWordsExact':nonuv,'sourceNativeUVControlsExact':uv,'sourceRawPairControls':pairChecks,'actualOriginalSourceOpaqueTexels':alpha})
 a.out.write_text(json.dumps({'actualSourceNativeRawEditControls':result,'graphicsExecuted':False,'sourceSelectedOutputTransported':False},indent=2));print(json.dumps(result))
if __name__=='__main__':main()
