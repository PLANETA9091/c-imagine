package dev.cim.f2v;
import java.util.*;
public final class RawCopycatCollisionCensusTest {
 record R(int wire,String state,String sha,long[] bits){}
 static final R[] ROWS={
  new R(48307,"create:copycat_step[facing=north,half=top,waterlogged=false]","3ad3d4a787435d502f19e98ecab209b76e88750355444ee64ca2655831effbe6",new long[]{0L,4602678819172646912L,0L,4607182418800017408L,4607182418800017408L,4602678819172646912L}),
  new R(48309,"create:copycat_step[facing=north,half=bottom,waterlogged=false]","61ee290486f7522b822a317ddb173a148f9280c887615257d1d2f79ee4030f18",new long[]{0L,0L,0L,4607182418800017408L,4602678819172646912L,4602678819172646912L}),
  new R(48311,"create:copycat_step[facing=south,half=top,waterlogged=false]","c91deedc9d2f5b6d9f156d26a57108e92c1e22715f4e753b8ba9d5838efc0cda",new long[]{0L,4602678819172646912L,4602678819172646912L,4607182418800017408L,4607182418800017408L,4607182418800017408L}),
  new R(48313,"create:copycat_step[facing=south,half=bottom,waterlogged=false]","f218aa88deef7beb0a534a6935f7f04a127884e23d33921001f8115c86834506",new long[]{0L,0L,4602678819172646912L,4607182418800017408L,4602678819172646912L,4607182418800017408L}),
  new R(48315,"create:copycat_step[facing=west,half=top,waterlogged=false]","2c11fbecb00ab7679ec2c73e5d3cf7133db6426d661ab0fcd6b9dbeae91a1337",new long[]{0L,4602678819172646912L,0L,4602678819172646912L,4607182418800017408L,4607182418800017408L}),
  new R(48317,"create:copycat_step[facing=west,half=bottom,waterlogged=false]","89d990ea14d1306e368b2f60838e1978ea428d8cb0ddb92e54eae11f2a3cb00c",new long[]{0L,0L,0L,4602678819172646912L,4602678819172646912L,4607182418800017408L}),
  new R(48319,"create:copycat_step[facing=east,half=top,waterlogged=false]","e137093bfea4ed44c8ca334a2602b568dfc4717dfdcf358d04ebb663df830e4b",new long[]{4602678819172646912L,4602678819172646912L,0L,4607182418800017408L,4607182418800017408L,4607182418800017408L}),
  new R(48321,"create:copycat_step[facing=east,half=bottom,waterlogged=false]","038127d9395f1d2dca65bee49c40fc7ac4e05485d81c4e27d06a842d7b66d7d1",new long[]{4602678819172646912L,0L,0L,4607182418800017408L,4602678819172646912L,4607182418800017408L}),
  new R(48323,"create:copycat_panel[facing=north,waterlogged=false]","1beeac875b007972ca5a7a6035cd0ed7f710ef2541a94fc8f594907f2763692b",new long[]{0L,0L,4605493568939753471L,4607182418800017408L,4607182418800017408L,4607182418800017409L}),
  new R(48325,"create:copycat_panel[facing=east,waterlogged=false]","6a71c6ff84b46dc83bf4f0f3e2f878135094425e271541124a762d2557ed3ada",new long[]{-4850376798678024192L,0L,0L,4595923419731591172L,4607182418800017408L,4607182418800017408L}),
  new R(48327,"create:copycat_panel[facing=south,waterlogged=false]","5dfdebef0409835ef3172151a7709c2981c0bbf2b82114a8c3ebaff6d2dc767d",new long[]{0L,0L,-4854880398305394688L,4607182418800017408L,4607182418800017408L,4595923419731591170L}),
  new R(48329,"create:copycat_panel[facing=west,waterlogged=false]","9b3c8b2d9eb0ede906ca2be184aa69b0387cdfb3606834d36854cb53896ec164",new long[]{4605493568939753472L,0L,0L,4607182418800017408L,4607182418800017408L,4607182418800017408L}),
  new R(48331,"create:copycat_panel[facing=up,waterlogged=false]","d980964e76e21a8305015858a093a66719f89e9725a4f3242428cefce428499a",new long[]{0L,0L,0L,4607182418800017408L,4595923419731591168L,4607182418800017408L}),
  new R(48333,"create:copycat_panel[facing=down,waterlogged=false]","4f34d8f94645a45a52303945b33ac0aa2d88a89bbf1ce7fee37fd9bf3a7d0444",new long[]{0L,4605493568939753472L,0L,4607182418800017408L,4607182418800017408L,4607182418800017408L})};
 static String actualCarrierFormat(long[] bits){StringJoiner out=new StringJoiner(",");for(long bit:bits){String v=String.format(Locale.ROOT,"%.3f",Double.longBitsToDouble(bit));if(v.indexOf('.')>=0){v=v.replaceAll("0+$","");if(v.endsWith("."))v=v.substring(0,v.length()-1);}out.add(v);}return out.toString();}
 public static void main(String[] args){int assertions=0;Set<String> unique=new HashSet<>();
 for(R r:ROWS){String raw=actualCarrierFormat(r.bits);String canonical=OwnerRawContextGate.canonicalCollisionMarker(raw),candidate=OwnerRawContextGate.expectedCollisionMarker(r.wire);if(!Objects.equals(canonical,candidate)||!unique.add(candidate)||!RawCopycatCollisionCensus.matches(r.wire,r.state,r.sha))throw new AssertionError(r.state);assertions+=3;
  if(RawCopycatCollisionCensus.matches(r.wire,r.state,r.sha.substring(0,63)+(r.sha.endsWith("0")?"1":"0"))||RawCopycatCollisionCensus.matches(r.wire,r.state.replace("false","true"),r.sha)||RawCopycatCollisionCensus.matches(r.wire+1,r.state,r.sha)||OwnerRawContextGate.expectedCollisionMarker(r.wire+1)!=null)throw new AssertionError("wrong identity admitted "+r.state);assertions+=4;
  if(Objects.equals(candidate,null)||Objects.equals(candidate,"0,0,0,1,1,1")||Objects.equals(candidate,""))throw new AssertionError("invalid marker admitted");assertions+=3;
  // Every mismatched orientation/shape is rejected by exact marker equality.
  for(R q:ROWS)if(q.wire!=r.wire){if(Objects.equals(candidate,OwnerRawContextGate.expectedCollisionMarker(q.wire))||RawCopycatCollisionCensus.matches(r.wire,q.state,q.sha)||RawCopycatCollisionCensus.matches(r.wire,r.state,q.sha))throw new AssertionError("wrong orientation admitted");assertions+=3;}
  System.out.println(r.wire+" "+r.state+" raw="+raw+" certified="+candidate+" shape="+r.sha);
 }
 if(!"0,0,0.812,1,1,1".equals(OwnerRawContextGate.expectedCollisionMarker(48323))||Objects.equals("0,0,0.813,1,1,1",OwnerRawContextGate.expectedCollisionMarker(48323)))throw new AssertionError("north actual raw rounding regression");assertions+=2;
 if(OwnerRawContextGate.expectedCollisionMarker(48305)!=null||OwnerRawContextGate.expectedCollisionMarker(48335)!=null)throw new AssertionError("unapproved state");assertions+=2;
 System.out.println("PASS "+assertions+" exact source/negative identity checks; all 14 dry orientations");}
}
