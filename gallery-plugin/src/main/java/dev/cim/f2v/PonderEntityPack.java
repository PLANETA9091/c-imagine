package dev.cim.f2v;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Independent pack adapter for observed virtual-scene entity faces. Consume the
 * project's native geometry stream, not any third-party scanner or screenshots.
 * The current route deliberately uses ordinary item-model geometry. Accurate
 * native diffuse, alpha and lightmap behavior remain separate visual gates.
 */
public final class PonderEntityPack {
    private static final String NS = "c-imagine";
    private PonderEntityPack() {}

    public static void main(String[] args) throws Exception {
        if(args.length < 4) throw new IllegalArgumentException(
                "usage: PonderEntityPack <appearance-dir> <base-pack> <new-pack> <manifest> [original-asset-jars...]");
        Path source=Path.of(args[0]), oldPack=Path.of(args[1]), newPack=Path.of(args[2]);
        Path report=Path.of(args[3]);
        if(oldPack.toAbsolutePath().normalize().equals(newPack.toAbsolutePath().normalize()))
            throw new IllegalArgumentException("write to an independent pack");
        String prefix=System.getProperty("cim.observedMeshPrefix","ponder_entity");
        if(!prefix.matches("[a-z0-9_]{1,48}"))throw new IOException("invalid isolated mesh namespace");
        boolean worldLit=Boolean.getBoolean("cim.observedMeshWorldLit");
        List<Path> assets=Arrays.stream(args).skip(4).map(Path::of).toList();
        TreeMap<String,byte[]> entries=new TreeMap<>();
        try(ZipFile zip=new ZipFile(oldPack.toFile())){
            for(var e:zip.stream().filter(x->!x.isDirectory()).toList()){
                try(var in=zip.getInputStream(e)){entries.put(e.getName(),in.readAllBytes());}
            }
        }
        Map<String,byte[]> baseline=new TreeMap<>(entries);
        GalleryPack.setQuadDir(source);GalleryPack.resetModelScales();ObjMesh.resetBaker();
        List<String> warnings=new ArrayList<>();
        JsonObject models=new JsonObject();
        int sourceFaces=0,targetElements=0;
        try(var files=Files.list(source)){
            for(Path file:files.filter(p->p.getFileName().toString().matches("[0-9a-f]{64}\\.tsv")).sorted().toList()){
                String hash=file.getFileName().toString().replace(".tsv","");
                String local=prefix+"/"+hash,ref=NS+":"+local;
                String path="assets/"+NS+"/models/"+local+".json";
                if(entries.containsKey(path))throw new IOException("model identity collision "+hash);
                int faces=Files.readAllLines(file).size();
                if(faces==0)throw new IOException("empty observed appearance "+hash);
                String actual=GalleryPack.synthesizeQuadModel(assets,hash,path,ref,entries,warnings,
                        worldLit,Map.of(),"c-imagine:observed_entity");
                if(!ref.equals(actual))throw new IOException("native model synthesis failed "+hash);
                JsonObject model=JsonParser.parseString(new String(entries.get(path),StandardCharsets.UTF_8)).getAsJsonObject();
                // The existing native quad emitter accumulates per-face
                // baked texture tiles. Use isolated sheet names, otherwise a
                // later overlay could reference or overwrite a base sheet.
                var textures=model.getAsJsonObject("textures");
                for(var entry:textures.entrySet()){
                    String sprite=entry.getValue().getAsString();
                    if(sprite.startsWith(NS+":block/objcut/sheet"))
                        entry.setValue(new com.google.gson.JsonPrimitive(sprite.replace(":block/objcut/",":block/"+prefix+"/")));
                }
                // Vanilla requires a particle binding even for models that
                // only ever ride ItemDisplay. Use the first genuine source
                // sprite rather than a missing/default particle texture.
                if(!textures.has("particle")){
                    if(!textures.has("q0"))throw new IOException("missing actual source sprite");
                    textures.add("particle",textures.get("q0").deepCopy());
                }
                entries.put(path,model.toString().getBytes(StandardCharsets.UTF_8));
                int elements=model.getAsJsonArray("elements").size();
                if(elements!=faces)throw new IOException("native face/element count differs "+hash+": "+faces+" -> "+elements);
                double scale=GalleryPack.modelScale(ref);
                if(!Double.isFinite(scale)||scale<1||scale>256||
                        (scale!=1&&!Boolean.getBoolean("cim.ponder.allowSectionScale")))
                    throw new IOException("unhandled model-scale normalization "+scale);
                JsonObject node=new JsonObject();node.addProperty("type","minecraft:model");node.addProperty("model",ref);
                JsonObject item=new JsonObject();item.add("model",node);
                entries.put("assets/"+NS+"/items/"+local+".json",item.toString().getBytes(StandardCharsets.UTF_8));
                JsonObject row=new JsonObject();row.addProperty("itemModel",ref);row.addProperty("elements",elements);
                row.addProperty("modelScale",scale);
                models.add(hash,row);sourceFaces+=faces;targetElements+=elements;
            }
        }
        TreeMap<String,byte[]> sheets=new TreeMap<>();
        ObjMesh.flushBaker(NS,sheets);
        for(var e:sheets.entrySet()){
            String key=e.getKey().replace("/block/objcut/","/block/"+prefix+"/");
            if(entries.putIfAbsent(key,e.getValue())!=null)throw new IOException("native entity sheet collides: "+key);
        }
        // Validate every bound texture, not just model files or face counts.
        for(var e:models.entrySet()){
            String path="assets/"+NS+"/models/"+prefix+"/"+e.getKey()+".json";
            JsonObject model=JsonParser.parseString(new String(entries.get(path),StandardCharsets.UTF_8)).getAsJsonObject();
            for(var sprite:model.getAsJsonObject("textures").entrySet()){
                String[] id=sprite.getValue().getAsString().split(":",2);
                if(id.length!=2||!entries.containsKey("assets/"+id[0]+"/textures/"+id[1]+".png"))
                    throw new IOException("missing actual baked texture "+sprite.getValue());
            }
        }
        for(var e:baseline.entrySet()){
            if(!Arrays.equals(e.getValue(),entries.get(e.getKey())))
                throw new IOException("base pack asset unexpectedly changed "+e.getKey());
        }
        for(String key:entries.keySet()){
            if(!baseline.containsKey(key)&&!key.startsWith("assets/"+NS+"/"))
                throw new IOException("unexpected namespace added "+key);
        }
        if(models.size()==0)throw new IOException("no observed geometry models");
        if(warnings.stream().anyMatch(w->w.contains("missing")||w.contains("placeholder")))
            throw new IOException("unresolved source textures "+warnings);
        try(var out=new ZipOutputStream(Files.newOutputStream(newPack))){
            for(var e:entries.entrySet()){
                ZipEntry entry=new ZipEntry(e.getKey());entry.setTime(0);out.putNextEntry(entry);
                out.write(e.getValue());out.closeEntry();
            }
        }
        JsonObject result=new JsonObject();result.add("models",models);
        result.addProperty("sourceFaces",sourceFaces);result.addProperty("targetElements",targetElements);
        result.addProperty("newEntries",entries.size()-baseline.size());
        result.addProperty("targetRenderMeasured",false);
        com.google.gson.JsonArray receipt=new com.google.gson.JsonArray();warnings.forEach(receipt::add);result.add("warnings",receipt);
        Files.writeString(report,result.toString());
        System.out.printf("appearance models=%d native faces=%d target elements=%d new private entries=%d warnings=%d%n",
                models.size(),sourceFaces,targetElements,entries.size()-baseline.size(),warnings.size());
    }
}
