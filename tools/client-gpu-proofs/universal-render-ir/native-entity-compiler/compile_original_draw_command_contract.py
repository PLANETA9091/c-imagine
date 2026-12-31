#!/usr/bin/env python3
"""Original native rendering operation capture at the draw-buffer boundary.
Generic source pipeline schema, not a per-entity renderer. Original entity
type names are provenance only; primitive/format/material/depth/write-mask
state determines the typed operation. Unknown native state is retained as a
refusal, never approximated. Compiled descriptors contain no posed vertices,
source solved matrix or output colors; source oracle mesh hashes are witness
identities only. Source shader semantics still require an independently
qualified original code contract (lambda object addresses are not identities).
"""
import argparse,collections,hashlib,json,pathlib,re
P=pathlib.Path
def need(v,why):
    if not v:raise ValueError(why)
def digest(b):return hashlib.sha256(b).hexdigest()
def canonical(v):return json.dumps(v,sort_keys=True,separators=(',',':')).encode()
def parse_bool(s,key):
    m=re.fullmatch(re.escape(key)+r'\[(true|false)\]',s);need(m is not None,'unknown source '+key+' state');return m[1]=='true'
def parse_state(o):
    s=o['actualNativeRenderStateShards'];need(len(s)==13,'Unknown source render-state shard layout')
    # Native shader supplier object addresses are ephemeral; no shader
    # program identity is inferred by parsing a Java object pointer.
    need(s[1].startswith('shader['),'No original shader shard')
    texture=None;blur=False;mipmap=False
    if s[0]!='texture':
        m=re.fullmatch(r'texture\[Optional\[([a-z0-9_./:-]+)\]\(blur=(true|false), mipmap=(true|false)\)\]',s[0])
        need(m is not None,'Unsupported raw source texture binding')
        texture,blur,mipmap=m[1],m[2]=='true',m[3]=='true'
    tex=o.get('sourceNativeTextureResource')
    if texture is not None:
        need(tex is not None and tex.get('sourceTextureId')==texture,'Source shader texture resource mismatch')
        th=tex.get('sourceTextureSha256')
        if th is not None:need(re.fullmatch(r'[0-9a-f]{64}',th) and tex['sourceTextureBytes']>0,'Missing authentic immutable source texture bytes')
        texture_kind='immutable-resource' if th else 'generated-or-dynamic-source-binding'
        texture_info={'sourceResourceId':texture,'sourceSHA256':th,'sourceResourceBinding':texture_kind,'nativeBlur':blur,'nativeMipmap':mipmap}
    else:
        need(tex is None,'Untextured source operation has texture resource')
        texture_info={'sourceResourceBinding':'none'}
    blend={'no_transparency':'none','translucent_transparency':'source-ordered-alpha'}.get(s[2])
    need(blend is not None,'Unqualified original blend operation')
    depth=re.fullmatch(r'depth_test\[(<=|<|==|>=|>|always)\]',s[3]);need(depth is not None,'Unknown source depth predicate')
    cull,light,overlay=[parse_bool(s[i],k)for i,k in ((4,'cull'),(5,'lightmap'),(6,'overlay'))]
    need(s[7:10]==['no_layering','main_target','default_texturing'],'Unqualified source layering/target/texturing')
    writes=re.fullmatch(r'write_mask_state\[writeColor=(true|false), writeDepth=(true|false)\]',s[10]);need(writes is not None,'Unknown source target write mask')
    color,write_depth=writes[1]=='true',writes[2]=='true'
    need(s[11]=='no_color_logic' and s[12]=='line_width[1.0]','Unqualified color logic/line width')
    stride=o['sourceRawVertexStride'];offsets=o['sourceVertexFormatOffsets'];primitive=o['sourcePrimitiveMode']
    # Preserve exact raw source vertex format rather than source entity name.
    need(primitive in ('QUADS','TRIANGLES') and stride>0 and offsets.get('Position')==0,'Unqualified original primitive or format')
    arity=4 if primitive=='QUADS' else 3
    need(o['sourceRawVertexCount']%arity==0,'Incomplete native source primitive')
    if not color and write_depth:
        need(texture is None and blend=='none' and not light and not overlay and offsets=={'Position':0},'Unqualified native depth-only command')
        operation='depth-only';needs=['original-depth-only-target-and-order']
    elif color and texture is not None:
        need({'Position','Color','UV0','Normal'}<=offsets.keys(),'Original material vertex inputs absent')
        need(not light or 'UV2'in offsets,'Original source light attribute missing')
        need(not overlay or 'UV1'in offsets,'Original source overlay attribute missing')
        operation='textured-ordered-alpha' if blend=='source-ordered-alpha' else 'textured-opaque-or-cutout'
        needs=['original-shader-material-and-alpha-semantics']
        if blend=='source-ordered-alpha':needs.append('original-transparency-order-and-depth')
        if texture_info['sourceResourceBinding']!='immutable-resource':needs.append('same-generation-generated-atlas-or-dynamic-source-resource')
        if light:needs.append('original-lightmap-and-normal-semantics')
        if overlay:needs.append('original-overlay-semantics')
    else:raise ValueError('Unqualified original write-mask/material operation')
    return {'operation':operation,'primitive':primitive,'nativeStride':stride,'nativeOffsets':offsets,
            'sourceTexture':texture_info,'nativeBlend':blend,'nativeDepthTest':depth[1],'nativeCull':cull,'nativeLightmap':light,'nativeOverlay':overlay,
            'nativeWriteColor':color,'nativeWriteDepth':write_depth,'target':'main_target','sourceOperationPrerequisites':needs,
            'originalShaderProgramIdentityQualified':False,'productionVisualAdmission':False}
