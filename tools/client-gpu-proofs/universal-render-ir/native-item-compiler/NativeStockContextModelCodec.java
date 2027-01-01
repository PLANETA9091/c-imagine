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
  SharedConstants.tryDetectVersion();Bootstrap.bootStrap();ItemModels.bootstrap();net.minecraft.client.renderer.item.properties.select.SelectItemModelProperties.bootstrap();net.minecraft.client.color.item.ItemTintSources.bootstrap();
  int constant=net.minecraft.client.color.item.Constant.MAP_CODEC.codec().parse(JsonOps.INSTANCE,JsonParser.parseString("{\"value\":13421772}")).getOrThrow().value();if(constant!=0xffcccccc)throw new IllegalStateException("native constant RGB alpha="+Integer.toHexString(constant));
  int lightTests=0;for(int sky=0;sky<16;sky++)for(int block=0;block<16;block++)for(int emission=0;emission<16;emission++){int before=net.minecraft.util.LightCoordsUtil.pack(block,sky);int after=net.minecraft.util.LightCoordsUtil.lightCoordsWithEmission(before,emission);int expected=net.minecraft.util.LightCoordsUtil.pack(Math.max(block,emission),Math.max(sky,emission));if(after!=expected)throw new IllegalStateException("native light emission merge");lightTests++;}System.out.println("NATIVE RGB CONSTANT alpha opaque + light-emission merge "+lightTests+" controls PASS");
  int models=0, items=0;
  try(var z=new ZipFile(args[0])) {var entries=z.entries();while(entries.hasMoreElements()) {var e=entries.nextElement();String n=e.getName();boolean model=n.startsWith("assets/cim-context/models/item/context/")&&n.endsWith(".json");boolean item=n.startsWith("assets/c-imagine/items/")&&n.endsWith(".json");if(!model&&!item)continue;try(var r=new InputStreamReader(z.getInputStream(e),StandardCharsets.UTF_8)){if(model){var m=CuboidModel.fromStream(r);if(m.geometry()==null||m.textureSlots()==null||m.transforms()==null||m.guiLight()==null)throw new IllegalStateException("missing native model field: "+n);models++;}else{var j=JsonParser.parseReader(r);var m=j.getAsJsonObject().getAsJsonObject("model");if(m==null||!m.has("property")||!m.get("property").getAsString().equals("minecraft:display_context"))continue;var result=ClientItem.CODEC.parse(JsonOps.INSTANCE,j);if(result.result().isEmpty())throw new IllegalStateException(n+": "+result.error());items++;}}}}
  if(models!=Integer.parseInt(args[1])||items!=Integer.parseInt(args[2]))throw new IllegalStateException("unexpected candidate population: "+models+" "+items);System.out.println("NATIVE STOCK CLIENT JSON CODECS PASS models="+models+" items="+items+" no renderer launched");
 }
}
