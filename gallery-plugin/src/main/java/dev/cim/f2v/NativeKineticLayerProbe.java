package dev.cim.f2v;

import org.bukkit.scheduler.BukkitTask;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.regex.Pattern;

/** Isolated, console-only native-layer readiness/liveness test. No injected RPM.
 * Owns only the three reserved source cells in a fresh test layer.
 * Uses the existing real cim.live adopt/tick/save/release protocol.
 * Not the production per-world carrier lifecycle or a phase lock.
 */
final class NativeKineticLayerProbe {
    static final String FLAG = "cim.f2v.kineticLayerProbe";
    private static final String SHAFT = "32\t-57\t9", MOTOR = "31\t-57\t9", NEIGHBOR = "33\t-57\t9";
    private static final String SHAFT_STATE = "create:shaft[axis=x,waterlogged=false]";
    private final GalleryPlugin plugin;
    private final NativeKineticProbe display;
    private final NativeRotationParticleProbe particles;
    private final NativeKineticFixture fixture;
    private final NativeValueWidgetProbe motorUi;
    private final NativeValueWidgetProbe secondUi;
    private org.bukkit.entity.ItemDisplay secondDisplay;
    private static final String SECOND="36\t-57\t9";
    private final List<String> adopted = new ArrayList<>();
    private BukkitTask task;
    private float rpm = Float.NaN;
    private long samples, changes, incompleteTicks;
    private int ticked = -1;
    private String failure = "";
    private static final Pattern NUMBER = Pattern.compile("[-+]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][-+]?[0-9]+)?[fF]?");

    NativeKineticLayerProbe(GalleryPlugin plugin) {
        this.plugin=plugin;this.display=new NativeKineticProbe(plugin);this.particles=new NativeRotationParticleProbe(plugin);this.fixture=new NativeKineticFixture(plugin);this.motorUi=new NativeValueWidgetProbe(plugin,this::request);this.secondUi=new NativeValueWidgetProbe(plugin,this::request);
    }

    /** Parse only the top-level Speed member from an actual saved BE SNBT. */
    static float parseSpeed(String receipt) {
        String tag=null;
        for(String line:receipt.split("\n")) {
            if(line.startsWith("error\t"))throw new IllegalArgumentException("native layer refused save");
            if(line.startsWith("be\t")) {
                if(tag!=null)throw new IllegalArgumentException("duplicate BE receipt");
                tag=line.substring(3);
            }
        }
        if(tag==null||!tag.startsWith("{")||!tag.endsWith("}"))throw new IllegalArgumentException("missing native BE receipt");
        int depth=0,start=1;char quote=0;boolean escape=false;Float speed=null;
        for(int i=1;i<tag.length();i++) {
            char c=tag.charAt(i);
            if(quote!=0) {
                if(escape)escape=false;else if(c=='\\')escape=true;else if(c==quote)quote=0;
                continue;
            }
            if(c=='"'||c=='\''){quote=c;continue;}
            if((c==','&&depth==0)||(c=='}'&&i==tag.length()-1&&depth==0)){
                String field=tag.substring(start,i).trim();start=i+1;
                int colon=field.indexOf(':');
                if(colon<0)continue;
                String key=field.substring(0,colon).trim();
                if(!key.equals("Speed")&&!key.equals("\"Speed\"")&&!key.equals("'Speed'"))continue;
                if(speed!=null)throw new IllegalArgumentException("duplicate native Speed");
                String value=field.substring(colon+1).trim();
                if(!NUMBER.matcher(value).matches())throw new IllegalArgumentException("invalid native Speed");
                if(value.endsWith("f")||value.endsWith("F"))value=value.substring(0,value.length()-1);
                speed=Float.parseFloat(value);
                if(!Float.isFinite(speed)||Math.abs(speed)>256)throw new IllegalArgumentException("native Speed outside supported probe");
            } else if(c=='{'||c=='[')depth++;
            else if(c=='}'||c==']'){if(--depth<0)throw new IllegalArgumentException("unbalanced native SNBT");}
        }
        if(depth!=0||quote!=0||speed==null)throw new IllegalArgumentException("native top-level Speed absent");
        return speed;
    }

