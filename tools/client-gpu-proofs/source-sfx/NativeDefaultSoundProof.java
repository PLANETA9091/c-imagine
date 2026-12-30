import java.nio.file.*;
import java.util.*;
import com.google.gson.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
public class NativeDefaultSoundProof {
 public static void main(String[] args)throws Exception{
    Path root=Path.of(args[0]);net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();
    var profiles=JsonParser.parseString(Files.readString(root.resolve("sound-profiles.json"))).getAsJsonArray();
    var present=new TreeSet<String>();var missing=new TreeSet<String>();var mod=new TreeSet<String>();int occurrences=0;
    for(var row:profiles)for(String role:List.of("break","step","place","hit","fall")){
        String key=row.getAsJsonObject().get(role).getAsString();occurrences++;
        var id=Identifier.parse(key);
        if(!id.getNamespace().equals("minecraft")){mod.add(key);continue;}
        if(BuiltInRegistries.SOUND_EVENT.containsKey(id))present.add(key);else missing.add(key);
    }
    var out=Map.of("sourceSoundProfiles",profiles.size(),"eventOccurrences",occurrences,"existingStockSoundIds",present,"missingStockSoundIds",missing,"modSoundIds",mod);
    Files.writeString(root.resolve("stock-native-sound-proof.json"),new Gson().toJson(out));
    System.out.println("Native existing "+present.size()+", missing vanilla "+missing+", mod ids "+mod+", occurrences "+occurrences);
 }
}
