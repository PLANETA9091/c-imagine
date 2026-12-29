package dev.cim.f2v;

import com.google.gson.JsonObject;

/** The server-side step of {@link CarrierComponents}: puts the mapped 26.3 components on a Paper carrier. */
final class CarrierApply {

    private CarrierApply() {
    }

    /**
     * Applies the component map to a carrier's stack and returns the result: the stack with the 26.3
     * components on it, or the stack itself when there are none or the server refuses them (logged).
     * Reflective like the other NMS helpers in the plugin: the components are decoded by the server's own
     * codecs with the server's registries, so tags and holders resolve.
     */
    public static org.bukkit.inventory.ItemStack apply(org.bukkit.inventory.ItemStack stack, String layerJson) {
        JsonObject components = CarrierComponents.map(layerJson);
        if (stack == null || components.size() == 0) {
            return stack;
        }
        try {
            Class<?> craft = Class.forName("org.bukkit.craftbukkit.inventory.CraftItemStack");
            Class<?> nmsStack = Class.forName("net.minecraft.world.item.ItemStack");
            Class<?> patchCls = Class.forName("net.minecraft.core.component.DataComponentPatch");
            Object ops = registryOps();
            Object codec = patchCls.getField("CODEC").get(null);
            Class<?> dynamicOps = Class.forName("com.mojang.serialization.DynamicOps");
            java.lang.reflect.Method parse = Class.forName("com.mojang.serialization.Codec").getMethod("parse", dynamicOps, Object.class);
            Object result = parse.invoke(codec, ops, components);
            Object patch = result.getClass().getMethod("getOrThrow").invoke(result);
            Object nms = craft.getMethod("asNMSCopy", org.bukkit.inventory.ItemStack.class).invoke(null, stack);
            nmsStack.getMethod("applyComponents", patchCls).invoke(nms, patch);
            org.bukkit.inventory.ItemStack copied=copyBack(craft,nmsStack,nms);
            if(Boolean.getBoolean("cim.nativeCarrierComponentsProof")&&org.bukkit.Bukkit.getServer().getPort()==25587){
                // Private real-world receipt only: original native patch, independent
                // Bukkit wrapper handle, exact NMS item/component/count comparison.
                Object handle=craft.getField("handle").get(copied);
                boolean independentlyOwned=handle!=nms;
                boolean exact=(boolean)nmsStack.getMethod("matches",nmsStack,nmsStack).invoke(null,nms,handle);
                if(!independentlyOwned||!exact)throw new IllegalStateException("native component copy proof failed");
                java.util.logging.Logger.getLogger("c-imagine").info("[cim-native-carrier-copy-proof] actual mapped components="+components.keySet()+" exact="+exact+" independent="+independentlyOwned);
            }
            return copied;
        } catch (Throwable t) {
            java.util.logging.Logger.getLogger("c-imagine").warning(
                    "[cim] carrier components refused: " + (t.getCause() != null ? t.getCause() : t));
            return stack;
        }
    }

    /** Native 26.3 changed the input signature to ItemInstance, which
     * ItemStack implements. Prefer the actual public asBukkitCopy method
     * accepting this stack, never a mirror. Pin once to avoid repeated
     * reflective exceptions/log I/O on every inventory update. */
    private static volatile java.lang.reflect.Method COPY_BACK;
    static java.lang.reflect.Method resolveCopyBack(Class<?> craft,Class<?> nmsStack)throws ReflectiveOperationException{
        var candidates=new java.util.ArrayList<java.lang.reflect.Method>();
        var canonical=new java.util.ArrayList<java.lang.reflect.Method>();
        for(var m:craft.getMethods()){
            var p=m.getParameterTypes();
            if(!java.lang.reflect.Modifier.isStatic(m.getModifiers())||p.length!=1
                    ||!p[0].isAssignableFrom(nmsStack)||!org.bukkit.inventory.ItemStack.class.isAssignableFrom(m.getReturnType()))continue;
            if(m.getName().equals("asBukkitCopy"))canonical.add(m);
            if(m.getName().toLowerCase(java.util.Locale.ROOT).contains("copy"))candidates.add(m);
        }
        var preferred=canonical.isEmpty()?candidates:canonical;
        var exact=preferred.stream().filter(m->m.getParameterTypes()[0]==nmsStack).toList();
        if(exact.size()==1)return exact.getFirst();
        if(preferred.size()==1)return preferred.getFirst();
        throw new NoSuchMethodException("ambiguous or missing native copy-back: "+preferred);
    }
    private static org.bukkit.inventory.ItemStack copyBack(Class<?> craft,Class<?> nmsStack,Object nms)throws Exception{
        var pinned=COPY_BACK;
        if(pinned==null){
            pinned=resolveCopyBack(craft,nmsStack);COPY_BACK=pinned;
            java.util.logging.Logger.getLogger("c-imagine").info("[cim] carrier copy-back pinned: "+pinned);
        }
        return (org.bukkit.inventory.ItemStack)pinned.invoke(null,nms);
    }

    /** Registry-aware JSON ops of the running server (holders and tags resolve), as EnchantRegistry builds them. */
    private static Object registryOps() throws Exception {
        org.bukkit.Server bukkit = org.bukkit.Bukkit.getServer();
        Object server = bukkit.getClass().getMethod("getServer").invoke(bukkit);
        Object access = server.getClass().getMethod("registryAccess").invoke(server);
        Class<?> jsonOps = Class.forName("com.mojang.serialization.JsonOps");
        Object json = jsonOps.getField("INSTANCE").get(null);
        Class<?> registryOpsCls = Class.forName("net.minecraft.resources.RegistryOps");
        Class<?> provider = Class.forName("net.minecraft.core.HolderLookup$Provider");
        return registryOpsCls.getMethod("create", Class.forName("com.mojang.serialization.DynamicOps"), provider)
                .invoke(null, json, access);
    }
}
