package dev.cim.compact;
import java.util.*;
import org.bukkit.World;
import org.bukkit.craftbukkit.CraftWorld;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Stock-native shadow-only packet carrier. Keep an empty item (zero body
 * geometry) and do NOT mark invisible: original target dispatcher extracts
 * vanilla shadows independently. This helper does not admit a source radius,
 * choose a receiver/model or claim old-source shadow parity. */
final class NativeCompactShadowPackets {
 record Input(double x,double y,double z,float radius,float strength,float cullWidth,float cullHeight){
  Input{if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||Math.abs(x)>30000000||Math.abs(z)>30000000||!Float.isFinite(radius)||radius<=0||radius>32||!Float.isFinite(strength)||strength<=0||strength>1||!Float.isFinite(cullWidth)||cullWidth<0||cullWidth>64||!Float.isFinite(cullHeight)||cullHeight<0||cullHeight>64)throw new IllegalArgumentException("Unqualified original source shadow input");}
 }
 record Carrier(Display.ItemDisplay nativeDisplay,Object spawn,Object metadata){int id(){return nativeDisplay.getId();}UUID uuid(){return nativeDisplay.getUUID();}}
 static Carrier create(World world,Input input){
  if(input.y<world.getMinHeight()-32||input.y>world.getMaxHeight()+32)throw new IllegalArgumentException("Source shadow target world anchor");
  var level=((CraftWorld)world).getHandle();var d=new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY,level);d.setItemStack(ItemStack.EMPTY);d.setInvisible(false);d.setNoGravity(true);d.setSilent(true);d.setPos(input.x,input.y,input.z);d.setShadowRadius(input.radius);d.setShadowStrength(input.strength);d.setWidth(input.cullWidth);d.setHeight(input.cullHeight);d.setViewRange(1);
  if(level.getEntity(d.getId())!=null||d.isInvisible()||!d.getItemStack().isEmpty())throw new IllegalStateException("Packet-only native shadow body/identity differs");
  var spawn=new ClientboundAddEntityPacket(d.getId(),d.getUUID(),d.getX(),d.getY(),d.getZ(),0,0,d.getType(),0,Vec3.ZERO,0);
  var values=d.getEntityData().getNonDefaultValues();if(values==null||values.isEmpty())throw new IllegalStateException("Native shadow metadata absent");
  var metadata=new ClientboundSetEntityDataPacket(d.getId(),List.copyOf(values));d.getEntityData().packDirty();
  if(level.getEntity(d.getId())!=null)throw new IllegalStateException("Packet-only shadow entered actual source world");return new Carrier(d,spawn,metadata);
 }
 /** Held exact source position changes use native packet sync, not a server
  * rendered blob. Dynamic source interpolation requires its own admission. */
 static List<Object> update(Carrier carrier,Input input){
  var d=carrier.nativeDisplay;var level=(net.minecraft.server.level.ServerLevel)d.level();if(level.getEntity(d.getId())!=null)throw new IllegalStateException("Packet-only shadow unexpectedly in world");
  d.setPos(input.x,input.y,input.z);d.setShadowRadius(input.radius);d.setShadowStrength(input.strength);d.setWidth(input.cullWidth);d.setHeight(input.cullHeight);
  List<Object> out=new ArrayList<>();var dirty=d.getEntityData().packDirty();if(dirty!=null&&!dirty.isEmpty())out.add(new ClientboundSetEntityDataPacket(d.getId(),List.copyOf(dirty)));out.add(ClientboundEntityPositionSyncPacket.of(d));return List.copyOf(out);
 }
}
