package dev.cim.stateproof;
import com.google.gson.Gson;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import java.nio.file.*;
import java.util.*;

@Mod("cim_state_proof")
public final class NativeStateProof{
    private static final Gson JSON=new Gson();
    private final String output=System.getProperty("cim.nativeStateProof");
    private boolean done;
    @SuppressWarnings("unused")
    public NativeStateProof(){
        if(output!=null&&net.neoforged.fml.loading.FMLEnvironment.dist.isClient())
            NeoForge.EVENT_BUS.addListener(this::tick);
    }
    private void tick(ClientTickEvent.Post event){
        if(done||output==null)return;
        var mc=Minecraft.getInstance();
        if(!(mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen)||mc.getOverlay()!=null||
            !com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread())return;
        done=true;
        try{
            Path dir=Path.of(output).toAbsolutePath();Files.createDirectory(dir);
            var ids=new TreeMap<Integer,String>();var keys=new TreeSet<String>();
            var byBlock=new TreeMap<String,Integer>();var gaps=new ArrayList<String>();
            for(Block b:BuiltInRegistries.BLOCK){
                String block=BuiltInRegistries.BLOCK.getKey(b).toString();
                int count=0;
                for(BlockState state:b.getStateDefinition().getPossibleStates()){
                    count++;
                    int id=Block.BLOCK_STATE_REGISTRY.getId(state);
                    String key=BlockStateParser.serialize(state);
                    if(id<0||Block.BLOCK_STATE_REGISTRY.byId(id)!=state)gaps.add("native_roundtrip:"+key);
                    if(!keys.add(key))gaps.add("duplicate_key:"+key);
                    if(ids.put(id,key)!=null)gaps.add("duplicate_id:"+id);
                }
                byBlock.put(block,count);
            }
            int registryCount=0;
            for(var state:Block.BLOCK_STATE_REGISTRY)registryCount++;
            if(registryCount!=ids.size())gaps.add("native_registry_size:"+registryCount+" vs "+ids.size());
            Files.writeString(dir.resolve("registry.json"),JSON.toJson(Map.of("registryCount",registryCount,"blockCounts",byBlock,"byNativeId",ids,"gaps",gaps)),StandardOpenOption.CREATE_NEW);
            var digest=HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(dir.resolve("registry.json"))));
            Files.writeString(dir.resolve("complete.json"),JSON.toJson(Map.of("observed",ids.size(),"gaps",gaps.size(),"sha256",digest)),StandardOpenOption.CREATE_NEW);
        }catch(Exception e){org.slf4j.LoggerFactory.getLogger("cim-state-proof").warn("Native source state proof failed",e);}
    }
}
