#!/usr/bin/env python3
"""Actual native source root program compiler. Ordered neutral WTP plus raw CT
source capability profile. No selected texture, leaf or pixel is transported."""
import argparse,collections,hashlib,json,pathlib,struct
from compile_wrapper_profile import digits4,profile
P=argparse.ArgumentParser(description=__doc__)
for n in ('native-run','wrapper-proof','ct-proof','appearance-proof','custom-pair-proof','shift-proof','out'):
 P.add_argument('--'+n,type=pathlib.Path,required=True)
P.add_argument('--roof-physical-proof',type=pathlib.Path);P.add_argument('--cog-proof',type=pathlib.Path);a=P.parse_args();abi=4 if a.cog_proof else 3 if a.roof_physical_proof else 2;assert abi!=4 or a.roof_physical_proof;R=a.native_run;B=a.wrapper_proof;OUT=a.out;OUT.mkdir(exist_ok=False)
read=lambda p:json.load(open(p));sha=lambda b:hashlib.sha256(b).hexdigest(); rows=lambda p:[json.loads(l)for l in p.open()]
G=read(R/'source-current-original-ct-nested-graph.json');proof=read(B/'proof.json');assert sha((R/'source-current-original-ct-nested-graph.json').read_bytes())==proof['sourceCurrentOriginalGraphSHA256']
leaves={x['sourceChildId']:x for x in rows(R/'source-current-original-ct-inner-leaves.jsonl')};nodes={int(k):v for k,v in G['sourceObjectNodes'].items()}; states=G['sourceNativeStateRoots']; types=rows(R/'source-current-original-ct-type-bindings.jsonl')
FLAG=1<<23;DIRECT=1<<22;NAMED=1<<21
# Raw state fallback is proven by original source full 3490 root historical layer oracle.
words=[int.from_bytes(b,'big') for b in [ (B/'source-wrapper-static.u24').read_bytes()[i:i+3]for i in range(0,(B/'source-wrapper-static.u24').stat().st_size,3)]]
default={r:words[words[words[9]+s-1]+1]or 1 for r,s in struct.iter_unpack('<IH',(B/'source-raw-state-wrapper-directory.bin').read_bytes())}
dirs={s:i for i,s in enumerate(('down','up','north','south','west','east'))}
census=read(a.ct_proof/'source-installed-ct-behavior-census.json');beh={x['sourceBehaviorClass'].replace('/','.'):x for x in census['sourceBehaviors']}
old={x['sourceRawStatePlusOne']:x for x in read(a.shift_proof/'source-live-ct-raw-directory-index.json')}
rawfacts=(a.appearance_proof/'source-raw-appearance-outline-facts.bin').read_bytes()
copycat={r:(m,f,h) for r,m,f,h in struct.iter_unpack('<IBBBx',(a.appearance_proof/'source-raw-copycat-appearance-state-map.bin').read_bytes())}
casing={x['sourceRawNativeStatePlusOne']:x for x in rows(R/'source-current-original-casing-connectivity-registry.jsonl')}
custom={r:(m,p) for r,m,p in struct.iter_unpack("<IBB",(a.custom_pair_proof/"source-raw-custom-pair-properties.bin").read_bytes())}
roofPhysical=list(struct.iter_unpack("<IBB",(a.roof_physical_proof/"source-raw-roof-physical-facts.bin").read_bytes()))if abi>=3 else None
cogFacts=(a.cog_proof/"source-raw-original-cog-size-axis.u8").read_bytes()if abi==4 else None
staticShift=read(a.shift_proof/"source-live-ct-static-shift-resources.json")if abi==4 else None;shiftRecipes={r["sourceRecipeIndex"]:r for r in staticShift["sourceQualifiedStaticOriginalShiftRecipes"]}if staticShift else {};shiftRows=staticShift["sourceStaticOriginalShiftResources"]if staticShift else []
def facts(raw):
 if not 1<=raw<=len(rawfacts)//4:raise ValueError('unknown original raw state')
 block,flags,outline=struct.unpack_from('<HBB',rawfacts,(raw-1)*4);m,f,h=copycat.get(raw,(0,0,0));c=casing.get(raw,{})
 base=[raw,block,flags,outline,c.get('sourceOriginalRegistryGroupId',0),c.get('sourceOriginalSideValidMask',0),m|(f<<2)|(h<<5), (custom.get(raw,(0,0))[0]<<8)|custom.get(raw,(0,0))[1]]
 if roofPhysical is not None:base.extend([roofPhysical[raw-1][0],roofPhysical[raw-1][1]|(roofPhysical[raw-1][2]<<2)])
 if cogFacts is not None:base.append(cogFacts[raw-1])
 return base
