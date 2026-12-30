package dev.cim.f2v;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.persistence.PersistentDataType;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
final class ShulkerCollisionProbe {
 static String run() {
  if(!Boolean.getBoolean("cim.rawRendererPrivateTrial")||Bukkit.getPort()!=25580)return "Collision probe refused";
  var w=Bukkit.getWorld("RawTrialWorld");if(w==null)return "Collision probe world absent";
  Block b=w.getBlockAt(2,100,0);
  try{
   var pf=CarrierCollision.class.getDeclaredField("PROXIES");pf.setAccessible(true);
   var tf=CarrierCollision.class.getDeclaredField("TARGETS");tf.setAccessible(true);
   var proxies=((Map<?,?>)pf.get(null)).get(b);var targets=((Map<?,?>)tf.get(null)).get(b);
   List<String> shape=new ArrayList<>(),ids=new ArrayList<>();
   int shells=0,interactions=0;
   if(proxies instanceof List<?> rows)for(var o:rows){
    var p=(DoorCollision.Proxy)o;var s=p.shell();var m=p.mount();shells++;
    shape.add("S "+s.isValid()+" "+s.isInvisible()+" "+s.isInvulnerable()+" "+s.hasGravity()+" "+s.getAttribute(Attribute.SCALE).getValue()+" "+s.getPeek()+" "+box(s)+" "+box(m)+" "+m.getPassengers().contains(s));
    ids.add(s.getUniqueId()+":"+m.getUniqueId());
   }
   if(targets instanceof List<?> rows)for(var o:rows){
    var e=(Interaction)o;interactions++;shape.add("I "+e.isValid()+" "+e.getInteractionWidth()+" "+e.getInteractionHeight()+" "+e.isResponsive()+" "+box(e));ids.add(e.getUniqueId().toString());
   }
   var col=b.getChunk().getPersistentDataContainer().get(new NamespacedKey("cim","col_2_100_0"),PersistentDataType.STRING);
   Collections.sort(shape);Collections.sort(ids);
   return "Collision material="+b.getBlockData().getAsString()+" source="+DisplayCarriers.idAt(b)+" shells="+shells+" interactions="+interactions+" shapes="+digest(shape.toString())+" identities="+digest(ids.toString())+" stored="+col;
  }catch(Exception e){return "Collision probe refused "+e.getClass().getName();}
 }
 private static String box(Entity e){var b=e.getBoundingBox();return String.format(Locale.ROOT,"%.6f,%.6f,%.6f,%.6f,%.6f,%.6f",b.getMinX(),b.getMinY(),b.getMinZ(),b.getMaxX(),b.getMaxY(),b.getMaxZ());}
 private static String digest(String s)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));}
}
