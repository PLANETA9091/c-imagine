package dev.cim.f2v;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** Actual original source receipt inputs and independently encoded rank wire
 * expected SHA rows. No native graphics, source model projection or gameplay. */
public final class NativeGikEndpointGeometryProof {
    private static String hash(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
    private static void need(boolean b,String m){if(!b)throw new AssertionError(m);}
    private static void refuse(Runnable code){try{code.run();}catch(IllegalArgumentException ex){return;}throw new AssertionError("Expected exact source guard refusal");}
    private static long word(byte[] r,int at,int n,byte[] palette){int[] inv=new int[256];Arrays.fill(inv,-1);for(int i=0;i<palette.length;i++)inv[palette[i]&255]=i;long v=0;for(int i=0;i<n;i++){int q=inv[r[at+i]&255];need(q>=0,"test native symbol");v=v*192+q;}return v;}
    private static void put(byte[] r,int at,int n,long v,byte[] palette){for(int j=n-1;j>=0;j--){r[at+j]=palette[(int)(v%192)];v/=192;}need(v==0,"test native digit width");}
    public static void main(String[] args)throws Exception{
        need(args.length==4,"manifest originalPalette rankPalette fixedTail");byte[] old=Files.readAllBytes(Path.of(args[1])),rank=Files.readAllBytes(Path.of(args[2])),tail=Files.readAllBytes(Path.of(args[3]));
        int pages=0,abi1=0,abi2=0,abi3=0,fullPatch=0;byte[] first=null,firstWire=null;String firstSha=null;NativeGikEndpointGeometryAdmission.Qualified firstQ=null;
        for(String line:Files.readAllLines(Path.of(args[0]))){String[] row=line.split("\t",-1);need(row.length==5,"source receipt TSV extent");byte[] source=Files.readAllBytes(Path.of(row[1]));
            var q=NativeGikEndpointGeometryAdmission.qualify(source,old,row[2]);need(q.geometryABI()==Integer.parseInt(row[3]),"independent source geometry ABI mismatch: "+row[1]);byte[] wire=q.rankWire(rank,tail);need(hash(wire).equals(row[4]),"independent rank wire byte SHA mismatch: "+row[1]);
            need(Arrays.equals(source,NativeGikEndpointGeometryAdmission.reverseRank(wire,old,rank,tail,row[2])),"original canonical source full map mismatch");
            need(Arrays.equals(wire,q.rankPatch(0,0,128,128,source,rank,tail)),"actual source full-map rectangle cross immutable geometry/tail not preserved");fullPatch++;
            if(first==null&&q.geometryABI()==3){first=source;firstWire=wire;firstSha=row[2];firstQ=q;}
            pages++;switch(q.geometryABI()){case 1->abi1++;case 2->abi2++;case 3->abi3++;default->throw new AssertionError("geometry ABI");}
        }
        need(first!=null&&pages>0&&abi1>0&&abi3>0,"actual source corpus coverage");final byte[] source=first,wire=firstWire;final String digest=firstSha;final var q=firstQ;int bad=0;
        refuse(()->NativeGikEndpointGeometryAdmission.qualify(source,old,"0".repeat(64)));bad++;
        byte[] corrupt=source.clone();corrupt[0]=old[1];final byte[] originalCorrupt=corrupt;refuse(()->NativeGikEndpointGeometryAdmission.qualify(originalCorrupt,old,digest));bad++;
        byte[] tailMutation=source.clone();tailMutation[15800]=old[1];String ts=hash(tailMutation);refuse(()->NativeGikEndpointGeometryAdmission.qualify(tailMutation,old,ts));bad++;
        byte[] dup=old.clone();dup[1]=dup[0];refuse(()->NativeGikEndpointGeometryAdmission.qualify(source,dup,digest));bad++;
        int nodesAt=(int)word(source,20*5,5,old),nodes=(int)word(source,11*5,5,old),verts=(int)word(source,2*5,5,old),vertexAt=nodesAt+nodes*3;
        byte[] invalidNode=wire.clone();put(invalidNode,nodesAt,3,65536,rank);refuse(()->NativeGikEndpointGeometryAdmission.reverseRank(invalidNode,old,rank,tail,digest));bad++;
        byte[] invalidVertex=wire.clone();invalidVertex[vertexAt]=rank[8];refuse(()->NativeGikEndpointGeometryAdmission.reverseRank(invalidVertex,old,rank,tail,digest));bad++;
        byte[] vertexMismatch=wire.clone();int priorVertex=(int)word(wire,vertexAt,1,rank);vertexMismatch[vertexAt]=rank[priorVertex^1];refuse(()->NativeGikEndpointGeometryAdmission.reverseRank(vertexMismatch,old,rank,tail,digest));bad++;
        byte[] extraNode=wire.clone();extraNode[vertexAt+verts]=rank[1];refuse(()->NativeGikEndpointGeometryAdmission.reverseRank(extraNode,old,rank,tail,digest));bad++;
        byte[] alternateNode=wire.clone();long c=word(wire,nodesAt,3,rank);put(alternateNode,nodesAt,3,c^1,rank);refuse(()->NativeGikEndpointGeometryAdmission.reverseRank(alternateNode,old,rank,tail,digest));bad++;
        byte[] brokenTail=wire.clone();brokenTail[15800]^=1;refuse(()->NativeGikEndpointGeometryAdmission.reverseRank(brokenTail,old,rank,tail,digest));bad++;
        byte[] brokenPadding=wire.clone();brokenPadding[16120]=rank[1];refuse(()->NativeGikEndpointGeometryAdmission.reverseRank(brokenPadding,old,rank,tail,digest));bad++;
        byte changed=source[nodesAt]==old[0]?old[1]:old[0];refuse(()->q.rankPatch(nodesAt%128,nodesAt/128,1,1,new byte[]{changed},rank,tail));bad++;
        refuse(()->q.rankPatch(15800%128,15800/128,1,1,new byte[]{old[1]},rank,tail));bad++;
        // Synthetic mutable-symbol wire roundtrip, NOT source action admission.
        int p=15000;need(p>=q.immutableGeometryEnd()&&p<15800,"synthetic mutable wire address");byte[] next=source.clone();next[p]=source[p]==old[0]?old[1]:old[0];byte[] nextWire=wire.clone();nextWire[p]=q.rankPatch(p%128,p/128,1,1,new byte[]{next[p]},rank,tail)[0];need(Arrays.equals(next,NativeGikEndpointGeometryAdmission.reverseRank(nextWire,old,rank,tail,hash(next))),"mutable wire original source full SHA roundtrip");
        // Verify exact page-specific dirty rectangle around original compact
        // geometry as well, not just global full-map replacement.
        int row=nodesAt/128;byte[] nativeRow=Arrays.copyOfRange(source,row*128,(row+1)*128);need(Arrays.equals(q.rankPatch(0,row,128,1,nativeRow,rank,tail),Arrays.copyOfRange(wire,row*128,(row+1)*128)),"original source crossed immutable node row exact");
        System.out.printf(Locale.ROOT,"{\"actualSourceMapPages\":%d,\"ABI1Fallback\":%d,\"ABI2\":%d,\"ABI3\":%d,\"fullCanonicalSourceReverseBytes\":%d,\"actualIndependentRankWireSHAExact\":%d,\"crossImmutableFullNativePatchControls\":%d,\"malformedAndImmutableMutationRefusals\":%d,\"syntheticMutableWireRoundtrips\":1,\"sourceSemanticAdmissionWidened\":false,\"actualGraphics\":false}\n",pages,abi1,abi2,abi3,pages*16384L,pages,fullPatch,bad);
    }
}
