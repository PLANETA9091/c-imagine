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

/** Independently factored native renderer output, checked before creating
 * any player-visible model. Never infers an animation from a mod ID. */
final class PonderEntityPoses {
    record Part(String itemModel,List<Double> localMatrix){
        Part{localMatrix=List.copyOf(localMatrix);}
    }
    private final Map<String,List<Part>> poses;
    private PonderEntityPoses(Map<String,List<Part>> poses){this.poses=Map.copyOf(poses);}
    static PonderEntityPoses load(Path path)throws IOException{
        JsonObject source=JsonParser.parseString(Files.readString(path)).getAsJsonObject();
        int groups=source.getAsJsonArray("groups").size();
        if(groups<1||groups>256||source.get("max_residual_block_units").getAsDouble()>0.00002)
            throw new IOException("unproven native geometry factor");
        Map<String,List<Part>> data=new LinkedHashMap<>();
        for(var e:source.getAsJsonObject("poses").entrySet()){
            if(!e.getKey().matches("[0-9a-f]{64}"))throw new IOException("invalid native pose identity");
            List<Part> parts=new ArrayList<>();
            for(var item:e.getValue().getAsJsonArray()){
                JsonObject row=item.getAsJsonObject();
                String key=row.get("model_mesh").getAsString();
                if(!key.matches("[0-9a-f]{64}"))throw new IOException("invalid native appearance identity");
                List<Double> matrix=new ArrayList<>();
                for(var value:row.getAsJsonArray("matrix_column_major")){
                    double component=value.getAsDouble();
                    if(!Double.isFinite(component))throw new IOException("nonfinite native pose");
                    matrix.add(component);
                }
                checkRigid(matrix);
                parts.add(new Part("c-imagine:ponder_entity/"+key,matrix));
            }
            if(parts.size()!=groups)throw new IOException("native geometry group count mismatch");
            data.put(e.getKey(),List.copyOf(parts));
        }
        if(data.size()!=source.get("native_meshes").getAsInt()||data.size()<2)
            throw new IOException("missing actual native poses");
        return new PonderEntityPoses(data);
    }
    List<Part> forMesh(String key){return poses.getOrDefault(key,List.of());}
    private static void checkRigid(List<Double> m)throws IOException{
        if(m.size()!=16||Math.abs(m.get(3))+Math.abs(m.get(7))+Math.abs(m.get(11))+Math.abs(m.get(15)-1)>1e-7)
            throw new IOException("invalid affine native pose");
        for(int i=0;i<3;i++)for(int j=0;j<3;j++){
            double dot=0;for(int k=0;k<3;k++)dot+=m.get(4*i+k)*m.get(4*j+k);
            if(Math.abs(dot-(i==j?1:0))>1e-6)throw new IOException("non-rigid native pose");
        }
        double det=m.get(0)*(m.get(5)*m.get(10)-m.get(6)*m.get(9))
                -m.get(4)*(m.get(1)*m.get(10)-m.get(2)*m.get(9))
                +m.get(8)*(m.get(1)*m.get(6)-m.get(2)*m.get(5));
        if(Math.abs(det-1)>1e-6)throw new IOException("reflected native pose");
    }
}
