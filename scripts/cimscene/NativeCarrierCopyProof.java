package dev.cim.f2v;
import org.bukkit.inventory.ItemStack;
import java.lang.reflect.Method;

public class NativeCarrierCopyProof {
 static int n;
 static void check(boolean yes,String message){if(!yes)throw new AssertionError(message);n++;}
 public interface GenericInput{}
 public static final class Specific implements GenericInput{}
 public static final class Named{
  public static ItemStack asBukkitCopy(GenericInput x){return null;}
  public static ItemStack asBukkitMirror(Specific x){return null;}
 }
 public static final class Exact{
  public static ItemStack asBukkitCopy(GenericInput x){return null;}
  public static ItemStack asBukkitCopy(Specific x){return null;}
 }
 public static final class MirrorOnly{
  public static ItemStack asBukkitMirror(Specific x){return null;}
 }
 public static void main(String[] args)throws Exception{
  var loader=NativeCarrierCopyProof.class.getClassLoader();
  Class<?> craft=Class.forName("org.bukkit.craftbukkit.inventory.CraftItemStack",false,loader);
  Class<?> nms=Class.forName("net.minecraft.world.item.ItemStack",false,loader);
  var nativeMethod=CarrierApply.resolveCopyBack(craft,nms);
  check(nativeMethod.getName().equals("asBukkitCopy"),"exact native copy, not mirror");
  check(nativeMethod.getParameterTypes()[0].getName().equals("net.minecraft.world.item.ItemInstance"),"native 26.3 changed signature");
  check(nativeMethod.getParameterTypes()[0].isAssignableFrom(nms),"native NMS stack implements input interface");
  check(CarrierApply.resolveCopyBack(Named.class,Specific.class).getParameterTypes()[0]==GenericInput.class,"copy supertype accepted, mirror ignored");
  check(CarrierApply.resolveCopyBack(Exact.class,Specific.class).getParameterTypes()[0]==Specific.class,"canonical exact overload preferred");
  boolean refused=false;try{CarrierApply.resolveCopyBack(MirrorOnly.class,Specific.class);}catch(NoSuchMethodException expected){refused=true;}
  check(refused,"mirror-only refused");
  System.out.println("NATIVE_CARRIER_COPY_RESOLVER_PASS checks="+n+" method="+nativeMethod);
 }
}
