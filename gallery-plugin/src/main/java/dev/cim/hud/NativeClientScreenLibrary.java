package dev.cim.hud;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipFile;

/** Data-driven translation of observed client-only screen transitions. Only an
 * original widget identity with actual native callback evidence and its exact
 * stable destination state in the served pack may open a translated page.
 * It never invents a client callback or mutates authoritative container items. */
final class NativeClientScreenLibrary {
    record Screen(JsonObject state,String effect){}
    private record Action(String origin,NativeSurfaceLibrary.WidgetIdentity widget,JsonObject destination){}
    private final List<Screen> screens;private final List<Action> actions;
    private NativeClientScreenLibrary(List<Screen> screens,List<Action> actions){this.screens=List.copyOf(screens);this.actions=List.copyOf(actions);}
    static NativeClientScreenLibrary load(Path path)throws IOException{
        try(var zip=new ZipFile(path.toFile())){
            var profiles=zip.getEntry("assets/cimhud/native-screens.json");var catalog=zip.getEntry("assets/cimhud/native-action-catalog.json");
            if(profiles==null||catalog==null)return new NativeClientScreenLibrary(List.of(),List.of());
            var screens=new ArrayList<Screen>();var actions=new ArrayList<Action>();
            try(var in=new InputStreamReader(zip.getInputStream(profiles),StandardCharsets.UTF_8)){
                for(var value:JsonParser.parseReader(in).getAsJsonArray()){
                    var profile=value.getAsJsonObject();var state=profile.getAsJsonObject("nativeScreenState");var frames=profile.getAsJsonArray("states");
                    if(state==null||profile.get("stableFrames").getAsInt()<3||frames.size()!=1)continue;
                    String effect=frames.get(0).getAsJsonObject().get("effect").getAsString();
                    if(!effect.matches("c-imagine:surface/[0-9a-f]{16}/frame_[0-9]{4}")||zip.getEntry("assets/c-imagine/post_effect/"+effect.split(":",2)[1]+".json")==null)throw new IOException("missing native client screen effect");
                    if(screens.stream().anyMatch(x->x.state.equals(state)))throw new IOException("ambiguous client screen state");
                    screens.add(new Screen(state,effect));
                }
            }
            try(var in=new InputStreamReader(zip.getInputStream(catalog),StandardCharsets.UTF_8)){
                var root=JsonParser.parseReader(in).getAsJsonObject();if(!root.get("proofType").getAsString().equals("actual_native_source_transitions"))throw new IOException("unverified source action catalog");
                for(var value:root.getAsJsonArray("actions")){
                    var a=value.getAsJsonObject();if(!a.get("kind").getAsString().equals("widget"))continue;
                    var widget=a.getAsJsonObject("widget");var b=widget.getAsJsonArray("bounds");var identity=new NativeSurfaceLibrary.WidgetIdentity(widget.get("ordinal").getAsInt(),widget.get("class").getAsString(),new NativeSurfaceLibrary.Bounds(b.get(0).getAsInt(),b.get(1).getAsInt(),b.get(2).getAsInt(),b.get(3).getAsInt()));
                    actions.add(new Action(a.get("origin").getAsString(),identity,a.getAsJsonObject("destination")));
                }
            }
            return new NativeClientScreenLibrary(screens,actions);
        }
    }
    Screen destination(String origin,NativeSurfaceLibrary.WidgetIdentity widget){
        if(origin==null||widget==null)return null;
        var matching=actions.stream().filter(a->a.origin.equals(origin)&&a.widget.equals(widget)).toList();
        if(matching.size()!=1)return null;
        var state=matching.getFirst().destination;
        return screens.stream().filter(s->s.state.equals(state)).findFirst().orElse(null);
    }
}
