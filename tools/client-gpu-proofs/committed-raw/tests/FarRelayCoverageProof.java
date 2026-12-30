import java.nio.file.*;import java.util.*;
import org.joml.Matrix4f;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
/** Actual vanilla 26.3 CPU frustum geometry, not an actual entity/client
 * packet test. Quantized SOUTH map-frame AABBs and far ray exclusion. */
class FarRelayCoverageProof{
 record Anchor(AABB pick,AABB cull){}
 static List<Anchor> anchors(int count,double radius){
  List<Vec3> dirs=new ArrayList<>();
  if(count==26){for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++)for(int z=-1;z<=1;z++)if(x!=0||y!=0||z!=0)dirs.add(new Vec3(x,y,z).normalize());}
  else{double g=Math.PI*(3-Math.sqrt(5));for(int i=0;i<count;i++){double y=1-2*(i+.5)/count,r=Math.sqrt(1-y*y),a=i*g;dirs.add(new Vec3(Math.cos(a)*r,y,Math.sin(a)*r));}}
  var a=new ArrayList<Anchor>();for(var v:dirs){int x=(int)Math.floor(v.x*radius),y=(int)Math.floor(v.y*radius),z=(int)Math.floor(v.z*radius);var box=new AABB(x,y,z,x+1,y+1,z+.0625);a.add(new Anchor(box,box.inflate(.5)));}return a;
 }
 static double distance(AABB a,Vec3 p){double x=Math.max(0,Math.max(a.minX-p.x,p.x-a.maxX)),y=Math.max(0,Math.max(a.minY-p.y,p.y-a.maxY)),z=Math.max(0,Math.max(a.minZ-p.z,p.z-a.maxZ));return Math.sqrt(x*x+y*y+z*z);}
 static boolean visible(Vec3 camera,float yaw,float pitch,float fov,float aspect,List<Anchor> anchors){
  var view=new Matrix4f().rotationX((float)Math.toRadians(pitch)).rotateY((float)Math.toRadians(yaw));
  var proj=new Matrix4f().setPerspective((float)Math.toRadians(fov),aspect,256f,.05f,true);
  var frustum=new Frustum(view,proj);frustum.prepare(camera.x,camera.y,camera.z);for(var a:anchors)if(frustum.isVisible(a.cull))return true;return false;
 }
 static String run(int count,float minimumFov,int views,double radius){
  var anchors=anchors(count,radius);var rand=new Random(4231);int misses=0,pickReach=0;double min=1e9;
  for(int k=0;k<views;k++){
   Vec3 p;do{p=new Vec3(rand.nextDouble()*4-2,rand.nextDouble()*4-2,rand.nextDouble()*4-2);}while(p.lengthSqr()>4);
   float yaw=rand.nextFloat()*360,pitch=rand.nextFloat()*178-89,fov=minimumFov+rand.nextFloat()*(110-minimumFov),aspect=1+rand.nextFloat()*1.4f;
   if(!visible(p,yaw,pitch,fov,aspect,anchors))misses++;
   for(var a:anchors){double d=distance(a.pick,p);min=Math.min(min,d);if(d<=6)pickReach++;}
  }
  return "{\"anchors\":"+count+",\"minVerticalFov\":"+minimumFov+",\"views\":"+views+",\"actualNativeFrustumMisses\":"+misses+",\"pickWithinSixBlocks\":"+pickReach+",\"minimumObservedPickDistance\":"+min+"}";
 }
 public static void main(String[] args)throws Exception{
  var rows=new ArrayList<String>();rows.add(run(26,70,100000,18));rows.add(run(26,30,100000,18));rows.add(run(80,30,100000,18));rows.add(run(128,30,100000,18));
  String out="{\"actualVanillaFrustumClass\":true,\"cameraDisplacementRadius\":2,\"anchorRadius\":18,\"actualGameEntityTest\":false,\"rows\":["+String.join(",",rows)+"]}\n";
  Files.writeString(Path.of(args[0]),out);System.out.println(out);
 }
}
