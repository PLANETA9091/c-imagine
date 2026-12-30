import java.nio.file.*;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.craftbukkit.CraftServer;
public class NativeFoodParticleTemplatePlugin extends JavaPlugin {
 public void onEnable(){
  String report=System.getProperty("cim.nativeFoodParticlePrivateProof"),source=System.getProperty("cim.nativeFoodParticleSource");
  if(report==null||source==null||!Boolean.getBoolean("cim.privateFoodParticleFixture"))return;
  Bukkit.getScheduler().runTask(this,()->{
   try{
    if(!Bukkit.getOnlinePlayers().isEmpty())throw new IllegalStateException("private fixture not empty");
    var access=((CraftServer)Bukkit.getServer()).getServer().registryAccess();
    NativeFoodParticleTemplateProof.runWithRegistry(new String[]{source,report},access);
    getLogger().info("CIM_FOOD_PARTICLE_NATIVE_PROOF_COMPLETE");
   }catch(Throwable failure){
    try{var w=new java.io.StringWriter();failure.printStackTrace(new java.io.PrintWriter(w));Files.writeString(Path.of(report+".error"),w.toString());}catch(Exception ignored){}
    getLogger().severe("CIM_FOOD_PARTICLE_NATIVE_PROOF_FAILED "+failure);
   }
  });
 }
}
