package dev.cim.f2v;
import org.bukkit.util.BoundingBox;
import java.util.*;
public final class InteractionColumnProof {
 public static void main(String[] args){
  Random r=new Random(64123);int checked=0,reduced=0,total0=0,total1=0;
  for(int i=0;i<10000;i++){double x=r.nextInt(16)/16.,y=r.nextInt(16)/16.,z=r.nextInt(16)/16.;double dx=r.nextInt(1,17)/16.,dy=r.nextInt(1,17)/16.,dz=r.nextInt(1,17)/16.;if(Math.abs(dx-dz)<1e-6)continue;
   List<BoundingBox> before;try{before=DoorCollision.cubes(new BoundingBox(x,y,z,x+dx,y+dy,z+dz));}catch(IllegalArgumentException ex){continue;}
   // Actual EntityDimensions fixed() path, including far world positions and non-dyadic perturbation.
   double ox=r.nextInt(-29000000,29000000),oy=r.nextInt(-64,320),oz=r.nextInt(-29000000,29000000);
   var after=InteractionColumnTrial.merge(before,ox,oy,oz);
   if(!InteractionColumnTrial.union(before,ox,oy,oz).equals(InteractionColumnTrial.union(after,ox,oy,oz)))throw new AssertionError(i);
   checked++;if(after.size()<before.size())reduced++;total0+=before.size();total1+=after.size();
  }
  var panel=DoorCollision.cubes(new BoundingBox(0,0,0,3./16,1,1));var m=InteractionColumnTrial.merge(panel,2,100,0);
  if(panel.size()!=36||m.size()!=6||!InteractionColumnTrial.union(panel,2,100,0).equals(InteractionColumnTrial.union(m,2,100,0)))throw new AssertionError("panel");
  System.out.println("exact union "+checked+" random valid shapes, reduced "+reduced+", targets "+total0+"→"+total1+", panel "+panel.size()+"→"+m.size());
 }
}
