package dev.cim.f2v;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.Level;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.InteractionHand;
public class PlacementSwingProof {
 static int n;
 static void check(boolean yes, String message){if(!yes)throw new AssertionError(message);n++;}
 public static void main(String[] args)throws Exception{
  var r=NativePlacementSwing.parse("use-result\titem-on\tCONSUME\tfalse\tcreate:schematic_table");
  var ids=Set.of("create:schematic_table");
  check(NativePlacementSwing.eligible(r,ids,true,false,false,true,true,true),"confirmed default");
  check(!NativePlacementSwing.eligible(r,ids,false,false,false,true,true,true),"uncommitted");
  check(!NativePlacementSwing.eligible(r,ids,true,true,false,true,true,true),"block callback");
  check(!NativePlacementSwing.eligible(r,ids,true,false,true,true,true,true),"menu");
  check(!NativePlacementSwing.eligible(r,ids,true,false,false,false,true,true),"not paper");
  check(!NativePlacementSwing.eligible(r,ids,true,false,false,true,false,true),"offhand");
  check(!NativePlacementSwing.eligible(r,ids,true,false,false,true,true,false),"interactive block");
  check(!NativePlacementSwing.eligible(r,Set.of("create:other"),true,false,false,true,true,true),"changed different block");
  check(!NativePlacementSwing.eligible(null,ids,true,false,false,true,true,true),"missing receipt");
  check(NativePlacementSwing.parse("use-result\titem-on\tPASS\tbad\t-")==null,"bad bool");
  check(!NativePlacementSwing.eligible(NativePlacementSwing.parse("use-result\titem-on\tCONSUME\tfalse\t-"),ids,true,false,false,true,true,true),"override");
  check(!NativePlacementSwing.eligible(NativePlacementSwing.parse("use-result\titem-on\tSUCCESS\ttrue\tcreate:schematic_table"),ids,true,false,false,true,true,true),"unproven server success");
  SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
  var m=NativePlacementSwing.class.getDeclaredMethod("owner",Class.class,String.class,Class[].class);m.setAccessible(true);
  for(var b:java.util.List.of(Blocks.STONE,Blocks.BARRIER,Blocks.LIGHT,Blocks.SCULK_VEIN,Blocks.CHEST,Blocks.NOTE_BLOCK)){
   var a=(java.lang.reflect.Method)m.invoke(null,b.getClass(),"useItemOn",new Class<?>[]{ItemStack.class,BlockState.class,Level.class,BlockPos.class,Player.class,InteractionHand.class,BlockHitResult.class});
   var c=(java.lang.reflect.Method)m.invoke(null,b.getClass(),"useWithoutItem",new Class<?>[]{BlockState.class,Level.class,BlockPos.class,Player.class,BlockHitResult.class});
   boolean inert=a.getDeclaringClass()==BlockBehaviour.class&&c.getDeclaringClass()==BlockBehaviour.class;
   boolean expected=b!=Blocks.CHEST&&b!=Blocks.NOTE_BLOCK&&b!=Blocks.LIGHT;
   check(inert==expected,b+" inert="+inert);
  }
  var p=Items.PAPER;
  check(p.getClass().getMethod("useOn",net.minecraft.world.item.context.UseOnContext.class).getDeclaringClass()==net.minecraft.world.item.Item.class,"paper useOn");
  check(p.getClass().getMethod("use",Level.class,Player.class,InteractionHand.class).getDeclaringClass()==net.minecraft.world.item.Item.class,"paper use");
  System.out.println("PLACEMENT_SWING_GUARD_PASS checks="+n);
 }
}
