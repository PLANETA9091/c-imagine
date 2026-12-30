package dev.cim.atlasproof;

import com.google.gson.Gson;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.InventoryMenu;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

@Mod("cim_atlas_proof")
public final class NativeAtlasProof {
    private static final Gson JSON=new Gson();
    private final String output=System.getProperty("cim.nativeAtlasProof");
    private Path out, manifest;
    private List<TextureAtlasSprite> sprites;
    private int index,gaps;
    private boolean done;
    public NativeAtlasProof(){
        if(output!=null && net.neoforged.fml.loading.FMLEnvironment.dist.isClient())
            NeoForge.EVENT_BUS.addListener(this::tick);
    }
    private void row(Map<String,?> value)throws Exception {
        Files.writeString(manifest, JSON.toJson(value)+"\n", StandardOpenOption.CREATE,StandardOpenOption.APPEND);
    }
    private void tick(ClientTickEvent.Post event){
        if(done||output==null)return;
        Minecraft mc=Minecraft.getInstance();
        if(!com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread())return;
        boolean titleOnly=Boolean.getBoolean("cim.nativeAtlasProof.titleOnly");
        if(titleOnly?!(mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen)||mc.getOverlay()!=null:mc.level==null)return;
        try{
            if(sprites==null){
                out=Path.of(output).toAbsolutePath();
                // Never overwrite a previous evidence directory.
                Files.createDirectory(out);
                Files.createDirectory(out.resolve("sprites"));
                manifest=out.resolve("atlas.jsonl");
                var atlas=mc.getModelManager().getAtlas(InventoryMenu.BLOCK_ATLAS);
                sprites=new ArrayList<>(atlas.getTextures().values());
                sprites.sort(Comparator.comparing(s->s.contents().name().toString()));
                var blocks=new TreeMap<String,Integer>();
                for(var b:BuiltInRegistries.BLOCK) blocks.put(BuiltInRegistries.BLOCK.getKey(b).toString(),b.getStateDefinition().getPossibleStates().size());
                var items=new TreeSet<String>();
                for(var i:BuiltInRegistries.ITEM) items.add(BuiltInRegistries.ITEM.getKey(i).toString());
                Files.writeString(out.resolve("registry.json"),JSON.toJson(Map.of("blocks",blocks,"items",items)),StandardOpenOption.CREATE_NEW);
                row(Map.of("type","open","atlas",InventoryMenu.BLOCK_ATLAS.toString(),"spriteCount",sprites.size(),"blockCount",blocks.size(),"itemCount",items.size()));
            }
            // Small immutable native image batches do not read full GPU framebuffers.
            int end=Math.min(sprites.size(),index+16);
            while(index<end){
                var sprite=sprites.get(index++);
                var contents=sprite.contents();
                String key=contents.name().toString();
                try{
                    byte[] png=contents.getOriginalImage().asByteArray();
                    String sha=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(png));
                    Path image=out.resolve("sprites").resolve(sha+".png");
                    if(!Files.exists(image))Files.write(image,png,StandardOpenOption.CREATE_NEW);
                    Map<String,Object> r=new LinkedHashMap<>();
                    r.put("type","sprite");r.put("id",key);r.put("atlas",sprite.atlasLocation().toString());
                    r.put("sheetSha256",sha);r.put("sheetWidth",contents.getOriginalImage().getWidth());r.put("sheetHeight",contents.getOriginalImage().getHeight());
                    r.put("frameWidth",contents.width());r.put("frameHeight",contents.height());
                    r.put("bounds",List.of(sprite.getU0(),sprite.getV0(),sprite.getU1(),sprite.getV1()));
                    r.put("uniqueNativeFrames",contents.getUniqueFrames().boxed().toList());
                    contents.metadata().getSection(AnimationMetadataSection.SERIALIZER).ifPresent(a->{
                        List<Map<String,Integer>> frames=new ArrayList<>();
                        a.forEachFrame((frame,ticks)->frames.add(Map.of("index",frame,"time",ticks)));
                        r.put("animation",Map.of("defaultFrameTime",a.getDefaultFrameTime(),"interpolate",a.isInterpolatedFrames(),"explicitFrames",frames));
                    });
                    row(r);
                }catch(Exception e){gaps++;row(Map.of("type","gap","id",key,"error",e.toString()));}
            }
            if(index==sprites.size()){
                row(Map.of("type","end","observed",index,"gaps",gaps));
                Files.writeString(out.resolve("complete.json"),JSON.toJson(Map.of("observed",index,"gaps",gaps)),StandardOpenOption.CREATE_NEW);
                done=true;
            }
        }catch(Exception e){
            done=true;
            org.slf4j.LoggerFactory.getLogger("cim-atlas-proof").warn("Native atlas census failed",e);
        }
    }
}
