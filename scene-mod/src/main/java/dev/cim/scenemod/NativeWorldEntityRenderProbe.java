package dev.cim.scenemod;

import com.google.gson.Gson;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.phys.shapes.CollisionContext;
import java.nio.file.*;
import java.util.*;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;

/**
 * Opt-in source renderer observer for arbitrary real loaded block entities.
 * Never changes a block, forces a fake state, or substitutes an item mesh.
 * Captures actual original render-buffer geometry, atlas identities and
 * the state/timing receipts needed to factor moving parts offline.
 */
final class NativeWorldEntityRenderProbe {
    private static final Gson JSON=new Gson();
    private static final String OUTPUT=System.getProperty("cim.nativeWorldEntityProof");
    private static final boolean CENSUS_ONLY=Boolean.getBoolean("cim.nativeWorldEntityCensusOnly");
    private static List<BlockPos> targets;
    private static int ticks,rows,censusTicks;
    private static boolean failed,censusWritten;
    private static final int MAX_TICKS=1800,MAX_ROWS=1024,MAX_POSITIONS=32;
    private NativeWorldEntityRenderProbe(){}
    private static List<BlockPos> positions(){
        String raw=System.getProperty("cim.nativeWorldEntityPositions","");
        if(raw.isBlank())throw new IllegalArgumentException("explicit loaded native fixture positions required");
        LinkedHashSet<BlockPos> result=new LinkedHashSet<>();
        for(String text:raw.split(";")){
            String[] p=text.split(",");if(p.length!=3)throw new IllegalArgumentException("invalid fixture position");
            result.add(new BlockPos(Integer.parseInt(p[0]),Integer.parseInt(p[1]),Integer.parseInt(p[2])));
        }
        if(result.isEmpty()||result.size()>MAX_POSITIONS)throw new IllegalArgumentException("invalid bounded fixture size");
        return List.copyOf(result);
    }
    private static List<Double> box(net.minecraft.world.phys.AABB b){
        return List.of(b.minX,b.minY,b.minZ,b.maxX,b.maxY,b.maxZ);
    }
    private static String hash(String data)throws Exception{
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data.getBytes(StandardCharsets.UTF_8)));
    }
    /**
     * Discover the real source renderer registry and the original block type
     * membership. Do not construct fake BEs or infer a renderer from names.
     * The census, not the three reported IDs, defines the coverage target.
     */
    private static boolean writeCensus(Minecraft mc,Path output)throws Exception{
        var dispatcher=mc.getBlockEntityRenderDispatcher();
        var field=dispatcher.getClass().getDeclaredField("renderers");
        field.setAccessible(true);
        var registry=(Map<?,?>)field.get(dispatcher);
        if(registry==null||registry.isEmpty())return false;
        var rows=new ArrayList<Map<String,Object>>();
        int matched=0,registered=0;
        var validBlocks=net.minecraft.world.level.block.entity.BlockEntityType.class.getDeclaredField("validBlocks");
        validBlocks.setAccessible(true);
        for(var type:BuiltInRegistries.BLOCK_ENTITY_TYPE){
            registered++;
            Object renderer=registry.get(type);
            var row=new LinkedHashMap<String,Object>();
            row.put("type",BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type).toString());
            row.put("typeClass",type.getClass().getName());
            row.put("renderer",renderer==null?"":renderer.getClass().getName());
            if(renderer!=null)matched++;
            var valid=new ArrayList<Map<String,Object>>();
            int total=0;
            // Declared original registry membership, not a heuristic.
            for(Object raw:(Set<?>)validBlocks.get(type)){
                if(!(raw instanceof net.minecraft.world.level.block.Block block))throw new IllegalStateException("unknown native block type member");
                var states=new ArrayList<String>();
                for(var state:block.getStateDefinition().getPossibleStates())
                    if(type.isValid(state))states.add(BlockStateParser.serialize(state));
                Collections.sort(states);total+=states.size();
                valid.add(Map.of("block",BuiltInRegistries.BLOCK.getKey(block).toString(),"states",states));
            }
            valid.sort(Comparator.comparing(x->x.get("block").toString()));
            row.put("declaredValidBlocks",valid);row.put("validStates",total);
            row.put("declaredMembershipOnly",true);
            row.put("renderedInActualWorld",false); // separate receipts, never pretend a catalog is a render proof
            rows.add(row);
        }
        rows.sort(Comparator.comparing(x->x.get("type").toString()));
        Files.writeString(output,JSON.toJson(Map.of("registeredTypes",registered,"dispatcherRendererTypes",matched,
                "dispatcherMapSize",registry.size(),"types",rows,"actualWorldRenderCoverageProven",false)),StandardCharsets.UTF_8);
        return true;
    }
    /** Actual renderer registration becomes available after original
     * client resource reload, before any integrated world is necessary.
     * This makes the registry census independent of world/graphics tests. */
    static void censusTick(Minecraft mc){
        if(OUTPUT==null||failed||censusWritten||++censusTicks%10!=0)return;
        if(mc.level==null&&!(mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen))return;
        try{
            Path output=Path.of(OUTPUT).toAbsolutePath().getParent().resolve("renderer-census.json");
            Files.createDirectories(output.getParent());
            censusWritten=writeCensus(mc,output);
        }catch(Exception e){
            failed=true;
            org.slf4j.LoggerFactory.getLogger("cimscene").warn("Native renderer registry census failed",e);
        }
    }
    static void tick(Minecraft mc){
        if(OUTPUT==null||CENSUS_ONLY||failed||mc.level==null||++ticks>MAX_TICKS||rows>=MAX_ROWS)return;
        // Observe actual changing block entities every two native client ticks.
        if((ticks&1)!=0)return;
        Path out=Path.of(OUTPUT).toAbsolutePath();
        try{
            if(targets==null)targets=positions();
            Files.createDirectories(out.getParent());
            if(!censusWritten)censusWritten=writeCensus(mc,out.getParent().resolve("renderer-census.json"));
            if(!censusWritten)return;
            for(BlockPos pos:targets){
                if(rows>=MAX_ROWS)break;
                if(!mc.level.hasChunkAt(pos))continue;
                var state=mc.level.getBlockState(pos);
                var entity=mc.level.getBlockEntity(pos);
                if(entity==null)continue; // do not invent an entity to fill a missing source state
                var renderer=mc.getBlockEntityRenderDispatcher().getRenderer(entity);
                var row=new LinkedHashMap<String,Object>();
                row.put("tick",ticks);row.put("gameTime",mc.level.getGameTime());
                row.put("pos",List.of(pos.getX(),pos.getY(),pos.getZ()));
                row.put("state",BlockStateParser.serialize(state));
                row.put("blockEntityType",BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(entity.getType()).toString());
                row.put("blockEntityClass",entity.getClass().getName());
                row.put("renderShape",state.getRenderShape().toString());
                row.put("rendererClass",renderer==null?"":renderer.getClass().getName());
                row.put("typeValid",entity.getType().isValid(state));
                row.put("eligible",renderer!=null&&renderer.shouldRender(entity,mc.gameRenderer.getMainCamera().getPosition()));
                row.put("renderReadOnly",true);
                try{
                    try{row.put("stateTagHash",hash(entity.getUpdateTag(mc.level.registryAccess()).toString()));}
                    catch(Exception unavailable){row.put("stateTagGap",unavailable.toString());}
                    row.put("selection",state.getShape(mc.level,pos,CollisionContext.empty()).toAabbs().stream().map(NativeWorldEntityRenderProbe::box).toList());
                    row.put("collision",state.getCollisionShape(mc.level,pos).toAabbs().stream().map(NativeWorldEntityRenderProbe::box).toList());
                    if(Boolean.TRUE.equals(row.get("eligible"))&&Boolean.TRUE.equals(row.get("typeValid"))){
                        QuadDump.setupCaptureLighting(mc.level.effects().constantAmbientLight());
                        var samples=new ArrayList<Map<String,Object>>();
                        for(float partial:new float[]{0f,.5f,1f}){
                            var receipt=QuadDump.captureSourceEntity(entity,mc.level,out.getParent().resolve("meshes"),partial);
                            samples.add(Map.of("partialTick",partial,"nativeDraw",receipt));
                        }
                        row.put("samples",samples);
                    }else row.put("gap","native renderer unavailable or ineligible");
                }catch(Exception e){row.put("gap",e.toString());}
                Files.writeString(out,JSON.toJson(row)+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
                rows++;
            }
        }catch(Exception e){
            failed=true;
            try{Files.writeString(out,JSON.toJson(Map.of("error",e.toString()))+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}catch(Exception ignored){}
            org.slf4j.LoggerFactory.getLogger("cimscene").warn("Native world block entity proof failed",e);
        }
    }
}
