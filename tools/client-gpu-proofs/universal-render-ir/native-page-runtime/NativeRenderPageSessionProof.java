package dev.cim.f2v;
import java.util.*;
public final class NativeRenderPageSessionProof {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static byte[] apply(byte[] start,List<NativeRenderPageSession.Patch> patches){
  byte[] out=start.clone();
  for(var p:patches){
   byte[] colors=p.colors();
   for(int y=0;y<p.height();y++)System.arraycopy(colors,y*p.width(),out,(p.y()+y)*128+p.x(),p.width());
  }
  return out;
 }
 public static void main(String[] args)throws Exception {
  String sha="01".repeat(20); var r=new Random(84127); int cases=0;
  for(int n=0;n<500;n++){
   byte[] a=new byte[16384],b;r.nextBytes(a);b=a.clone();int count=r.nextInt(257);
   for(int i=0;i<count;i++){int j=r.nextInt(16384);b[j]=(byte)r.nextInt(256);}
   var patches=NativeRenderPageSession.patches(a,b);check(Arrays.equals(apply(a,patches),b),"patch exact "+n);
   check(patches.isEmpty()==Arrays.equals(a,b),"no-op exact");cases++;
  }
  var s=new NativeRenderPageSession(sha);byte[] a=new byte[16384],c=a.clone(),d=a.clone();c[2174]=5;c[2175]=7;d[22]=4;
  s.register("world/tile-0",37,a,new int[]{2000,3000});s.register("gui/player-1",38,a,new int[]{0,128});
  var u=List.of(new NativeRenderPageSession.Update("world/tile-0",0,c),new NativeRenderPageSession.Update("gui/player-1",0,d));
  try{s.publish(sha,u,delta->{throw new java.io.IOException("native sink fail");});throw new AssertionError();}catch(java.io.IOException ok){}
  check(s.revision("world/tile-0")==0&&Arrays.equals(s.snapshot("world/tile-0").colors(),a),"sink failure atomic shadow");
  var actual=s.publish(sha,u,delta->{check(delta.size()==2,"one shared cohort");check(delta.get(0).mapId()==37&&delta.get(1).mapId()==38,"stable map ids");});
  check(actual.get(0).patches().size()==1&&actual.get(0).patches().getFirst().colors().length==2,"two raw bytes only");
  check(s.revision("world/tile-0")==1&&Arrays.equals(s.snapshot("world/tile-0").colors(),c),"shadow commit exact");
  byte[] bad=c.clone();bad[0]=4;
  try{s.publish(sha,List.of(new NativeRenderPageSession.Update("world/tile-0",1,bad)),ignored->{throw new AssertionError("must not send");});throw new AssertionError();}catch(IllegalArgumentException ok){}
  try{s.publish("ab".repeat(20),List.of(),ignored->{});throw new AssertionError();}catch(IllegalArgumentException ok){}
  check(s.publish(sha,List.of(new NativeRenderPageSession.Update("world/tile-0",1,c)),ignored->{throw new AssertionError("no-op must not send");}).isEmpty(),"no-op");
  var sparse=List.of(new NativeRenderPageSession.SparseUpdate("world/tile-0",1,List.of(new NativeRenderPageSession.Patch(2174%128,2174/128,2,1,new byte[]{8,9}))));
  var sd=s.publishSparse(sha,sparse,delta->check(delta.size()==1&&delta.getFirst().patches().getFirst().colors().length==2,"fast two raw bytes only"));
  check(sd.getFirst().mapId()==37&&s.revision("world/tile-0")==2,"sparse stable map/revision");
  var snap=s.snapshot("world/tile-0").colors();check(snap[2174]==8&&snap[2175]==9,"sparse exact shadow");
  try{s.publishSparse(sha,List.of(new NativeRenderPageSession.SparseUpdate("world/tile-0",2,List.of(new NativeRenderPageSession.Patch(0,0,1,1,new byte[]{1})))),ignored->{throw new AssertionError("immutable must not send");});throw new AssertionError();}catch(IllegalArgumentException ok){}
  try{s.publishSparse(sha,List.of(new NativeRenderPageSession.SparseUpdate("world/tile-0",2,List.of(new NativeRenderPageSession.Patch(2174%128,2174/128,2,1,new byte[]{1,2}),new NativeRenderPageSession.Patch(2174%128,2174/128,1,1,new byte[]{3})))),ignored->{throw new AssertionError("overlap must not send");});throw new AssertionError();}catch(IllegalArgumentException ok){}
  byte[] replacement=s.snapshot("world/tile-0").colors();replacement[0]=42;
  try{s.replaceVerifiedProgram(sha,"world/tile-0",2,replacement,new int[]{2000,3100},ignored->{throw new java.io.IOException("failed full map");});throw new AssertionError();}catch(java.io.IOException ok){}
  check(s.revision("world/tile-0")==2&&s.snapshot("world/tile-0").colors()[0]==0,"program rebind failed sink atomic");
  long rebound=s.replaceVerifiedProgram(sha,"world/tile-0",2,replacement,new int[]{2000,3100},ds->{check(ds.size()==1&&ds.getFirst().mapId()==37&&ds.getFirst().patches().size()==1&&ds.getFirst().patches().getFirst().colors().length==16384,"atomic full native map same ID");});
  check(rebound==3&&s.snapshot("world/tile-0").colors()[0]==42&&s.mapId("world/tile-0")==37,"explicit program bank rebind exact");
  System.out.println("PASS "+cases+" randomized exact patch plans; native IDs stable, shared cohort, immutable guard, failed sink, pack identity and no-op exact");
 }
}