    private String request(String request) {
        Function<String,String> f=LiveBridge.entry();
        if(f==null)throw new IllegalStateException("actual embedded cim.live unavailable");
        String answer=f.apply(request);
        if(answer==null||answer.startsWith("error\t"))throw new IllegalStateException("native layer refused "+request.split("\t")[0]+": "+answer);
        // Preserve actual native options and packet fields in the proof log.
        // This is observation only: the custom particle is NOT yet rendered by
        // vanilla, and no successful network delivery is claimed.
        for(String line:answer.split("\n")) {
            if(line.startsWith("particle\t")) {
                String[] fields=line.split("\t",12);
                if(fields.length!=12)throw new IllegalStateException("malformed native particle receipt");
                var options=com.google.gson.JsonParser.parseString(fields[11]).getAsJsonObject();
                if(!options.has("type"))throw new IllegalStateException("native particle type absent");
                plugin.getLogger().info("native-kinetic-layer particle-receipt "+line);
                particles.accept(fields,options);
            }
        }
        return answer;
    }

    private void adopt(String at,String id,String state) {
        if(adopted.contains(at))throw new IllegalStateException("fixture position already owned");
        if(!request("save\t"+at).isBlank())throw new IllegalStateException("fixture position already has a native BE");
        String reply=request("adopt\t"+at+"\t"+id+"\t"+state);
        if(!reply.startsWith("adopted\t"))throw new IllegalStateException("native adopt receipt absent: "+reply);
        adopted.add(at);
        plugin.getLogger().info("native-kinetic-layer adopted "+id+" at "+at.replace('\t',',')+" "+reply.strip());
    }

    private void remove(String at) {
        if(!adopted.contains(at))return;
        String reply=request("release\t"+at+"\tgone");
        if(!reply.contains("released\t"))throw new IllegalStateException("native release receipt absent");
        adopted.remove(at);
        plugin.getLogger().info("native-kinetic-layer released "+at.replace('\t',','));
    }

    void spawn(GalleryPack.Resolved row) {spawn(row,null,null);}
    void spawn(GalleryPack.Resolved row,GalleryPack.Resolved housing,GalleryPack.Resolved motor) {
        if(task!=null||!adopted.isEmpty())throw new IllegalStateException("stop old layer probe first");
        for(String env:List.of("CIM_LIVETEST","CIM_LIVETEST_BUTTON","CIM_LIVETEST_BLOCK","CIM_LIVETEST_PLACE","CIM_SURVIVAL_ITEM","CIM_WORLDGEN_PROBE"))
            if(System.getenv(env)!=null)throw new IllegalStateException("another layer driver enabled: "+env);
        if(!LiveBridge.ready())throw new IllegalStateException("actual embedded mod server not ready");
        samples=changes=incompleteTicks=0;ticked=-1;rpm=Float.NaN;failure="";
        try{
            adopt(SHAFT,"create:shaft",SHAFT_STATE);
            adopt(NEIGHBOR,"create:shaft",SHAFT_STATE);
            if(NativeKineticFixture.enabled())fixture.start(row,housing,motor);else display.spawn(row);
            sample();
            task=plugin.getServer().getScheduler().runTaskTimer(plugin,()->{
                try{
                    particles.tick();
                    String answer=request("tick\t0");
                    if(!answer.startsWith("ticked\t"))throw new IllegalStateException("missing native tick receipt");
                    ticked=Integer.parseInt(answer.split("\n",2)[0].substring(7).trim());
                    if(ticked<adopted.size())incompleteTicks++;
                    sample();
                    motorUi.tick();secondUi.tick();
                }catch(RuntimeException e){
                    failure=e.toString();plugin.getLogger().warning("native-kinetic-layer failed "+failure);
                    if(task!=null){task.cancel();task=null;}
                    display.stop();particles.stop();fixture.stop();motorUi.stop();secondUi.stop();if(secondDisplay!=null){secondDisplay.remove();secondDisplay=null;}
                }
            },1,1);
        }catch(RuntimeException e){stop();throw e;}
    }

