package dev.cim.f2v;
import java.util.*;
/** Generated only from exact original 1.21.1 shape census raw Double bits.
 * This certifies the existing CarrierCollision serialized marker, NOT a new
 * physical shape or change to Shulker collision. No ideal dimensions used.
 * Original dictionary SHA: 025508d24233a335d4fc04f53c6194c7e2c02953e410eabab5136d44dfdea65e
 * Original state census SHA: f1962f6eea054330e9d6a4e970b63d53c418ced0a76d6736b427b054ac57bb6c
 * Registry SHA: a1b1eddc6f9a308cd1581daec40f0d7a2b654c352a90c910b609767cd96131f5.
 */
final class RawCopycatCollisionCensus {
 private record Shape(String canonical,String sha,long[] bits){}
 private static final Map<Integer,Shape> SHAPES=Map.ofEntries(
  Map.entry(48307,new Shape("create:copycat_step[facing=north,half=top,waterlogged=false]","3ad3d4a787435d502f19e98ecab209b76e88750355444ee64ca2655831effbe6",new long[]{0L,4602678819172646912L,0L,4607182418800017408L,4607182418800017408L,4602678819172646912L})),
  Map.entry(48309,new Shape("create:copycat_step[facing=north,half=bottom,waterlogged=false]","61ee290486f7522b822a317ddb173a148f9280c887615257d1d2f79ee4030f18",new long[]{0L,0L,0L,4607182418800017408L,4602678819172646912L,4602678819172646912L})),
  Map.entry(48311,new Shape("create:copycat_step[facing=south,half=top,waterlogged=false]","c91deedc9d2f5b6d9f156d26a57108e92c1e22715f4e753b8ba9d5838efc0cda",new long[]{0L,4602678819172646912L,4602678819172646912L,4607182418800017408L,4607182418800017408L,4607182418800017408L})),
  Map.entry(48313,new Shape("create:copycat_step[facing=south,half=bottom,waterlogged=false]","f218aa88deef7beb0a534a6935f7f04a127884e23d33921001f8115c86834506",new long[]{0L,0L,4602678819172646912L,4607182418800017408L,4602678819172646912L,4607182418800017408L})),
  Map.entry(48315,new Shape("create:copycat_step[facing=west,half=top,waterlogged=false]","2c11fbecb00ab7679ec2c73e5d3cf7133db6426d661ab0fcd6b9dbeae91a1337",new long[]{0L,4602678819172646912L,0L,4602678819172646912L,4607182418800017408L,4607182418800017408L})),
  Map.entry(48317,new Shape("create:copycat_step[facing=west,half=bottom,waterlogged=false]","89d990ea14d1306e368b2f60838e1978ea428d8cb0ddb92e54eae11f2a3cb00c",new long[]{0L,0L,0L,4602678819172646912L,4602678819172646912L,4607182418800017408L})),
  Map.entry(48319,new Shape("create:copycat_step[facing=east,half=top,waterlogged=false]","e137093bfea4ed44c8ca334a2602b568dfc4717dfdcf358d04ebb663df830e4b",new long[]{4602678819172646912L,4602678819172646912L,0L,4607182418800017408L,4607182418800017408L,4607182418800017408L})),
  Map.entry(48321,new Shape("create:copycat_step[facing=east,half=bottom,waterlogged=false]","038127d9395f1d2dca65bee49c40fc7ac4e05485d81c4e27d06a842d7b66d7d1",new long[]{4602678819172646912L,0L,0L,4607182418800017408L,4602678819172646912L,4607182418800017408L})),
  Map.entry(48323,new Shape("create:copycat_panel[facing=north,waterlogged=false]","1beeac875b007972ca5a7a6035cd0ed7f710ef2541a94fc8f594907f2763692b",new long[]{0L,0L,4605493568939753471L,4607182418800017408L,4607182418800017408L,4607182418800017409L})),
  Map.entry(48325,new Shape("create:copycat_panel[facing=east,waterlogged=false]","6a71c6ff84b46dc83bf4f0f3e2f878135094425e271541124a762d2557ed3ada",new long[]{-4850376798678024192L,0L,0L,4595923419731591172L,4607182418800017408L,4607182418800017408L})),
  Map.entry(48327,new Shape("create:copycat_panel[facing=south,waterlogged=false]","5dfdebef0409835ef3172151a7709c2981c0bbf2b82114a8c3ebaff6d2dc767d",new long[]{0L,0L,-4854880398305394688L,4607182418800017408L,4607182418800017408L,4595923419731591170L})),
  Map.entry(48329,new Shape("create:copycat_panel[facing=west,waterlogged=false]","9b3c8b2d9eb0ede906ca2be184aa69b0387cdfb3606834d36854cb53896ec164",new long[]{4605493568939753472L,0L,0L,4607182418800017408L,4607182418800017408L,4607182418800017408L})),
  Map.entry(48331,new Shape("create:copycat_panel[facing=up,waterlogged=false]","d980964e76e21a8305015858a093a66719f89e9725a4f3242428cefce428499a",new long[]{0L,0L,0L,4607182418800017408L,4595923419731591168L,4607182418800017408L})),
  Map.entry(48333,new Shape("create:copycat_panel[facing=down,waterlogged=false]","4f34d8f94645a45a52303945b33ac0aa2d88a89bbf1ce7fee37fd9bf3a7d0444",new long[]{0L,4605493568939753472L,0L,4607182418800017408L,4607182418800017408L,4607182418800017408L})));
 static boolean matches(int wire,String canonical,String sha){Shape s=SHAPES.get(wire);return s!=null&&s.canonical.equals(canonical)&&s.sha.equals(sha);}
 static String marker(int wire){Shape s=SHAPES.get(wire);if(s==null)return null;var out=new StringJoiner(",");for(long bit:s.bits){double v=Double.longBitsToDouble(bit);String t=String.format(Locale.ROOT,"%.3f",v);if(t.indexOf('.')>=0){t=t.replaceAll("0+$","");if(t.endsWith("."))t=t.substring(0,t.length()-1);}if(t.equals("-0"))t="0";out.add(t);}return out.toString();}
}
