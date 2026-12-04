package dev.cim.rendercapture;

import com.google.common.collect.ImmutableMap;
import java.lang.reflect.Field;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.neoforge.client.model.CompositeModel;
import net.neoforged.neoforge.client.model.geometry.GeometryLoaderManager;
import net.neoforged.neoforge.client.model.geometry.IGeometryLoader;
import net.neoforged.neoforge.client.model.obj.ObjLoader;

/**
 * NeoForge's built-in geometry loaders ({@code neoforge:obj}, {@code neoforge:composite}).
 *
 * <p>NeoForge registers them in a {@code ModelEvent.RegisterGeometryLoaders} handler on the mod bus, which
 * runs through FML's ModList. Headless, the ModList is empty, so the handler never runs and every model with a
 * "loader" key fails to deserialize. Create and BOP use only these two loaders in their models (43 obj and 7
 * composite files in the two jars), so this registers those two, with the same instances NeoForge uses.
 * The OBJ loader is a resource reload listener, so it gets the resource manager once.
 */
public final class HeadlessGeometryLoaders {

    private HeadlessGeometryLoaders() {}

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static synchronized void install(ResourceManager rm) throws ReflectiveOperationException {
        GeometryLoaderManager.init();
        ImmutableMap<ResourceLocation, IGeometryLoader<?>> loaders = ImmutableMap.of(
                ResourceLocation.parse("neoforge:obj"), (IGeometryLoader) ObjLoader.INSTANCE,
                ResourceLocation.parse("neoforge:composite"), (IGeometryLoader) CompositeModel.Loader.INSTANCE);
        Field map = GeometryLoaderManager.class.getDeclaredField("LOADERS");
        map.setAccessible(true);
        map.set(null, loaders);
        Field list = GeometryLoaderManager.class.getDeclaredField("LOADER_LIST");
        list.setAccessible(true);
        list.set(null, "neoforge:composite, neoforge:obj");
        ObjLoader.INSTANCE.onResourceManagerReload(rm);
    }
}
