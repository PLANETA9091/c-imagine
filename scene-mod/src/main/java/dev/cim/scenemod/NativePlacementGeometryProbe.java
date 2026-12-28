package dev.cim.scenemod;

import com.google.gson.Gson;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.phys.shapes.CollisionContext;
import java.nio.file.*;
import java.util.*;

/** Read-only, opt-in capture of actual settled source-world cells. No registry
 * simulation: unobserved states and neighbour layouts remain explicit gaps. */
final class NativePlacementGeometryProbe {
    private static final Gson JSON=new Gson();
    private static final String OUTPUT=System.getProperty("cim.nativePlacementGeometryProof");
    private static final String POSITIONS=System.getProperty("cim.nativePlacementGeometryPositions");
    private static final Map<BlockPos,String> observed=new HashMap<>();
    private static List<BlockPos> targets;
    private static int cursor,ticks,rows;
    private static boolean failed;
    private NativePlacementGeometryProbe(){}
    static void tick(Minecraft mc){
        if(OUTPUT==null||POSITIONS==null||failed||mc.level==null||++ticks>8000||rows>=8192)return;
        Path out=Path.of(OUTPUT).toAbsolutePath();
        try{
            if(targets==null){
                targets=new ArrayList<>();
                for(String raw:Files.readAllLines(Path.of(POSITIONS))){
                    if(raw.isBlank()||raw.startsWith("#"))continue;
                    String[] xyz=raw.split("\\s+");
                    if(xyz.length!=3)throw new IllegalArgumentException("expected x y z");
                    targets.add(new BlockPos(Integer.parseInt(xyz[0]),Integer.parseInt(xyz[1]),Integer.parseInt(xyz[2])));
                }
                if(targets.isEmpty()||targets.size()>8192||new HashSet<>(targets).size()!=targets.size())
                    throw new IllegalArgumentException("invalid target manifest");
                Files.createDirectories(out.getParent());
                Files.writeString(out,JSON.toJson(Map.of("type","open","targets",targets.size(),"proof","live_source_baked_model_data"))+"\n",StandardOpenOption.CREATE_NEW);
            }
            // Bounded, rotating observation. Retry unloaded cells; never read an
            // unloaded neighbour as air, and retain every changed context.
            for(int i=0;i<Math.min(16,targets.size());i++){
                BlockPos pos=targets.get(cursor++%targets.size());
                var level=mc.level;
                if(!level.hasChunkAt(pos))continue;
                var state=level.getBlockState(pos);
                if(state.isAir()||BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("minecraft")){
                    observed.remove(pos);continue;
                }
                List<String> context=new ArrayList<>(27);boolean loaded=true;
                for(int dy=-1;dy<=1;dy++)for(int dz=-1;dz<=1;dz++)for(int dx=-1;dx<=1;dx++){
                    var p=pos.offset(dx,dy,dz);
                    if(!level.hasChunkAt(p)){loaded=false;break;}
                    context.add(BlockStateParser.serialize(level.getBlockState(p)));
                }
                if(!loaded||context.size()!=27)continue;
                // Cell identity alone is not sufficient for connected texture
                // models. A receipt records exact source context and seed.
                String key=level.dimension().location()+"/"+JSON.toJson(context);
                if(key.equals(observed.get(pos)))continue;
                var row=new LinkedHashMap<String,Object>();
                row.put("type","cell");row.put("pos",List.of(pos.getX(),pos.getY(),pos.getZ()));
                row.put("state",BlockStateParser.serialize(state));row.put("neighbors",context);
                row.put("dimension",level.dimension().location().toString());
                row.put("seed",state.getSeed(pos));row.put("renderShape",state.getRenderShape().toString());
                row.put("blockEntity",state.hasBlockEntity());
                row.put("dynamicEntityPassMeasured",false);
                row.put("contextRadius",1);
                row.put("fluid",!state.getFluidState().isEmpty());
                try{
                    row.put("selection",state.getShape(level,pos,CollisionContext.empty()).toAabbs().stream().map(b->List.of(b.minX,b.minY,b.minZ,b.maxX,b.maxY,b.maxZ)).toList());
                    row.put("collision",state.getCollisionShape(level,pos).toAabbs().stream().map(b->List.of(b.minX,b.minY,b.minZ,b.maxX,b.maxY,b.maxZ)).toList());
                    Path meshDir=out.getParent().resolve("meshes");
                    var nativeBuckets=QuadDump.captureLiveBaked(level,pos,state,meshDir);
                    row.put("buckets",nativeBuckets);
                    row.put("sourceModelClass",mc.getBlockRenderer().getBlockModel(state).getClass().getName());
                    if(Boolean.getBoolean("cim.nativePlacementGeometrySeedProof")){
                        List<Map<String,Object>> samples=new ArrayList<>();
                        for(int[] offset:new int[][]{{17,0,31},{-29,3,7},{63,-5,-47}}){
                            BlockPos seedPos=pos.offset(offset[0],offset[1],offset[2]);
                            long alternative=state.getSeed(seedPos);
                            var trial=QuadDump.captureLiveBakedSeed(level,pos,state,meshDir,alternative);
                            samples.add(Map.of("seed",alternative,"sourceSeedPosition",List.of(seedPos.getX(),seedPos.getY(),seedPos.getZ()),
                                    "matchesObserved",nativeBuckets.equals(trial)));
                        }
                        row.put("alternativeSeedTrials",samples);
                        row.put("allSeedsProven",false);
                    }
                    if(Boolean.getBoolean("cim.nativePlacementGeometryTrace")){
                        var trace=new NativeWorldReadTrace(level,pos);
                        try{
                            var traced=QuadDump.captureLiveBaked(trace.view(),pos,state,meshDir);
                            row.put("traceMatchesDirect",nativeBuckets.equals(traced));
                        }catch(Exception e){row.put("traceGap",e.toString());}
                        row.put("worldReadTrace",trace.receipt());
                    }
                }catch(Exception e){row.put("gap",e.toString());}
                Files.writeString(out,JSON.toJson(row)+"\n",StandardOpenOption.APPEND);
                observed.put(pos,key);rows++;
            }
        }catch(Exception e){failed=true;org.slf4j.LoggerFactory.getLogger("cimscene").warn("Native placement capture failed",e);}
    }
}
