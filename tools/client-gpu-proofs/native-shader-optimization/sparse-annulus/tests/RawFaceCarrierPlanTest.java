import java.nio.file.*;import java.util.*;import java.security.MessageDigest;
public class RawFaceCarrierPlanTest {
 static int checks=0;static void ck(boolean ok,String msg){checks++;if(!ok)throw new AssertionError(msg);}
 static String hash(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 static void w(byte[] b,int at,int n,int value){for(int i=n-1;i>=0;i--){b[at+i]=(byte)(value%192);value/=192;}if(value!=0)throw new IllegalArgumentException();}
 static RawFaceCarrierPlan.Eye eye(double x,double y,double z){return new RawFaceCarrierPlan.Eye(x,y,z,5,true);}
 static RawFaceCarrierPlan.Plan plan(byte[] b,RawFaceCarrierPlan.Eye e,boolean was){return RawFaceCarrierPlan.choose(b,e,was);}
 public static void main(String[] args)throws Exception{
  ck(args.length==7,"four actual action pages plus stage/baseline/edit");byte[][] pages=new byte[args.length][];String[] digests=new String[args.length];for(int i=0;i<args.length;i++){pages[i]=Files.readAllBytes(Path.of(args[i]));digests[i]=hash(pages[i]);}
  var e=eye(19.5,100.5,.5);var p=new ArrayList<RawFaceCarrierPlan.Plan>();
  int[] count={6,18,18,6};for(int i=0;i<4;i++){var a=plan(pages[i],e,i>0);p.add(a);ck(a.direct()&&a.faces().size()==count[i],"action plan "+i+" "+a);ck(new HashSet<>(a.faces()).size()==a.faces().size(),"duplicate carrier");ck(plan(pages[i],eye(3.5,100.5,.5),true).mode()==RawFaceCarrierPlan.Mode.RAW,"hand interaction kept raw");ck(plan(pages[i],eye(40.,100.5,.5),true).mode()==RawFaceCarrierPlan.Mode.RAW,"far fallback");ck(plan(pages[i],new RawFaceCarrierPlan.Eye(19.5,100.5,.5,20,true),true).mode()==RawFaceCarrierPlan.Mode.RAW,"long reach fallback");ck(plan(pages[i],new RawFaceCarrierPlan.Eye(19.5,100.5,.5,5,false),true).mode()==RawFaceCarrierPlan.Mode.RAW,"detached fallback");}
  var put=RawFaceCarrierPlan.delta(p.get(0),p.get(1));ck(!put.replaceMode()&&put.remove().isEmpty()&&put.add().size()==12&&put.addPieces().equals(List.of(1)),"placement carrier delta");
  var fill=RawFaceCarrierPlan.delta(p.get(1),p.get(2));ck(!fill.replaceMode()&&fill.remove().isEmpty()&&fill.add().isEmpty()&&fill.addPieces().isEmpty()&&fill.retirePieces().isEmpty(),"material update packet-only");
  var mine=RawFaceCarrierPlan.delta(p.get(2),p.get(3));ck(!mine.replaceMode()&&mine.remove().size()==12&&mine.add().isEmpty()&&mine.retirePieces().equals(List.of(1)),"mine carrier delta");
  ck(plan(pages[0],eye(16.5,100.5,.5),false).mode()==RawFaceCarrierPlan.Mode.RAW&&plan(pages[0],eye(16.5,100.5,.5),true).direct(),"enter/retain hysteresis");
  var e2=eye(20.5,101,-11.5);var s=plan(pages[4],e2,false);var a=plan(pages[5],e2,true);var u=plan(pages[6],e2,true);
  ck(s.direct()&&!s.visible()&&s.faces().size()==48&&s.pieces().equals(List.of(0,1,2,3)),"staged while invisible");ck(a.visible()&&a.faces().equals(s.faces()),"activation no carrier churn");ck(u.faces().equals(a.faces()),"material edit no carrier churn");
  // Reindex original source dictionary without changing any source cell tuple.
  byte[] re=pages[2].clone();int used=RawFaceCarrierPlan.r(re,134,2),one=used-1,two=used-2;ck(two>0,"reindex fixture");
  byte[] keep=Arrays.copyOfRange(re,3600+10*one,3610+10*one);System.arraycopy(re,3600+10*two,re,3600+10*one,10);System.arraycopy(keep,0,re,3600+10*two,10);
  for(int j=144;j<3600;j+=2){int id=RawFaceCarrierPlan.r(re,j,2);if(id==one)w(re,j,2,two);else if(id==two)w(re,j,2,one);}
  ck(plan(re,e,true).faces().equals(p.get(2).faces()),"dictionary reindex exact stable carriers");
  // Dense valid raw owner-state arrangement; route whole tile raw, no mixed owner cell paths.
  byte[] dense=pages[0].clone();int casing=-1;for(int i=1;i<RawFaceCarrierPlan.r(dense,134,2);i++)if(RawFaceCarrierPlan.r(dense,3600+10*i,3)==45903)casing=i;ck(casing>0,"casing dictionary");
  for(int y=4;y<8;y++)for(int z=4;z<8;z++)for(int x=4;x<8;x++)w(dense,144+2*((y*12+z)*12+x),2,casing);
  ck(plan(dense,eye(22.,99.5,3.5),false).mode()==RawFaceCarrierPlan.Mode.RAW,"dense fallback");
  var swap=RawFaceCarrierPlan.delta(p.get(2),plan(dense,eye(22.,99.5,3.5),false));ck(swap.replaceMode()&&swap.remove().size()==18&&swap.add().isEmpty(),"whole tile mode switch");
  byte[] adjacent=pages[0].clone();w(adjacent,12,4,64000008);var left=plan(pages[0],eye(5.5,100.5,19.5),false);var right=plan(adjacent,eye(5.5,100.5,19.5),false);ck(left.direct()&&right.direct(),"distinct nearby sparse tiles");var unique=new HashSet<>(left.faces());unique.addAll(right.faces());ck(unique.size()==left.faces().size()+right.faces().size(),"no cross-tile duplicate owners");
  // Every overlay is independent, strict, and round-trips the six reserved symbols.
  for(byte[] b:pages)for(int piece=0;piece<4;piece++){
   byte[] footer=RawFacePieceFooter.encode(b,piece).orElseThrow(),copy=b.clone();System.arraycopy(footer,0,copy,RawFacePieceFooter.OFFSET,6);ck(RawFacePieceFooter.decode(copy).orElseThrow()==piece,"piece roundtrip");ck(RawFacePieceFooter.encode(copy,piece).isEmpty(),"noncanonical refuse");
   copy[RawFacePieceFooter.OFFSET+2]^=1;ck(RawFacePieceFooter.decode(copy).isEmpty(),"bad magic refuse");
   byte[] nativeFooter=RawFacePieceFooter.toNativeMapPatch(footer,j->(j+17)%256);byte[] rect=new byte[16];var out=RawFacePieceFooter.overlayExistingPatch(120,124,8,2,rect,nativeFooter).orElseThrow();for(int i=0;i<6;i++)ck(out[10+i]==nativeFooter[i],"rect overlay");ck(Arrays.equals(rect,new byte[16]),"patch immutable");
   ck(RawFacePieceFooter.overlayExistingPatch(0,0,8,8,new byte[64],nativeFooter).isEmpty(),"nonoverlap");
  }
  byte[] occupied=pages[0].clone();occupied[16104]=1;ck(RawFacePieceFooter.encode(occupied,0).isEmpty(),"reserved byte collision");byte[] bad=pages[0].clone();w(bad,138,2,16128-RawFaceCarrierPlan.r(bad,124,2));ck(RawFacePieceFooter.encode(bad,0).isEmpty(),"texture bank overlap");
  for(int i=0;i<pages.length;i++)ck(hash(pages[i]).equals(digests[i]),"canonical SHA unchanged");
  System.out.println("PASS "+checks+" plan/overlay checks; actual source placement 6→18, fill18→18, mine18→6; 48 staged/active/edit; disjoint tiles; reach/hysteresis/dense/reindex/overlap refusal");
 }
}
