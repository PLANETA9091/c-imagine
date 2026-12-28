package dev.cim.hud;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;

/** Actual native GUI item draws paired with the original GUI model mesh.
 * The native matrix is the real ItemRenderer input (before model-local
 * translation). No inferred widget coordinates, icon screenshots or fallback art. */
final class PonderGuiDrawPlan {
    record Draw(String model,String item,int faces,List<Double> matrix) {
        double[] at(double x,double y,double z){
            x-=.5;y-=.5;z-=.5;
            return new double[]{
                matrix.get(0)*x+matrix.get(4)*y+matrix.get(8)*z+matrix.get(12),
                matrix.get(1)*x+matrix.get(5)*y+matrix.get(9)*z+matrix.get(13),
                matrix.get(2)*x+matrix.get(6)*y+matrix.get(10)*z+matrix.get(14)};
        }
    }
    private PonderGuiDrawPlan(){}
    static List<Draw> from(JsonObject frame){
        if(!frame.has("nativeGuiOverlay"))return List.of();
        var rows=frame.getAsJsonArray("nativeGuiOverlay");
        if(rows.size()>256)throw new IllegalArgumentException("native GUI item count bound");
        List<Draw> result=new ArrayList<>();
        for(var value:rows){
            var row=value.getAsJsonObject();
            String key=row.get("mesh").getAsString(),model=row.get("model").getAsString();
            if(!key.matches("[0-9a-f]{64}")||!model.equals("c-imagine:ponder_gui/"+key)
                    ||row.get("faces").getAsInt()<1||row.get("count").getAsInt()<1)
                throw new IllegalArgumentException("invalid original GUI mesh carrier");
            List<Double> matrix=new ArrayList<>();
            for(var component:row.getAsJsonArray("matrix")){
                double v=component.getAsDouble();
                if(!Double.isFinite(v))throw new IllegalArgumentException("invalid original GUI draw transform");
                matrix.add(v);
            }
            if(matrix.size()!=16||matrix.get(3)!=0||matrix.get(7)!=0||matrix.get(11)!=0||matrix.get(15)!=1)
                throw new IllegalArgumentException("invalid original GUI affine shape");
            result.add(new Draw(model,row.get("item").getAsString(),row.get("faces").getAsInt(),List.copyOf(matrix)));
        }
        return List.copyOf(result);
    }
}
