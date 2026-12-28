package dev.cim.f2v;
import com.google.gson.*;
import java.util.*;
import java.nio.file.*;

public final class NativeContextTransactionProof {
    public static void main(String[] args)throws Exception{
        var index=NativeContextLookIndex.load(Path.of(args[0]),Path.of(args[1]));
        var rows=JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonObject().getAsJsonArray("contexts");
        JsonObject isolated=null;
        for(var e:rows){
            var r=e.getAsJsonObject();
            if(r.get("state").getAsString().startsWith("create:acacia_window_pane[east=false,north=false,south=false,waterlogged=false,west=false]")
                &&r.getAsJsonArray("neighbors").get(22).getAsString().equals("minecraft:air")){isolated=r;break;}
        }
        if(isolated==null)throw new AssertionError("no actual isolated source pane context");
        var origin=new NativeContextVisualTransaction.Cell(0,0,0);
        Map<NativeContextVisualTransaction.Cell,String> states=new HashMap<>();int n=0;
        for(int y=-1;y<=1;y++)for(int z=-1;z<=1;z++)for(int x=-1;x<=1;x++)
            states.put(new NativeContextVisualTransaction.Cell(x,y,z),isolated.getAsJsonArray("neighbors").get(n++).getAsString());
        String state=isolated.get("state").getAsString(),dimension=isolated.get("dimension").getAsString();
        states.put(origin,"minecraft:air");
        var placed=NativeContextVisualTransaction.preflight(index,dimension,states::get,Map.of(origin,state));
        if(!placed.accepted()||placed.retune().size()!=1||placed.servingAllowed()||
             !placed.retune().get(origin).model().endsWith(isolated.get("visibleMesh").getAsString()))
            throw new AssertionError("original observed single-cell placement context not resolved: "+placed);
        states.put(origin,state);
        var unchanged=NativeContextVisualTransaction.preflight(index,dimension,states::get,Map.of(origin,state));
        if(!unchanged.accepted()||!unchanged.retune().isEmpty())
            throw new AssertionError("stable context unnecessarily respawns/retunes");
        var above=new NativeContextVisualTransaction.Cell(0,1,0);
        var unobserved=NativeContextVisualTransaction.preflight(index,dimension,states::get,Map.of(above,"minecraft:diamond_block"));
        if(unobserved.accepted()||!unobserved.retune().isEmpty()||!unobserved.remove().isEmpty())
            throw new AssertionError("unknown affected neighbor context allowed partial mutation");
        var removed=NativeContextVisualTransaction.preflight(index,dimension,states::get,Map.of(origin,"minecraft:air"));
        if(!removed.accepted()||!removed.remove().contains(origin))throw new AssertionError("observed deletion not tracked");
        System.out.println("NATIVE_CONTEXT_TRANSACTION_TRIAL_PASS real_place_context=1 unchanged_no_retune=1 unknown_neighbor_atomic_refusal=1 removal=1 serving=false");
    }
}
