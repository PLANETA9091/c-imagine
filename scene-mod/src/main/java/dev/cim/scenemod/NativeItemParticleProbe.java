package dev.cim.scenemod;

import com.google.gson.Gson;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.neoforged.neoforge.client.model.data.ModelData;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

/** Actual original NeoForge BreakingItemParticle source sprite resolution.
 * Registry-driven default stack census plus sampled live inventory variants,
 * no default layer0 heuristic or mod ID switch. Source only, opt-in. */
final class NativeItemParticleProbe {
    private static final String OUTPUT=System.getProperty("cim.nativeItemParticleProof");
    private static final Gson JSON=new Gson();
    private static Iterator<Item> items;
    private static int defaults,variants,ticks;
    private static boolean completed,failed;
    private static final Set<String> seen=new HashSet<>();
    private NativeItemParticleProbe(){}
    private static String hash(byte[] data)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));}
    private static String hash(String data)throws Exception{return hash(data.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
    private static void write(Path path,Map<String,Object> row)throws Exception{Files.createDirectories(path.getParent());Files.writeString(path,JSON.toJson(row)+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}
    private static void observe(Minecraft mc,ItemStack stack,boolean originalDefault,Path out)throws Exception{
        if(stack.isEmpty())return;
        String id=BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        // Observe native component patch, not simulated item metadata. The
        // current default and actual inventory variant are separate coverage.
        String componentHash=hash(id+"\n"+stack.getComponentsPatch().toString());
        if(!originalDefault&&!seen.add(componentHash))return;
        seen.add(componentHash);
        var row=new LinkedHashMap<String,Object>();row.put("item",id);row.put("sourceStackComponentsHash",componentHash);row.put("defaultStack",originalDefault);row.put("tick",ticks);
        try{
            // Actual NeoForge 1.21.1 BreakingItemParticle constructor:
            // ItemRenderer.getModel(stack, level, null, 0), second native
            // override resolution, getParticleIcon(ModelData.EMPTY).
            var model=mc.getItemRenderer().getModel(stack,mc.level,null,0);
            var resolved=model.getOverrides().resolve(model,stack,mc.level,null,0);
            if(resolved==null)throw new IllegalStateException("native particle override returned null");
            row.put("modelClass",model.getClass().getName());row.put("resolvedModelClass",resolved.getClass().getName());
            var sprite=resolved.getParticleIcon(ModelData.EMPTY);var contents=sprite.contents();
            String spriteId=contents.name().toString();row.put("sprite",spriteId);
            if(spriteId.equals("minecraft:missingno")){row.put("status","source_missing_sprite");}
            else{
                byte[] raw=contents.getOriginalImage().asByteArray();String digest=hash(raw);Path dir=out.getParent().resolve("native-item-particle-textures");Files.createDirectories(dir);Path png=dir.resolve(digest+".png");
                if(!Files.exists(png))Files.write(png,raw);else if(!Arrays.equals(Files.readAllBytes(png),raw))throw new IllegalStateException("native sprite identity collision");
                row.put("sourceImageSha256",digest);row.put("spriteBounds",List.of(sprite.getU0(),sprite.getV0(),sprite.getU1(),sprite.getV1()));row.put("sheet",List.of(contents.getOriginalImage().getWidth(),contents.getOriginalImage().getHeight()));row.put("frame",List.of(contents.width(),contents.height()));
                contents.metadata().getSection(AnimationMetadataSection.SERIALIZER).ifPresent(a->{var sequence=new ArrayList<List<Integer>>();a.forEachFrame((frame,time)->sequence.add(List.of(frame,time)));row.put("animation",Map.of("frameTime",a.getDefaultFrameTime(),"interpolated",a.isInterpolatedFrames(),"frames",sequence));});
                row.put("status","captured");
            }
        }catch(Exception|LinkageError failure){row.put("status","source_gap");row.put("gap",failure.toString());}
        write(out,row);
    }
    static void tick(Minecraft mc){
        if(OUTPUT==null||failed||mc.level==null||++ticks>2400)return;Path out=Path.of(OUTPUT).toAbsolutePath();
        try{
            if(items==null)items=BuiltInRegistries.ITEM.iterator();
            for(int n=0;n<64&&items.hasNext();n++){Item item=items.next();observe(mc,item.getDefaultInstance(),true,out);defaults++;}
            if(!items.hasNext()&&!completed){write(out,Map.of("registryDefaultsVisited",defaults,"registrySize",BuiltInRegistries.ITEM.size(),"allDefaultsVisited",true,"runtimeVariantsFullyProven",false));completed=true;}
            if(mc.player!=null&&ticks%20==0&&variants<256){var inv=mc.player.getInventory();for(int n=0;n<inv.getContainerSize()&&variants<256;n++){var stack=inv.getItem(n);if(stack.isEmpty())continue;int old=seen.size();observe(mc,stack,false,out);if(seen.size()>old)variants++;}}
        }catch(Exception|LinkageError e){failed=true;try{write(out,Map.of("error",e.toString()));}catch(Exception ignored){}org.slf4j.LoggerFactory.getLogger("cimscene").warn("Native source item particle probe stopped",e);}
    }
}
