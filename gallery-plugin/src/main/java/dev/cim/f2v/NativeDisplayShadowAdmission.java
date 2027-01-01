package dev.cim.f2v;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/** Authenticated private original source actor -> optional stock native display
 * shadow state. No source shadow vertices, camera falloff or final alpha.
 * Exact independent source receiver and target viewer/world authority is
 * mandatory before an ActiveFrame can be created. No production trust yet. */
public final class NativeDisplayShadowAdmission {
    private static final String V5_RECEIPT="42e32947f9d430173f6274df6b6fb9a15141506b863de6ec24a1c47b92a27d8e";
    private static final String V5_RAW="ba8576ff25ae0955aa1d9e51ced04c04fa3561cb04ce09e3cf3f1f492bbf2c80";
    // Deliberately empty until an independent source native receiver/batch and
    // target native viewer/world matching receipt have actually been captured.
    // Do NOT replace this with a caller-provided digest or boolean.
    private static final Set<String> TRUSTED_RECEIVER_PROOFS=Set.of();
    private NativeDisplayShadowAdmission(){}
    public record Actor(UUID sourceUUID, UUID sourceLifetime, int nativeTypeId, int sourceRuntimeId){
        public Actor {Objects.requireNonNull(sourceUUID);Objects.requireNonNull(sourceLifetime);need(nativeTypeId>=0&&sourceRuntimeId>=0,"source actor identity");}
    }
    public record Position(double x,double y,double z){
        public Position {need(Double.isFinite(x)&&Double.isFinite(y)&&Double.isFinite(z)&&Math.abs(x)<30_000_000&&Math.abs(y)<30_000_000&&Math.abs(z)<30_000_000,"source position range");}
        private Position translated(TargetBinding binding){return new Position(x+binding.offsetX,y+binding.offsetY,z+binding.offsetZ);}
    }
    public record TargetBinding(UUID targetViewer,UUID targetWorld,long targetWorldRevision,
                                int offsetX,int offsetY,int offsetZ){
        public TargetBinding{Objects.requireNonNull(targetViewer);Objects.requireNonNull(targetWorld);need(targetWorldRevision>=0,"target world revision");}
    }
    private record Key(Actor actor,int frame){}
    /** Raw-state admission only. Does not authorize a packet. */
    public static final class Frame {
        private final Actor actor;private final int sourceFrame,radiusProgram,rawRadius,rawScale,rawStrength;private final boolean baby,eligible;
        private final float nativeRadius;private final Position previous,current;private final long gameTime;
        private Frame(Actor a,int f,int p,int r,int scale,int strength,boolean baby,boolean eligible,Position prev,Position cur,long gameTime,float radius){
            actor=a;sourceFrame=f;radiusProgram=p;rawRadius=r;rawScale=scale;rawStrength=strength;this.baby=baby;this.eligible=eligible;previous=prev;current=cur;this.gameTime=gameTime;nativeRadius=radius;
        }
        public Actor actor(){return actor;} public int sourceFrame(){return sourceFrame;}public long sourceGameTime(){return gameTime;}
        public int radiusProgram(){return radiusProgram;}public int rawStaticRadiusF32Bits(){return rawRadius;}public int rawScaleF32Bits(){return rawScale;}
        public int rawRendererStrengthF32Bits(){return rawStrength;}public boolean rawBaby(){return baby;}
        public float nativeDisplayRadius(){return nativeRadius;}public float nativeDisplayStrength(){return Float.intBitsToFloat(rawStrength);}
        public Position previous(){return previous;}public Position current(){return current;}
        public boolean eligibleRawState(){return eligible;}public boolean activeRenderAdmission(){return false;}
    }
    /** An unforgeable in-process frame produced only by authenticated
     * independent source/target receiver proof admission. */
    public static final class ActiveFrame {
        private final Frame source;private final TargetBinding target;private final Position targetPosition;private final String proofDigest;
        private ActiveFrame(Frame source,TargetBinding target,String digest){this.source=source;this.target=target;targetPosition=source.current.translated(target);proofDigest=digest;}
        public Frame source(){return source;}public TargetBinding binding(){return target;}public Position targetPosition(){return targetPosition;}
        public float radius(){return source.nativeRadius;}public float strength(){return source.nativeDisplayStrength();}
        public String receiverProofSHA256(){return proofDigest;}
    }
    public static final class Catalog {
        private final Map<Key,Frame> rows;private Catalog(Map<Key,Frame> r){rows=Map.copyOf(r);}
        public int size(){return rows.size();}
        public Frame frame(Actor actor,int sourceFrame){Frame f=rows.get(new Key(actor,sourceFrame));need(f!=null,"original source actor lifetime/frame not qualified");return f;}
    }
    /** Trust exact independently produced V5 source receipt and original native
     * observations. Caller cannot authorize mutated/new bytes by hashing them. */
    public static Catalog qualifyV5(byte[] exactReceipt,byte[] nativeRaw){
        need(hash(exactReceipt).equals(V5_RECEIPT)&&hash(nativeRaw).equals(V5_RAW),"untrusted original source shadow receipt");
        JsonObject receipt=object(exactReceipt);JsonArray original=JsonParser.parseString(new String(nativeRaw,StandardCharsets.UTF_8)).getAsJsonArray();
        need(receipt.get("activeRenderAdmissionRows").getAsInt()==0&&receipt.get("decodedTargetTextureNativeRGBAExact").getAsInt()==4096&&receipt.get("sourceRows").getAsInt()==original.size(),"original shadow source receipt scope");
        Map<Key,Frame> out=new HashMap<>();
        for(JsonElement e:receipt.getAsJsonArray("rows")){
            JsonObject r=e.getAsJsonObject();UUID id=uuid(r,"sourceUUID"),life=uuid(r,"sourceLifetime");int frame=r.get("sourceFrame").getAsInt();JsonObject n=null;
            for(JsonElement v:original){JsonObject o=v.getAsJsonObject();if(uuid(o,"sourceUUID").equals(id)&&uuid(o,"sourceLifetime").equals(life)&&o.get("sourceFrame").getAsInt()==frame){need(n==null,"duplicate original source actor frame");n=o;}}
            need(n!=null&&n.get("sourceLevelIsClientSide").getAsBoolean(),"missing original client actor frame");
            Actor actor=new Actor(id,life,n.get("sourceNativeTypeId").getAsInt(),n.get("sourceRuntimeId").getAsInt());
            Position prev=position(r,"sourceRawPreviousPositionF64"),cur=position(r,"sourceRawCurrentPositionF64");
            need(prev.equals(position(n,"sourcePreviousPosition"))&&cur.equals(position(n,"sourceCurrentPosition")),"original native position mismatch");
            boolean visible=!n.get("sourceInvisible").getAsBoolean(),dry=n.get("sourceOnGround").getAsBoolean()&&!n.get("sourceInWater").getAsBoolean(),held=prev.equals(cur)&&cur.equals(position(n,"sourceInterpolatedPosition"));
            need(r.get("sourceVisible").getAsBoolean()==visible&&r.get("sourceOnGroundDry").getAsBoolean()==dry&&r.get("sourceHeldPose").getAsBoolean()==held&&!r.get("activeRenderAdmission").getAsBoolean(),"source raw actor scope");
            int program=r.get("radiusProgram").getAsInt(),raw=r.get("rawStaticRadiusF32Bits").getAsInt(),scale=r.get("rawScaleF32Bits").getAsInt(),strength=r.get("rawRendererStrengthF32Bits").getAsInt();
            boolean baby=r.get("rawBaby").getAsBoolean();float radius=Float.intBitsToFloat(raw),s=Float.intBitsToFloat(scale);
            need(program>=0&&program<=2&&Float.isFinite(radius)&&radius>=0&&radius<=32&&Float.isFinite(s)&&s>0&&s<=32&&strength==Float.floatToRawIntBits(1f),"raw shadow radius/strength domain");
            if(program>=1){need(scale==n.getAsJsonObject("sourceNativeLivingRendererBranchInputs").get("sourceScaleF32Bits").getAsInt()&&baby==n.getAsJsonObject("sourceLivingInputs").get("sourceBaby").getAsBoolean(),"original raw actor scale/baby");radius*=s;}
            if(program==2)radius*=baby?.5f:1f;radius=Math.min(radius,32f);
            need(Float.floatToRawIntBits(radius)==r.get("targetDisplayRadiusF32Bits").getAsInt(),"original radius program mismatch");
            boolean eligible=visible&&dry&&held&&radius>0&&r.get("eligibleRawStateRequiresWorldReceiverAdmission").getAsBoolean();
            Frame f=new Frame(actor,frame,program,raw,scale,strength,baby,eligible,prev,cur,n.get("sourceClientGameTime").getAsLong(),radius);
            need(out.putIfAbsent(new Key(actor,frame),f)==null,"duplicate source raw shadow frame");
        }
        need(out.size()==original.size(),"source shadow catalog completeness");return new Catalog(out);
    }
    /** Fail closed until actual receiver trust is explicitly installed.
     * Future proof schema must bind the active target world/viewer/revision,
     * exact source actor lifetime/frame, and independently captured source/
     * target original full shape/optics/coverage, never caller assertions. */
    public static ActiveFrame activate(Frame raw,TargetBinding target,byte[] independentReceiverProof){
        Objects.requireNonNull(raw);Objects.requireNonNull(target);
        need(raw.eligible,"source actor is not an eligible raw shadow state");
        String digest=hash(independentReceiverProof);
        need(TRUSTED_RECEIVER_PROOFS.contains(digest),"actual source/target native receiver proof unavailable or unauthenticated");
        JsonObject p=object(independentReceiverProof);
        need(p.get("schema").getAsString().equals("cim.native.shadow.receiver.match.v1")&&
            uuid(p,"sourceUUID").equals(raw.actor.sourceUUID)&&uuid(p,"sourceLifetime").equals(raw.actor.sourceLifetime)&&p.get("sourceFrame").getAsInt()==raw.sourceFrame&&
            p.get("sourceNativeTypeId").getAsInt()==raw.actor.nativeTypeId&&p.get("sourceRuntimeId").getAsInt()==raw.actor.sourceRuntimeId&&
            uuid(p,"targetViewer").equals(target.targetViewer)&&uuid(p,"targetWorld").equals(target.targetWorld)&&p.get("targetWorldRevision").getAsLong()==target.targetWorldRevision&&
            p.get("offsetX").getAsInt()==target.offsetX&&p.get("offsetY").getAsInt()==target.offsetY&&p.get("offsetZ").getAsInt()==target.offsetZ&&
            p.get("actualOriginalReceiverBatchCompleted").getAsBoolean()&&p.get("actualTargetNativeReceiverExtractionCompleted").getAsBoolean()&&p.get("fullReceiverCoverageExact").getAsBoolean(),"independent original and target receiver authority mismatch");
        // Authenticated receipt must bind every cell and its raw shape/optical
        // facts; an empty set or unmatched native state cannot activate.
        JsonArray cells=p.getAsJsonArray("matchedReceivers");need(!cells.isEmpty(),"no actual matching ground receiver");
        Set<String> seen=new HashSet<>();
        for(JsonElement x:cells){
            JsonObject pair=x.getAsJsonObject(),s=pair.getAsJsonObject("source"),t=pair.getAsJsonObject("target");
            int sx=s.get("x").getAsInt(),sy=s.get("y").getAsInt(),sz=s.get("z").getAsInt();
            need((long)sx+target.offsetX==t.get("x").getAsInt()&&(long)sy+target.offsetY==t.get("y").getAsInt()&&(long)sz+target.offsetZ==t.get("z").getAsInt()&&seen.add(sx+":"+sy+":"+sz),"wrong/duplicate target receiver cell");
            for(String flag:List.of("renderVisible","collisionFull","shapeKnown"))need(s.get(flag).getAsBoolean()&&t.get(flag).getAsBoolean(),"receiver not native full visible shape");
            for(String key:List.of("rawSky","rawBlock","skyDarken")){int v=s.get(key).getAsInt();need(v>=0&&v<=15&&v==t.get(key).getAsInt(),"receiver raw light mismatch");}
            int ambientBits=s.get("ambientF32Bits").getAsInt();float ambient=Float.intBitsToFloat(ambientBits);
            need(Float.isFinite(ambient)&&ambient>=0&&ambient<=1&&ambientBits==t.get("ambientF32Bits").getAsInt(),"receiver ambient mismatch");
            JsonArray a=s.getAsJsonArray("shapeBoundsF64"),b=t.getAsJsonArray("shapeBoundsF64");need(a.size()==6&&b.size()==6,"receiver shape extent");
            for(int i=0;i<6;i++)need(Double.doubleToRawLongBits(a.get(i).getAsDouble())==Double.doubleToRawLongBits(i<3?0d:1d)&&Double.doubleToRawLongBits(b.get(i).getAsDouble())==Double.doubleToRawLongBits(i<3?0d:1d),"not original and target full native cube receiver");
        }
        return new ActiveFrame(raw,target,digest);
    }
    private static Position position(JsonObject o,String key){JsonArray a=o.getAsJsonArray(key);need(a.size()==3,"position shape");return new Position(a.get(0).getAsDouble(),a.get(1).getAsDouble(),a.get(2).getAsDouble());}
    private static UUID uuid(JsonObject o,String key){return UUID.fromString(o.get(key).getAsString());}
    private static JsonObject object(byte[] raw){return JsonParser.parseString(new String(raw,StandardCharsets.UTF_8)).getAsJsonObject();}
    private static void need(boolean b,String why){if(!b)throw new IllegalArgumentException(why);}
    private static String hash(byte[] raw){Objects.requireNonNull(raw);try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw));}catch(NoSuchAlgorithmException e){throw new AssertionError(e);}}
}
