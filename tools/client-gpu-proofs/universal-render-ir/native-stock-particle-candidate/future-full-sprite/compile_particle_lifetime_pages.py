#!/usr/bin/env python3
"""Compile actual source raw pre-first-tick lifetime state and immutable original native atlas crops, never per-tick positions, into generic native map pages. Explicit unsupported source program/eligibility/world/texture boundaries."""
import argparse,pathlib,json,hashlib,struct,re,math,collections
import numpy as np
P=argparse.ArgumentParser();P.add_argument('source',type=pathlib.Path);P.add_argument('native_corpus',type=pathlib.Path);P.add_argument('uv_capabilities',type=pathlib.Path);P.add_argument('palette_java',type=pathlib.Path);P.add_argument('out',type=pathlib.Path);a=P.parse_args();a.out.mkdir(parents=True,exist_ok=False)
base=192;cap=8;record_words=32;header_words=20;record_offset=128;mat_offset=2048;pixel_offset=2176;magic=0x43494d50;origin=[7,102,-7];airlo=[-8,-2,-10];airhi=[9,8,9];sha=lambda b:hashlib.sha256(b).hexdigest();
text=a.palette_java.read_text();parse=lambda k:list(map(int,re.search(r'int\[\] '+k+r'=\{([0-9,]+)\}',text).group(1).split(',')));packet=parse('PACKET');rgb=parse('RGB');assert len(packet)==len(rgb)==base
W=lambda x:struct.unpack('<I',struct.pack('<f',float(x)))[0];F=lambda x:struct.unpack('<f',struct.pack('<I',x['f32']))[0];D=lambda x:struct.unpack('<d',struct.pack('<Q',int(x)))[0];FD=lambda x:D(x['f64']);
def fields(x):return {k.split(':')[0].split('.')[-1]:v for k,v in x.items()}
def words(x):
 assert 0<=x<2**32;digits=[]
 for _ in range(5):digits.append(x%base);x//=base
 assert not x;return digits[::-1]
def hashwords(ws):
 x=0x811c9dc5
 for w in ws:x=((x^w)*0x1000193)&0xffffffff
 return x
# Derive capability class shapes from complete actual native hierarchy (not particle identity allowlist).
corpus=json.loads(a.native_corpus.read_text());caps={x['class'].replace('/','.') for x in corpus['particleClasses'] if x['baseTickAndIntrinsicMoveCandidate'] and x['sourceQuadDispatchCandidate']};uv=json.loads(a.uv_capabilities.read_text());profiles={x['sourceClass']:x['wireCapability'] for x in uv['sourceCapabilityRows'] if x['admitted']};caps&=profiles.keys()
initial={};layers={};all_ticks=collections.defaultdict(list);light={};sprite_sources={};events={};actual_draw={};
for file in sorted(a.source.glob('frame-*.json')):
 v=json.loads(file.read_text())
 for row in v['nativeParticleRows']:layers[row['sourceParticleLifetimeLocal']]=row['sourceNativeLayerIdentity']
 for t in v['actualNativeSourceTicks']:
  ident=t['actualNativeParticleLifetimeId']; raw=fields(t['actualSourcePreTickRawFields']);all_ticks[ident].append(t)
  if ident not in initial:initial[ident]=(t['sourceClass'],raw,t['actualSourceCatnipLevelClock'])
 for e in v['actualNativeSourceEvents']:
  if e['kind']=='actualSourceParticleEngineCreateReturn':events[e['actualNativeParticleLifetimeId']]=e
 for dr in v['actualNativeSourceDraws']:
  i=dr['actualNativeParticleLifetimeId'];q=dr['actualSourceRawVertexInputs']
  if q and i not in light:light[i]=q[0][12];actual_draw[i]=dr
 for e in v.get('actualSourceGpuReadback',{}).get('sourceSameFrameVisibleParticleAtlasLinks',[]):
  if 'sourceSpriteReadback' in e:
   m=e['sourceSpriteReadback']; sprite_sources[m['sourceAtlas'],m['sourceSprite']]=m
