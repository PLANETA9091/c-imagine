package dev.cim.rendercapture;

import com.electronwill.nightconfig.core.CommentedConfig;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.file.Path;
import net.neoforged.fml.config.IConfigSpec;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForgeConfig;

/**
 * Loads NeoForge's own client, common and server config specs with their default values, in memory.
 *
 * <p>NeoForge's ModConfigSpec.ConfigValue.get() throws "Cannot get config value before config is loaded"
 * until a config is accepted. The config file is normally read when FML loads the mod's configs, which does
 * not run headless. Each spec gets an in-memory config, filled with defaults by {@code correct}, and the
 * spec accepts it. Nothing is written to disk (save is a no-op).
 */
public final class HeadlessNeoForgeConfig {

    private HeadlessNeoForgeConfig() {}

    public static void loadDefaults() throws ReflectiveOperationException {
        for (String name : new String[] {"clientSpec", "commonSpec", "serverSpec"}) {
            Field f = NeoForgeConfig.class.getDeclaredField(name);
            f.setAccessible(true);
            ModConfigSpec spec = (ModConfigSpec) f.get(null);
            CommentedConfig config = CommentedConfig.inMemory();
            spec.correct(config);
            // ILoadedConfig is sealed; its only permitted implementation is FML's LoadedConfig record, built here
            // with no file and no ModConfig. Its save() is never called on this path.
            Class<?> loadedConfig = Class.forName("net.neoforged.fml.config.LoadedConfig");
            Constructor<?> ctor = loadedConfig.getDeclaredConstructor(CommentedConfig.class, Path.class, ModConfig.class);
            ctor.setAccessible(true);
            IConfigSpec.ILoadedConfig loaded = (IConfigSpec.ILoadedConfig) ctor.newInstance(config, null, null);
            spec.acceptConfig(loaded);
        }
    }
}
