package dev.cim.rendercapture;

import java.net.URI;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * Builds a client ResourceManager from jar files, with no game directory, no pack repository and no
 * NeoForge mod loading. Each jar is opened as a zip file system and served as a PathPackResources pack,
 * in the order given (later packs override earlier ones, as in the game's pack stack).
 */
public final class HeadlessResources {

    private HeadlessResources() {}

    /**
     * Returns the resource manager and installs it as the Minecraft shell's resource manager (see
     * HeadlessMinecraftShell), so the same packs serve both the bake and Minecraft.getInstance().
     */
    public static ResourceManager fromJars(List<Path> jars) throws Exception {
        List<PackResources> packs = new ArrayList<>();
        for (Path jar : jars) {
            FileSystem zip = FileSystems.newFileSystem(URI.create("jar:" + jar.toUri()), Map.of());
            String name = jar.getFileName().toString();
            PackLocationInfo info = new PackLocationInfo(name, Component.literal(name), PackSource.DEFAULT, Optional.empty());
            packs.add(new PathPackResources(info, zip.getPath("/")));
        }
        return HeadlessMinecraftShell.install(packs);
    }
}
