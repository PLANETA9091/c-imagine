package dev.cim.f2v;
import java.nio.file.*;
import java.security.*;
import java.util.*;
/** Actual NativeGikRankPaletteTransport entry point with optional immutable
 * wire encoding and actual original source map edit rectangles. Source
 * canonical admissions remain old ABI1. No GPU or source gameplay replay. */
public final class NativeGikEndpointRankAdapterProof {
    private static String hash(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
    private static void need(boolean b,String m){if(!b)throw new AssertionError(m);}
    private static void apply(byte[] page,NativeRenderPageSession.Patch p){byte[] b=p.colors();for(int y=0;y<p.height();y++)System.arraycopy(b,y*p.width(),page,(p.y()+y)*128+p.x(),p.width());}
    private static int patches(NativeGikRankPaletteTransport.Page oldPage,byte[] before,byte[] after,byte[] expected){byte[] wire=oldPage.nativeMap();int count=0;for(var p:NativeRenderPageSession.patches(before,after)){apply(wire,oldPage.transcodePatch(p));count++;}need(Arrays.equals(wire,expected),"actual original source native same-map endpoint sparse patch differs from full new admitted wire");return count;}
    public static void main(String[] args)throws Exception{
        need(args.length==7,"source manifest, original palette, rank palette, tail, actual native color log, rank params, actual CT rank phase manifest");
        byte[] op=Files.readAllBytes(Path.of(args[1])),rp=Files.readAllBytes(Path.of(args[2])),tail=Files.readAllBytes(Path.of(args[3])),dis=Arrays.copyOfRange(tail,0,64),keys=Arrays.copyOfRange(tail,64,320);
        int[] argb=new int[256];boolean[] found=new boolean[256];for(String line:Files.readAllLines(Path.of(args[4]))){String[] s=line.split(" ");if(s.length==3&&s[0].equals("packet")){int i=Integer.parseInt(s[1]);argb[i]=(int)Long.parseLong(s[2]);found[i]=true;}}
        for(boolean b:found)need(b,"actual stock native palette completeness");var params=Files.readAllLines(Path.of(args[5]));String[] a=params.get(0).split(" "),b=params.get(1).split(" ");long[] masks=new long[8];int[] prefixes=new int[8];for(int i=0;i<8;i++){masks[i]=Long.parseLong(a[i]);prefixes[i]=Integer.parseInt(b[i]);}
        var generation=NativeGikRankPaletteTransport.qualify(op,rp,dis,keys,masks,prefixes,argb,hash(rp),hash(tail));int actual=0;
        Map<String,String[]> sourceRows=new HashMap<>();
        for(String line:Files.readAllLines(Path.of(args[0]))){String[] row=line.split("\t",-1);byte[] src=Files.readAllBytes(Path.of(row[1]));var page=generation.transcodeEndpoint(src,row[2]);need(page.geometryABI()==Integer.parseInt(row[3])&&hash(page.nativeMap()).equals(row[4]),"actual endpoint rank admission differs from independent source encoder");need(Arrays.equals(generation.reverseEndpoint(page.nativeMap(),row[2]),src),"actual original source SHA reverse");
            // Old default stays identical and original ABI1, including source
            // canonical actor/CT admission semantics untouched.
            var old=generation.transcode(src,row[2]);need(old.geometryABI()==1&&Arrays.equals(generation.reverse(old.nativeMap(),row[2]),src),"old rank ABI1 fallback mutation");
            if(page.geometryABI()==1)need(Arrays.equals(page.nativeMap(),old.nativeMap()),"arbitrary original source ABI1 rank wire byte delta");
            if(row[0].equals("gik-mode6-raw")||row[0].equals("gik-native-original-pig-chicken"))sourceRows.put(row[1],row);actual++;
        }
        int actorPairs=0,actorPatches=0,newBankRequired=0;
        for(String path:sourceRows.keySet()){
            if(!path.contains("-00-body-part")&&!path.contains("-00-part"))continue;
            String end=path.replace("-00-body-part","-05-body-part").replace("-00-part","-05-part");if(!sourceRows.containsKey(end))continue;
            byte[] src=Files.readAllBytes(Path.of(path)),dst=Files.readAllBytes(Path.of(end));var first=generation.transcodeEndpoint(src,sourceRows.get(path)[2]);var last=generation.transcodeEndpoint(dst,sourceRows.get(end)[2]);
            // If geometry differs it is a distinct immutable bank, not an
            // allowed same-map source patch. Original source authority stays.
            int prefix=0;for(int i=0;i<5;i++){int digit=-1;for(int j=0;j<op.length;j++)if(op[j]==src[110+i]){digit=j;break;}need(digit>=0,"source end word");prefix=prefix*192+digit;}
            if(!Arrays.equals(src,0,prefix,dst,0,prefix)){newBankRequired++;continue;}
            actorPatches+=patches(first,src,dst,last.nativeMap());actorPairs++;
        }
        int ctPairs=0,ctPatches=0;byte[] prev=null;NativeGikRankPaletteTransport.Page prevPage=null;
        for(String row:Files.readAllLines(Path.of(args[6]))){String[] c=row.split("\t",-1);byte[] rankWire=Files.readAllBytes(Path.of(c[0]));need(hash(rankWire).equals(c[2]),"actual prior native CT phase rank SHA");byte[] canonical=generation.reverse(rankWire,c[1]);var current=generation.transcodeEndpoint(canonical,c[1]);if(prev!=null){ctPatches+=patches(prevPage,prev,canonical,current.nativeMap());ctPairs++;}prev=canonical;prevPage=current;}
        need(actual>1000&&actorPairs>0&&ctPairs==4,"actual source actor and CT transition corpus complete");
        System.out.printf(Locale.ROOT,"{\"actualNativeRankAdapterOriginalPages\":%d,\"actualActorSameOriginalGeometryPairs\":%d,\"actualActorSameMapNativeRectangles\":%d,\"sourceNewImmutableBankRequired\":%d,\"actualOriginalCTSameMapPhaseTransitions\":%d,\"actualOriginalCTNativeRectangles\":%d,\"allOriginalABI1SourceAndReverseExact\":true,\"actualGraphics\":false}\n",actual,actorPairs,actorPatches,newBankRequired,ctPairs,ctPatches);
    }
}
