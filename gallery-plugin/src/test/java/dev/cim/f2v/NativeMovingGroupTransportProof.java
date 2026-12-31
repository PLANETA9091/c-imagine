package dev.cim.f2v;

import com.google.gson.*;
import java.util.*;
import java.nio.file.*;
/** Two synthetic host roots wrapping real source ABI6 page bytes. Only tests
 * atomic transport staging/acknowledgement; not two observed source scenes. */
public final class NativeMovingGroupTransportProof {
    static final String PACK="1234567890123456789012345678901234567890";
    static final String WORLD="50000000-0000-0000-0000-000000000001";
    record Fixture(NativeMovingSceneCohort cohort,NativeMovingSceneCohort.Identity identity,NativeRawTileEncoder encoder){}
    static Fixture fixture(Path root,JsonObject receipt,byte[] palette,int slot)throws Exception{
        var entry=receipt.getAsJsonArray("nativeNewPages").get(0).getAsJsonObject();
        byte[] raw=Files.readAllBytes(root.resolve(entry.get("file").getAsString()));
        var expected=new NativeMovingSourceScope.Expected(receipt.get("sourceRegistryCount").getAsInt(),receipt.get("sourceMaterialSlotCount").getAsInt(),receipt.get("sourceNativeRegistrySHA256").getAsString(),receipt.get("sourceResourceGenerationSHA256").getAsString(),receipt.get("sourcePoseGenerationSHA256").getAsString(),receipt.get("sourcePoseBindingSHA256").getAsString(),receipt.get("sourceMaterialCatalogSHA256").getAsString(),entry.get("normalizedImmutableProgramBankSHA256").getAsString());
        var scope=NativeMovingSourceScope.validate(raw,palette,expected);
        int[] inverse=new int[256];Arrays.fill(inverse,-1);for(int i=0;i<palette.length;i++)inverse[palette[i]&255]=i;
        int[] h=new int[25];for(int i=0;i<25;i++)h[i]=NativeMovingAbi6EncoderObservedProof.word(raw,i*5,5,inverse);
        int cellCount=h[6]*h[7]*h[8],dict=h[14],start=h[15],end=h[23],pose=scope.poseOffset();
        int[] ranges={10,15,55,60,120,125,128,128+cellCount,pose+8,pose+248,dict,start};
        String bank=NativeMovingAbi6EncoderObservedProof.hash(Arrays.copyOfRange(raw,start,end));
        var pageId=new NativeRawTileEncoder.Identity(WORLD,"minecraft:overworld","group-control",expected.registrySHA256(),expected.sourceRegistryCount(),expected.resourceSHA256(),"control-"+slot);
        var encoder=new NativeRawTileEncoder(pageId,raw,palette,ranges,bank,List.of(),0,expected);
        var id=new NativeMovingSceneCohort.Identity(WORLD,pageId.dimension(),pageId.sourceLifetime(),new UUID(0,slot+1),expected.registrySHA256(),expected.sourceRegistryCount(),expected.resourceSHA256(),expected.poseGenerationSHA256(),expected.poseBindingSHA256());
        return new Fixture(new NativeMovingSceneCohort(id,PACK,palette,List.of(encoder)),id,encoder);
    }
    static double f(long w){return Float.intBitsToFloat((int)w);}
    static NativeScenePoseWire.Pose pose(long[] w,int i){
        var pos=new NativeScenePoseWire.Vec((int)w[i]+f(w[i+3]),(int)w[i+1]+f(w[i+4]),(int)w[i+2]+f(w[i+5]));
        var quat=new NativeScenePoseWire.Quat(f(w[i+6]),f(w[i+7]),f(w[i+8]),f(w[i+9]));
        var scale=new NativeScenePoseWire.Vec(f(w[i+10]),f(w[i+11]),f(w[i+12]));
        var pivot=new NativeScenePoseWire.Vec(f(w[i+13]),f(w[i+14]),f(w[i+15]));
        return new NativeScenePoseWire.Pose(pos,quat,scale,pivot);
    }
    static NativeBehaviorMovingPageBridge.GroupUpdate step(Fixture x,long previous,long next,boolean stale){
        long[] w=x.encoder.rawPoseWords();long tick=w[7]+(stale?0:1);
        var basis=new NativeScenePoseWire.Basis(x.identity.sceneUuid(),null,NativeScenePoseWire.Space.WORLD_ROOT,new NativeScenePoseWire.Vec(0,0,0));
        var op=w[9]==0xf03?NativeScenePoseWire.Operation.SOURCE_RENDER_HELD_F64:NativeScenePoseWire.Operation.SOURCE_HEADLESS_PHYSICAL_F32;
        var current=pose(w,28);var p=new NativeScenePoseWire.SourcePair(basis,w[2],w[4],op==NativeScenePoseWire.Operation.SOURCE_RENDER_HELD_F64?tick:w[7],tick,op,current,current,x.identity.poseGenerationSha256(),x.identity.poseBindingSha256(),"01".repeat(32));
        return new NativeBehaviorMovingPageBridge.GroupUpdate(new NativeBehaviorMovingPageBridge.Prepared(p,x.cohort.epoch(),List.of(),false),x.cohort,x.identity,previous,next,List.of());
    }
    static void denied(Throwing action)throws Exception{boolean refused=false;try{action.run();}catch(IllegalArgumentException|IllegalStateException ex){refused=true;}if(!refused)throw new AssertionError("Invalid group accepted");}
    @FunctionalInterface interface Throwing{void run()throws Exception;}
    public static void main(String[] args)throws Exception{
        Path root=Path.of(args[0]);var receipt=JsonParser.parseString(Files.readString(root.resolve("receipt.json"))).getAsJsonObject();
        var pal=JsonParser.parseString(Files.readString(Path.of(args[1]))).getAsJsonObject().getAsJsonArray("packetBytes");byte[] palette=new byte[pal.size()];for(int i=0;i<pal.size();i++)palette[i]=(byte)pal.get(i).getAsInt();
        var a=fixture(root,receipt,palette,0);var b=fixture(root,receipt,palette,1);
        long old=a.cohort.poseTick();
        denied(()->NativeBehaviorMovingPageBridge.publishGroup(List.of(step(a,0,1,false),step(b,0,1,true)),(pack,ids,prior,next,ticks,keys,slots,revisions,rectangles,bytes)->{throw new AssertionError("Invalid group sent");}));
        if(a.cohort.poseTick()!=old||b.cohort.poseTick()!=old||a.encoder.transportRevision()!=0||b.encoder.transportRevision()!=0)throw new AssertionError("Prepare failure mutated a root");
        var out=NativeBehaviorMovingPageBridge.publishGroup(List.of(step(a,0,1,false),step(b,0,1,false)),(pack,ids,prior,next,ticks,keys,slots,revisions,rectangles,bytes)->{
            if(ids.length!=2||!Arrays.equals(slots,new int[]{0,1})||!Arrays.equals(revisions,new long[]{0,0})||a.cohort.poseTick()!=old||b.cohort.poseTick()!=old)throw new AssertionError("Group not atomic before send");
            return new long[]{1,1};
        });
        if(out.size()!=2||a.cohort.poseTick()!=old+1||b.cohort.poseTick()!=old+1||a.encoder.transportRevision()!=1||b.encoder.transportRevision()!=1)throw new AssertionError("Group not acknowledged");
        denied(()->NativeBehaviorMovingPageBridge.publishGroup(List.of(step(a,1,2,false),step(b,1,2,false)),(pack,ids,prior,next,ticks,keys,slots,revisions,rectangles,bytes)->new long[]{2,99}));
        if(a.encoder.transportRevision()!=1||b.encoder.transportRevision()!=1||a.cohort.poseTick()!=old+1||b.cohort.poseTick()!=old+1)throw new AssertionError("Partial invalid ack committed");
        denied(()->NativeBehaviorMovingPageBridge.publishGroup(List.of(step(a,1,2,false)),(pack,ids,prior,next,ticks,keys,slots,revisions,rectangles,bytes)->{throw new AssertionError("Uncertain root allowed retry");}));
        System.out.println("PASS two synthetic independent root transport controls with authentic ABI6 bytes: invalid prepare rollback; one combined ACK; malformed second ACK commits neither; uncertain delivery requires fresh bind.");
    }
}
