package dev.cim.f2v;
import dev.cim.f2v.NativeDisplayShadowAdmission;
import com.google.gson.*;
import java.util.*;
import java.nio.file.*;
public class NativeDisplayShadowAdmissionObservedProof{
 static int assertions;
 static void need(boolean b,String why){if(!b)throw new AssertionError(why);assertions++;}
 static void refuses(Runnable r){try{r.run();throw new AssertionError("incorrect admission");}catch(IllegalArgumentException e){assertions++;}}
 public static void main(String[] args)throws Exception{
  byte[] receipt=Files.readAllBytes(Path.of(args[0])),raw=Files.readAllBytes(Path.of(args[1]));
  var c=NativeDisplayShadowAdmission.qualifyV5(receipt,raw);need(c.size()==30,"original source count");
  var rows=JsonParser.parseString(new String(raw,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonArray();
  int eligible=0;
  for(var v:rows){
   var r=v.getAsJsonObject();UUID id=UUID.fromString(r.get("sourceUUID").getAsString()),life=UUID.fromString(r.get("sourceLifetime").getAsString());
   int type=r.get("sourceNativeTypeId").getAsInt(),runtime=r.get("sourceRuntimeId").getAsInt(),frame=r.get("sourceFrame").getAsInt();
   var actor=new NativeDisplayShadowAdmission.Actor(id,life,type,runtime);
   var f=c.frame(actor,frame);
   need(f.actor().equals(actor)&&f.sourceFrame()==frame&&!f.activeRenderAdmission(),"raw identity scope");
   need(f.current().x()==r.getAsJsonArray("sourceCurrentPosition").get(0).getAsDouble(),"raw position");
   if(f.eligibleRawState())eligible++;
   refuses(()->c.frame(new NativeDisplayShadowAdmission.Actor(id,UUID.randomUUID(),type,runtime),frame));
   refuses(()->c.frame(new NativeDisplayShadowAdmission.Actor(id,life,type,runtime+1),frame));
   refuses(()->c.frame(new NativeDisplayShadowAdmission.Actor(id,life,type+1,runtime),frame));
   refuses(()->c.frame(actor,frame+1000));
   var target=new NativeDisplayShadowAdmission.TargetBinding(UUID.randomUUID(),UUID.randomUUID(),0,0,0,0);
   refuses(()->NativeDisplayShadowAdmission.activate(f,target,"{\"activeRenderAdmission\":true}".getBytes()));
  }
  need(eligible==24,"positive exact source radius");
  byte[] bad=receipt.clone();bad[0]^=1;refuses(()->NativeDisplayShadowAdmission.qualifyV5(bad,raw));
  byte[] badRaw=raw.clone();badRaw[0]^=1;refuses(()->NativeDisplayShadowAdmission.qualifyV5(receipt,badRaw));
  System.out.println("PASS "+assertions+" controls; 30 exact native source identities, 24 held dry raw states, zero active receiver proofs, arbitrary proof and source mutation refused");
 }
}
