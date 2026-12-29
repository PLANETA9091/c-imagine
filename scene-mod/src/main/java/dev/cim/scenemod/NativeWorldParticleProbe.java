package dev.cim.scenemod;
import com.google.gson.Gson;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.RegistryOps;
import java.nio.file.*;
import java.util.*;

/** Observe real native particle creation and age states in the reserved
 * source fixture. No fake particle events, no rendered tiles, no provider
 * substitution. Result identifies original types, assets and live inputs. */
public final class NativeWorldParticleProbe {
    private static final String OUTPUT=System.getProperty("cim.nativeWorldParticleProof");
    private static final Gson JSON=new Gson();
    private static final Map<Particle,Track> tracks=new IdentityHashMap<>();
    private static int sequence,rows;
    private static boolean failed;
    private record Track(int id,int age){}
    private static double[] center;
    private NativeWorldParticleProbe(){}
    private static boolean inFixture(double x,double y,double z){
        if(center==null){
            var v=System.getProperty("cim.nativeWorldParticleCenter","").split(",");
            if(v.length!=3)throw new IllegalStateException("explicit source particle center required");
            center=new double[]{Double.parseDouble(v[0]),Double.parseDouble(v[1]),Double.parseDouble(v[2])};
        }
        return Math.abs(x-center[0])<=6&&Math.abs(y-center[1])<=6&&Math.abs(z-center[2])<=6;
    }
    private static Object field(Object o,String name)throws ReflectiveOperationException{
        for(Class<?> c=o.getClass();c!=null;c=c.getSuperclass())try{var f=c.getDeclaredField(name);f.setAccessible(true);return f.get(o);}catch(NoSuchFieldException ignored){}
        throw new NoSuchFieldException(name);
    }
    private static void write(Map<String,Object> row)throws Exception{
        if(rows>=16384)return;
        Path out=Path.of(OUTPUT).toAbsolutePath();Files.createDirectories(out.getParent());
        Files.writeString(out,JSON.toJson(row)+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);rows++;
    }
    private static Map<String,Object> state(Particle p)throws Exception{
        var v=p.getPos();var r=new LinkedHashMap<String,Object>();
        r.put("pos",List.of(v.x,v.y,v.z));r.put("age",field(p,"age"));r.put("lifetime",p.getLifetime());
        r.put("velocity",List.of(field(p,"xd"),field(p,"yd"),field(p,"zd")));
        r.put("rgba",List.of(field(p,"rCol"),field(p,"gCol"),field(p,"bCol"),field(p,"alpha")));r.put("roll",field(p,"roll"));r.put("gravity",field(p,"gravity"));r.put("friction",field(p,"friction"));r.put("physics",field(p,"hasPhysics"));
        if(p instanceof SingleQuadParticle q)r.put("quadSize",q.getQuadSize(1));
        try{
            var sprite=(TextureAtlasSprite)field(p,"sprite");if(sprite!=null){r.put("sprite",sprite.contents().name().toString());r.put("atlas",sprite.atlasLocation().toString());}
        }catch(NoSuchFieldException ignored){r.put("spriteGap","not a texture-sheet particle");}
        var m=Particle.class.getDeclaredMethod("getLightColor",float.class);m.setAccessible(true);r.put("packedLight",m.invoke(p,1f));
        return r;
    }
    public static void spawn(ParticleOptions options,double x,double y,double z,double vx,double vy,double vz,Particle created){
        if(OUTPUT==null||failed||created==null||sequence>=2048||rows>=16384)return;
        try{
            if(!inFixture(x,y,z))return;
            Minecraft mc=Minecraft.getInstance();if(mc.level==null)return;
            int id=++sequence;tracks.put(created,new Track(id,-1));
            var r=new LinkedHashMap<String,Object>();r.put("kind","spawn");r.put("id",id);r.put("sourceGameTime",mc.level.getGameTime());
            r.put("particleType",BuiltInRegistries.PARTICLE_TYPE.getKey(options.getType()).toString());
            r.put("providerClass",created.getClass().getName());r.put("renderType",created.getRenderType().toString());r.put("requestPos",List.of(x,y,z));r.put("requestArgs",List.of(vx,vy,vz));
            var encoded=ParticleTypes.CODEC.encodeStart(RegistryOps.create(JsonOps.INSTANCE,mc.level.registryAccess()),options);
            encoded.result().ifPresentOrElse(o->r.put("originalOptions",o),()->r.put("optionsGap",encoded.toString()));
            r.put("sourceCallers",StackWalker.getInstance().walk(st->st.skip(2).limit(10).map(f->f.getClassName()+"#"+f.getMethodName()).toList()));
            r.put("state",state(created));write(r);
        }catch(Exception|LinkageError gap){failed=true;org.slf4j.LoggerFactory.getLogger("cimscene").warn("Native world particle observation stopped",gap);}
    }
    static void frame(Minecraft mc){
        if(OUTPUT==null||failed||rows>=16384||mc.level==null)return;
        try{
            var it=tracks.entrySet().iterator();
            while(it.hasNext()){
                var e=it.next();var p=e.getKey();var t=e.getValue();
                if(!p.isAlive()){it.remove();continue;}
                int age=(Integer)field(p,"age");if(age==t.age())continue;
                e.setValue(new Track(t.id(),age));write(new LinkedHashMap<>(Map.of("kind","age","id",t.id(),"sourceGameTime",mc.level.getGameTime(),"state",state(p))));
            }
        }catch(Exception|LinkageError gap){failed=true;org.slf4j.LoggerFactory.getLogger("cimscene").warn("Native particle age observation stopped",gap);}
    }
}
