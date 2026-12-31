package dev.cim.f2v;
import com.google.gson.*;
import java.util.*;
public final class NativeBehaviorIntegrationProof {
 static String hash="a".repeat(64), resource="b".repeat(64);
 static UUID world=UUID.randomUUID();
 static int checks;
 static void ok(boolean b){if(!b)throw new AssertionError();checks++;}
 static void refused(Runnable r){try{r.run();throw new AssertionError();}catch(IllegalArgumentException|IllegalStateException expected){checks++;}}
 static JsonObject row(long seq,String event){JsonObject x=new JsonObject();x.addProperty("worldUUID",world.toString());x.addProperty("sourceLifetime","source");x.addProperty("registrySHA256",hash);x.addProperty("resourceGenerationSHA256",resource);x.addProperty("sequence",seq);x.addProperty("sourceTick",10);x.addProperty("sourceServerTick",10);x.addProperty("event",event);x.addProperty("dimension","minecraft:overworld");x.addProperty("sceneUUID","aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");x.addProperty("kind","sable");x.addProperty("cohortComplete",event.equals("tick-commit"));return x;}
 static String batch(long after,JsonObject... rows){JsonObject x=new JsonObject();x.addProperty("schema","cim.native-behavior-delta.v1");x.addProperty("status","ok");x.addProperty("after",after);x.addProperty("highWater",10);JsonArray a=new JsonArray();for(var r:rows)a.add(r);x.add("events",a);return x.toString();}
 public static void main(String[] args){
  var src=new NativeBehaviorIngress(new NativeBehaviorIngress.Scope(world,"source",hash,resource),0);
  ok(src.admit(batch(0,row(1,"scene-add")))==null);ok(src.cursor()==1);refused(()->src.applied(1));
  String committed=src.admit(batch(1,row(2,"cell-write"),row(3,"tick-commit"),row(4,"scene-remove")));
  ok(JsonParser.parseString(committed).getAsJsonObject().getAsJsonArray("events").size()==2);ok(src.cursor()==3);ok(src.applied()==0);
  ok(src.admit(batch(3,row(4,"scene-remove"))).equals(committed));src.applied(3);ok(src.applied()==3);
  ok(src.admit(batch(3,row(4,"scene-remove")))==null);
  var foreign=row(5,"tick-commit");foreign.addProperty("sourceLifetime","wrong");refused(()->src.admit(batch(4,foreign)));ok(src.requiresSnapshot());
  var j=new NativeRenderDirtyJournal();j.mark(world,1,1,1,"original:a");j.mark(world,2,1,1,"original:b");j.mark(world,1,1,1,"original:c");
  var first=j.drain(world,1);ok(first.highWatermark()==2);ok(j.drain(world,1).equals(first));j.acknowledge(world,2);ok(j.count(world)==1);
  var next=j.drain(world,1);ok(next.changes().getFirst().originalCanonical().equals("original:c"));j.mark(world,1,1,1,"original:d");j.acknowledge(world,3);ok(j.count(world)==1);ok(j.drain(world,1).highWatermark()==4);
  var scenes=new NativeMovingSceneLifecycle();var parent=new NativeMovingSceneLifecycle.Identity(world,"minecraft:overworld","source",hash,resource,"a","");var child=new NativeMovingSceneLifecycle.Identity(world,"minecraft:overworld","source",hash,resource,"b","a");
  scenes.register(parent,List.of("p"),10,1);scenes.register(child,List.of("q"),10,1);refused(()->scenes.release(parent,1));
  refused(()->scenes.reparent(parent,"b",1,2,10));var plan=scenes.prepare(List.of(new NativeMovingSceneLifecycle.Frame(parent,1,2,11,List.of("p")),new NativeMovingSceneLifecycle.Frame(child,1,2,11,List.of("q"))));scenes.abort(plan);
  plan=scenes.prepare(List.of(new NativeMovingSceneLifecycle.Frame(parent,1,2,11,List.of("p")),new NativeMovingSceneLifecycle.Frame(child,1,2,11,List.of("q"))));scenes.commit(plan);refused(()->scenes.release(child,1));ok(scenes.release(child,2).equals(List.of("q")));ok(scenes.release(parent,2).equals(List.of("p")));ok(!scenes.ownsPage("q"));
  System.out.println("PASS "+checks+" scoped behavior/dirty update/moving lifecycle controls");
 }
}
