package dev.cim.f2v;
import com.google.gson.*;
import java.nio.file.*;
import java.util.*;

/** Nonvacuous real source receipt lookup proof, not a placement test. */
public final class NativeContextLookProof {
    public static void main(String[] args)throws Exception{
        var index=NativeContextLookIndex.load(Path.of(args[0]),Path.of(args[1]));
        var rows=JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonObject().getAsJsonArray("contexts");
        int exact=0,unsupported=0,unknown=0;
        Set<String> sameStateModels=new HashSet<>();
        for(var v:rows){
            var row=v.getAsJsonObject();String state=row.get("state").getAsString(),dimension=row.get("dimension").getAsString();
            Map<NativeContextLookIndex.Offset,String> neighborhood=new HashMap<>();
            JsonArray values=row.getAsJsonArray("neighbors");int n=0;
            for(int y=-1;y<=1;y++)for(int z=-1;z<=1;z++)for(int x=-1;x<=1;x++)
                neighborhood.put(new NativeContextLookIndex.Offset(x,y,z),values.get(n++).getAsString());
            var got=index.resolveTrial(state,dimension,neighborhood::get);
            if(row.getAsJsonArray("gaps").isEmpty()){
                if(got.status()!=NativeContextLookIndex.Status.EXACT_OBSERVED_CANDIDATE||
                    !got.look().model().endsWith(row.get("visibleMesh").getAsString())||got.servingAllowed())
                    throw new AssertionError("incorrect observed candidate "+state+" "+got);
                exact++;
                if(state.startsWith("create:acacia_window_pane[east=false,north=false,south=false,waterlogged=false,west=false]"))
                    sameStateModels.add(got.look().model());
                var missing=index.resolveTrial(state,dimension,p->null);
                if(missing.status()!=NativeContextLookIndex.Status.UNSUPPORTED_CONTEXT||missing.look()!=null)
                    throw new AssertionError("unknown neighbors accepted");
                unknown++;
            } else{
                if(got.status()!=NativeContextLookIndex.Status.UNSUPPORTED_CONTEXT||got.look()!=null)
                    throw new AssertionError("source geometry gap admitted "+state);
                unsupported++;
            }
        }
        if(exact<16||unsupported<19||sameStateModels.size()<2)throw new AssertionError("vacuous source coverage");
        System.out.printf("NATIVE_CONTEXT_TRIAL_PASS exact=%d source_gaps_refused=%d unknown_context_refused=%d same_state_original_models=%d serving=false%n",
                exact,unsupported,unknown,sameStateModels.size());
    }
}
