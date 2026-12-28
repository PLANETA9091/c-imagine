package dev.cim.hud;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.cim.f2v.BlockLooks;
import dev.cim.f2v.BlockParts;
import dev.cim.f2v.F2vPack;
import java.nio.file.Files;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.zip.ZipFile;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Adapts source-native virtual scene state to the existing genuine block
 * geometry family. No screen captures, guessed substitute meshes or simulated
 * redstone. Keeps unresolved transforms/visuals explicit for the parity gate. */
public final class PonderRenderPlan {
    private static final Pattern STATE=Pattern.compile("^Block\\{([a-z0-9_.-]+:[a-z0-9_./-]+)}(\\[[a-z0-9_=,.-]+])?$");
    public record V3(double x,double y,double z){
        private static final V3 ZERO=new V3(0,0,0);
        static V3 read(JsonElement data){
            if(data==null||data.isJsonNull())throw new IllegalArgumentException("missing source vector");
            if(data.isJsonArray()){
                var v=data.getAsJsonArray();if(v.size()!=3)throw new IllegalArgumentException("invalid vector");
                return new V3(v.get(0).getAsDouble(),v.get(1).getAsDouble(),v.get(2).getAsDouble());
            }
            String text=data.getAsString();
            if(!text.startsWith("(")||!text.endsWith(")"))throw new IllegalArgumentException("invalid source vector "+text);
            String[] v=text.substring(1,text.length()-1).split(", ");
            if(v.length!=3)throw new IllegalArgumentException("invalid source vector");
            return new V3(Double.parseDouble(v[0]),Double.parseDouble(v[1]),Double.parseDouble(v[2]));
        }
    }
    public record State(String id,String canonical){
        static State parse(String source){
            var matcher=STATE.matcher(source);
            if(!matcher.matches())throw new IllegalArgumentException("unrecognized native state "+source);
            String id=matcher.group(1),properties=matcher.group(2);
            return new State(id,id+(properties==null?"":properties));
        }
    }
    public record SectionTransform(V3 offset,V3 rotation,V3 pivot,double fade,List<Double> nativeMatrix,
                                   int blockLight,int skyLight){
        public SectionTransform{
            nativeMatrix=List.copyOf(nativeMatrix);
            if(blockLight<0||blockLight>15||skyLight<0||skyLight>15)
                throw new IllegalArgumentException("native section light range");
        }
        public SectionTransform(V3 offset,V3 rotation,V3 pivot,double fade,List<Double> nativeMatrix){
            this(offset,rotation,pivot,fade,nativeMatrix,15,15);
        }
    }
    public record Piece(int section,PonderTimeline.Position pos,State state,
                         String model,int rotX,int rotY,SectionTransform transform,String nativeBlockEntity,
                         List<Double> localMatrix){
        public Piece{localMatrix=List.copyOf(localMatrix);}
        public Piece(int section,PonderTimeline.Position pos,State state,String model,int rotX,int rotY,
                     SectionTransform transform,String nativeBlockEntity){
            this(section,pos,state,model,rotX,rotY,transform,nativeBlockEntity,List.of());
        }
        /** null model uses actual vanilla block state, not an item placeholder. */
        public boolean vanilla(){return model==null;}
    }
    public record Plan(int tick,List<Piece> pieces,Set<String> gaps,PonderProjection projection){}
    private final Map<String,List<BlockLooks.Look>> looks;
    private final Map<String,List<BlockParts.Row>> parts;
    private final Map<String,BlockLooks.Look> provenSingle=new LinkedHashMap<>();
    private final Map<String,JsonObject> sourceWrappers=new LinkedHashMap<>();
    private final PonderEntityPoses entityPoses;
    private final PonderSectionModels sectionModels;
    public PonderRenderPlan(Path f2v)throws Exception{this(f2v,null,null);}
    PonderRenderPlan(Path f2v,PonderEntityPoses poses)throws Exception{this(f2v,poses,null);}
    PonderRenderPlan(Path f2v,PonderEntityPoses poses,PonderSectionModels sections)throws Exception{
        entityPoses=poses;sectionModels=sections;
        looks=BlockLooks.load(f2v);parts=BlockParts.load(f2v);
        // A regular note/mushroom block may have no display look row. Recover
        // only an exact single authored variant, verified against the actual
        // source model in the served archive. No fallback if state is dynamic.
        Path variants=f2v.resolve("visual-block-variants.tsv"),pack=f2v.resolve("pack.zip");
        if(Files.isRegularFile(variants)&&Files.isRegularFile(pack)){
            try(ZipFile zip=new ZipFile(pack.toFile())){
                for(String row:Files.readAllLines(variants)){
                    String[] c=row.split("\t",-1);
                    if(c.length!=7||!c[1].equals("single")||!c[2].isEmpty()||!c[6].equals("false"))continue;
                    String[] model=c[3].split(":",2);if(model.length!=2)continue;
                    String source="assets/"+model[0]+"/models/"+model[1]+".json";
                    if(zip.getEntry(source)==null)continue;
                    String key=F2vPack.displayItemModel(c[3]);
                    provenSingle.put(c[0],new BlockLooks.Look("",1,key,Integer.parseInt(c[4]),Integer.parseInt(c[5]),false));
                    String[] dst=key.split(":",2);String def="assets/"+dst[0]+"/items/"+dst[1]+".json";
                    if(zip.getEntry(def)==null){
                        JsonObject modelDef=new JsonObject();modelDef.addProperty("type","minecraft:model");modelDef.addProperty("model",c[3]);
                        JsonObject wrapper=new JsonObject();wrapper.add("model",modelDef);
                        sourceWrappers.put(key,wrapper);
                    }
                }
            }
        }
    }
    /** Exact original model references, generated only for required geometry. */
    public Map<String,JsonObject> requiredDefinitions(Plan plan){
        Map<String,JsonObject> out=new LinkedHashMap<>();
        for(Piece piece:plan.pieces)if(piece.model!=null&&sourceWrappers.containsKey(piece.model)){
            String[] key=piece.model.split(":",2);
            out.put("assets/"+key[0]+"/items/"+key[1]+".json",sourceWrappers.get(piece.model).deepCopy());
        }
        return Map.copyOf(out);
    }
    public Plan plan(PonderTimeline.Frame frame){
        List<Piece> pieces=new ArrayList<>();Set<String> gaps=new LinkedHashSet<>();
        JsonObject metadata=frame.metadata();
        if(!frame.complete())for(var value:metadata.getAsJsonArray("gaps"))gaps.add("source: "+value.getAsString());
        PonderProjection projection=null;
        if(!metadata.has("nativeProjectionBasis")||!metadata.has("nativeGuiTransform"))gaps.add("missing actual native projection");
        else try{projection=PonderProjection.from(metadata);}catch(IllegalArgumentException bad){gaps.add("native projection invalid: "+bad.getMessage());}
        for(var entry:frame.elements().entrySet()){
            int section=entry.getKey();PonderTimeline.Element element=entry.getValue();
            JsonObject data=element.data();
            if(!data.get("visible").getAsBoolean()||!data.has("offset"))continue;
            V3 offset=V3.read(data.get("offset")),rotation=V3.read(data.get("rotation"));
            V3 pivot=data.has("centerOfRotation")&&!data.get("centerOfRotation").isJsonNull()
                ?V3.read(data.get("centerOfRotation")):V3.ZERO;
            if(!data.has("centerOfRotation")&&!rotation.equals(V3.ZERO))gaps.add("missing rotation pivot for section "+section);
            if(!data.has("fade"))gaps.add("missing native section fade");
            double fade=data.has("nativeFadeSample")?data.get("nativeFadeSample").getAsDouble():
                    data.has("fade")?data.get("fade").getAsDouble():1;
            List<Double> matrix=new ArrayList<>();
            String matrixKey=data.has("nativeFadedSectionMatrix")?"nativeFadedSectionMatrix":"nativeSectionMatrix";
            if(data.has(matrixKey)){
                for(var component:data.getAsJsonArray(matrixKey))matrix.add(component.getAsDouble());
                if(matrix.size()!=16)gaps.add("invalid original section transform");
            }else gaps.add("missing original section transform");
            int blockLight=15,skyLight=15;
            if(data.has("nativeSectionLight")){
                var light=data.getAsJsonArray("nativeSectionLight");
                if(light.size()!=2)throw new IllegalArgumentException("invalid original section light");
                blockLight=light.get(0).getAsInt();skyLight=light.get(1).getAsInt();
            }
            var transform=new SectionTransform(offset,rotation,pivot,fade,matrix,blockLight,skyLight);
            boolean sectionCaptured=data.has("nativeSectionMesh")||data.has("nativeSectionMeshError");
            if(sectionCaptured){
                String sourceField=sectionModels==null?"nativeSectionMesh":sectionModels.sourceField();
                if(data.has("nativeSectionMeshError")||data.has(sourceField+"Error")||!data.has(sourceField))
                    gaps.add("native section geometry failure "+section);
                else{
                    JsonObject mesh=data.getAsJsonObject(sourceField);
                    String status=mesh.get("status").getAsString();
                    if(status.equals("captured")){
                        var parts=sectionModels==null?List.<PonderSectionModels.Part>of():sectionModels.forMesh(mesh.get("mesh").getAsString());
                        if(parts.isEmpty())gaps.add("missing actual section mesh "+section);
                        var origin=data.getAsJsonArray("nativeMeshOrigin");
                        if(origin==null||origin.size()!=3)throw new IllegalArgumentException("native section mesh origin");
                        var at=new PonderTimeline.Position(origin.get(0).getAsInt(),origin.get(1).getAsInt(),origin.get(2).getAsInt());
                        // Internal carrier label only, not a purported native
                        // block registration. The part is actual section data.
                        var identity=new State("c-imagine:observed_section","c-imagine:observed_section");
                        for(var part:parts)pieces.add(new Piece(section,at,identity,part.itemModel(),0,0,
                                transform,null,part.localMatrix()));
                    }else if(!status.equals("empty"))gaps.add("native section mesh "+status);
                }
            }
            for(var cell:element.blocks().entrySet()){
                PonderTimeline.Position pos=cell.getKey();JsonObject b=cell.getValue();
                State state=State.parse(b.get("state").getAsString());
                if(Set.of("minecraft:air","minecraft:cave_air","minecraft:void_air").contains(state.id))continue;
                String be=b.has("nativeBlockEntity")?b.get("nativeBlockEntity").getAsString():null;
                if(be!=null){
                    var observed=b.has("nativeEntityMesh")?b.getAsJsonObject("nativeEntityMesh"):null;
                    if(entityPoses!=null&&observed!=null&&observed.get("status").getAsString().equals("captured")){
                        var parts=entityPoses.forMesh(observed.get("mesh").getAsString());
                        if(parts.isEmpty())gaps.add("missing factored native pose: "+state.id);
                        for(var part:parts)pieces.add(new Piece(section,pos,state,part.itemModel(),0,0,
                                transform,be,part.localMatrix()));
                    }else if(observed==null||!observed.get("status").getAsString().equals("no_renderer")){
                        gaps.add("dynamic block entity renderer required: "+state.id);
                    }
                }
                if(sectionCaptured)continue;
                if(b.has("nativeBakedMesh")){
                    JsonObject baked=b.getAsJsonObject("nativeBakedMesh");
                    String status=baked.get("status").getAsString();
                    if(status.equals("captured")){
                        String hash=baked.get("mesh").getAsString();
                        if(!hash.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("invalid native baked identity");
                        pieces.add(new Piece(section,pos,state,"c-imagine:ponder_entity/"+hash,0,0,transform,be));
                    }else if(!status.equals("empty"))gaps.add("native baked geometry unavailable: "+state.id+" "+status);
                    // Explicit native empty is not permission to reintroduce
                    // a guessed model. A captured mesh includes the actual
                    // source section's culling and registered model data.
                    continue;
                }
                if(b.has("nativeBakedMeshError")){
                    gaps.add("native baked source failure: "+state.id);continue;
                }
                if(state.id.startsWith("minecraft:")){
                    pieces.add(new Piece(section,pos,state,null,0,0,transform,be));continue;
                }
                List<BlockLooks.Look> matches=BlockParts.isMultipart(parts,state.id)
                    ?BlockParts.active(parts,state.id,state.canonical,pos.x(),pos.y(),pos.z())
                    :java.util.stream.Stream.ofNullable(BlockLooks.resolve(looks,state.id,state.canonical,pos.x(),pos.y(),pos.z())).toList();
                if(matches.isEmpty()&&provenSingle.containsKey(state.id))matches=List.of(provenSingle.get(state.id));
                if(matches.isEmpty()){gaps.add("no source model: "+state.canonical);continue;}
                for(var look:matches){
                    if(look.overlap()){gaps.add("ambiguous state: "+state.canonical);continue;}
                    pieces.add(new Piece(section,pos,state,look.itemModel(),look.rotX(),look.rotY(),transform,be));
                }
            }
        }
        // A complete scene additionally needs overlays and camera on the actual
        // target, even after every source geometry carrier resolves.
        gaps.add("native target projection/render comparison not measured");
        return new Plan(frame.tick(),List.copyOf(pieces),Set.copyOf(gaps),projection);
    }
    public static void main(String[] args)throws Exception{
        PonderTimeline timeline=PonderTimeline.load(Path.of(args[0]));
        PonderRenderPlan renderer=new PonderRenderPlan(Path.of(args[1]));
        Set<String> nativeStates=new LinkedHashSet<>(),modModels=new LinkedHashSet<>(),gaps=new LinkedHashSet<>();
        int nativePieces=0,modPieces=0,sourceProjectionFrames=0;
        long sourceProjectedCorners=0;
        Set<String> definitions=new LinkedHashSet<>();
        Map<String,JsonObject> wrappers=new LinkedHashMap<>();
        for(int i=0;i<timeline.size();i++){
            Plan p=renderer.plan(timeline.seek(i));gaps.addAll(p.gaps);
            var required=renderer.requiredDefinitions(p);definitions.addAll(required.keySet());wrappers.putAll(required);
            if(p.projection!=null)sourceProjectionFrames++;
            for(Piece piece:p.pieces){
                if(p.projection!=null&&piece.transform.nativeMatrix.size()==16){
                    for(int x=0;x<=1;x++)for(int y=0;y<=1;y++)for(int z=0;z<=1;z++){
                        var q=p.projection.projectSection(piece.transform.nativeMatrix,piece.pos.x()+x,piece.pos.y()+y,piece.pos.z()+z);
                        if(!Double.isFinite(q.x())||!Double.isFinite(q.y())||!Double.isFinite(q.nativeZ()))
                            throw new AssertionError("nonfinite original projection");
                        sourceProjectedCorners++;
                    }
                }
                if(piece.vanilla()){nativePieces++;nativeStates.add(piece.state.canonical);}
                else{modPieces++;modModels.add(piece.model);}
            }
        }
        if(args.length>2){
            JsonObject manifest=new JsonObject();com.google.gson.JsonArray models=new com.google.gson.JsonArray();
            for(String model:modModels)models.add(model);manifest.add("models",models);
            JsonObject defs=new JsonObject();wrappers.forEach(defs::add);manifest.add("wrappers",defs);
            Files.writeString(Path.of(args[2]),manifest.toString());
        }
        System.out.printf("frames=%d actual vanilla-state carriers=%d (%d unique states), source-model carriers=%d (%d unique models), required original-model wrappers=%d, native projection frames=%d, source projected corners=%d, gaps=%s%n",
                timeline.size(),nativePieces,nativeStates.size(),modPieces,modModels.size(),definitions.size(),sourceProjectionFrames,sourceProjectedCorners,gaps);
    }
}
