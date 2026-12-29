package dev.cim.proof;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.BooleanOp;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import java.nio.file.*;
import java.util.Objects;

/** Private test fixture only, no physical carrier/real production mapping edits.
 * Compare actual client contact shading when a certified full opaque source
 * has an identical native occlusion carrier projected for one viewer. */
public final class TargetOcclusionProjectionProof extends JavaPlugin{
  @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
    boolean localConsole=sender instanceof org.bukkit.command.ConsoleCommandSender||sender instanceof org.bukkit.command.RemoteConsoleCommandSender remote&&remote.getAddress() instanceof java.net.InetSocketAddress address&&address.getAddress()!=null&&address.getAddress().isLoopbackAddress();
    if(!Boolean.getBoolean("cim.opaqueProjectionProof")||!localConsole||args.length<4||args.length>5)return false;
    try{
      var player=Bukkit.getPlayerExact(args[0]);if(player==null)throw new IllegalStateException("test viewer offline");
      int x=Integer.parseInt(args[1]),y=Integer.parseInt(args[2]),z=Integer.parseInt(args[3]);var world=player.getWorld();
      if(!world.isChunkLoaded(x>>4,z>>4)||!player.isChunkSent(world.getChunkAt(x>>4,z>>4)))throw new IllegalStateException("test cell not loaded/tracked");
      var block=world.getBlockAt(x,y,z);var pdc=block.getChunk().getPersistentDataContainer();String suffix=x+"_"+y+"_"+z;
      String state=pdc.get(Objects.requireNonNull(NamespacedKey.fromString("cim-gallery:bs_"+suffix)),PersistentDataType.STRING);
      String marker=pdc.get(Objects.requireNonNull(NamespacedKey.fromString("cim:disp_"+suffix)),PersistentDataType.STRING);
      if(block.getType()!=Material.BARRIER||state==null||marker==null)throw new IllegalStateException("not certified original physical display marker");
      if(args.length==5&&args[4].equals("refresh")){
        Object entry=System.getProperties().get("cim.native.light.republish");
        if(!(entry instanceof java.util.function.Function<?,?> f))throw new IllegalStateException("source republish not registered");
        @SuppressWarnings("unchecked") var publish=(java.util.function.Function<Object[],Integer>)f;
        int sent=publish.apply(new Object[]{player,x>>4,z>>4});sender.sendMessage("CIM OCCLUSION PROOF republished exact source fields="+sent);return true;
      }
      if(args.length==5&&args[4].equals("restore")){
        player.sendBlockChange(block.getLocation(),block.getBlockData());sender.sendMessage("CIM OCCLUSION PROOF restored actual physical barrier view");return true;
      }
      JsonObject receipt=null;Path path=Path.of(System.getProperty("cim.opaqueProjectionProof.sourceCatalog"));boolean complete=false;
      try(var lines=Files.lines(path)){for(var it=lines.iterator();it.hasNext();){JsonObject row=JsonParser.parseString(it.next()).getAsJsonObject();if(row.has("completeRegistry"))complete=row.get("completeRegistry").getAsBoolean();if(row.has("state")&&row.get("state").getAsString().equals(state))receipt=row;}}
      if(!complete||receipt==null||!receipt.has("occlusionProfile")||!receipt.get("canOcclude").getAsBoolean())throw new IllegalStateException("missing native original source profile");
      var src=receipt.getAsJsonObject("occlusionProfile");
      if(!src.get("status").getAsString().equals("static-neutral-context")||!src.get("solidRender").getAsBoolean()||!src.get("fullOcclusion").getAsBoolean()||!src.get("collisionFull").getAsBoolean())throw new IllegalStateException("source is not static opaque full collision");
      BlockData alias=Bukkit.createBlockData(System.getProperty("cim.opaqueProjectionProof.alias"));
      var nativeState=(BlockState)alias.getClass().getMethod("getState").invoke(alias);var empty=EmptyBlockGetter.INSTANCE;var pos=BlockPos.ZERO;
      boolean full=!Shapes.joinIsNotEmpty(nativeState.getOcclusionShape(),Shapes.block(),BooleanOp.NOT_SAME);
      boolean matches=nativeState.canOcclude()&&nativeState.isSolidRender()==src.get("solidRender").getAsBoolean()&&full==src.get("fullOcclusion").getAsBoolean()&&nativeState.isCollisionShapeFullBlock(empty,pos)==src.get("collisionFull").getAsBoolean()&&Math.abs(nativeState.getShadeBrightness(empty,pos)-src.get("shade").getAsFloat())<1e-6&&nativeState.useShapeForLightOcclusion()==src.get("shapeForLight").getAsBoolean()&&nativeState.isViewBlocking(empty,pos,new AABB(pos))==src.get("viewBlocking").getAsBoolean();
      if(!matches)throw new IllegalStateException("target native occlusion profile differs from source");
      player.sendBlockChange(block.getLocation(),alias);sender.sendMessage("CIM OCCLUSION PROOF source="+state+" alias="+alias.getAsString()+" physical="+block.getType()+" shade="+nativeState.getShadeBrightness(empty,pos));return true;
    }catch(Exception|LinkageError failure){sender.sendMessage("CIM OCCLUSION PROOF refused: "+failure);return true;}
  }
}
