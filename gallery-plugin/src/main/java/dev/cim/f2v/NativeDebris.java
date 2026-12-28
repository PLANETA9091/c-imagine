package dev.cim.f2v;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.zip.ZipFile;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;

/** Native client ITEM particle as an independent sprite transport. The actual
 * 26.3 ItemParticleProvider resolves the supplied item-model particle material.
 * No normal block or item definition is overwritten. Native quarter-sprite UV,
 * lifespan, collision and gravity run on the stock client. ITEM's extra random
 * velocity and position-based lighting differ from source TerrainParticle. */
final class NativeDebris {
    private static Map<String,NamespacedKey> models=Map.of();
    private NativeDebris(){}
    static void load(Path pack){
        var loaded=new HashMap<String,NamespacedKey>();
        try(var zip=new ZipFile(pack.toFile())){
            var entry=zip.getEntry("assets/cimhud/native-debris.json");
            if(entry==null){models=Map.of();return;}
            try(var in=zip.getInputStream(entry)){
                var json=JsonParser.parseString(new String(in.readAllBytes(),StandardCharsets.UTF_8)).getAsJsonObject();
                if(json.get("version").getAsInt()!=1)throw new IllegalArgumentException("debris catalog version");
                for(var row:json.getAsJsonObject("states").entrySet()){
                    var model=NamespacedKey.fromString(row.getValue().getAsString());
                    if(model==null||!model.getNamespace().equals("cim-debris"))throw new IllegalArgumentException("debris model id");
                    if(zip.getEntry("assets/cim-debris/items/"+model.getKey()+".json")==null)throw new IllegalArgumentException("missing debris item");
                    loaded.put(row.getKey(),model);
                }
            }
            models=Map.copyOf(loaded);
        }catch(Exception invalid){
            models=Map.of();
            java.util.logging.Logger.getLogger("cim.native-feedback").warning("Debris catalog unavailable: "+invalid);
        }
    }
    /** Native hit feedback is actor-local like the source client; the same
     * source atlas sprite is resolved through the stock ITEM provider.
     * Its independent velocity jitter and unscaled .5 quad remain gaps
     * relative to the source scaled .3 hit quad. */
    static void hit(org.bukkit.entity.Player actor,org.bukkit.block.Block block,String state,org.bukkit.block.BlockFace face){
        var model=models.get(state);
        if(model==null||face==null)return;
        var boxes=NativeSelectionOutline.boxes(block);
        if(boxes.isEmpty())return;
        double[] b={Double.POSITIVE_INFINITY,Double.POSITIVE_INFINITY,Double.POSITIVE_INFINITY,
                Double.NEGATIVE_INFINITY,Double.NEGATIVE_INFINITY,Double.NEGATIVE_INFINITY};
        for(var box:boxes){
            b[0]=Math.min(b[0],box.getMinX());b[1]=Math.min(b[1],box.getMinY());b[2]=Math.min(b[2],box.getMinZ());
            b[3]=Math.max(b[3],box.getMaxX());b[4]=Math.max(b[4],box.getMaxY());b[5]=Math.max(b[5],box.getMaxZ());
        }
        try{
            var sample=NativeDebrisRecipe.hit(b,face.name(),ThreadLocalRandom.current());
            ItemStack item=new ItemStack(Material.PAPER);item.editMeta(m->m.setItemModel(model));
            actor.spawnParticle(Particle.ITEM,block.getLocation().add(sample.x(),sample.y(),sample.z()),0,
                    sample.vx(),sample.vy()-.01,sample.vz(),1,item);
        }catch(IllegalArgumentException invalid){/* unavailable contextual hit shape, no substitute */}
    }
    static void emit(World world,JsonObject receipt,java.util.logging.Logger log){
        String state=receipt.get("state").getAsString();
        if(receipt.has("gap")){log.info("[cim-feedback] native debris source gap "+state);return;}
        if(!receipt.get("spawns").getAsBoolean())return;
        var model=models.get(state);
        if(model==null){log.info("[cim-feedback] native debris material pending "+state);return;}
        double x=receipt.get("x").getAsInt(),y=receipt.get("y").getAsInt(),z=receipt.get("z").getAsInt();
        List<double[]> boxes=new ArrayList<>();
        for(var box:receipt.getAsJsonArray("boxes")){
            var values=box.getAsJsonArray();
            if(values.size()!=6)throw new IllegalArgumentException("debris shape dimensions");
            double[] b=new double[6];for(int i=0;i<6;i++)b[i]=values.get(i).getAsDouble();boxes.add(b);
        }
        var samples=NativeDebrisRecipe.samples(boxes,ThreadLocalRandom.current());
        ItemStack item=new ItemStack(Material.PAPER);
        item.editMeta(meta->meta.setItemModel(model));
        for(var sample:samples){
            // count=0 is the stock single, directed particle packet; the target
            // provider adds 0.1 of its own native random velocity. Cancel only
            // its known vertical mean (+.01), not the client's random draws.
            var at=new Location(world,x+sample.x(),y+sample.y(),z+sample.z());
            world.spawnParticle(Particle.ITEM,at,0,sample.vx(),sample.vy()-.01,sample.vz(),1,item,false);
        }
        log.info("[cim-feedback] native debris transport "+state+" cells="+samples.size()+" boxes="+boxes.size()+" sprite="+model);
    }
}
