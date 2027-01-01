#!/usr/bin/env python3
"""Compile independently checked original particle *inputs*, not rendered meshes.
Historical private observations only. No constructor replay/RNG guessing, source
camera substitution, production activation or server-side per-frame work."""
import argparse,collections,hashlib,json,pathlib
sha=lambda b:hashlib.sha256(b).hexdigest()
stable=lambda x:sha(json.dumps(x,sort_keys=True,separators=(',',':')).encode())
load=lambda x:json.loads(x.read_bytes())
def need(ok,msg):
    if not ok: raise ValueError(msg)
def field(row,name):
    v=[x for k,x in row.items() if '.'+name+':' in k]
    need(len(v)==1,'ambiguous or missing original field '+name);return v[0]
def compile_frames(frames,graph_path,native_path,out):
    graph=load(graph_path);native=load(native_path)
    files=sorted(frames.glob('frame-*.json'))
    need(graph['nativeProofSHA256']==sha(native_path.read_bytes()),'source verification receipt identity')
    need(graph['actualSourceFrameListSHA256']==stable([sha(p.read_bytes()) for p in files]),'ordered exact source frame digest')
    need(len(files)==graph['actualSourceFrameCount']==native['actualSourceRuntimeFrames'],'source frame coverage')
    need(not any(load(frames/'complete.json')[k] for k in ('eventDrops','tickDrops','drawDrops','sourceWorldModified')),'source dropped observations')
    births={};adds={};anchors={};live={};counts=collections.Counter();materials={};result=[]
    life_graph={x['sourceLifetimeLocal']:x for x in graph['nativeLifetimeGraph']}
    for p in files:
        j=load(p)
        need(not any(j[x] for x in ('capped','tickDrops','eventDrops','drawDrops','sourceWorldModified')),'frame incomplete')
        rows={x['sourceParticleLifetimeLocal']:x for x in j['nativeParticleRows']}
        need(len(rows)==len(j['nativeParticleRows']),'duplicate lifetime in frame')
        links={x['actualNativeParticleLifetimeId']:x['sourceSpriteReadback'] for x in j.get('actualSourceGpuReadback',{}).get('sourceSameFrameVisibleParticleAtlasLinks',[])}
        for e in j['actualNativeSourceEvents']:
            i=e.get('actualNativeParticleLifetimeId',0)
            if i and e['kind']=='actualSourceParticleEngineCreateReturn':
                need(i not in births,'lifetime reused')
                births[i]={'sourceFrameOrdinal':j['frameOrdinal'],'event':e}
            elif i and e['kind']=='actualSourceParticleEngineAddHead':
                need(i not in adds,'duplicate native add identity')
                adds[i]={'sourceFrameOrdinal':j['frameOrdinal'],'event':e}
        for t in j['actualNativeSourceTicks']:
            i=t['actualNativeParticleLifetimeId']; n=life_graph[i]; raw=t['actualSourcePreTickRawFields']
            need(t['sourceClass']==n['sourceClass'],'tick source class drift')
            if i not in anchors and field(raw,'age')==0 and i in adds:
                # The actual existing object has completed its constructor.
                # This is its observed original pre-tick input, not a guessed seed.
                anchors[i]={'sourceFrameOrdinal':j['frameOrdinal'],'sourceLifetimeLocal':i,'sourceNativeClassSHA256':n['classSHA256'],'sourceTickWorldClock':t['worldGameTime'],'sourceCatnipClock':t['actualSourceCatnipClockTicks'],'sourceCatnipLevelClock':t['actualSourceCatnipLevelClock'],'sourceMotionNode':n['sourceMotionNode'],'sourceRawAgeZeroPreTickFields':raw,'sourceRawStateSHA256':stable(raw),'initialConstructorRngReplayed':False,'targetActivationAdmitted':False}
        for i,row in rows.items():
            n=life_graph[i];need((row['sourceClass'],row['sourceClassResourceSHA256'],row['sourceNativeLayerIdentity'])==(n['sourceClass'],n['classSHA256'],n['nativeLayer']),'native lifetime class/layer drift')
            raw=row['rawTypedSourceFields']; age=field(raw,'age'); lifetime=field(raw,'lifetime')
            need(isinstance(age,int) and isinstance(lifetime,int) and age>=0 and lifetime>=0,'native age/lifetime type')
            live[i]={'sourceClassSHA256':n['classSHA256'],'lastObservedFrame':j['frameOrdinal'],'age':age,'lifetime':lifetime}
        admitted=[];refused=[]
        for order,d in enumerate(j['actualNativeSourceDraws']):
            i=d['actualNativeParticleLifetimeId'];raw=d['actualSourceRawVertexInputs'];actual=d['actualNativeSubmittedVertices'];row=rows.get(i);n=life_graph[i]
            reason=None
            if d['nativeUnknownOrIncompleteVertex'] or len(raw)!=4 or len(actual)!=4:reason='unsupported or no original quad submitted'
            else:
                counts['independentlyVerifiedOriginalQuadDraws']+=1
                need(all(len(v)==17 for v in raw) and all(len(v)==10 for v in actual),'raw original ABI')
                need(d['sourceNativeRendererClass']==n['sourceClass'],'draw/source class identity')
                need(all(v[0:7]==raw[0][0:7] and v[9]==raw[0][9] for v in raw),'noncommon billboard input')
                need(all(v[10:12]+v[13:17]+[v[12]]==act[3:] for v,act in zip(raw,actual)),'original UV/tint/light mismatch')
                if not n['exactNativeLayerDispatch'] or row is None:reason='unresolved native draw/layer'
                elif i not in links:reason='no same-frame source atlas readback'
                else:
                    m=links[i];f=frames/'gpu-rgba'/(m['actualSourceAtlasPixelsSha256']+'.rgba')
                    pixels=f.read_bytes();w,h=m['sourcePixelSize'];need(len(pixels)==4*w*h and sha(pixels)==m['actualSourceAtlasPixelsSha256'],'actual native atlas pixels mismatch')
                    sprites=[v for k,v in row['rawTypedSourceFields'].items() if k.endswith('.sprite:net.minecraft.client.renderer.texture.TextureAtlasSprite')]
                    need(len(sprites)==1 and (sprites[0]['sourceAtlas'],sprites[0]['sourceSprite'])==(m['sourceAtlas'],m['sourceSprite']),'native sprite identity mismatch')
                    key=stable(m);materials[key]={**m,'sourceSpriteUvRawBits':sprites[0]['sourceUvRawBits']}
                    # Preserve original pre-projection billboard inputs. No final geometry is emitted.
                    admitted.append({'sourceDrawOrder':order,'sourceLifetimeLocal':i,'sourceNativeClassSHA256':n['classSHA256'],'sourceNativeLayer':n['nativeLayer'],'sourceNativeLayerOperationsSHA256':n['originalNativeLayerOperationsSHA256'],'materialKey':key,'sourceOriginalCameraPosF64':d['actualNativeCameraPos64'],'sourceOriginalCameraQuaternionF32':d['actualNativeCameraQuaternion32'],'sourceDrawPartialF32':d['partialF32'],'sourceDrawWorldClock':d['worldGameTime'],'sourceRawQuaternionCenterF32':raw[0][:7],'sourceRawScaleF32':raw[0][9],'sourceRawCornerUvLightRgba':[[*v[7:9],*v[10:]] for v in raw],'originalNativeAge':field(row['rawTypedSourceFields'],'age'),'originalNativeLifetime':field(row['rawTypedSourceFields'],'lifetime'),'sourceRawStateSHA256':stable(row['rawTypedSourceFields']),'sourceBirthKnown':i in births})
                    counts['sourceFrameMaterialAndQuadInputs']+=1
            if reason:
                refused.append({'sourceDrawOrder':order,'sourceLifetimeLocal':i,'reason':reason});counts['refused:'+reason]+=1
        result.append({'sourceFrameOrdinal':j['frameOrdinal'],'sourceFrameSHA256':sha(p.read_bytes()),'sourceFrameWorldClock':j['worldGameTime'],'sourceCatnipClock':j['actualSourceCatnipClockTicks'],'sourceCatnipLevelClock':j['actualSourceCatnipLevelClock'],'sourcePartialF32':j['sourceClientPartialTickF32'],'sourceNativePresentLifetimes':sorted(rows),'orderedBillboardInputs':admitted,'explicitRefusals':refused})
    need(counts['independentlyVerifiedOriginalQuadDraws']==native['actualNativeSourceBillboardDrawsExact'],'original full source quad coverage')
    doc={'schema':'cim.native-particle-frame-input.v1','sourceGraphSHA256':sha(graph_path.read_bytes()),'sourceNativeVerifierSHA256':sha(native_path.read_bytes()),'counts':dict(counts),'materials':materials,'sourceBirthInputs':births,'sourceAddInputs':adds,'sourceNativeAgeZeroTickAnchors':anchors,'sourceLifetimeLastObservations':live,'frames':result,'constructorRngInitialSeedKnown':False,'targetClockAuthority':False,'targetVisualAuthority':False,'productionActivationApproved':False,'sourceCaptureOnly':True}
    out.write_text(json.dumps(doc,separators=(',',':'))+'\n')
    print(json.dumps({'counts':dict(counts),'sourceFrames':len(files),'sourceBirthInputs':len(births),'sourceAddInputs':len(adds),'sourceAgeZeroTickAnchors':len(anchors),'sourceLifetimes':len(live),'sourceMaterials':len(materials),'outputSHA256':sha(out.read_bytes())}))
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    for n in ('frames','graph','native','out'):p.add_argument(n,type=pathlib.Path)
    a=p.parse_args();compile_frames(a.frames,a.graph,a.native,a.out)
