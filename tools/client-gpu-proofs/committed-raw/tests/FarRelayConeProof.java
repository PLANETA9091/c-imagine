import java.nio.file.*;import java.util.*;
import org.joml.Matrix4f;import org.joml.Vector3f;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;import net.minecraft.world.phys.Vec3;
/** Native frustum and conservative 22-degree view cone for rejecting
 * duplicate far map draws before their DDA fragment traversal. */
class FarRelayConeProof{
 record Anchor(AABB pick,AABB cull){}
 static List<Anchor> anchors(int count){
  List<Vec3> dirs=new ArrayList<>();if(count==26){for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++)for(int z=-1;z<=1;z++)if(x!=0||y!=0||z!=0)dirs.add(new Vec3(x,y,z).normalize());}
  else{double g=Math.PI*(3-Math.sqrt(5));for(int i=0;i<count;i++){double y=1-2*(i+.5)/count,r=Math.sqrt(1-y*y),a=i*g;dirs.add(new Vec3(Math.cos(a)*r,y,Math.sin(a)*r));}}
  var a=new ArrayList<Anchor>();for(var v:dirs){int x=(int)Math.floor(v.x*18),y=(int)Math.floor(v.y*18),z=(int)Math.floor(v.z*18);var box=new AABB(x,y,z,x+1,y+1,z+.0625);a.add(new Anchor(box,box.inflate(.5)));}return a;
 }
 static String run(int count,float minimumFov){
  var anchors=anchors(count);var rand=new Random(4231);int missed=0,allVisible=0,preferred=0,maxPreferred=0,views=100000;
  double threshold=Math.cos(Math.toRadians(22));
  for(int k=0;k<views;k++){
   Vec3 p;do{p=new Vec3(rand.nextDouble()*4-2,rand.nextDouble()*4-2,rand.nextDouble()*4-2);}while(p.lengthSqr()>4);
   float yaw=rand.nextFloat()*360,pitch=rand.nextFloat()*178-89,fov=minimumFov+rand.nextFloat()*(110-minimumFov),aspect=1+rand.nextFloat()*1.4f;
   var view=new Matrix4f().rotationX((float)Math.toRadians(pitch)).rotateY((float)Math.toRadians(yaw));var proj=new Matrix4f().setPerspective((float)Math.toRadians(fov),aspect,256f,.05f,true);
   var frustum=new Frustum(view,proj);frustum.prepare(p.x,p.y,p.z);int pass=0;
   for(var a:anchors){if(!frustum.isVisible(a.cull))continue;allVisible++;
    boolean everyVertex=true;var box=a.pick;
    for(double x:new double[]{box.minX,box.maxX})for(double y:new double[]{box.minY,box.maxY})for(double z:new double[]{box.minZ,box.maxZ}){
     var v=view.transformPosition(new Vector3f((float)(x-p.x),(float)(y-p.y),(float)(z-p.z)));
     if(-v.z/v.length()<threshold)everyVertex=false;
    }
    if(everyVertex)pass++;
   }
   if(pass==0)missed++;preferred+=pass;maxPreferred=Math.max(pass,maxPreferred);
  }
  return "{\"anchors\":"+count+",\"minFov\":"+minimumFov+",\"views\":"+views+",\"noSurvivingAnchor\":"+missed+",\"nativeFrustumVisibleAvg\":"+allVisible/(double)views+",\"entireFrameConeSurvivingAvg\":"+preferred/(double)views+",\"maxSurviving\":"+maxPreferred+"}";
 }
 public static void main(String[] args)throws Exception{String r="{\"coneDegrees\":22,\"nativeFrustumClass\":true,\"actualShaderProofPending\":true,\"rows\":["+run(26,70)+","+run(80,30)+"]}\n";Files.writeString(Path.of(args[0]),r);System.out.println(r);}
}
