package dev.cim.f2v;
import com.google.gson.*;
import java.util.*;
import java.nio.file.*;
/** Exact rank transport against actual native palette and independent
 * Python-transcoded source CT pages. Other actual source GIK modes roundtrip
 * identical logical data; source output geometry is never selected here. */
public class NativeGikRankPaletteTransportObservedProof{
    static byte[] bytes(JsonObject j,String k){var a=j.getAsJsonArray(k);byte[] b=new byte[a.size()];for(int i=0;i<b.length;i++)b[i]=(byte)a.get(i).getAsInt();return b;}
    static JsonObject read(Path p)throws Exception{return JsonParser.parseString(Files.readString(p)).getAsJsonObject();}
    static String sha(byte[] b)throws Exception{return NativeMovingAbi6EncoderObservedProof.hash(b);}
    static void denied(Throwing f)throws Exception{boolean no=false;try{f.run();}catch(IllegalArgumentException ex){no=true;}if(!no)throw new AssertionError("Invalid GIK rank page accepted");}
    @FunctionalInterface interface Throwing{void run()throws Exception;}
    public static void main(String[] args)throws Exception{
        var original=read(Path.of(args[0]));var rank=read(Path.of(args[1]));int[] argb=new int[256];boolean[] found=new boolean[256];
        for(String line:Files.readAllLines(Path.of(args[2]))){
            String[] v=line.split(" ");if(v.length==3&&v[0].equals("packet")){int id=Integer.parseInt(v[1]);argb[id]=(int)Long.parseLong(v[2]);found[id]=true;}
        }
        for(boolean b:found)if(!b)throw new AssertionError("Incomplete actual native palette");
        byte[] op=bytes(original,"packetBytes"),np=bytes(rank,"packetBytes"),dis=bytes(rank,"displacementPacketBytes"),keys=bytes(rank,"keyTablePacketBytes");
        byte[] tail=new byte[320];System.arraycopy(dis,0,tail,0,64);System.arraycopy(keys,0,tail,64,256);
        long[] mask=new long[8];int[] prefix=new int[8];for(int i=0;i<8;i++){mask[i]=rank.getAsJsonArray("occupancyMasks").get(i).getAsLong();prefix[i]=rank.getAsJsonArray("occupancyPrefixes").get(i).getAsInt();}
        var g=NativeGikRankPaletteTransport.qualify(op,np,dis,keys,mask,prefix,argb,sha(np),sha(tail));
        int exact=0,all=0,neg=0;
        Path ctOld=Path.of(args[3]),ctRank=Path.of(args[4]);
        for(int i=3;i<args.length;i++){
            if(i==4)continue;Path folder=Path.of(args[i]);
            try(var stream=Files.list(folder)){
                for(var file:stream.filter(p->p.toString().endsWith(".map")).sorted().toList()){
                    byte[] src=Files.readAllBytes(file);var wire=g.transcode(src,sha(src));byte[] encoded=wire.nativeMap();
                    if(!Arrays.equals(g.reverse(encoded,sha(src)),src))throw new AssertionError("Original source page rank roundtrip");
                    all++;
                    if(i==3){if(!Arrays.equals(encoded,Files.readAllBytes(ctRank.resolve(file.getFileName()))))throw new AssertionError("Rank wire differs from independently authored CT encoder");exact++;}
                    byte[] tampered=encoded.clone();tampered[15800]^=1;denied(()->g.reverse(tampered,sha(src)));neg++;
                    byte[] badSource=src.clone();badSource[15800]=op[1];denied(()->g.transcode(badSource,sha(badSource)));neg++;
                }
            }
        }
        if(exact!=3||all<120)throw new AssertionError("Incomplete original GIK rank census");
        // Source rectangle crosses fixed-tail row boundary: every added tail
        // byte must match existing rank table, rather than overwriting with
        // original logical-zero symbol. Actual new source frame data remains
        // a per-rectangle byte conversion only.
        byte[] input=new byte[128];Arrays.fill(input,op[0]);
        var p=new NativeRenderPageSession.Patch(0,123,128,1,input);
        var converted=g.transcodePatch(p).colors();byte[] expected=g.transcode(Files.readAllBytes(ctOld.resolve("block-04-candidate-01-q0.map")),sha(Files.readAllBytes(ctOld.resolve("block-04-candidate-01-q0.map")))).nativeMap();
        for(int i=0;i<128;i++){int absolute=123*128+i;if(absolute>=15800&&converted[i]!=expected[absolute])throw new AssertionError("Rank tail patch overwritten");}
        System.out.printf("PASS actual original rank palette, %d GIK source native pages exact roundtrip, %d independent CT raw rank byte exact pages, %d corrupt tail/source refusals; immutable crossed-tail rectangle preserved%n",all,exact,neg);
    }
}