materials=[];material_ids={};pixel_words=[];rows=[];refused=[];raw_ids=[];max_error=0.;no_clip_exact=0;motion_compare=0
for ident,(k,s,clock) in sorted(initial.items()):
 # Unknown or unsubmitted original programs never get visible geometry. Native source visibility not forced.
 if k not in caps or s['age']!=0 or s['removed'] or s['stoppedByCollision'] or ident not in light or (profiles.get(k)==1 and ('uo' not in s or 'vo' not in s)) or not isinstance(s.get('sprite'),dict):
  refused.append({'sourceLifeId':ident,'sourceClass':k,'reason':'source program or original visibility/material/first-age authority unadmitted'});continue
 if layers.get(ident) not in ('TERRAIN_SHEET','PARTICLE_SHEET_OPAQUE') or F(s['roll'])!=0 or F(s['oRoll'])!=0 or F(s['alpha'])!=1 or s['speedUpWhenYMotionIsBlocked']:
  refused.append({'sourceLifeId':ident,'sourceClass':k,'reason':'roll / translucent / blocked-Y acceleration not admitted'});continue
 sprite=s['sprite'];key=sprite['sourceAtlas'],sprite['sourceSprite'];m=sprite_sources.get(key)
 if m is None:
  refused.append({'sourceLifeId':ident,'sourceClass':k,'reason':'no actual source static material witness'});continue
 if key not in material_ids:
  raw=(a.source/'gpu-rgba'/(m['actualSourceAtlasPixelsSha256']+'.rgba')).read_bytes();w,h=m['sourcePixelSize'];assert w*h*4==len(raw) and sha(raw)==m['actualSourceAtlasPixelsSha256'];assert all(x in (0,255) for x in raw[3::4]),'translucent source material not admitted'
  mid=len(materials);material_ids[key]=mid;materials.append({'sourceAtlas':key[0],'sourceSprite':key[1],'width':w,'height':h,'pixelSymbolOffset':pixel_offset+len(pixel_words)*5,'actualSourceStaticAtlasPixelsSHA256':sha(raw)});pixel_words += [int.from_bytes(raw[i:i+4],'little') for i in range(0,len(raw),4)]
 mid=material_ids[key];pos=[FD(s[p])-origin[j] for j,p in enumerate('xyz')];prev=[FD(s[p+'o'])-origin[j] for j,p in enumerate('xyz')];vel=[FD(s[p+'d']) for p in 'xyz'];bb=[D(v)-origin[j%3] for j,v in enumerate(s['bb']['aabbf64'])];r=[profiles[k], int(s['hasPhysics']),s['age'],s['lifetime'],*map(W,pos),*map(W,prev),*map(W,vel),*map(W,bb),W(F(s['gravity'])),W(F(s['friction'])),W(F(s['quadSize'])),W(F(s['uo'])) if profiles[k]==1 else 0,W(F(s['vo'])) if profiles[k]==1 else 0,*[W(F(s[x])) for x in ['rCol','gCol','bCol','alpha']],int(light[ident]),mid,int(s['onGround'])];assert len(r)==31;r.append(hashwords(r));rows.append(r);raw_ids.append(ident)
 # Independent f32 local provisional replay vs actual source unclipped native ticks. Never classify collision from final source output for the runtime page: target air box will be checked by actual server at setup.
 p0=np.array(pos,dtype=np.float32);v0=np.array(vel,dtype=np.float32);lo=np.array(bb[:3],dtype=np.float32);hi=np.array(bb[3:],dtype=np.float32)
 for t in all_ticks[ident]:
  pre=fields(t['actualSourcePreTickRawFields']);post=fields(t['actualSourcePostTickRawFields']);
  if pre['stoppedByCollision'] or pre['age']>=pre['lifetime']:break
  v0[1]-=np.float32(.04)*np.float32(F(s['gravity']));lo+=v0;hi+=v0;p0=np.array([(lo[0]+hi[0])*.5,lo[1],(lo[2]+hi[2])*.5],dtype=np.float32);v0*=np.float32(F(s['friction']));actual=np.array([FD(post[p])-origin[j]for j,p in enumerate('xyz')]);err=max(abs(actual-p0));motion_compare+=1
  if err>1e-4:break
  no_clip_exact+=1;max_error=max(max_error,float(err))
assert rows and len(materials)<=8 and pixel_offset+5*len(pixel_words)<=16384
bank=[];pages=[]
for n in range(0,len(rows),cap):
 subset=rows[n:n+cap];hdr=[magic,1,len(subset),0,*[x&0xffffffff for x in origin],*[x&0xffffffff for x in airlo],*[x&0xffffffff for x in airhi],record_offset,record_words,mat_offset,len(materials),pixel_offset,pixel_offset+5*len(pixel_words)];assert len(hdr)==19;hdr.append(hashwords(hdr));page=[0]*16384
 def put(off,ws):
  d=[v for x in ws for v in words(x)];page[off:off+len(d)]=d
 put(0,hdr);put(record_offset,[w for r in subset for w in r]);put(mat_offset,[w for m in materials for w in (m['width'],m['height'],m['pixelSymbolOffset'])]);put(pixel_offset,pixel_words);data=bytes(packet[x]for x in page);bank.append(data);pages.append({'page':len(pages),'sourceLifeIds':raw_ids[n:n+cap],'sourceLifetimeRecords':len(subset),'rawMapSHA256':sha(data)})
(a.out/'source-raw-lifetime-pages.bin').write_bytes(b''.join(bank));(a.out/'receipt.json').write_text(json.dumps({'scope':'Raw first-source-native-tick input, original source static material pixels only, initial native packed light witness; target current client clock, no per-frame final pose or pixels. Physical source particles admitted only when actual target world raw empty box is verified and simulated swept AABB remains inside. No collision prediction outside certified box; no dynamic-light, translucent, custom invisible source orbit visibility claims. Raw source initial world float64 narrowed to bounded local f32.', 'actualSourceLifetimes':len(initial),'admittedRawSourceLifetimes':len(rows),'refusedSourceLifetimes':refused,'materialCount':len(materials),'materials':materials,'maxParticlePageCapacity':cap,'pages':pages,'wireSha256':sha(b''.join(bank)),'actualSourceRuntimeLocalF32TrajectoryComparedTicks':motion_compare,'actualObservedUnclippedMatchingSourceTicks':no_clip_exact,'maxObservedUnclippedErrorWorldUnits':max_error,'packetPalette':packet,'paletteRgb':rgb,'recordWords':record_words,'headerWords':header_words,'airBoundsLocal':[airlo,airhi],'worldOrigin':origin,'sourceFirstAge':0,'nativeUvCapabilitiesSha256':sha(a.uv_capabilities.read_bytes()),'sourceNativeCapabilityClassCount':len(caps),'nativeTargetRuntimeVerified':False},indent=2));print('raw lifetimes',len(rows),'pages',len(pages),'materials',len(materials),'source unclipped f32 controls',no_clip_exact,'max err',max_error,'refused',len(refused))