def compile_frames(rows):
    results=[];count=collections.Counter();cmds=collections.Counter();refusals=[];known=set();actors={}
    for row in rows:
        identity=(row['sourceUUID'],row['sourceLifetime'],row['sourceFrame'])
        need(identity not in known,'Duplicate actual actor source frame');known.add(identity)
        need(row['actualNativeSingleSourceRendererInvocation'],'Source draw order not captured from a single native invocation')
        typed={};actor_record=[]
        for o in row['actualNativeSourceRendererOracles']:
            ordinal=o['sourceOracleBufferOrdinal'];need(ordinal not in typed,'Duplicate source buffer ordinal')
            rawid=o['sourceActualRendererOracleMeshSha256'];need(re.fullmatch(r'[0-9a-f]{64}',rawid) is not None,'Original source oracle digest')
            try:contract=parse_state(o)
            except ValueError as e:
                contract={'operation':'unqualified-native-source','refusal':str(e),'rawShards':o['actualNativeRenderStateShards'],'productionVisualAdmission':False}
                refusals.append({'actorSourceUUID':identity[0],'frame':identity[2],'sourceBufferOrdinal':ordinal,'reason':str(e)})
            cid=digest(canonical(contract));count[contract['operation']]+=1
            # Geometry count/digest only are an independent source witness,
            # never emit oracle vertex bytes as the runtime render program.
            typed[ordinal]={'typedOperationId':cid,'actualSourceBufferOrdinal':ordinal,'contract':contract,
                'sourceRawOracleVertexCount':o['sourceRawVertexCount'],'sourceRawOracleDigest':rawid}
        calls=[]
        for idx,c in enumerate(row['actualNativeRenderBufferCallOrder']):
            ordinal=c['sourceOracleBufferOrdinal'];need(ordinal in typed,'Original source buffer order references unknown buffer')
            calls.append({'actualOriginalDrawRequestOrdinal':idx,'sourceBufferOrdinal':ordinal,'sourceOracleVertexStartAtBufferRequest':c['sourceOracleVertexStartAtBufferRequest'],
                'typedOperationId':typed[ordinal]['typedOperationId']});cmds[typed[ordinal]['contract']['operation']]+=1
        need(set(x['sourceBufferOrdinal'] for x in calls)==set(typed),'Unreferenced original source buffer')
        actors.setdefault(row['sourceUUID'],{'sourceTypeNameProvenanceOnly':row['sourceTypeId'],'originalSourceLifetime':row['sourceLifetime']})
        results.append({'sourceUUID':identity[0],'sourceLifetime':identity[1],'sourceFrame':identity[2],'sourceNativeTypeId':row['sourceNativeTypeId'],
            'originalLoadedRendererClassResourceDigests':[x['sourceClassResourceSha256']for x in row['sourceOriginalRendererClassResources']],
            'sourceTypedBuffers':list(typed.values()),'actualOriginalBufferRequests':calls})
    return {'schema':'cim.original-native-render-command-contract.v1','actualSourceActors':actors,'actualSourceFrames':len(rows),
         'actualTypedBuffers':sum(count.values()),'actualOriginalBufferRequests':sum(cmds.values()),'typedBufferOperationCounts':dict(count),
         'typedDrawRequestCounts':dict(cmds),'explicitUnknownSemanticRefusals':refusals,
         'noPerActorTypeDispatch':True,'rawPosedGeometryOrSourceColorPublished':False,'productionVisualAdmission':False,'frames':results}
def main():
    a=argparse.ArgumentParser(description=__doc__);a.add_argument('source',type=P);a.add_argument('out',type=P);a=a.parse_args()
    b=a.source.read_bytes();r=compile_frames(json.loads(b));r['actualOriginalSourceFrameReceiptSHA256']=digest(b)
    a.out.mkdir(parents=True,exist_ok=True);(a.out/'receipt.json').write_text(json.dumps(r,indent=2)+'\n')
    print(json.dumps({k:v for k,v in r.items()if k not in ('frames','actualSourceActors')},indent=2))
if __name__=='__main__':main()
