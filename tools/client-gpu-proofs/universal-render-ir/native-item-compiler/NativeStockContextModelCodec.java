import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipFile;
import net.minecraft.client.renderer.item.ClientItem;
import net.minecraft.client.renderer.item.ItemModels;
import net.minecraft.client.resources.model.cuboid.CuboidModel;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
public class NativeStockContextModelCodec {
 public static void main(String[] args) throws Exception {
  SharedConstants.tryDetectVersion();Bootstrap.bootStrap();ItemModels.bootstrap();net.minecraft.client.renderer.item.properties.select.SelectItemModelProperties.bootstrap();
  int models=0, items=0;
  try(var z=new ZipFile(args[0])) {var entries=z.entries();while(entries.hasMoreElements()) {var e=entries.nextElement();String n=e.getName();boolean model=n.startsWith("assets/cim-context/models/item/context/")&&n.endsWith(".json");boolean item=n.startsWith("assets/c-imagine/items/")&&n.endsWith(".json");if(!model&&!item)continue;try(var r=new InputStreamReader(z.getInputStream(e),StandardCharsets.UTF_8)){if(model){var m=CuboidModel.fromStream(r);if(m.geometry()==null||m.textureSlots()==null||m.transforms()==null||m.guiLight()==null)throw new IllegalStateException("missing native model field: "+n);models++;}else{var j=JsonParser.parseReader(r);var m=j.getAsJsonObject().getAsJsonObject("model");if(m==null||!m.has("property")||!m.get("property").getAsString().equals("minecraft:display_context"))continue;var result=ClientItem.CODEC.parse(JsonOps.INSTANCE,j);if(result.result().isEmpty())throw new IllegalStateException(n+": "+result.error());items++;}}}}
  if(models!=28||items!=14)throw new IllegalStateException("unexpected candidate population: "+models+" "+items);System.out.println("NATIVE STOCK CLIENT JSON CODECS PASS models="+models+" items="+items+" no renderer launched");
 }
}
