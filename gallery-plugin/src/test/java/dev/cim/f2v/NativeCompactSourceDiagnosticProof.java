package dev.cim.f2v;
import com.google.gson.*;
import java.util.*;
import java.nio.file.*;
/** Actual compact source material-only admission from original Aero capture
 * with separately hashed contextual optical and original matrix evidence. */
public class NativeCompactSourceDiagnosticProof{
    static String str(JsonObject o,String key){return o.get(key).getAsString();}
    static long prefix(String s){return Long.parseUnsignedLong(s.substring(0,8),16);}
    static void denied(Throwing f)throws Exception{boolean no=false;try{f.run();}catch(IllegalArgumentException ex){no=true;}if(!no)throw new AssertionError("Invalid source diagnostic admitted");}
    @FunctionalInterface interface Throwing{void run()throws Exception;}
    public static void main(String[] args)throws Exception{
        Path root=Path.of(args[0]);var receipt=JsonParser.parseString(Files.readString(root.resolve("receipt.json"))).getAsJsonObject();
        var pal=JsonParser.parseString(Files.readString(Path.of(args[1]))).getAsJsonObject().getAsJsonArray("packetBytes");byte[] palette=new byte[pal.size()];int[] inverse=new int[256];Arrays.fill(inverse,-1);
        for(int i=0;i<palette.length;i++){palette[i]=(byte)pal.get(i).getAsInt();inverse[palette[i]&255]=i;}
        int accepted=0,refused=0,quads=0;
        for(var e:receipt.getAsJsonArray("sourceNativeRawMovingGeometryBanks")){
            var r=e.getAsJsonObject();byte[] raw=Files.readAllBytes(root.resolve(str(r,"file")));
            byte[] context=Files.readAllBytes(root.resolve(str(r,"sourceRawContextFile"))),optical=Files.readAllBytes(root.resolve(str(r,"sourceOpticalTupleFile")));
            var expected=new NativeCompactIndexedBank.Expected(str(r,"nativeImmutableBankSHA256"),str(r,"sha256"),
                prefix(str(r,"sourceRegistryGeneration")),prefix(str(r,"sourceCapabilitySHA256")),
                (int)NativeCompactIndexedBankObservedProof.word(raw,15600+5*35,inverse),prefix(str(r,"sourceRawOriginalScopeReceiptSHA256")));
            String sceneHex=str(r,"sourceNativeScopeHex").replaceFirst("^(.{8})(.{4})(.{4})(.{4})(.{12})$","$1-$2-$3-$4-$5");
            var scope=new NativeCompactIndexedBank.DiagnosticExpected(expected,UUID.fromString(sceneHex),
                str(receipt,"movingFullNativeRegistrySHA256"),str(r,"sourceRegistryGeneration"),str(r,"sourceCapabilitySHA256"),
                str(r,"sourceRawOriginalScopeReceiptSHA256"),str(r,"sourceRawContextSHA256"),str(r,"sourceOpticalTupleSHA256"),r.get("sourceNativeStatePlusOne").getAsInt());
            if(!r.get("nativeRawMaterialGeometryQA").getAsBoolean()){
                denied(()->NativeCompactIndexedBank.admitRawMaterialDiagnostic(raw,palette,scope,context,optical));refused++;continue;
            }
            var admission=NativeCompactIndexedBank.admitRawMaterialDiagnostic(raw,palette,scope,context,optical);
            if(!Arrays.equals(admission.nativeMap(),raw)||admission.mutableRanges().length!=0||r.get("productionVisualAdmission").getAsBoolean())throw new AssertionError("Diagnostic source bank altered/production admission");
            accepted++;quads+=r.get("nativeOriginalQuadCount").getAsInt();
            byte[] changed=context.clone();changed[0]^=1;denied(()->NativeCompactIndexedBank.admitRawMaterialDiagnostic(raw,palette,scope,changed,optical));refused++;
            var wrongScene=new NativeCompactIndexedBank.DiagnosticExpected(expected,UUID.randomUUID(),scope.sourceRegistrySHA256(),scope.sourceResourceSHA256(),scope.sourceCapabilitySHA256(),scope.rawScopeReceiptSHA256(),scope.rawContextSHA256(),scope.rawOpticalSHA256(),scope.nativeStatePlusOne());
            denied(()->NativeCompactIndexedBank.admitRawMaterialDiagnostic(raw,palette,wrongScene,context,optical));refused++;
        }
        if(accepted!=2||quads!=53||refused!=8)throw new AssertionError("Unexpected original source diagnostic receipts");
        System.out.printf("PASS %d actual original moving diagnostic maps (source %d quads); %d partial or wrong-source refusals; no production visual admission%n",accepted,quads,refused);
    }
}
