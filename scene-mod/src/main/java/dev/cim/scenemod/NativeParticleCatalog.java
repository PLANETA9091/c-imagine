package dev.cim.scenemod;

import com.google.gson.Gson;
import dev.cim.scenemod.mixin.GuiTextureIdAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import java.nio.file.*;
import java.util.*;

/** Registry-wide actual baked client particle sprites. This reads original
 * sprite bytes, not a screenshot or a guessed block texture. Opt-in proof. */
final class NativeParticleCatalog {
    private static final Gson JSON=new Gson();
    private static List<BlockState> states;
    private static int cursor,gaps;
    private static Object colorHandlers;
    private static boolean done;
    private static final String OUTPUT=System.getProperty("cim.nativeParticleCatalog");
    private NativeParticleCatalog(){}
    static void init(){if(OUTPUT!=null)NeoForge.EVENT_BUS.addListener(NativeParticleCatalog::tick);}
    private static void line(Path p,Map<String,?> row)throws java.io.IOException{
        Files.writeString(p,JSON.toJson(row)+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
    }
    private static void tick(ClientTickEvent.Post event){
        if(done||OUTPUT==null)return;
        Minecraft mc=Minecraft.getInstance();if(mc.level==null||!com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread())return;
        Path out=Path.of(OUTPUT).toAbsolutePath();
        try{
            if(states==null){
                states=new ArrayList<>();
                // The absence of a registered handler is a proof of the original
                // default -1 tint, not a sampled guess about a biome-dependent color.
                var field=net.minecraft.client.color.block.BlockColors.class.getDeclaredField("blockColors");
                field.setAccessible(true);
                colorHandlers=field.get(mc.getBlockColors());
                if(colorHandlers instanceof Map<?,?> map){
                    if(map.keySet().stream().anyMatch(k->!(k instanceof net.minecraft.world.level.block.Block)))
                        throw new IllegalStateException("unknown native color-handler key");
                }else if(!(colorHandlers instanceof net.minecraft.core.IdMapper<?>))
                    throw new IllegalStateException("unknown native color registry");
                Set<String> namespaces=Set.of(System.getProperty("cim.nativeParticleNamespaces","").split(","));
                for(var block:BuiltInRegistries.BLOCK){
                    String ns=BuiltInRegistries.BLOCK.getKey(block).getNamespace();
                    if(ns.equals("minecraft")||!namespaces.contains("")&&!namespaces.contains(ns))continue;
                    states.addAll(block.getStateDefinition().getPossibleStates());
                }
                Files.createDirectories(out.getParent());Files.deleteIfExists(out);
                line(out,Map.of("type","open","states",states.size(),"proof","native_baked_model_particle_sprite"));
            }
            int limit=Math.min(states.size(),cursor+32);
            while(cursor<limit){
                BlockState state=states.get(cursor++);
                String key=net.minecraft.commands.arguments.blocks.BlockStateParser.serialize(state);
                try{
                    if(!state.shouldSpawnTerrainParticles()){
                        line(out,Map.of("type","state","state",key,"spawns",false));continue;
                    }
                    var sprite=mc.getBlockRenderer().getBlockModelShaper().getParticleIcon(state);
                    if(sprite==null)throw new IllegalStateException("no native particle sprite");
                    var atlas=mc.getTextureManager().getTexture(sprite.atlasLocation());
                    int texture=((GuiTextureIdAccessor)atlas).cimscene$existingId();
                    var page=NativeGuiItemBufferReceipt.spritePage(texture,sprite);
                    if(page==null)throw new IllegalStateException("native sprite readback unavailable");
                    boolean tintHandler=colorHandlers instanceof Map<?,?> map?map.containsKey(state.getBlock()):
                        ((net.minecraft.core.IdMapper<?>)colorHandlers).byId(BuiltInRegistries.BLOCK.getId(state.getBlock()))!=null;
                    long frames=sprite.contents().getUniqueFrames().count();
                    line(out,Map.of("type","state","state",key,"spawns",true,"sprite",page,
                        "hasTintHandler",tintHandler,"uniqueAnimationFrames",frames));
                }catch(Exception failure){gaps++;line(out,Map.of("type","state","state",key,"gap",failure.toString()));}
            }
            if(cursor==states.size()){done=true;line(out,Map.of("type","end","states",cursor,"gaps",gaps));}
        }catch(Exception failure){done=true;org.slf4j.LoggerFactory.getLogger("cimscene").warn("Native particle catalog failed",failure);}
    }
}
