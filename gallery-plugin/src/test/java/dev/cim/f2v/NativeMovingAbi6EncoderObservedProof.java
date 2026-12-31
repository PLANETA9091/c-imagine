package dev.cim.f2v;
import com.google.gson.*;
import java.util.*;
import java.nio.file.*;
import java.security.*;
/** Decode all genuine original source ABI6 maps with actual native palette,
 * preserve every byte, reject missing scope. Synthetic host identity only;
 * immutable source bank and raw optical tuples are actual source captures. */
public final class NativeMovingAbi6EncoderObservedProof{
 static String hash(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 static int word(byte[] page,int off,int width,int[] inverse){long v=0;for(int j=0;j<width;j++)v=v*192+inverse[page[off+j]&255];return(int)v;}
 public static void main(String[] args)throws Exception{
    Path root=Path.of(args[0]);var receipt=JsonParser.parseString(Files.readString(root.resolve("receipt.json"))).getAsJsonObject();
    var pp=JsonParser.parseString(Files.readString(Path.of(args[1]))).getAsJsonObject().getAsJsonArray("packetBytes");byte[] palette=new byte[pp.size()];int[] inverse=new int[256];Arrays.fill(inverse,-1);for(int i=0;i<pp.size();i++){palette[i]=(byte)pp.get(i).getAsInt();inverse[palette[i]&255]=i;}
    int pages=0,cells=0,refused=0,syntheticSparse=0;
    for(var v:receipt.getAsJsonArray("nativeNewPages")){
      var r=v.getAsJsonObject();String file=r.get("file").getAsString();byte[] raw=Files.readAllBytes(root.resolve(file));
      var expected=new NativeMovingSourceScope.Expected(receipt.get("sourceRegistryCount").getAsInt(),receipt.get("sourceMaterialSlotCount").getAsInt(),receipt.get("sourceNativeRegistrySHA256").getAsString(),receipt.get("sourceResourceGenerationSHA256").getAsString(),receipt.get("sourcePoseGenerationSHA256").getAsString(),receipt.get("sourcePoseBindingSHA256").getAsString(),receipt.get("sourceMaterialCatalogSHA256").getAsString(),r.get("normalizedImmutableProgramBankSHA256").getAsString());
      var scope=NativeMovingSourceScope.validate(raw,palette,expected);
      int[] h=new int[25];for(int i=0;i<h.length;i++)h[i]=word(raw,i*5,5,inverse);
      int cellCount=h[6]*h[7]*h[8];int dict=h[14],start=h[15],end=h[23],pose=scope.poseOffset();
      int[] ranges={10,15,55,60,120,125,128,128+cellCount,pose+8,pose+248,dict,start};
      String staticBank=hash(Arrays.copyOfRange(raw,start,end));var id=new NativeRawTileEncoder.Identity("cpu-control-world","minecraft:overworld","cpu-control-lifetime",expected.registrySHA256(),expected.sourceRegistryCount(),expected.resourceSHA256(),file);
      var encoder=new NativeRawTileEncoder(id,raw,palette,ranges,staticBank,List.of(),0,expected);
      if(!encoder.wideOptical()||!encoder.moving()||!encoder.genericScope().equals(scope)||!Arrays.equals(raw,encoder.rawSnapshot()))throw new AssertionError("Original generic source native page changed");
      for(int i=0;i<cellCount;i++){
        int n=dict+12*inverse[raw[128+i]&255];var expectedCell=NativeWideOpticalCell.decode(Arrays.copyOfRange(raw,n,n+12),palette,expected.sourceRegistryCount());
        var actual=encoder.rawCell(encoder.coordinate(i));
        if(actual.statePlusOne()!=expectedCell.statePlusOne()||actual.sky()!=expectedCell.sky()||actual.block()!=expectedCell.block()||actual.lightBlock()!=expectedCell.lightBlock()||actual.emission()!=expectedCell.emission()||actual.flags()!=expectedCell.flags()||actual.shadeBrightnessBits()!=expectedCell.shadeBrightnessBits())throw new AssertionError("Original generic optical tuple changed");cells++;
      }
      // Controlled transport-only edit reuses a different already authentic
      // source tuple from this same page; it is NOT an original observed world edit.
      NativeRawTileEncoder.Pos changed=null;NativeRawTileEncoder.Cell replacement=null;
      for(int i=0;i<cellCount&&changed==null;i++){
        var at=encoder.coordinate(i);if(encoder.residentStateCandidates().containsKey(at))continue;
        for(int j=0;j<cellCount;j++){
          var candidate=encoder.rawCell(encoder.coordinate(j));if(!candidate.equals(encoder.rawCell(at))){changed=at;replacement=candidate;break;}
        }
      }
      if(changed==null)throw new AssertionError("No controlled raw optical update candidate");
      byte[] poseRow=Arrays.copyOfRange(raw,pose,pose+256);
      var plan=encoder.prepare(id,encoder.sourceEpoch(),encoder.sourceEpoch()+1,List.of(new NativeRawTileEncoder.CellUpdate(changed,replacement)),List.of(),poseRow);
      if(plan.changedNativeBytes()<1||plan.changedNativeBytes()>64)throw new AssertionError("Controlled sparse source update expanded");
      encoder.commit(plan,1);byte[] next=encoder.rawSnapshot();
      if(!encoder.rawCell(changed).equals(replacement)||!Arrays.equals(Arrays.copyOfRange(raw,NativeMovingSourceScope.OFFSET,NativeMovingSourceScope.FOOTER),Arrays.copyOfRange(next,NativeMovingSourceScope.OFFSET,NativeMovingSourceScope.FOOTER))
           ||!Arrays.equals(Arrays.copyOfRange(raw,start,end),Arrays.copyOfRange(next,start,end)))throw new AssertionError("Generic immutable source bank/scope changed under raw transport");
      NativeMovingSourceScope.validate(next,palette,expected);syntheticSparse++;
      boolean deny=false;try{new NativeRawTileEncoder(id,raw,palette,ranges,staticBank,List.of(),0);}catch(IllegalArgumentException ex){deny=true;}if(!deny)throw new AssertionError("Generic ABI6 without full scope admitted");refused++;pages++;
    }
    if(pages!=6)throw new AssertionError();System.out.printf("PASS %d actual generic ABI6 source native pages, %d actual native optical cell slots, byte exact; %d missing-full-scope refusals; %d controlled sparse raw edits preserve immutable scope%n",pages,cells,refused,syntheticSparse);
 }
}
