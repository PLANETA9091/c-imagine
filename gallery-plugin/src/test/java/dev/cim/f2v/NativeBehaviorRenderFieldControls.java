package dev.cim.f2v;
import com.google.gson.*;
import java.util.*;
import java.nio.file.*;
/** Actual installed source catalog and registry, synthetic protocol controls
 * only. No claim these angles were sampled from the original native BE. */
final class NativeBehaviorRenderFieldControls {
 static void run(NativeBehaviorSourceRegistry registry,NativeBehaviorIngress.Scope scope,String path,String expectedSHA)throws Exception{
    var catalog=NativeBehaviorRenderFieldCatalog.load(Files.readAllBytes(Path.of(path)),expectedSHA,registry);
    var cap=catalog.capability("original/aeronautics/simple-propeller/wooden");
    var index=new NativeBehaviorRenderFieldIndex();String key=UUID.randomUUID().toString(),scene=UUID.randomUUID().toString();
    var row=new JsonObject();row.addProperty("schema","cim.native-scene-render-fields.v1");row.addProperty("event","scene-render-fields");
    row.addProperty("worldUUID",scope.sourceWorld().toString());row.addProperty("sourceLifetime",scope.lifetime());
    row.addProperty("registrySHA256",scope.registrySha());row.addProperty("resourceGenerationSHA256",scope.resourceSha());
    row.addProperty("dimension","minecraft:overworld");row.addProperty("sceneUUID",scene);row.addProperty("fieldSubscriptionKey",key);
    row.addProperty("capabilityKey",cap.key());row.addProperty("renderFieldCatalogSHA256",catalog.sha256());
    row.addProperty("nativeBlockEntityType",cap.nativeBlockEntityType());row.addProperty("runtimeClass",cap.runtimeClass());row.addProperty("runtimeClassSHA256",cap.runtimeClassSHA256());
    row.addProperty("originalProgramClass",cap.originalProgramClass());row.addProperty("originalProgramSHA256",cap.originalProgramSHA256());
    var pos=new JsonArray();pos.add(0);pos.add(0);pos.add(0);row.add("local",pos);
    String state="aeronautics:wooden_propeller[facing=down,reversed=false]";row.addProperty("state",state);row.addProperty("rawStateId",registry.id(state));
    row.addProperty("fieldCount",3);row.addProperty("sourceSceneRevision",1);row.addProperty("priorFieldSequence",0);row.addProperty("fieldSequence",1);row.addProperty("sourceServerTick",10);row.addProperty("fullSnapshot",true);
    var values=new JsonArray();values.add(v("previousAngle","00000000"));values.add(v("angle","3f000000"));values.add(v("rotationSpeed","80000000"));row.add("values",values);
    var events=new JsonArray();events.add(row);var p=index.prepare(events,marker(key,1,1,10),registry,catalog,10);
    if(p.changes().getFirst().changed().size()!=3)throw new AssertionError("Full native field control");
    var tuple=NativeBehaviorRenderFieldValues.fromDelta(NativeBehaviorRenderFieldIndex.toJson(p).get(0).getAsJsonObject(),catalog);
    if(tuple.f32Bits("rotationSpeed")!=0x80000000||tuple.words("rotationSpeed")[0]!=0x80000000L)throw new AssertionError("Original negative-zero bits lost");index.applied(p);
    row=row.deepCopy();row.addProperty("fullSnapshot",false);row.addProperty("priorFieldSequence",1);row.addProperty("fieldSequence",2);row.addProperty("sourceServerTick",11);
    values=new JsonArray();values.add(v("angle","3f800000"));row.add("values",values);events=new JsonArray();events.add(row);
    p=index.prepare(events,marker(key,2,1,11),registry,catalog,11);
    if(p.changes().getFirst().changed().size()!=1||!p.changes().getFirst().changed().getFirst().rawBits().equals("3f800000"))throw new AssertionError("Sparse native field control");index.applied(p);
    p=index.prepare(new JsonArray(),marker(key,2,1,12),registry,catalog,12);if(!p.changes().isEmpty())throw new AssertionError("No-op native field watermark");index.applied(p);
    boolean refused=false;try{index.prepare(new JsonArray(),marker(key,1,1,13),registry,catalog,13);}catch(IllegalArgumentException ex){refused=true;}if(!refused)throw new AssertionError("Stale original field watermark not refused");
    System.out.println("PASS actual installed source field catalog / original registry; 4 synthetic full/sparse/raw-bit/watermark controls");
 }
 static JsonObject v(String alias,String bits){var v=new JsonObject();v.addProperty("alias",alias);v.addProperty("descriptor","F");v.addProperty("rawBits",bits);return v;}
 static JsonObject marker(String key,long seq,long geometry,long tick){var o=new JsonObject();var a=new JsonArray();var r=new JsonObject();
   r.addProperty("fieldSubscriptionKey",key);r.addProperty("fieldSequence",seq);r.addProperty("sourceSceneRevision",geometry);r.addProperty("validatedAtSourceServerTick",tick);a.add(r);o.add("renderFields",a);return o;}
}
