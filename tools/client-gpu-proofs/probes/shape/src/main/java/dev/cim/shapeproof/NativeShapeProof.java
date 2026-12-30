package dev.cim.shapeproof;
import com.google.gson.Gson;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.fml.common.Mod;
import java.nio.file.*;
import java.util.*;
import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Mod("cim_shape_proof")
public final class NativeShapeProof{
    private static final Gson JSON=new Gson();
    private final String output=System.getProperty("cim.nativeShapeProof");
    private final String registry=System.getProperty("cim.nativeShapeRegistry");
    private Path out;
    private BufferedWriter manifest,bank;
    private List<BlockState> states;
    private final Set<String> shapes=new HashSet<>();
    private boolean done;
    private int index,rowGaps,fieldGaps;
    public NativeShapeProof(){
        if(output!=null&&registry!=null&&net.neoforged.fml.loading.FMLEnvironment.dist.isClient())
            NeoForge.EVENT_BUS.addListener(this::tick);
    }
    private static String hash(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
    private static void line(BufferedWriter w,Object row)throws Exception{w.write(JSON.toJson(row));w.newLine();}
    private String shape(VoxelShape s)throws Exception{
        List<List<Long>> boxes=new ArrayList<>();
        for(var a:s.toAabbs())boxes.add(List.of(
            Double.doubleToRawLongBits(a.minX),Double.doubleToRawLongBits(a.minY),Double.doubleToRawLongBits(a.minZ),
            Double.doubleToRawLongBits(a.maxX),Double.doubleToRawLongBits(a.maxY),Double.doubleToRawLongBits(a.maxZ)));
        String key=hash(JSON.toJson(boxes).getBytes(StandardCharsets.UTF_8));
        if(shapes.add(key))line(bank,Map.of("sha256",key,"boxesRawDoubleBits",boxes));
        return key;
    }
    interface Read {Object run()throws Exception;}
    private void attempt(Map<String,Object> row,Map<String,String> failures,String key,Read call){
        try{row.put(key,call.run());}catch(Exception e){failures.put(key,e.getClass().getName()+":"+String.valueOf(e.getMessage()));fieldGaps++;}
    }
    private static String sound(net.minecraft.sounds.SoundEvent s){
        var key=BuiltInRegistries.SOUND_EVENT.getKey(s);
        if(key==null)throw new IllegalStateException("unknown original sound");
        return key.toString();
    }
    private void tick(ClientTickEvent.Post event){
        if(done||output==null)return;
        var mc=Minecraft.getInstance();
        if(!(mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen)||mc.getOverlay()!=null||
            !com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread())return;
        try{
            if(states==null){
                out=Path.of(output).toAbsolutePath();Files.createDirectory(out);
                byte[] source=Files.readAllBytes(Path.of(registry));
                var byId=JsonParser.parseString(new String(source,StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("byNativeId");
                states=new ArrayList<>();for(var s:Block.BLOCK_STATE_REGISTRY)states.add(s);states.sort(Comparator.comparingInt(Block.BLOCK_STATE_REGISTRY::getId));
                if(states.size()!=byId.size())throw new IllegalStateException("source registry count mismatch");
                for(BlockState s:states){int id=Block.BLOCK_STATE_REGISTRY.getId(s);if(!BlockStateParser.serialize(s).equals(byId.get(Integer.toString(id)).getAsString()))throw new IllegalStateException("source key mismatch:"+id);}
                manifest=Files.newBufferedWriter(out.resolve("state-shapes.jsonl"),StandardOpenOption.CREATE_NEW);
                bank=Files.newBufferedWriter(out.resolve("shape-bank.jsonl"),StandardOpenOption.CREATE_NEW);
                line(manifest,Map.of("type","open","count",states.size(),"registrySha256",hash(source),"context","EmptyBlockGetter at ZERO + empty CollisionContext: static base only, no world parity"));
            }
            int end=Math.min(states.size(),index+256);
            var view=EmptyBlockGetter.INSTANCE;var pos=BlockPos.ZERO;var context=CollisionContext.empty();
            while(index<end){
                var s=states.get(index++);var r=new LinkedHashMap<String,Object>();var fail=new LinkedHashMap<String,String>();
                r.put("type","state");r.put("nativeId",Block.BLOCK_STATE_REGISTRY.getId(s));r.put("canonical",BlockStateParser.serialize(s));
                r.put("air",s.isAir());r.put("blockEntity",s.hasBlockEntity());r.put("hasFluid",!s.getFluidState().isEmpty());r.put("hasOffsetFunction",s.hasOffsetFunction());
                r.put("canOcclude",s.canOcclude());r.put("useShapeForLightOcclusion",s.useShapeForLightOcclusion());r.put("lightEmission",s.getLightEmission());r.put("requiresCorrectTool",s.requiresCorrectToolForDrops());
                attempt(r,fail,"outline",()->shape(s.getShape(view,pos,context)));
                attempt(r,fail,"collision",()->shape(s.getCollisionShape(view,pos,context)));
                attempt(r,fail,"interaction",()->shape(s.getInteractionShape(view,pos)));
                attempt(r,fail,"visual",()->shape(s.getVisualShape(view,pos,context)));
                attempt(r,fail,"occlusion",()->shape(s.getOcclusionShape(view,pos)));
                for(Direction d:Direction.values())attempt(r,fail,"occlusion_"+d.getName(),()->shape(s.getFaceOcclusionShape(view,pos,d)));
                attempt(r,fail,"fullCollision",()->s.isCollisionShapeFullBlock(view,pos));
                attempt(r,fail,"destroySpeedBits",()->Float.floatToRawIntBits(s.getDestroySpeed(view,pos)));
                attempt(r,fail,"shadeBrightnessBits",()->Float.floatToRawIntBits(s.getShadeBrightness(view,pos)));
                attempt(r,fail,"lightBlock",()->s.getLightBlock(view,pos));
                attempt(r,fail,"propagatesSkylight",()->s.propagatesSkylightDown(view,pos));
                attempt(r,fail,"sound",()->{var v=s.getSoundType();return Map.of("break",sound(v.getBreakSound()),"step",sound(v.getStepSound()),"place",sound(v.getPlaceSound()),"hit",sound(v.getHitSound()),"fall",sound(v.getFallSound()),"volumeBits",Float.floatToRawIntBits(v.getVolume()),"pitchBits",Float.floatToRawIntBits(v.getPitch()));});
                if(!fail.isEmpty()){rowGaps++;r.put("gaps",fail);}
                line(manifest,r);
            }
            manifest.flush();bank.flush();
            if(index==states.size()){
                var result=Map.of("observed",index,"rowGaps",rowGaps,"fieldGaps",fieldGaps,"uniqueShapePrograms",shapes.size());
                line(manifest,Map.of("type","end","result",result));manifest.close();bank.close();Files.writeString(out.resolve("complete.json"),JSON.toJson(result),StandardOpenOption.CREATE_NEW);done=true;
            }
        }catch(Exception e){
            done=true;
            try{if(manifest!=null)manifest.close();if(bank!=null)bank.close();}catch(Exception ignored){}
            org.slf4j.LoggerFactory.getLogger("cim-shape-proof").warn("Native source shape census failed",e);
        }
    }
}
