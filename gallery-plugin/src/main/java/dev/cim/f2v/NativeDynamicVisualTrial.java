package dev.cim.f2v;

import com.google.gson.JsonParser;
import org.bukkit.block.Block;
import org.bukkit.plugin.Plugin;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.ZipFile;

/** Private exact native source mesh fixture, never a global material catalog.
 * Matches the exact observed original state, native typed entity bytes and
 * the original fixture coordinates. Unknown material states fail closed.
 * No baked snapshot is used as a claim of general dynamic visual support.
 */
final class NativeDynamicVisualTrial {
    private record Key(String state,String nativeTagSha,int x,int y,int z){}
    private static Map<Key,String> models;
    private static boolean refused;
    static boolean enabled(){return Boolean.getBoolean("cim.nativeDynamicContextVisualProof");}
    private static String hash(String algorithm,byte[] raw)throws Exception{
        return HexFormat.of().formatHex(MessageDigest.getInstance(algorithm).digest(raw));
    }
    private static Map<Key,String> load(Plugin plugin)throws Exception{
        if(plugin.getServer().getPort()!=25587)throw new IOException("native visual proof requires isolated test port");
        Path catalog=Path.of(System.getProperty("cim.nativeDynamicContextVisualProof.catalog")).toRealPath();
        Path pack=catalog.resolveSibling("pack.zip");
        var root=JsonParser.parseString(Files.readString(catalog)).getAsJsonObject();
        if(!root.get("privateOnly").getAsBoolean()||!root.get("packSha1").getAsString().equals(hash("SHA-1",Files.readAllBytes(pack))))
            throw new IOException("original native variant proof pack mismatch");
        var array=root.getAsJsonArray("variants");if(array.isEmpty()||array.size()>4096)throw new IOException("original native variant extent");
        var out=new HashMap<Key,String>();
        try(var zip=new ZipFile(pack.toFile())){
            for(var item:array){
                var row=item.getAsJsonObject();var p=row.getAsJsonArray("sourcePos");String state=row.get("state").getAsString(),sha=row.get("entityNbtCanonicalSha256").getAsString(),model=row.get("model").getAsString();
                if(p.size()!=3||!sha.matches("[0-9a-f]{64}")||!model.matches("c-imagine:cim_client_direct/group_[0-9a-f]{64}")||
                        zip.getEntry("assets/"+model.replace(":","/items/")+".json")==null)throw new IOException("invalid original native variant identity");
                var key=new Key(state,sha,p.get(0).getAsInt(),p.get(1).getAsInt(),p.get(2).getAsInt());
                if(out.putIfAbsent(key,model)!=null)throw new IOException("duplicate original native variant");
            }
        }
        return Map.copyOf(out);
    }
    static boolean apply(Plugin plugin,Block b,String id,NativeDynamicActionReceipt.Observation obs){
        if(!enabled())return true;
        try{
            if(refused)return false;if(models==null)models=load(plugin);
            if(!id.equals(DisplayCarriers.idAt(b)))return false;
            String rawHash=hash("SHA-256",obs.nativeEntityNbt());String sha=NativeNbtCanonical.sha256(obs.nativeEntityNbt());
            var key=new Key(obs.state(),sha,b.getX(),b.getY(),b.getZ());String model=models.get(key);
            if(model==null){plugin.getLogger().warning("[cim-dynamic-visual] exact original variant missing state="+obs.state()+" typedHash="+sha+" rawHash="+rawHash+" pos="+b.getLocation());
                Path dir=Path.of(System.getProperty("cim.nativeDynamicContextVisualProof.catalog")).toRealPath().getParent().resolve("actual-target-entity-context");
                Files.createDirectories(dir);Files.write(dir.resolve(rawHash+".bin"),obs.nativeEntityNbt());return false;}
            boolean applied=DisplayCarriers.updateState(b,id,obs.state(),new BlockLooks.Look("native_dynamic_context_trial",1,model,0,0,false));
            if(applied)plugin.getLogger().info("[cim-dynamic-visual] exact original model="+model+" state="+obs.state()+" entityCanonical="+sha+" rawEntity="+rawHash+" emission="+obs.emission()+" pos="+b.getX()+","+b.getY()+","+b.getZ());
            return applied;
        }catch(Exception|LinkageError failure){refused=true;plugin.getLogger().warning("[cim-dynamic-visual] private native variant refused: "+failure);return false;}
    }
    static void clear(){models=null;refused=false;}
}
