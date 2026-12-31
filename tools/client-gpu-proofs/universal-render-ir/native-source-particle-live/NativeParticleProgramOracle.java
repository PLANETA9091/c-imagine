import java.nio.file.*;import java.util.*;import java.lang.reflect.*;
import net.minecraft.client.particle.*;import net.minecraft.client.Camera;import net.minecraft.world.phys.AABB;import com.mojang.blaze3d.vertex.VertexConsumer;import org.joml.*;
/** Independent direct invocation of installed native Particle and SingleQuadParticle methods.
 * Isolated null-world no-collision state, not actual in-game spawn/lighting. */
public class NativeParticleProgramOracle {
 static final class NativeProbe extends SingleQuadParticle {
  float u0,u1,v0,v1;int light;
  NativeProbe(){super(null,0,0,0);}
  public ParticleRenderType getRenderType(){return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;}
  protected float getU0(){return u0;}protected float getU1(){return u1;}protected float getV0(){return v0;}protected float getV1(){return v1;}
  protected int getLightColor(float t){return light;}
  void assign(State s){hasPhysics=false;setSize(s.width,s.height);setPos(s.x,s.y,s.z);xo=s.xo;yo=s.yo;zo=s.zo;xd=s.dx;yd=s.dy;zd=s.dz;age=s.age;lifetime=s.life;gravity=s.gravity;friction=s.friction;speedUpWhenYMotionIsBlocked=s.speedWhenBlocked;onGround=s.ground;removed=s.removed;}
  State state(){return new State(x,y,z,xo,yo,zo,xd,yd,zd,bbWidth,bbHeight,age,lifetime,gravity,friction,speedUpWhenYMotionIsBlocked,onGround,removed);}
  void quad(VertexConsumer sink,Quaternionf rot,float x,float y,float z,float partial,float scale,float[] uv,float[] rgba,int packedLight){quadSize=scale;u0=uv[0];u1=uv[1];v0=uv[2];v1=uv[3];rCol=rgba[0];gCol=rgba[1];bCol=rgba[2];alpha=rgba[3];light=packedLight;renderRotatedQuad(sink,rot,x,y,z,partial);}
 }
 record State(double x,double y,double z,double xo,double yo,double zo,double dx,double dy,double dz,float width,float height,int age,int life,float gravity,float friction,boolean speedWhenBlocked,boolean ground,boolean removed){}
 static final class Box{double a,b,c,d,e,f;Box(State s){float w=s.width/2;this.a=s.x-w;this.b=s.y;this.c=s.z-w;this.d=s.x+w;this.e=s.y+s.height;this.f=s.z+w;}}
 static State tick(State s,Box box){double x=s.x,y=s.y,z=s.z,dx=s.dx,dy=s.dy,dz=s.dz;int age=s.age+1;boolean removed=s.removed,ground=s.ground;if(s.age>=s.life)removed=true;else{dy-=.04*(double)s.gravity;if(dx!=0||dy!=0||dz!=0){box.a+=dx;box.b+=dy;box.c+=dz;box.d+=dx;box.e+=dy;box.f+=dz;x=(box.a+box.d)/2;y=box.b;z=(box.c+box.f)/2;}ground=false;if(s.speedWhenBlocked&&y==s.y){dx*=1.1;dz*=1.1;}dx*=s.friction;dy*=s.friction;dz*=s.friction;}
 return new State(x,y,z,s.x,s.y,s.z,dx,dy,dz,s.width,s.height,age,s.life,s.gravity,s.friction,s.speedWhenBlocked,ground,removed);}
 static void must(boolean c,String message){if(!c)throw new AssertionError(message);}
 static final class Sink implements VertexConsumer {
  final ArrayList<Vertex> vertices=new ArrayList<>();float x,y,z,u,v;int r,g,b,a;public VertexConsumer addVertex(float x,float y,float z){this.x=x;this.y=y;this.z=z;return this;}public VertexConsumer setColor(int r,int g,int b,int a){this.r=r;this.g=g;this.b=b;this.a=a;return this;}public VertexConsumer setUv(float u,float v){this.u=u;this.v=v;return this;}public VertexConsumer setUv1(int u,int v){return this;}public VertexConsumer setUv2(int u,int v){vertices.add(new Vertex(x,y,z,this.u,this.v,r,g,b,a,u,v));return this;}public VertexConsumer setNormal(float x,float y,float z){return this;}
 }
 record Vertex(float x,float y,float z,float u,float v,int r,int g,int b,int a,int lightLow,int lightHigh){}
 public static void main(String[] args)throws Exception{java.util.Random rng=new java.util.Random(20261231L);long ticks=0,baseParticles=0,quadControl=0,vertexControls=0;NativeProbe p=new NativeProbe();for(int i=0;i<8192;i++){
  double x=(rng.nextDouble()-.5)*60000000,y=(rng.nextDouble()-.5)*1000,z=(rng.nextDouble()-.5)*60000000;double dx=rng.nextDouble()-.5,dy=i%13==0?0:rng.nextDouble()-.5,dz=rng.nextDouble()-.5;float gravity=i%13==0?0:rng.nextFloat()*2-1;State s=new State(x,y,z,x-.2,y-.2,z-.2,dx,dy,dz,.01f+rng.nextFloat(),.01f+rng.nextFloat(),i%4,1+rng.nextInt(64),gravity,.6f+rng.nextFloat()*.4f,i%2==0,i%3==0,false);p.assign(s);Box box=new Box(s);for(int j=0;j<20;j++){State predicted=tick(s,box);p.tick();State actual=p.state();must(predicted.equals(actual),"tick mismatch "+i+" "+j+" "+predicted+" vs "+actual);AABB bb=p.getBoundingBox();must(bb.minX==box.a&&bb.minY==box.b&&bb.minZ==box.c&&bb.maxX==box.d&&bb.maxY==box.e&&bb.maxZ==box.f,"bbox mismatch");ticks++;s=predicted;if(s.removed)break;}baseParticles++;
 }
 for(int i=0;i<16384;i++){float x=(rng.nextFloat()-.5f)*64,y=(rng.nextFloat()-.5f)*64,z=(rng.nextFloat()-.5f)*64,partial=rng.nextFloat(),scale=.01f+rng.nextFloat()*2;float[] uv={rng.nextFloat()*.5f,.5f+rng.nextFloat()*.5f,rng.nextFloat()*.5f,.5f+rng.nextFloat()*.5f};float[] rgba={rng.nextFloat(),rng.nextFloat(),rng.nextFloat(),rng.nextFloat()};int light=(rng.nextInt(16)*16)<<16|rng.nextInt(16)*16;Quaternionf rot=new Quaternionf().rotateXYZ(rng.nextFloat()*6,rng.nextFloat()*6,rng.nextFloat()*6);Sink sink=new Sink();p.quad(sink,rot,x,y,z,partial,scale,uv,rgba,light);must(sink.vertices.size()==4,"source quad count");float[] xs={1,1,-1,-1},ys={-1,1,1,-1};float[] us={uv[1],uv[1],uv[0],uv[0]},vs={uv[3],uv[2],uv[2],uv[3]};for(int c=0;c<4;c++){Vector3f v=new Vector3f(xs[c],ys[c],0);rot.transform(v);v.mul(scale);v.add(x,y,z);Vertex expect=new Vertex(v.x,v.y,v.z,us[c],vs[c],(int)(rgba[0]*255),(int)(rgba[1]*255),(int)(rgba[2]*255),(int)(rgba[3]*255),light&65535,light>>>16);must(expect.equals(sink.vertices.get(c)),"native quad mismatch "+expect+" vs "+sink.vertices.get(c));vertexControls++;}quadControl++;
 }
 System.out.printf("PASS direct original source Particle.tick noPhysics %d particles %d exact tick+bb controls; SingleQuadParticle native quad %d controls %d exact vertices full pos/UV/RGBA/light using original JOML primitive%n",baseParticles,ticks,quadControl,vertexControls); }
}
