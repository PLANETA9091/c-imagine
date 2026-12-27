package dev.cim.f2v;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;

/**
 * Explicit isolated visual-liveness pilot for a real captured Create shaft.
 * Speed comes from the source test receipt, never inferred from screenshots.
 * The native client phase clock and moving directional shade are not yet
 * synchronized. This is not a gameplay/automatic bridge implementation.
 */
final class NativeKineticProbe {
    static final String FLAG = "cim.f2v.kineticProbe";
    static final String CAPTURE = "create:shaft[axis=x,waterlogged=false]#qf8d0a3175db61654";
    static final String NORMAL_HASH = "cim.f2v.kineticNativeNormalHash";
    static final String STATE = "create:shaft[axis=x,waterlogged=false]";

    static String capture() {
        String hash=System.getProperty(NORMAL_HASH);
        if(hash==null)return CAPTURE;
        if(!hash.matches("[0-9a-f]{16}"))throw new IllegalArgumentException("invalid native normal capture hash");
        return STATE+"#q"+hash;
    }

    static boolean usesNativeNormals(String state,String hash) {
        String expected=System.getProperty(NORMAL_HASH);
        String bare=GalleryPack.galleryLookupKey(state).split("#",2)[0];
        String motor=System.getProperty(NativeKineticFixture.MOTOR_HASH);
        return (expected!=null && expected.matches("[0-9a-f]{16}") && expected.equals(hash) && bare.equals(STATE))
                || (motor!=null && motor.matches("[0-9a-f]{16}") && motor.equals(hash) && bare.equals(NativeKineticFixture.MOTOR_STATE));
    }

    private final GalleryPlugin plugin;
    private ItemDisplay display;
    private BukkitTask task;
    private long tick;
    private float rpm;
    private long lastSetTick;
    private double lastAngle = Double.NaN;
    private Quaternionf lastRotation;

    NativeKineticProbe(GalleryPlugin plugin) { this.plugin = plugin; }

    /** Source KineticBlockEntityRenderer: renderTime * speed * 3 / 10 % 360. */
    static double deltaDegrees(long tick, double rpm) {
        if (!Double.isFinite(rpm) || Math.abs(rpm)>256 || tick<0) throw new IllegalArgumentException("probe clock outside supported scope");
        return (tick * rpm * 3.0 / 10.0) % 360.0;
    }

    /** Spawn in the exact source fixture coordinates, with native mesh pivot. */
    void spawn(GalleryPack.Resolved row) {
        stop();
        if (!capture().equals(GalleryPack.galleryLookupKey(row.stateId())) || row.lightBlock()<0 || row.lightSky()<0) {
            throw new IllegalArgumentException("native fixture capture missing");
        }
        var world=plugin.getServer().getWorlds().get(0);
        // Entity origin is the physical cell centre; ItemDisplay's own π
        // yaw is canceled by the model transform. Rotation deltas then act
        // around the shaft's real X axis through the block centre.
        Location pos=new Location(world,32.5,-56.5,9.5);
        ItemStack stack=new ItemStack(Material.PAPER);
        stack.editMeta(meta -> {
            CustomModelDataComponent cmd=meta.getCustomModelDataComponent();
            cmd.setFloats(List.of(row.cmd()));
            meta.setCustomModelDataComponent(cmd);
        });
        display=world.spawn(pos,ItemDisplay.class,e -> {
            e.setItemStack(stack);
            e.setBillboard(Display.Billboard.FIXED);
            e.addScoreboardTag("cimgal");
            e.setBrightness(new Display.Brightness(row.lightBlock(),row.lightSky()));
            e.setInterpolationDuration(1);
        });
        tick=0;lastSetTick=0;rpm=0;lastAngle=Double.NaN;lastRotation=null;
        display.setInterpolationDuration(0);
        apply(0);
        task=plugin.getServer().getScheduler().runTaskTimer(plugin,()->{
            if (display==null || !display.isValid()) {stop();return;}
            tick++;
            double angle=deltaDegrees(tick,rpm);
            apply(angle);
            if(tick%20==0)plugin.getLogger().info("native-kinetic-probe t="+tick+" rpm="+rpm+" delta="+angle+" sampleAge="+(tick-lastSetTick));
        },1L,1L);
    }

    void speed(float sample) {
        if(display==null || !display.isValid())throw new IllegalStateException("spawn native probe first");
        deltaDegrees(tick,sample);
        rpm=sample;lastSetTick=tick;
        // A stopped source snaps back to its position offset (the source
        // formula multiplies renderTime by zero). Publish a single final
        // matrix with no client interpolation; do not re-arm it every tick.
        display.setInterpolationDuration(sample==0 ? 0 : 1);
        lastAngle=Double.NaN;
        apply(deltaDegrees(tick,rpm));
        plugin.getLogger().info("native-kinetic-probe source-speed="+rpm+" t="+tick);
    }

    private void apply(double degrees) {
        // Source capture already contains 22.5-degree stationary offset at
        // matching Y/Z parity. Only the time-varying rotation is added.
        if (Double.compare(degrees,lastAngle)==0) return;
        Quaternionf rotation=new Quaternionf().rotateX((float)Math.toRadians(degrees)).rotateY((float)Math.PI);
        // Keep a continuous quaternion hemisphere across the native 360°
        // modular angle wrap. q and -q denote identical rigid geometry.
        if (lastRotation!=null && lastRotation.dot(rotation)<0) {
            rotation.set(-rotation.x,-rotation.y,-rotation.z,-rotation.w);
        }
        display.setTransformation(new Transformation(new Vector3f(),rotation,new Vector3f(1,1,1),new Quaternionf()));
        display.setInterpolationDelay(0);
        lastAngle=degrees;
        lastRotation=new Quaternionf(rotation);
    }

    void stop() {
        if(task!=null){task.cancel();task=null;}
        if(display!=null){display.remove();display=null;}
        rpm=0;
    }
}
