package dev.cim.f2v;

import com.google.gson.JsonParser;
import org.bukkit.block.Block;
import org.bukkit.plugin.Plugin;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.ZipFile;

/** General original native model-data variant catalog. The exact accepted
 * source entity remains authoritative. Model geometry and textures are real
 * source-renderer observations; random-variant/per-vertex lighting fidelity
 * is expressly tracked separately from material availability. */
final class NativeObservedMaterialVisual {
    private record Key(String state,String visualIdentity){}
    private record Model(String model,boolean positionEquivalent,boolean randomTextureEquivalent){}
    private record Cell(UUID world,int x,int y,int z){}
    private record Binding(String id,String state,String entity,String model){}
    private static Map<Key,Model> models;
    private static Set<String> states;
    private static Plugin owner;
    private static boolean refused;
    private static final Map<Cell,Binding> bindings=new HashMap<>();
    static boolean enabled(){return Boolean.getBoolean("cim.nativeObservedMaterialVisual");}
    private static Cell cell(Block b){return new Cell(b.getWorld().getUID(),b.getX(),b.getY(),b.getZ());}
    private static synchronized void load(Plugin p)throws Exception{
        if(models!=null){if(owner!=p)throw new IOException("original material catalog owner changed");return;}
        Path dir=Path.of(System.getProperty("user.dir"),"c-imagine","f2v");
        Path pack=dir.resolve("pack.zip");var root=JsonParser.parseString(Files.readString(dir.resolve("native-material-visual-catalog.json"))).getAsJsonObject();
        String actual;try(var stream=Files.newInputStream(pack)){var digest=MessageDigest.getInstance("SHA-1");byte[] buf=new byte[65536];for(int n;(n=stream.read(buf))!=-1;)digest.update(buf,0,n);actual=HexFormat.of().formatHex(digest.digest());}
        if(!"native-observed-material-v1".equals(root.get("schema").getAsString())||!actual.equals(root.get("packSha1").getAsString()))
            throw new IOException("native material catalog pack identity mismatch");
        var rows=root.getAsJsonArray("variants");if(rows.isEmpty()||rows.size()>65536)throw new IOException("native material catalog bound");
        var map=new HashMap<Key,Model>();var ss=new HashSet<String>();
        try(var zip=new ZipFile(pack.toFile())){
            for(var item:rows){var r=item.getAsJsonObject();String state=r.get("state").getAsString(),key=r.get("visualIdentity").getAsString(),model=r.get("model").getAsString();
                if(!key.matches("[0-9a-f]{64}")||!model.matches("c-imagine:cim_client_direct/group_[0-9a-f]{64}")||zip.getEntry("assets/"+model.replace(":","/items/")+".json")==null)
                    throw new IOException("unverified native material model identity");
                var v=new Model(model,r.get("positionGeometryEquivalent").getAsBoolean(),r.get("randomTextureEquivalent").getAsBoolean());
                if(map.putIfAbsent(new Key(state,key),v)!=null)throw new IOException("duplicate native material key");
                ss.add(state);
            }
        }
        owner=p;models=Map.copyOf(map);states=Set.copyOf(ss);
        p.getLogger().info("[cim-material] loaded "+models.size()+" actual source model-data variants");
    }
    static boolean wants(Plugin p,String state){
        if(!enabled()||refused||state==null)return false;
        try{load(p);return states.contains(state);}catch(Exception|LinkageError failure){refused=true;p.getLogger().warning("[cim-material] catalog refused: "+failure);return false;}
    }
    static void adopted(Plugin p,Block b,String id,String state,String answer){
        if(!wants(p,state)||answer==null)return;
        for(String row:answer.split("\n")){
            if(!row.startsWith("native-visual-entity\t"))continue;
            try{
                String[] a=row.split("\t",-1);
                if(a.length!=7||!a[1].equals(b.getWorld().getUID().toString())||!a[2].equals(Integer.toString(b.getX()))||
                    !a[3].equals(Integer.toString(b.getY()))||!a[4].equals(Integer.toString(b.getZ()))||!a[5].equals(state))return;
                apply(p,b,id,state,Base64.getDecoder().decode(a[6]));
            }catch(RuntimeException refused){p.getLogger().warning("[cim-material] adopted original entity refused "+refused);}
        }
    }
    static void apply(Plugin p,Block b,String id,String state,byte[] nativeTag){
        if(!wants(p,state))return;
        try{
            var marker=NativeDynamicContextTrial.current(p,b,state);
            if(marker==null||!id.equals(DisplayCarriers.idAt(b)))return;
            String key=NativeNbtCanonical.visualIdentity(nativeTag,b.getX(),b.getY(),b.getZ());
            var model=models.get(new Key(state,key));
            if(model==null){if(bindings.remove(cell(b))!=null)DisplayCarriers.updateState(b,id,state);return;}
            var bind=new Binding(id,state,marker.entity(),model.model);
            Binding prior=bindings.put(cell(b),bind);
            if(!bind.equals(prior)){
                DisplayCarriers.updateState(b,id,state,new BlockLooks.Look("native_observed_material",1,model.model,0,0,false));
                p.getLogger().info("[cim-material] original observed model="+model.model+" state="+state+" positionGeometryEquivalent="+model.positionEquivalent+" exactRandomTextures="+model.randomTextureEquivalent+" at="+b.getLocation());
            }
        }catch(Exception|LinkageError failure){p.getLogger().warning("[cim-material] source visual refused: "+failure);}
    }
    static BlockLooks.Look lookup(Block b,String id,String state){
        if(!enabled()||owner==null||state==null)return null;
        Cell cell=cell(b);Binding binding=bindings.get(cell);
        if(binding==null)return null;
        var marker=NativeDynamicContextTrial.current(owner,b,state);
        if(marker==null||!binding.id.equals(id)||!binding.state.equals(state)||!binding.entity.equals(marker.entity())){
            bindings.remove(cell);return null;
        }
        return new BlockLooks.Look("native_observed_material",1,binding.model,0,0,false);
    }
    static void forgetColumn(org.bukkit.World w,int cx,int cz){bindings.keySet().removeIf(k->k.world.equals(w.getUID())&&k.x>>4==cx&&k.z>>4==cz);}
    static void clear(){bindings.clear();models=null;states=null;owner=null;refused=false;}
}
