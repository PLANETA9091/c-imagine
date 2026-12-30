package dev.cim.f2v;
import java.lang.reflect.Proxy;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerResourcePackStatusEvent.Status;
public class NativePackPairLedgerVerifier{
 public static void main(String[] args)throws Exception{
  for(String c:new String[]{"GalleryPlugin","PackHttp","NativeCrack","PartialMiningTarget","NativePackPairLedger"})Class.forName("dev.cim.f2v."+c,false,NativePackPairLedgerVerifier.class.getClassLoader()).getDeclaredMethods();
  Player p=(Player)Proxy.newProxyInstance(Player.class.getClassLoader(),new Class[]{Player.class},(x,m,a)->switch(m.getName()){case "getUniqueId"->new UUID(2,3);case "isOnline"->true;case "getResourcePackStatus"->Status.SUCCESSFULLY_LOADED;default->throw new AssertionError(m.getName());});
  for(int i=0;i<10000;i++){if(NativePackPairLedger.rawReady(p)||NativePackPairLedger.baseStatus(p)!=Status.SUCCESSFULLY_LOADED)throw new AssertionError("disabled fallback");}
  if(NativePackPairLedger.advance(null,Status.SUCCESSFULLY_LOADED)!=null||NativePackPairLedger.advance(Status.ACCEPTED,Status.DOWNLOADED)!=Status.DOWNLOADED||NativePackPairLedger.advance(Status.DOWNLOADED,Status.SUCCESSFULLY_LOADED)!=Status.SUCCESSFULLY_LOADED)throw new AssertionError("native status order");
  System.out.println("Actual V54 JVM class verification; 10,000 disabled legacy status checks and native status order passed. No owner install.");
 }
}