    private void sample() {
        String be=request("save\t"+SHAFT);
        float next=parseSpeed(be);
        samples++;
        if(NativeKineticFixture.enabled()){
            float neighbor=parseSpeed(request("save\t"+NEIGHBOR));
            Float motor=adopted.contains(MOTOR)?parseSpeed(request("save\t"+MOTOR)):null;
            fixture.sample(next,neighbor,motor);
        }
        if(Float.compare(next,rpm)!=0){
            rpm=next;changes++;if(!NativeKineticFixture.enabled())display.speed(next);
            plugin.getLogger().info("native-kinetic-layer sample="+samples+" actual-speed="+next+" native-save="+be.strip());
        }
    }

    void motor(boolean enabled) {
        if(task==null)throw new IllegalStateException("probe not running: "+failure);
        if(enabled){
            adopt(MOTOR,"create:creative_motor","create:creative_motor[facing=east]");
            if(NativeKineticFixture.enabled())fixture.adoptMotor();
            motorUi.start(31,-57,9);
        }else{
            motorUi.stop();
            remove(MOTOR);
            if(NativeKineticFixture.enabled())fixture.removeMotor();
        }
    }
    /** Explicit second real-source visual fixture. Same native provider and HUD
     * as the motor, different behaviour class and three native row labels. */
    void second(boolean enabled){
        if(!Boolean.getBoolean("cim.f2v.nativeWidgetSecondFixture"))throw new IllegalStateException("second fixture flag absent");
        if(task==null)throw new IllegalStateException("probe not running");
        if(!enabled){
            secondUi.stop();if(secondDisplay!=null){secondDisplay.remove();secondDisplay=null;}
            remove(SECOND);return;
        }
        adopt(SECOND,"create:pulse_repeater","create:pulse_repeater[facing=east,inverted=false,powered=false,powering=false]");
        try{
            var world=plugin.getServer().getWorlds().getFirst();
            var paper=new org.bukkit.inventory.ItemStack(org.bukkit.Material.PAPER);
            paper.editMeta(m->m.setItemModel(org.bukkit.NamespacedKey.fromString("c-imagine:native_widget_fixture/pulse_repeater")));
            secondDisplay=world.spawn(new org.bukkit.Location(world,36.5,-56.5,9.5),org.bukkit.entity.ItemDisplay.class,e->{
                e.setItemStack(paper);e.setItemDisplayTransform(org.bukkit.entity.ItemDisplay.ItemDisplayTransform.NONE);
                e.setBillboard(org.bukkit.entity.Display.Billboard.FIXED);e.setBrightness(new org.bukkit.entity.Display.Brightness(0,15));e.addScoreboardTag("cimgal");
            });
            secondUi.start(36,-57,9);
        }catch(RuntimeException e){second(false);throw e;}
    }
    String secondValue(){return request("save\t"+SECOND);}
    String fixtureStatus(){return fixture.status();}
    String motorValue(){return request("motor-control\t"+MOTOR+"\tget");}
    String status() {return "layer-running="+(task!=null)+" rpm="+rpm+" samples="+samples+" changes="+changes+" motor="+adopted.contains(MOTOR)+" ticked="+ticked+" incomplete="+incompleteTicks+" failure="+failure;}
    void stop() {
        if(task!=null){task.cancel();task=null;}
        display.stop();particles.stop();fixture.stop();motorUi.stop();secondUi.stop();if(secondDisplay!=null){secondDisplay.remove();secondDisplay=null;}
        for(String at:List.of(SECOND,MOTOR,NEIGHBOR,SHAFT)){
            try{remove(at);}catch(RuntimeException e){plugin.getLogger().warning("native-kinetic-layer cleanup "+e);}
        }
    }
}
