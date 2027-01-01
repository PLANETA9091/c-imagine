package dev.cim.hud;
import com.google.gson.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
public class NativeGuiPrimitiveRawPageProof{
 static String sha(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 static JsonObject read(Path p)throws Exception{return JsonParser.parseString(Files.readString(p)).getAsJsonObject();}
 public static void main(String[] args)throws Exception{
  Path stage=Path.of(args[0]);var r=read(stage.resolve("receipt.json"));var palette=read(Path.of(args[1])).getAsJsonArray("packetBytes");byte[] rank=new byte[palette.size()];for(int i=0;i<rank.length;i++)rank[i]=(byte)palette.get(i).getAsInt();byte[] raw=Files.readAllBytes(stage.resolve("raw-primitives-source-calibration.map"));var dim=r.getAsJsonArray("sourceRawViewport");var scope=new NativeGuiInputLayout.Scope(UUID.randomUUID(),"original-raw-primitives",sha(raw),0);var p=new NativeGuiPrimitiveRawPage.Program(scope,r.get("sourceProgramGeneration").getAsInt(),dim.get(0).getAsInt(),dim.get(1).getAsInt(),dim.get(2).getAsInt(),dim.get(3).getAsInt(),r.get("packSHA1").getAsString(),sha(rank),sha(Arrays.copyOfRange(raw,15800,16120)),r.get("sourceRawMarkerSHA256").getAsString());
  int[] inv=new int[256];Arrays.fill(inv,-1);for(int i=0;i<192;i++)inv[rank[i]&255]=i;
  long[] w=new long[12];for(int i=0;i<12;i++)for(int j=0;j<5;j++)w[i]=w[i]*192+inv[raw[5*i+j]&255];
  byte[] exact=NativeGuiPrimitiveRawPage.encode(p,new NativeGuiPrimitiveRawPage.State(scope,w[3],(int)w[8],(int)w[9],true),raw,rank);if(!Arrays.equals(exact,raw))throw new AssertionError("Native source raw primitive marker mismatch");
  byte[] changed=NativeGuiPrimitiveRawPage.encode(p,new NativeGuiPrimitiveRawPage.State(scope,2,(int)w[8]+1,(int)w[9],false),raw,rank);if(Arrays.equals(changed,raw)||!Arrays.equals(changed,60,16384,raw,60,16384))throw new AssertionError("Native source marker modified immutable rank page");
  try{NativeGuiPrimitiveRawPage.encode(p,new NativeGuiPrimitiveRawPage.State(new NativeGuiInputLayout.Scope(scope.sourceLifetime(),scope.originalProvider(),scope.registrySHA256(),1),3,(int)w[8],(int)w[9],true),raw,rank);throw new AssertionError("Stale source pointer accepted");}catch(IllegalArgumentException ex){}
  System.out.println("PASS exact compiler original source raw marker, active/inactive pointer update immutable outside [0,60), stale original provider/revision refused.");
 }
}