def words_to_symbols(w):return b''.join(digits4(x) for x in w)
def local_source_facts(raw_ids,materials=()):
 # Material rows are raw source block-entity state, in native coordinates relative
 # to page origin, not a CT appearance decision. Signed coordinate bias 32.
 material_rows=[];raw_ids=set(raw_ids)
 for x,y,z,raw in materials:
  assert all(-32<=v<32 for v in (x,y,z));raw_ids.add(raw);material_rows.extend([((x+32)<<12)|((y+32)<<6)|(z+32),raw])
 fs=[v for r in sorted(raw_ids)for v in facts(r)];header=[0x434354,abi,len(raw_ids),len(material_rows)//2,8,8+len(fs),8+len(fs)+len(material_rows),0]
 return words_to_symbols(header+fs+material_rows)
def candidates(root):
 n=nodes[root]
 return {root}if n['operator']=='childUnbound' else {k for c in n['orderedChildren']for k in candidates(c['sourceChildId'])}
def qualify(row,canonical):
 b=beh[row['sourceBehaviorClass']]; assert b['sourceBehaviorClassSHA256']==row['sourceBehaviorClassSHA256']; entries=b['sourceVirtualMethodEntries']
 owners=lambda n:{x['owner'].split('/')[-1]for x in entries if x['name']==n}
 mode=0;reason='original source custom world predicate not lowered';props=0
 if not row['sourceWorldIndependentDataTypeProved']:
  raw=row['sourceNativeStatePlusOne'];m,v=custom.get(raw,(0,0));return (m,v,'source runtime raw BE CTType gate')if abi==4 and m==13 else(mode,props,'source runtime-dependent CTType')
 if owners('connectsTo')=={'ConnectedTextureBehaviour'} and owners('isBeingBlocked')=={'ConnectedTextureBehaviour'} and owners('buildContext')=={'ConnectedTextureBehaviour'}:mode=1
 elif owners('connectsTo')=={'ConnectedTextureBehaviour','GlassPaneCTBehaviour'}:mode=2
 elif owners('connectsTo')=={'ConnectedTextureBehaviour','EncasedCTBehaviour'}:mode=3
 elif owners('buildContext')=={'RoofBlockCTBehaviour'} and '[facing=' in canonical and 'half=bottom' in canonical:
  p=dict(x.split('=')for x in canonical.split('[')[1][:-1].split(',')); shapes={'straight':0,'inner_left':1,'inner_right':2,'outer_left':3,'outer_right':4}
  if p.get('shape') in shapes:
   mode=4;props={'south':0,'west':1,'north':2,'east':3}[p['facing']]|(shapes[p['shape']]<<2)
 if roofPhysical is not None and owners('buildContext')=={'RoofBlockCTBehaviour'} and mode==0:
  raw=row['sourceNativeStatePlusOne'];h,slab,sound=roofPhysical[raw-1];assert h and sound==2;mode=8;props=0
 if row['sourceNativeStatePlusOne'] in custom:
  mode,props=custom[row['sourceNativeStatePlusOne']]
 if mode:reason=''
 return mode,props,reason
out=[];blob=bytearray();rootdir=[]
for row in types:
 raw=row['sourceNativeStatePlusOne'];r=states[str(raw)];root=r['sourceRootResourceId'];candidateIDs=candidates(root)
 payload,p=profile(G,[leaves[k]for k in sorted(candidateIDs)],raw)
 # Profile's inferred current representative fallback must match whole source proof.
 if p['originalSourceRawFallbackLayerUsed']: assert p['originalSourceRawFallbackLayerMask']==default[raw]
 oldrow=old.get(raw,{});canonical=oldrow.get('sourceOriginalCanonical','');mode,props,reason=qualify(row,canonical)
 faceWords=[]
 for t,o in zip(row.get('sourceRawStateDirectionTypeResources',[]),row.get('sourceRawStateDirectionOrientationResources',[])):
  assert t['sourceDirection']==o['sourceNominalFace'];f=dirs[t['sourceDirection']];assert f==len(faceWords)
  typeId=t['sourceOriginalCTTypeOrdinal']+1 if t['sourceTypePresent'] else 0
  faceWords.append(typeId|(t.get('sourceOriginalContextRequirementMask',0)<<4)|(dirs[o['sourceUpDirection']]<<12)|(dirs[o['sourceRightDirection']]<<15)|(int(o['sourceMirrorHorizontal'])<<18)|(int(o['sourceMirrorVertical'])<<19))
 # CIW7 root descriptor contains actual source behavior admission mode and raw root
 # properties, immutable source face types/bases, and prior raw static shift recipe index.
 # Static source material graph is separate; no claim it is linked yet.
 recipe=oldrow.get('sourceShiftRecipeIndex',0)if oldrow.get('sourceRawStaticShiftResourceQualified')and oldrow.get('sourceOriginalBehavior')==row['sourceBehaviorClass'] else 0
 if len(faceWords)!=6:
  if mode==13:
   bindings=[z for rr in old.values()if rr['sourceOriginalBehavior']==row['sourceBehaviorClass'] for z in shiftRecipes[rr['sourceShiftRecipeIndex']]['sourceStaticOriginalSpriteDirectionResources']];assert bindings and all(z['sourceNominalDirection']=='up' for z in bindings);tt={shiftRows[z['sourceShiftResourceIndex']-1]['sourceOriginalShiftSheetTypeOrdinal'] for z in bindings};assert tt=={2};typ=2
   for o in row['sourceRawStateDirectionOrientationResources']:
    f=dirs[o['sourceNominalFace']];assert f==len(faceWords);faceWords.append((typ+1 if f==1 else 0)|((3 if f==1 else 0)<<4)|(dirs[o['sourceUpDirection']]<<12)|(dirs[o['sourceRightDirection']]<<15)|(int(o['sourceMirrorHorizontal'])<<18)|(int(o['sourceMirrorVertical'])<<19))
  else:assert mode==0;faceWords=[0]*6

 ctWords=[0x435437,abi,raw,mode,props,recipe,*faceWords]
 off=len(blob); data=payload+words_to_symbols(ctWords);blob.extend(data)
 rootdir.append({'raw':raw,'root':root,'offset':off,'symbols':len(data),'wrapperSymbols':len(payload),'ctWords':len(ctWords),'mode':mode,'props':props,'recipe':recipe,'refusal':reason,'leafIDs':p['actualLocalLeafIdentityOrder']})
assert len(rootdir)==len(types)
(OUT/'source-root-programs.optical-symbols.u8').write_bytes(blob);(OUT/'source-root-program-directory.json').write_text(json.dumps(rootdir,separators=(',',':')))
# Local fact pages permit generic raw-neighbor states without transport of computed appearance.
full=local_source_facts(range(1,33));(OUT/'source-facts-example.optical-symbols.u8').write_bytes(full)
result={'sourceRootProfileABI':abi,'sourceGeneration':G['sourceGeneration'],'sourceCurrentNeutralGraphSHA256':proof['sourceCurrentOriginalGraphSHA256'],'sourceRootProfiles':len(rootdir),'sourceRootProfileBytes':len(blob),'sourceRootProfileSHA256':sha(blob),'sourceNativePredicateModes':dict(collections.Counter(x['mode']for x in rootdir)),'sourceRawStaticShiftRecipeReferences':sum(bool(x['recipe'])for x in rootdir),'sourceNoCurrentSelectedOutputTransported':True,'sourceShaderMaterialBankLinked':False,'sourceMaximumOneRootProfileSymbols':max(x['symbols']for x in rootdir)}
(OUT/'proof.json').write_text(json.dumps(result,indent=2));print(result)
