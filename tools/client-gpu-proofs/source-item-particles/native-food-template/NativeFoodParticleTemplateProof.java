import java.nio.file.*;
import java.util.*;
import com.google.gson.*;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.Consumable;

/** Actual stock 26.3 particle template codec with real original food profile
 * and controlled target item hosts. Not an owner inventory/gameplay capture. */
public class NativeFoodParticleTemplateProof{
 static int checks;
 static void check(boolean b,String why){checks++;if(!b)throw new AssertionError(why);}
 static void runWithRegistry(String[] args,RegistryAccess access)throws Exception{
  var ids=Set.of("create:bar_of_chocolate","create:builders_tea","create:chocolate_glazed_berries","create:honeyed_apple","create:sweet_roll");
  var out=new JsonArray();int count=0;
  for(String line:Files.readAllLines(Path.of(args[0]))){if(line.isBlank())continue;var r=JsonParser.parseString(line).getAsJsonObject();if(!r.has("item")||!ids.contains(r.get("item").getAsString()))continue;
   String id=r.get("item").getAsString();var f=r.getAsJsonObject("food");var food=new FoodProperties(f.get("nutrition").getAsInt(),f.get("saturation").getAsFloat(),f.get("alwaysEat").getAsBoolean());
   var model=Identifier.parse("c-imagine:"+id.replace(':','/'));boolean drink=id.endsWith("builders_tea");
   var consume=new Consumable(f.get("eatDurationTicks").getAsInt()/20f,drink?ItemUseAnimation.DRINK:ItemUseAnimation.EAT,drink?SoundEvents.GENERIC_DRINK:SoundEvents.GENERIC_EAT,true,List.of());
   for(var host:List.of(Items.PAPER,Items.APPLE)){
    var stack=new ItemStack(host,2);stack.set(DataComponents.ITEM_MODEL,model);stack.set(DataComponents.FOOD,food);stack.set(DataComponents.CONSUMABLE,consume);
    var template=ItemStackTemplate.fromNonEmptyStack(stack);
    var option=new ItemParticleOption(ParticleTypes.ITEM,template);var codec=ItemParticleOption.streamCodec(ParticleTypes.ITEM);
    var raw=Unpooled.buffer();var buffer=new RegistryFriendlyByteBuf(raw,access);
    try{
     codec.encode(buffer,option);int bytes=buffer.readableBytes();var decoded=codec.decode(buffer);check(buffer.readableBytes()==0,"native codec consumed");
     var actual=decoded.getItem().create();
     check(actual.is(host)&&actual.getCount()==2,"native host count");check(model.equals(actual.get(DataComponents.ITEM_MODEL)),"exact custom particle item_model");
     check(food.equals(actual.get(DataComponents.FOOD)),"exact original source food profile");check(consume.equals(actual.get(DataComponents.CONSUMABLE)),"native consumable configuration");
     check(actual.getComponentsPatch().equals(stack.getComponentsPatch()),"all native stack components preserved");
     var row=new JsonObject();row.addProperty("sourceItem",id);row.addProperty("host",BuiltInRegistries.ITEM.getKey(host).toString());row.addProperty("actualModel",actual.get(DataComponents.ITEM_MODEL).toString());row.addProperty("packetBytes",bytes);row.addProperty("sourceSprite",r.get("sprite").getAsString());out.add(row);count++;
    }finally{raw.release();}
   }
  }
  check(count==10,"five source foods each two controlled hosts");var report=new JsonObject();report.addProperty("checks",checks);report.addProperty("nativeParticleTemplateCodec",true);report.addProperty("actualOwnerStackOrConsumption",false);report.add("rows",out);Files.writeString(Path.of(args[1]),new GsonBuilder().setPrettyPrinting().create().toJson(report)+"\n");System.out.println("Native item particle template codec passed "+checks+" checks, original food profiles="+count/2);
 }
}
