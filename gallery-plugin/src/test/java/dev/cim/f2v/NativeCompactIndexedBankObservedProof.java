package dev.cim.f2v;
import com.google.gson.*;
import java.util.*;
import java.nio.file.*;
/** Actual compact original source data-only CIJ1/GIK1 bank admission. */
public class NativeCompactIndexedBankObservedProof{
    static long word(byte[] raw,int off,int[] inverse){long z=0;for(int i=0;i<5;i++)z=z*192+inverse[raw[off+i]&255];return z;}
    static void denied(byte[] b,byte[] palette,NativeCompactIndexedBank.Expected scope)throws Exception{
        boolean failed=false;try{NativeCompactIndexedBank.admitDataOnly(b,palette,scope);}catch(IllegalArgumentException ex){failed=true;}
        if(!failed)throw new AssertionError("Invalid source court bank admitted");
    }
    static NativeCompactIndexedBank.Expected changeMap(NativeCompactIndexedBank.Expected e,byte[] b)throws Exception{
        return new NativeCompactIndexedBank.Expected(e.immutableBankSha256(),NativeMovingAbi6EncoderObservedProof.hash(b),e.namespacePrefix(),e.capabilityPrefix(),e.attributesMask(),e.sourceReceiptPrefix());
    }
    public static void main(String[] args)throws Exception{
        Path root=Path.of(args[0]);var receipt=JsonParser.parseString(Files.readString(root.resolve("receipt.json"))).getAsJsonObject();
        var pal=JsonParser.parseString(Files.readString(Path.of(args[1]))).getAsJsonObject().getAsJsonArray("packetBytes");byte[] palette=new byte[pal.size()];int[] inverse=new int[256];Arrays.fill(inverse,-1);
        for(int i=0;i<palette.length;i++){palette[i]=(byte)pal.get(i).getAsInt();inverse[palette[i]&255]=i;}
        int pages=0,verts=0,triangles=0,neg=0;
        for(var element:receipt.getAsJsonArray("pageReceipts")){
            var r=element.getAsJsonObject();byte[] raw=Files.readAllBytes(root.resolve(r.get("nativeMapFile").getAsString()));
            if(r.get("runtimeVisualAdmission").getAsBoolean())throw new AssertionError("Expected data-only source receipt");
            var scope=new NativeCompactIndexedBank.Expected(r.get("originalImmutableBankSHA256").getAsString(),r.get("nativeMapSHA256").getAsString(),
                r.get("nativeBankNamespacePrefix").getAsLong(),r.get("nativeCapabilityPrefix").getAsLong(),
                r.get("rawSourceAttributePresenceMask").getAsInt(),word(raw,15600+37*5,inverse));
            var a=NativeCompactIndexedBank.admitDataOnly(raw,palette,scope);
            if(a.bankEnd()!=r.get("sourceImmutableGeometryEnd").getAsInt()||a.vertexCount()!=r.get("actualSourceVertices").getAsInt()||
                a.triangleCount()*3!=r.get("actualSourceTriangleIndices").getAsInt()||a.mutableRanges().length!=0||!Arrays.equals(raw,a.nativeMap()))throw new AssertionError("Original bank changed during admission");
            // Corrupt authenticated immutable bytes and padding, then recompute
            // the enclosing map digest. Separate immutable validation must deny.
            byte[] b=raw.clone();b[170]=palette[(inverse[b[170]&255]+1)%192];denied(b,palette,changeMap(scope,b));neg++;
            b=raw.clone();b[15999]=palette[1];denied(b,palette,changeMap(scope,b));neg++;
            // Recompute legitimate GIK1 hash after changing visual admission.
            b=raw.clone();long[] words=new long[40];for(int i=0;i<40;i++)words[i]=word(b,15600+5*i,inverse);words[33]=1;
            long h=0x811c9dc5L;for(int i=0;i<39;i++)h=((h^words[i])*0x01000193L)&0xffffffffL;words[39]=h;
            for(int i=0;i<40;i++){long w=words[i];for(int j=4;j>=0;j--){b[15600+5*i+j]=palette[(int)(w%192)];w/=192;}}
            denied(b,palette,changeMap(scope,b));neg++;
            pages++;verts+=a.vertexCount();triangles+=a.triangleCount();
        }
        if(pages!=33||verts!=1216||triangles!=608)throw new AssertionError("Unexpected original source bank census");
        System.out.printf("PASS %d actual original compact maps, %d vertices, %d triangle indices, %d original bytes preserved, %d altered bank/footer refusals; unbound data remains nonvisual%n",pages,verts,triangles*3,pages*16384,neg);
    }
}
