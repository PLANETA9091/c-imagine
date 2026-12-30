package dev.cim.f2v;
import java.util.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.Levelled;
import org.bukkit.persistence.PersistentDataType;
/** Bounded read-only private diagnostic. Never changes holder, Shulkers or marker. */
final class RawCopycatCollisionDiagnostics {
 private static final Set<String> seen=new LinkedHashSet<>();
 static String details(Block b,OwnerRawContextGate.Source src,String raw,String canonical,int level,int proxies){
  return "actual partial collision mismatch at="+b.getX()+","+b.getY()+","+b.getZ()+" source="+src.canonical()+" actualType="+b.getType()+" actualLevel="+level+" actualRawMarker="+raw+" actualCanonicalMarker="+canonical+" expectedMarker="+src.expectedCollisionMarker()+" actualProxies="+proxies;
 }
 static void note(Block b,OwnerRawContextGate.Source src){
  if(!Boolean.getBoolean("cim.rawRendererPrivateTrial")||!Boolean.getBoolean("cim.rawCollisionDiagnosticTrial")||Bukkit.getPort()!=25580||!Bukkit.isPrimaryThread()||!b.getWorld().getName().equals("RawTrialWorld")||seen.size()>=32)return;
  var data=b.getBlockData();int level=data instanceof Levelled l?l.getLevel():-1;int proxies=CarrierCollision.proxyCount(b);
  String raw=b.getChunk().getPersistentDataContainer().get(new NamespacedKey("cim","col_"+b.getX()+"_"+b.getY()+"_"+b.getZ()),PersistentDataType.STRING);String canonical=OwnerRawContextGate.canonicalCollisionMarker(raw);
  if(b.getType()==Material.LIGHT&&level==0&&Objects.equals(canonical,src.expectedCollisionMarker())&&proxies>0)return;
  String detail=details(b,src,raw,canonical,level,proxies);if(seen.add(detail))System.out.println("CIM_RAW_COLLISION_CERT_REFUSED "+detail);
 }
}
