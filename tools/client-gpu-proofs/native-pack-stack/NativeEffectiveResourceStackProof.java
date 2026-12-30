import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import com.google.gson.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
public class NativeEffectiveResourceStackProof{
 static PackResources pack(String p,String id){return (PackResources)new FilePackResources.FileResourcesSupplier(Path.of(p)).openMetadata(new PackLocationInfo(id,Component.literal(id),PackSource.DEFAULT,Optional.empty()));}
 public static void main(String[] args)throws Exception{
  net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();
  var receipt=JsonParser.parseString(Files.readString(Path.of(args[4]))).getAsJsonObject();int checks=0;
  try(var resources=new MultiPackResourceManager(PackType.CLIENT_RESOURCES,List.of(pack(args[0],"stock"),pack(args[1],"base-v54"),pack(args[2],"overlay")));var full=new ZipFile(args[3])){
    for(var x:receipt.getAsJsonArray("changedResources")){String p=x.getAsString();var split=p.substring(7).split("/",2);var id=Identifier.fromNamespaceAndPath(split[0],split[1]);var r=resources.getResource(id).orElseThrow();
      if(!r.sourcePackId().equals("overlay"))throw new AssertionError("not actual overlay resource "+id);
      try(var s=r.open();var f=full.getInputStream(full.getEntry(p))){if(!Arrays.equals(s.readAllBytes(),f.readAllBytes()))throw new AssertionError("effective resource mismatch "+id);}
      checks+=2;
    }
  }System.out.println("Actual native ResourceManager stack precedence/bytes verified "+checks+" checks.");
 }
}
