package dev.cim.hud;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Genuine baked source section parts, bound to independently emitted model
 * definitions. The original source geometry is normalized about block
 * centre for vanilla model bounds; invert that scale explicitly at runtime. */
final class PonderSectionModels {
    record Part(String itemModel,String material,int faces,double scale){
        List<Double> localMatrix(){
            // The pack's model coordinates are shrunk about 0.5. Restore the
            // original block coordinates before native section projection.
            double shift=.5*(1-scale);
            return List.of(scale,0d,0d,0d,0d,scale,0d,0d,0d,0d,scale,0d,shift,shift,shift,1d);
        }
    }
    private final Map<String,List<Part>> sections;
    private final String sourceField;
    private PonderSectionModels(Map<String,List<Part>> sections,String sourceField){this.sections=Map.copyOf(sections);this.sourceField=sourceField;}
    static PonderSectionModels load(Path source,Path packManifest)throws IOException{
        JsonObject receipt=JsonParser.parseString(Files.readString(source)).getAsJsonObject();
        String sourceField=receipt.has("sourceField")?receipt.get("sourceField").getAsString():"nativeSectionMesh";
        if(!List.of("nativeSectionMesh","nativeShadedSectionMesh").contains(sourceField))
            throw new IOException("unknown native section source field");
        JsonObject models=JsonParser.parseString(Files.readString(packManifest)).getAsJsonObject().getAsJsonObject("models");
        Map<String,List<Part>> result=new LinkedHashMap<>();
        for(var e:receipt.getAsJsonObject("sections").entrySet()){
            String identity=e.getKey();
            if(!identity.matches("[0-9a-f]{64}"))throw new IOException("invalid native section identity");
            JsonObject section=e.getValue().getAsJsonObject();
            List<Part> parts=new ArrayList<>();int faces=0;
            for(var item:section.getAsJsonArray("parts")){
                JsonObject p=item.getAsJsonObject();
                String key=p.get("mesh").getAsString();
                if(!key.matches("[0-9a-f]{64}"))throw new IOException("invalid native section part");
                JsonObject model=models.getAsJsonObject(key);
                if(model==null)throw new IOException("missing actual section appearance "+key);
                String mat=p.get("material").getAsString();
                if(!List.of("solid","cutout","translucent").contains(mat))throw new IOException("native material unsupported");
                String expected="c-imagine:ponder_entity/"+key;
                int count=p.get("faces").getAsInt();double scale=model.get("modelScale").getAsDouble();
                if(!model.get("itemModel").getAsString().equals(expected)||count<1||model.get("elements").getAsInt()!=count
                        ||!Double.isFinite(scale)||scale<1||scale>256)
                    throw new IOException("native source and model manifest disagree");
                faces+=count;parts.add(new Part(expected,mat,count,scale));
            }
            if(faces!=section.get("faces").getAsInt()||parts.isEmpty())throw new IOException("source section geometry lost");
            result.put(identity,List.copyOf(parts));
        }
        if(result.isEmpty())throw new IOException("empty native source section catalog");
        return new PonderSectionModels(result,sourceField);
    }
    String sourceField(){return sourceField;}
    List<Part> forMesh(String hash){return sections.getOrDefault(hash,List.of());}
}
