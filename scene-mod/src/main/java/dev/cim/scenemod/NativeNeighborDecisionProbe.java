package dev.cim.scenemod;

import com.google.gson.Gson;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;

/** Opt-in read-only one-neighbor decision sweep. Query original model provider
 * using each real registered default source state as one virtual neighbor.
 * Verify direct baseline + virtual same-state twin and representative
 * native mesh output per signature; do not claim physical placement. */
final class NativeNeighborDecisionProbe {
    private static final Gson JSON=new Gson();
    private static final String OUTPUT=System.getProperty("cim.nativeNeighborDecisionProof");
    private static final String POSITION=System.getProperty("cim.nativeNeighborDecisionPosition");
    private static final String OFFSET=System.getProperty("cim.nativeNeighborDecisionOffset","0,-1,0");
    private static List<BlockState> candidates;
    private static BlockPos center,neighbor;
    private static String baselineContext;
    private static final Map<String,List<QuadDump.LiveBakedBucket>> representatives=new HashMap<>();
    private static final Map<String,Integer> counts=new HashMap<>();
    private static int cursor,gaps,ticks;
    private static boolean done;
    private NativeNeighborDecisionProbe(){}
    private static BlockPos vec(String text){
        String[] x=text.split(",");if(x.length!=3)throw new IllegalArgumentException("expected x,y,z");
        return new BlockPos(Integer.parseInt(x[0]),Integer.parseInt(x[1]),Integer.parseInt(x[2]));
    }
    private static void write(Path out,Map<String,?> row)throws java.io.IOException{
        Files.writeString(out,JSON.toJson(row)+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
    }
    /** Override exactly one state; no fabricated BE or mutable source world.
     * BE/fluid candidate states are explicit gaps, not fabricated data. */
    private static BlockAndTintGetter view(BlockAndTintGetter world,BlockState replacement){
        return (BlockAndTintGetter)Proxy.newProxyInstance(BlockAndTintGetter.class.getClassLoader(),
            new Class<?>[]{BlockAndTintGetter.class},(p,m,a)->{
                if(a!=null&&a.length>0&&neighbor.equals(a[0])){
                    switch(m.getName()){
                        case "getBlockState":return replacement;
                        case "getFluidState":return replacement.getFluidState();
                        case "getBlockEntity":return a.length==1?null:Optional.empty();
                        case "getModelData":return ModelData.EMPTY;
                    }
                }
                try{return m.invoke(world,a);}catch(InvocationTargetException e){throw e.getCause();}
            });
    }
    private static String context(BlockAndTintGetter world){
        StringJoiner text=new StringJoiner("|");
        for(int y=-1;y<=1;y++)for(int z=-1;z<=1;z++)for(int x=-1;x<=1;x++)
            text.add(BlockStateParser.serialize(world.getBlockState(center.offset(x,y,z))));
        return text.toString();
    }
    static void tick(Minecraft mc){
        if(OUTPUT==null||POSITION==null||done||mc.level==null||++ticks>20000)return;
        Path out=Path.of(OUTPUT).toAbsolutePath();
        try{
            if(center==null){center=vec(POSITION);BlockPos off=vec(OFFSET);
                if(Math.abs(off.getX())+Math.abs(off.getY())+Math.abs(off.getZ())!=1)
                    throw new IllegalArgumentException("only one axial neighbor per sweep");
                neighbor=center.offset(off);}
            var world=mc.level;
            if(!world.hasChunkAt(center)||!world.hasChunkAt(neighbor))return;
            for(int y=-1;y<=1;y++)for(int z=-1;z<=1;z++)for(int x=-1;x<=1;x++)
                if(!world.hasChunkAt(center.offset(x,y,z)))return;
            BlockState state=world.getBlockState(center),original=world.getBlockState(neighbor);
            if(state.isAir()||state.hasBlockEntity())return; // source static center only
            if(original.hasBlockEntity()||!original.getFluidState().isEmpty())
                throw new IllegalStateException("unknown original neighbor dynamic context");
            Path meshes=out.getParent().resolve("meshes");
            long seed=state.getSeed(center);
            if(candidates==null){
                baselineContext=context(world);
                var actual=NativeModelDecisionSignature.capture(world,center,state,seed);
                var twin=NativeModelDecisionSignature.capture(view(world,original),center,state,seed);
                var direct=QuadDump.captureLiveBaked(world,center,state,meshes);
                var proxy=QuadDump.captureLiveBaked(view(world,original),center,state,meshes);
                if(!actual.equals(twin)||!direct.equals(proxy))
                    throw new IllegalStateException("virtual same-state baseline does not match actual source");
                candidates=new ArrayList<>();
                for(var b:BuiltInRegistries.BLOCK)candidates.add(b.defaultBlockState());
                Files.createDirectories(out.getParent());
                if(Files.exists(out))throw new IllegalStateException("decision receipt already exists");
                write(out,Map.of("type","open","scope","one_virtual_neighbor_original_native_model",
                    "center",List.of(center.getX(),center.getY(),center.getZ()),"offset",OFFSET,
                    "sourceState",BlockStateParser.serialize(state),"originalNeighbor",BlockStateParser.serialize(original),
                    "actualBaselineDecision",actual,"actualBaselineBuckets",direct,
                    "baselineTwinMatches",true,"registeredDefaultStates",candidates.size()));
            }
            if(!baselineContext.equals(context(world)))throw new IllegalStateException("actual source context changed during sweep");
            int limit=Math.min(candidates.size(),cursor+24);
            while(cursor<limit){
                BlockState replacement=candidates.get(cursor++);String key=BlockStateParser.serialize(replacement);
                if(replacement.hasBlockEntity()||!replacement.getFluidState().isEmpty()){
                    gaps++;write(out,Map.of("type","candidate","state",key,"gap","unobserved dynamic neighbor"));continue;
                }
                try{
                    var virtual=view(world,replacement);
                    var decision=NativeModelDecisionSignature.capture(virtual,center,state,seed);
                    int occurrence=counts.merge(decision.sha(),1,Integer::sum);
                    Map<String,Object> row=new LinkedHashMap<>();
                    row.put("type","candidate");row.put("state",key);row.put("decision",decision.sha());
                    // Each distinct decision plus a second independent state
                    // is explicitly checked against actual source getQuads.
                    if(occurrence<=2){
                        var raw=QuadDump.captureLiveBaked(virtual,center,state,meshes);
                        var previous=representatives.putIfAbsent(decision.sha(),raw);
                        if(previous!=null&&!previous.equals(raw))throw new IllegalStateException("decision signature collision");
                        row.put("buckets",raw);row.put("decisionFields",decision.fields());
                        row.put("representativeMatches",true);
                    }
                    write(out,row);
                }catch(Exception e){gaps++;write(out,Map.of("type","candidate","state",key,"gap",e.toString()));}
            }
            if(cursor==candidates.size()){
                done=true;write(out,Map.of("type","end","registeredDefaultStates",cursor,"gaps",gaps,
                    "decisionClasses",counts,"universalProof",false,"physicalPlacementMeasured",false));
            }
        }catch(Exception e){done=true;
            org.slf4j.LoggerFactory.getLogger("cimscene").warn("Native source neighbor decision sweep failed",e);
            try{write(out,Map.of("type","failure","gap",e.toString()));}catch(Exception ignored){}
        }
    }
}
