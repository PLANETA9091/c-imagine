package dev.cim.f2v;
import java.util.*;
public final class NativeDebrisRecipeTest {
    public static void main(String[] args){
        var rng=new Random(987654321L);
        var full=NativeDebrisRecipe.samples(List.of(new double[]{0,0,0,1,1,1}),rng);
        if(full.size()!=64)throw new AssertionError("full block count");
        var narrow=NativeDebrisRecipe.samples(List.of(new double[]{.25,0,.25,.75,.125,.75}),rng);
        if(narrow.size()!=8)throw new AssertionError("partial block count");
        int tested=0;
        for(var p:full){
            for(double v:new double[]{p.x(),p.y(),p.z()})if(!Set.of(.125,.375,.625,.875).contains(v))throw new AssertionError("source cell center");
            double norm=Math.sqrt(p.vx()*p.vx()+Math.pow(p.vy()-.1f,2)+p.vz()*p.vz());
            if(norm<.06-1e-8||norm>.18+1e-8)throw new AssertionError("source velocity envelope");
            tested++;
        }
        for(var p:narrow){
            if(!Set.of(.375,.625).contains(p.x())||!Set.of(.03125,.09375).contains(p.y())||!Set.of(.375,.625).contains(p.z()))throw new AssertionError("partial cell center");
            tested++;
        }
        try{NativeDebrisRecipe.samples(Collections.nCopies(65,new double[]{0,0,0,1,1,1}),rng);throw new AssertionError("budget");}catch(IllegalArgumentException expected){}
        try{NativeDebrisRecipe.samples(List.of(new double[]{0,0,0,1,1,Double.NaN}),rng);throw new AssertionError("nonfinite");}catch(IllegalArgumentException expected){}
        try{NativeDebrisRecipe.samples(List.of(new double[]{0,0,0,1,0,1}),rng);throw new AssertionError("degenerate");}catch(IllegalArgumentException expected){}
        System.out.println("PASS "+tested+" true source-grid samples, 3 malformed/budget refusals");
    }
}
