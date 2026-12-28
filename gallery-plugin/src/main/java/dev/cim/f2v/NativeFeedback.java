package dev.cim.f2v;

import com.google.gson.JsonParser;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipFile;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;

/** Reproduce receipted native effects after their actual world transaction.
 * Unsupported source registries are explicit gaps, not replacement effects. */
final class NativeFeedback {
    private static Set<String> packSounds=Set.of();
    private NativeFeedback(){}
    static void load(Path pack){
        NativeDebris.load(pack);
        Set<String> sounds=new HashSet<>();
        try(var zip=new ZipFile(pack.toFile())){
            var entry=zip.getEntry("assets/cimhud/native-sound-effects.json");
            if(entry!=null)try(var input=zip.getInputStream(entry)){
                JsonParser.parseString(new String(input.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonArray().forEach(x->sounds.add(x.getAsString()));
            }
        }catch(Exception e){java.util.logging.Logger.getLogger("cim.native-feedback").warning("Sound catalog unavailable: "+e);}
        packSounds=Set.copyOf(sounds);
    }
    private static boolean soundSupported(String id){
        NamespacedKey key=NamespacedKey.fromString(id);
        return key!=null&&(packSounds.contains(id)||key.getNamespace().equals("minecraft")&&Registry.SOUND_EVENT.get(key)!=null);
    }
    private static double number(String text){double v=Double.parseDouble(text);if(!Double.isFinite(v))throw new IllegalArgumentException("nonfinite effect");return v;}
    /** Native MultiPlayerGameMode's recipe for the local mining hit sound. */
    static void miningHit(Player actor,Location at,LiveBridge.NativeMine source){
        if(soundSupported(source.hitSound()))
            actor.playSound(at.clone().add(.5,.5,.5),source.hitSound(),SoundCategory.BLOCKS,
                    (source.volume()+1)/8,source.pitch()*.5f);
    }
    static void emit(Player actor,LiveBridge.State state,java.util.logging.Logger log){
        if(state==null||state.error()!=null)return;
        var world=actor.getWorld();
        for(String receipt:state.feedback()){
            try{
                String[] p=receipt.split("\\t",-1);
                switch(p[0]){
                    case "sound" -> {
                        if(p.length!=10)throw new IllegalArgumentException("sound envelope");
                        var category=SoundCategory.valueOf(p[3]);
                        if(category==SoundCategory.MUSIC||category==SoundCategory.RECORDS||!soundSupported(p[2])){
                            log.info("[cim-feedback] sound unavailable "+p[2]);continue;
                        }
                        var at=new Location(world,number(p[4]),number(p[5]),number(p[6]));
                        float volume=(float)number(p[7]),pitch=(float)number(p[8]);
                        long seed=Long.parseLong(p[9]);
                        // The native actor's predicted mod sound cannot execute on the
                        // vanilla carrier. The source event is delivered by Paper
                        // to the actor as well, at the actual event position.
                        world.playSound(at,p[2],category,volume,pitch,seed);
                        log.info("[cim-feedback] native sound sent "+p[2]+" category="+category+" at "+at);
                    }
                    case "block-break" -> {
                        if(p.length!=9)throw new IllegalArgumentException("break envelope");
                        var at=new Location(world,number(p[6])+.5,number(p[7])+.5,number(p[8])+.5);
                        // Actual source 1.21.1 LevelRenderer event 2001 formula.
                        if(soundSupported(p[3])){
                            world.playSound(at,p[3],SoundCategory.BLOCKS,((float)number(p[4])+1)/2,(float)number(p[5])*.8f);
                            log.info("[cim-feedback] native break sound sent "+p[3]);
                        }
                        // Mod block debris requires the original native block texture
                        // and the source particle algorithm; the light holder is not it.
                        if(state.feedback().stream().noneMatch(r->r.startsWith("block-debris\t")))
                            log.info("[cim-feedback] native break particle shape pending "+p[2]);
                    }
                    case "block-debris" -> {
                        if(p.length!=2)throw new IllegalArgumentException("debris envelope");
                        NativeDebris.emit(world,JsonParser.parseString(p[1]).getAsJsonObject(),log);
                    }
                    case "particle" -> {
                        if(p.length!=12)throw new IllegalArgumentException("particle envelope");
                        var options=JsonParser.parseString(p[11]).getAsJsonObject();
                        var id=options.get("type").getAsString();
                        NamespacedKey key=NamespacedKey.fromString(id);
                        Particle particle=key==null?null:Registry.PARTICLE_TYPE.get(key);
                        if(particle==null||particle.getDataType()!=Void.class||options.size()!=1){
                            log.info("[cim-feedback] custom/data particle pending "+id);continue;
                        }
                        var at=new Location(world,number(p[3]),number(p[4]),number(p[5]));
                        int count=Integer.parseInt(p[6]);double dx=number(p[7]),dy=number(p[8]),dz=number(p[9]),speed=number(p[10]);
                        boolean force=Boolean.parseBoolean(p[2]);
                        if(count<0||count>16384)throw new IllegalArgumentException("particle count");
                        if(p[1].equals("*"))world.spawnParticle(particle,at,count,dx,dy,dz,speed,null,force);
                        else{
                            Player recipient=org.bukkit.Bukkit.getPlayer(UUID.fromString(p[1]));
                            if(recipient!=null&&recipient.getWorld()==world)
                                recipient.spawnParticle(particle,at,count,dx,dy,dz,speed,null,force);
                        }
                        log.info("[cim-feedback] native simple particle sent "+id+" count="+count);
                    }
                    default -> log.info("[cim-feedback] native event pending "+receipt);
                }
            }catch(RuntimeException malformed){log.warning("[cim-feedback] receipt refused "+malformed);}
        }
    }
}
