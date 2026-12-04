package dev.cim.rendercapture;

import java.lang.reflect.Field;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Unit;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * A Minecraft singleton with no constructor run, so that client code which reads
 * {@code Minecraft.getInstance()} still works without a window.
 *
 * <p>Needed by NeoForge's {@code ObjLoader} (its constructor reads {@code getResourceManager()}) and by
 * Flywheel's {@code PartialModel.get()} path. The shell is allocated with {@code Unsafe.allocateInstance},
 * so no field is initialised except the ones set here. Only {@code resourceManager} is set; any other
 * Minecraft accessor returns null, and a caller that needs one fails loudly with an NPE.
 */
public final class HeadlessMinecraftShell {

    private static Minecraft shell;

    private HeadlessMinecraftShell() {}

    /**
     * Builds a ReloadableResourceManager over the packs (the resource manager Minecraft itself uses),
     * and makes it the resource manager of the Minecraft shell.
     */
    public static synchronized ReloadableResourceManager install(List<PackResources> packs) throws Exception {
        if (shell != null) {
            return (ReloadableResourceManager) shell.getResourceManager();
        }
        Executor exec = Runnable::run;
        ReloadableResourceManager rrm = new ReloadableResourceManager(PackType.CLIENT_RESOURCES);
        rrm.createReload(exec, exec, CompletableFuture.completedFuture(Unit.INSTANCE), packs).done().join();

        Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        sun.misc.Unsafe unsafe = (sun.misc.Unsafe) unsafeField.get(null);
        Minecraft mc = (Minecraft) unsafe.allocateInstance(Minecraft.class);

        Field rm = Minecraft.class.getDeclaredField("resourceManager");
        rm.setAccessible(true);
        rm.set(mc, rrm);

        Field instance = Minecraft.class.getDeclaredField("instance");
        instance.setAccessible(true);
        instance.set(null, mc);
        shell = mc;
        return rrm;
    }

    /**
     * A level for block entities to hang off, allocated without its constructor (a ClientLevel needs a
     * connection and a chunk source). A BlockEntity is "invalid" to its renderer while it has no level
     * (SafeBlockEntityRenderer.isInvalid is {@code !hasLevel() || wrong block}), so a non-null level is
     * needed for render() to run. Only the identity of the level is used by the kinetic path.
     */
    public static net.minecraft.client.multiplayer.ClientLevel levelShell() throws Exception {
        net.minecraft.client.multiplayer.ClientLevel level = allocate(net.minecraft.client.multiplayer.ClientLevel.class);
        // Level.tickRateManager() is read for the speed check; a default manager is not frozen and runs at 20 TPS.
        setField(level, "tickRateManager", new net.minecraft.world.TickRateManager());
        return level;
    }

    /** Allocates a class without its constructor (sun.misc.Unsafe.allocateInstance). */
    public static <T> T allocate(Class<T> type) throws Exception {
        Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        sun.misc.Unsafe unsafe = (sun.misc.Unsafe) unsafeField.get(null);
        return type.cast(unsafe.allocateInstance(type));
    }

    /** Sets one field of a shell object, by name, through reflection (final instance fields included). */
    public static void setField(Object target, String name, Object value) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }

    /** The Minecraft shell, or null before install(). */
    public static Minecraft minecraft() {
        return shell;
    }

    /**
     * Options with only the option values the kinetic path reads. Options' constructor reads and writes
     * options.txt and needs a window, so it is allocated, and each OptionInstance is set to a constant.
     */
    public static net.minecraft.client.Options options(boolean ambientOcclusion) throws Exception {
        net.minecraft.client.Options opts = allocate(net.minecraft.client.Options.class);
        setField(opts, "ambientOcclusion", constantOption(ambientOcclusion));
        setField(minecraft(), "options", opts);
        return opts;
    }

    static net.minecraft.client.OptionInstance<Boolean> constantOption(boolean value) throws Exception {
        net.minecraft.client.OptionInstance<Boolean> option = allocate(net.minecraft.client.OptionInstance.class);
        setField(option, "value", value);
        setField(option, "initialValue", value);
        return option;
    }

    /**
     * The render clock (Minecraft.timer, a DeltaTracker.Timer). It is allocated with all fields zero, so
     * game time and partial tick are both 0 for every call. This is the clock that Create's
     * AnimationTickHolder reads for every kinetic angle, so a fixed value here makes the captured angle
     * the angle at tick 0. Time-driven capture (stage 3) must sample this clock at chosen times.
     */
    public static void fixedClock() throws Exception {
        net.minecraft.client.DeltaTracker.Timer timer = allocate(net.minecraft.client.DeltaTracker.Timer.class);
        setField(minecraft(), "timer", timer);
    }

    /**
     * The HUD (Minecraft.gui) with a debug overlay in the default state (F3 off). Create's kinetic debugger
     * reads the overlay on every kinetic render; the debug screen is off because every boolean of an
     * allocated object is false.
     */
    public static void hud() throws Exception {
        net.minecraft.client.gui.Gui gui = allocate(net.minecraft.client.gui.Gui.class);
        setField(gui, "debugOverlay", allocate(net.minecraft.client.gui.components.DebugScreenOverlay.class));
        setField(minecraft(), "gui", gui);
    }
}
