import java.util.*;
public class ContextDependencyTraceTest {
 static ContextDependencyTrace.SourceIdentity identity(){return new ContextDependencyTrace.SourceIdentity("generation","build","world","life",12,40,"state","native-model",17,new ContextDependencyTrace.Cell(100,-12,200));}
 static ContextDependencyTrace make(){return new ContextDependencyTrace(identity(),64);}
 static Set<ContextDependencyTrace.Phase> REQUIRED=Set.of(ContextDependencyTrace.Phase.MODEL_DATA,ContextDependencyTrace.Phase.RENDER_TYPES,ContextDependencyTrace.Phase.MODEL_QUADS);
 static void ck(boolean b){if(!b)throw new AssertionError();}
 static ContextDependencyTrace.Receipt run(int light,boolean escape,boolean changed){
    var t=make();var p=new ContextDependencyTrace.Cell(101,-12,200);
    try(var s=t.enter(ContextDependencyTrace.Phase.MODEL_DATA)){t.intValue("state",p,"nativeStateId",42);t.intValue("nativeLight",p,"BLOCK",light);s.complete();}
    try(var s=t.enter(ContextDependencyTrace.Phase.RENDER_TYPES)){t.boolValue("test",p,"",true);s.complete();}
    try(var s=t.enter(ContextDependencyTrace.Phase.MODEL_QUADS)){t.intValue("state",p,"nativeStateId",changed?43:42);if(escape)t.opaque("lightEngine",null,"","opaque native result");s.complete();}
    try(var s=t.enter(ContextDependencyTrace.Phase.WORLD_LIGHT)){t.intValue("nativeLight",p,"BLOCK",11);t.opaque("nativeTintCallback",p,"","outside geometry phase");s.complete();}
    return t.seal(true,REQUIRED);
 }
 public static void main(String[] args){
    var a=run(4,false,false);var b=run(4,false,false);ck(a.certifiedCapture());ck(a.exactTraceSha256().equals(b.exactTraceSha256()));ck(a.exactDependencySha256().equals(b.exactDependencySha256()));
    ck(a.geometryFacts().size()==3);ck(a.geometryFacts().values().contains("i:4"));ck(!a.geometryFacts().values().contains("i:11"));ck(a.orderedEvents().get(0).relativeCell().equals(new ContextDependencyTrace.Cell(1,0,0)));
    ck(!run(5,false,false).exactDependencySha256().equals(a.exactDependencySha256()));ck(!run(4,true,false).certifiedCapture());ck(!run(4,false,true).certifiedCapture());
    var missing=make().seal(false,REQUIRED);ck(!missing.certifiedCapture());var unscoped=make();unscoped.intValue("state",null,"",1);ck(!unscoped.seal(true,Set.of()).certifiedCapture());
    var unfinished=make();try(var x=unfinished.enter(ContextDependencyTrace.Phase.MODEL_DATA)){unfinished.intValue("state",null,"",1);}ck(!unfinished.seal(true,REQUIRED).certifiedCapture());
    var limit=new ContextDependencyTrace(identity(),1);try(var x=limit.enter(ContextDependencyTrace.Phase.MODEL_DATA)){limit.intValue("a",null,"",1);limit.intValue("b",null,"",2);x.complete();}ck(!limit.seal(true,Set.of(ContextDependencyTrace.Phase.MODEL_DATA)).certifiedCapture());
    System.out.println("Generic phase trace synthetic controls PASS: geometry-phase light retained, final-only shade ignored for geometry, deterministic exact digest, opaque/nonstationary/unscoped/incomplete/budget refusal.");
 }
}
