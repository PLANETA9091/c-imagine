package dev.cim.basemodelproof;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.fml.common.Mod;
import java.nio.file.*;
import java.util.*;
import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Mod("cim_base_model_proof")
public final class NativeBaseModelProof {
    private static final Gson JSON=new Gson();
    private final String output=System.getProperty("cim.nativeBaseModelProof");
    private final String sourceRegistry=System.getProperty("cim.nativeBaseModelRegistry");
    private Path out;
    private BufferedWriter manifests,bank;
    private List<BlockState> states;
    private final Set<String> geometryHashes=new HashSet<>();
    private boolean done;
    private int index,gaps,nonModel,seedVariant,baseRows;
    public NativeBaseModelProof(){
        if(output!=null&&sourceRegistry!=null&&net.neoforged.fml.loading.FMLEnvironment.dist.isClient())
            NeoForge.EVENT_BUS.addListener(this::tick);
    }
    private static String hash(byte[] bytes)throws Exception{
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
    private static void line(BufferedWriter writer,Object obj)throws Exception{
        writer.write(JSON.toJson(obj));writer.newLine();
    }
    private static String material(RenderType type) {
        if(type==RenderType.solid())return "solid";
        if(type==RenderType.cutout())return "cutout";
        if(type==RenderType.cutoutMipped())return "cutout_mipped";
        if(type==RenderType.translucent())return "translucent";
        throw new IllegalStateException("unknown native layer:"+type);
    }
    private String capture(Minecraft mc,BlockState state,long seed)throws Exception{
        var model=mc.getBlockRenderer().getBlockModel(state);
        var random=RandomSource.create(seed);
        var quads=new ArrayList<Map<String,Object>>();
        var sides=new ArrayList<Direction>();
        sides.add(null);sides.addAll(List.of(Direction.values()));
        for(RenderType type:model.getRenderTypes(state,random,ModelData.EMPTY)){
            String layer=material(type);
            for(Direction side:sides){
                random.setSeed(seed);
                for(var q:model.getQuads(state,side,random,ModelData.EMPTY,type)){
                    var s=q.getSprite();
                    if(s==null||q.getVertices().length!=32)throw new IllegalStateException("unknown original quad layout or sprite");
                    var r=new LinkedHashMap<String,Object>();
                    r.put("layer",layer);r.put("bucket",side==null?"unculled":side.getName());r.put("direction",q.getDirection().getName());r.put("sprite",s.contents().name().toString());
                    r.put("sourceAtlasBounds",List.of(s.getU0(),s.getV0(),s.getU1(),s.getV1()));
                    r.put("tint",q.getTintIndex());r.put("shade",q.isShade());r.put("rawPackedVertices",q.getVertices().clone());
                    quads.add(r);
                }
            }
        }
        var shape=new LinkedHashMap<String,Object>();
        shape.put("ambientOcclusion",model.useAmbientOcclusion());shape.put("quads",quads);
        String payload=JSON.toJson(shape);String sha=hash(payload.getBytes(StandardCharsets.UTF_8));
        if(geometryHashes.add(sha))line(bank,Map.of("sha256",sha,"geometry",shape));
        return sha;
    }
    private void tick(ClientTickEvent.Post event){
        if(done||output==null)return;
        Minecraft mc=Minecraft.getInstance();
        if(!(mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen)||mc.getOverlay()!=null||
            !com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread())return;
        try{
            if(states==null){
                out=Path.of(output).toAbsolutePath();Files.createDirectory(out);
                byte[] source=Files.readAllBytes(Path.of(sourceRegistry));
                var byId=JsonParser.parseString(new String(source,StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("byNativeId");
                states=new ArrayList<>();
                for(var st:Block.BLOCK_STATE_REGISTRY)states.add(st);
                states.sort(Comparator.comparingInt(Block.BLOCK_STATE_REGISTRY::getId));
                if(states.size()!=byId.size())throw new IllegalStateException("source registry count mismatch");
                for(BlockState state:states){
                    int id=Block.BLOCK_STATE_REGISTRY.getId(state);
                    if(!BlockStateParser.serialize(state).equals(byId.get(Integer.toString(id)).getAsString()))throw new IllegalStateException("source registry canonical mismatch:"+id);
                }
                manifests=Files.newBufferedWriter(out.resolve("states.jsonl"),StandardOpenOption.CREATE_NEW);
                bank=Files.newBufferedWriter(out.resolve("base-geometry-bank.jsonl"),StandardOpenOption.CREATE_NEW);
                line(manifests,Map.of("type","open","count",states.size(),"registrySha256",hash(source),
                        "context","native_baked_model_data_empty_two_position_seeds_not_world_parity"));
            }
            int end=Math.min(states.size(),index+128);
            while(index<end){
                BlockState state=states.get(index++);
                int id=Block.BLOCK_STATE_REGISTRY.getId(state);
                var r=new LinkedHashMap<String,Object>();
                r.put("type","state");r.put("nativeId",id);
                r.put("canonical",BlockStateParser.serialize(state));
                r.put("shape",state.getRenderShape().name());
                r.put("blockEntity",state.hasBlockEntity());
                r.put("fluid",!state.getFluidState().isEmpty());
                try{
                    if(state.getRenderShape()!=RenderShape.MODEL){nonModel++;r.put("baseModel",false);}
                    else{
                        var m=mc.getBlockRenderer().getBlockModel(state);r.put("modelClass",m.getClass().getName());
                        long a=state.getSeed(BlockPos.ZERO),b=state.getSeed(new BlockPos(1,2,3));
                        String one=capture(mc,state,a),two=capture(mc,state,b);
                        r.put("baseModel",true);r.put("seed0",Long.toString(a));r.put("seed1",Long.toString(b));
                        r.put("baseGeometry0",one);r.put("baseGeometry1",two);r.put("differsBetweenSeeds",!one.equals(two));
                        baseRows++;if(!one.equals(two))seedVariant++;
                    }
                }catch(Exception e){gaps++;r.put("gap",e.toString());}
                line(manifests,r);
            }
            manifests.flush();bank.flush();
            if(index==states.size()){
                var result=Map.of("observed",index,"gaps",gaps,"baseRows",baseRows,"nonModel",nonModel,"seedVariants",seedVariant,"uniqueGeometry",geometryHashes.size());
                line(manifests,Map.of("type","end","result",result));manifests.close();bank.close();
                Files.writeString(out.resolve("complete.json"),JSON.toJson(result),StandardOpenOption.CREATE_NEW);
                done=true;
            }
        }catch(Exception e){
            done=true;
            try{if(manifests!=null)manifests.close();if(bank!=null)bank.close();}catch(Exception ignored){}
            org.slf4j.LoggerFactory.getLogger("cim-base-model-proof").warn("Native baked base model census failed",e);
        }
    }
}
