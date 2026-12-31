package dev.cim.f2v;
import com.google.gson.*;
import java.util.*;
import java.nio.file.*;
import java.security.*;
/** Actual original source-authorized ABI6 bank receipts; no generated source
 * registry or original native geometry. Corrupt/mixed data must refuse. */
public final class NativeMovingSourceScopeObservedProof{
 static String hash(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 static void refused(Runnable r){try{r.run();throw new AssertionError("Corrupt or mixed native scope accepted");}catch(IllegalArgumentException expected){}}
 public static void main(String[] args)throws Exception{
    Path root=Path.of(args[0]),legacy=Path.of(args[1]);
    JsonObject manifest=JsonParser.parseString(Files.readString(root.resolve("receipt.json"))).getAsJsonObject();
    JsonArray pp=JsonParser.parseString(Files.readString(Path.of(args[2]))).getAsJsonObject().getAsJsonArray("packetBytes");byte[] palette=new byte[pp.size()];for(int i=0;i<pp.size();i++)palette[i]=(byte)pp.get(i).getAsInt();
    String material=hash(Files.readAllBytes(root.resolve("material-catalog.json")));if(!material.equals(manifest.get("sourceMaterialCatalogSHA256").getAsString()))throw new AssertionError("Actual original material catalog SHA");
    int pages=0,negative=0;
    for(var v:manifest.getAsJsonArray("nativeNewPages")){
      var row=v.getAsJsonObject();String file=row.get("file").getAsString();byte[] raw=Files.readAllBytes(root.resolve(file));
      if(!hash(raw).equals(row.get("genericABI6SHA256").getAsString()))throw new AssertionError("Actual source page SHA");
      var expected=new NativeMovingSourceScope.Expected(manifest.get("sourceRegistryCount").getAsInt(),manifest.get("sourceMaterialSlotCount").getAsInt(),
          manifest.get("sourceNativeRegistrySHA256").getAsString(),manifest.get("sourceResourceGenerationSHA256").getAsString(),
          manifest.get("sourcePoseGenerationSHA256").getAsString(),manifest.get("sourcePoseBindingSHA256").getAsString(),material,
          row.get("normalizedImmutableProgramBankSHA256").getAsString());
      var proof=NativeMovingSourceScope.validate(raw,palette,expected);
      if(proof.scopeTag()!=row.get("scopeTag").getAsLong()||proof.registryCount()!=65593)throw new AssertionError("Actual generic source scope tag");
      byte[] bad=raw.clone();bad[NativeMovingSourceScope.OFFSET+17]=bad[NativeMovingSourceScope.OFFSET+17]==palette[0]?palette[1]:palette[0];
      refused(()->NativeMovingSourceScope.validate(bad,palette,expected));negative++;
      byte[] old=Files.readAllBytes(legacy.resolve(file));
      if(!hash(old).equals(row.get("originalABI5SHA256").getAsString()))throw new AssertionError("Legacy source page SHA");refused(()->NativeMovingSourceScope.validate(old,palette,expected));negative++;
      var wrong=new NativeMovingSourceScope.Expected(expected.sourceRegistryCount(),expected.materialSlots(),"a".repeat(64),expected.resourceSHA256(),expected.poseGenerationSHA256(),expected.poseBindingSHA256(),expected.materialCatalogSHA256(),expected.normalizedProgramBankSHA256());
      refused(()->NativeMovingSourceScope.validate(raw,palette,wrong));negative++;pages++;
    }
    if(pages!=6)throw new AssertionError("Actual native generic page count");
    System.out.printf("PASS %d actual original source generic ABI6 pages, full registry/material/pose/program bank scope checked and %d wrong/old/corrupt controls refused%n",pages,negative);
 }
}
