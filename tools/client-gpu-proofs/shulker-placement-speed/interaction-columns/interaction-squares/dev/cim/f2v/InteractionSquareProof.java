package dev.cim.f2v;
import org.bukkit.util.BoundingBox;
import java.util.*;
import static dev.cim.f2v.InteractionSquareTrial.*;
public final class InteractionSquareProof {
 static void verify(List<BoundingBox> before,Result result,double x,double y,double z){
  Map<Key,Integer> live=new HashMap<>();
  for(var b:before)live.merge(Key.of(InteractionColumnTrial.actual(b,x,y,z)),1,Integer::sum);
  for(var m:result.merges()){
   var p=m.parent();double mx=(p.x0()+p.x1())*.5,mz=(p.z0()+p.z1())*.5;
   // Independently enumerate four disjoint quadrants from the native parent.
   var expected=Set.of(new Key(p.x0(),p.y0(),p.z0(),mx,p.y1(),mz),
       new Key(mx,p.y0(),p.z0(),p.x1(),p.y1(),mz),
       new Key(p.x0(),p.y0(),mz,mx,p.y1(),p.z1()),
       new Key(mx,p.y0(),mz,p.x1(),p.y1(),p.z1()));
   if(!expected.equals(new HashSet<>(m.children()))||m.children().size()!=4)throw new AssertionError("quadrant union");
   for(var k:m.children()){int count=live.getOrDefault(k,0);if(count<1)throw new AssertionError("missing child");if(count==1)live.remove(k);else live.put(k,count-1);}
   live.merge(p,1,Integer::sum);
  }
  var actual=new HashMap<Key,Integer>();
  for(var b:result.boxes())actual.merge(Key.of(InteractionColumnTrial.actual(b,x,y,z)),1,Integer::sum);
  if(!actual.equals(live)||before.size()-3*result.merges().size()!=result.boxes().size())throw new AssertionError("replay");
 }
 public static void main(String[] args){
  Random r=new Random(64123);int checked=0,reduced=0,total0=0,total1=0,total2=0,merges=0;
  for(int i=0;i<10000;i++){double x=r.nextInt(16)/16.,y=r.nextInt(16)/16.,z=r.nextInt(16)/16.;double dx=r.nextInt(1,17)/16.,dy=r.nextInt(1,17)/16.,dz=r.nextInt(1,17)/16.;
   List<BoundingBox> before;try{before=DoorCollision.cubes(new BoundingBox(x,y,z,x+dx,y+dy,z+dz));}catch(IllegalArgumentException ex){continue;}
   double ox=r.nextInt(-29000000,29000000),oy=r.nextInt(-64,320),oz=r.nextInt(-29000000,29000000);
   var vertical=InteractionColumnTrial.merge(before,ox,oy,oz);var after=InteractionSquareTrial.merge(vertical,ox,oy,oz);verify(vertical,after,ox,oy,oz);
   if(!InteractionColumnTrial.union(before,ox,oy,oz).equals(InteractionColumnTrial.union(vertical,ox,oy,oz)))throw new AssertionError("vertical");
   checked++;if(after.boxes().size()<vertical.size())reduced++;total0+=before.size();total1+=vertical.size();total2+=after.boxes().size();merges+=after.merges().size();
  }
  System.out.println("actual native EntityDimensions "+checked+" random source cube-decomposition shapes, horizontal reduced "+reduced+", interactions "+total0+"→"+total1+"→"+total2+", certified square merges "+merges);
  for(int n:new int[]{2,4,8}){var controls=new ArrayList<BoundingBox>();for(int i=0;i<n;i++)for(int j=0;j<n;j++)controls.add(new BoundingBox(i/16.,0,j/16.,(i+1)/16.,1,(j+1)/16.));Collections.shuffle(controls,r);var res=InteractionSquareTrial.merge(controls,100,100,-100);verify(controls,res,100,100,-100);if(res.boxes().size()!=1)throw new AssertionError(n);System.out.println("exact "+n+"x"+n+" control "+controls.size()+"→1");}
  var panel=DoorCollision.cubes(new BoundingBox(0,0,0,3./16,1,1));var vertical=InteractionColumnTrial.merge(panel,2,100,0);var res=InteractionSquareTrial.merge(vertical,2,100,0);verify(vertical,res,2,100,0);if(res.boxes().size()!=6||panel.size()!=36)throw new AssertionError("panel");System.out.println("thin panel collision shells unchanged36; interactions36→6→6");
 }
}
