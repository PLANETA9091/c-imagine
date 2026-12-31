package dev.cim.f2v;
import com.google.gson.*;
import java.util.*;
import java.nio.file.*;
import java.io.ByteArrayOutputStream;
/** Authenticated ACTUAL original source 104 captured-frame raw pose page.
 * Host data proof only, no claim of target adaptive clock. */
public class NativeGikRawPoseObservedProof{
    static JsonObject read(Path p)throws Exception{return JsonParser.parseString(Files.readString(p)).getAsJsonObject();}
    static String str(JsonObject j,String k){return j.get(k).getAsString();}
    static String sha(byte[] b)throws Exception{return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(b));}
    static void denied(Throwing f)throws Exception{boolean no=false;try{f.run();}catch(IllegalArgumentException ex){no=true;}if(!no)throw new AssertionError("Invalid source GKP admitted");}
    @FunctionalInterface interface Throwing{void run()throws Exception;}
    static NativeGikRawPoseAdmission.Expected change(NativeGikRawPoseAdmission.Expected e,byte[] newPage)throws Exception{
        return new NativeGikRawPoseAdmission.Expected(e.scene(),e.sourceFrame(),e.logicalTick0(),e.logicalTick1(),e.phaseF32(),
            e.originalGklPageSha256(),sha(newPage),e.sourcePoseProofSha256(),e.rawEndpointsSha256(),e.gkpOffset(),e.geometryEnd(),e.packSha1());
    }
    record Actual(NativeGikRawPoseAdmission.Frame frame,byte[] palette){}
    static Actual load(String[] args)throws Exception{
        Path root=Path.of(args[0]),prior=Path.of(args[1]),proof=Path.of(args[2]);
        var receipt=read(root.resolve("receipt.json"));var old=read(prior.resolve("receipt.json"));
        var actual=read(proof);JsonObject row=null;
        for(var e:actual.getAsJsonArray("sourceActualFrameEndpointRows"))if(e.getAsJsonObject().get("sourceFrame").getAsInt()==receipt.get("sourceActualOriginalSourceFrame").getAsInt())row=e.getAsJsonObject();
        if(row==null)throw new AssertionError("No exact original source pose frame");
        ByteArrayOutputStream out=new ByteArrayOutputStream();for(var v:row.getAsJsonArray("sourceExactRawBinary64EndpointWordsHex"))out.write(HexFormat.of().parseHex(v.getAsString()));byte[] endpoints=out.toByteArray();
        byte[] raw=Files.readAllBytes(root.resolve(str(receipt,"sourceGKPPageFile"))),gkl=Files.readAllBytes(prior.resolve(str(old,"rawPagePath"))),sourceProof=Files.readAllBytes(proof);
        var pal=read(Path.of(args[3])).getAsJsonArray("packetBytes");byte[] palette=new byte[pal.size()];int[] inv=new int[256];Arrays.fill(inv,-1);for(int i=0;i<palette.length;i++){palette[i]=(byte)pal.get(i).getAsInt();inv[palette[i]&255]=i;}
        var expected=new NativeGikRawPoseAdmission.Expected(UUID.fromString(str(receipt,"sourceActualSourceSceneUUID")),receipt.get("sourceActualOriginalSourceFrame").getAsInt(),
            receipt.get("sourceActualLogicalTick0").getAsLong(),receipt.get("sourceActualLogicalTick1").getAsLong(),receipt.get("sourceActualRawPartialTickBits").getAsLong(),
            str(old,"sourceActualNativeMapSHA256"),str(receipt,"sourceGKPPageSHA256"),str(receipt,"sourceOriginalPoseProofSHA256"),
            str(receipt,"sourceExactRawEndpointSHA256"),receipt.get("rawSourceGKPAt").getAsInt(),receipt.get("sourceOriginalImmutableGeometryBytesUnchanged").getAsInt(),str(receipt,"candidatePackSHA1"));
        var admitted=NativeGikRawPoseAdmission.admit(gkl,raw,palette,endpoints,sourceProof,expected);
        if(admitted.liveAdaptiveClockAdmitted()||!Arrays.equals(admitted.nativeMap(),raw)||admitted.mutableRanges().length!=0)throw new AssertionError("Original source raw pose falsely activated as live");
        for(int at:new int[]{200,expected.gkpOffset()+5*24,15600+55,15600+165,16000}){
            byte[] bad=raw.clone();bad[at]=palette[(inv[bad[at]&255]+1)%192];var scope=change(expected,bad);
            denied(()->NativeGikRawPoseAdmission.admit(gkl,bad,palette,endpoints,sourceProof,scope));
        }
        byte[] wrongEndpoints=endpoints.clone();wrongEndpoints[0]^=1;denied(()->NativeGikRawPoseAdmission.admit(gkl,raw,palette,wrongEndpoints,sourceProof,expected));
        System.out.printf("PASS actual original source GKP frame%d binary64 %d bytes ticks%d/%d, original geometry%d bytes unchanged, six altered source controls refused; no live clock admission%n",
            expected.sourceFrame(),endpoints.length,expected.logicalTick0(),expected.logicalTick1(),expected.geometryEnd());
        return new Actual(admitted,palette);
    }
    public static void main(String[] args)throws Exception{load(args);}
}
