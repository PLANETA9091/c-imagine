package dev.cim.rendercapture.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.instance.InstanceHandle;
import dev.engine_room.flywheel.api.instance.InstanceType;
import dev.engine_room.flywheel.api.instance.Instancer;
import dev.engine_room.flywheel.api.instance.InstancerProvider;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.api.visualization.VisualEmbedding;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.api.visualization.VisualizerRegistry;
import dev.engine_room.flywheel.api.visualization.BlockEntityVisualizer;
import dev.engine_room.flywheel.lib.model.Models;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Records what Flywheel draws for a block entity whose visual Flywheel takes over: the visual class, each instancer
 * (the Model it draws, named by the PartialModel or BlockState it came from when that is known, else by its mesh
 * fingerprint), and every instance's own fields (rotation axis, pivot, speed, transform), read by reflection so no
 * mod is named here. The visual is built by the registered BlockEntityVisualizer with this class as its
 * VisualizationContext, the same call Flywheel makes; nothing is rendered.
 */
final class FlywheelLinks {

    private FlywheelLinks() {
    }

    /** Recording context: each instancer keeps its instances; createEmbedding is unsupported (not used by visuals here). */
    static final class Ctx implements VisualizationContext {
        final Provider provider = new Provider();

        @Override
        public InstancerProvider instancerProvider() {
            return provider;
        }

        @Override
        public Vec3i renderOrigin() {
            return BlockPos.ZERO;
        }

        @Override
        public VisualEmbedding createEmbedding(Vec3i origin) {
            throw new UnsupportedOperationException("createEmbedding not recorded");
        }
    }

    static final class Provider implements InstancerProvider {
        final Map<Model, Rec<?>> byModel = new IdentityHashMap<>();
        final List<Rec<?>> all = new ArrayList<>();

        @Override
        @SuppressWarnings("unchecked")
        public <I extends Instance> Instancer<I> instancer(InstanceType<I> type, Model model, int initialCapacity) {
            Rec<?> r = byModel.get(model);
            if (r == null) {
                r = new Rec<>(type, model);
                byModel.put(model, r);
                all.add(r);
            }
            return (Instancer<I>) r;
        }
    }

    static final class Rec<I extends Instance> implements Instancer<I> {
        final InstanceType<I> type;
        final Model model;
        final List<I> instances = new ArrayList<>();

        Rec(InstanceType<I> type, Model model) {
            this.type = type;
            this.model = model;
        }

        @Override
        public I createInstance() {
            I instance = type.create(new InstanceHandle() {
                @Override
                public void setChanged() {
                }

                @Override
                public void setDeleted() {
                }

                @Override
                public void setVisible(boolean visible) {
                }

                @Override
                public boolean isVisible() {
                    return true;
                }
            });
            instances.add(instance);
            return instance;
        }

        @Override
        public void stealInstance(I instance) {
            throw new UnsupportedOperationException("stealInstance not recorded");
        }
    }

    /**
     * The link record of one block entity, or null when no visualizer is registered for its type. Keys: visualizer,
     * visual_class, block_state, instancers (model, instance_type, instance_count, instances with fields), error.
     */
    @SuppressWarnings("unchecked")
    static <T extends BlockEntity> JsonObject record(T be, BlockState state) {
        JsonObject out = new JsonObject();
        out.addProperty("block_state", state.toString());
        out.add("block_pos", vecOf(be.getBlockPos().getX(), be.getBlockPos().getY(), be.getBlockPos().getZ()));
        BlockEntityVisualizer<? super T> vis = VisualizerRegistry.getVisualizer((BlockEntityType<T>) be.getType());
        if (vis == null) {
            return null;
        }
        out.addProperty("visualizer", vis.getClass().getName());
        Ctx ctx = new Ctx();
        try {
            Object visual = vis.createVisual(ctx, be, 0f);
            out.addProperty("visual_class", visual == null ? "null" : visual.getClass().getName());
        } catch (Throwable t) {
            out.addProperty("error", t.getClass().getName() + ": " + t.getMessage());
        }
        Names names = Names.build();
        JsonArray arr = new JsonArray();
        for (Rec<?> r : ctx.provider.all) {
            JsonObject o = new JsonObject();
            o.add("model", names.describe(r.model));
            o.addProperty("instance_type", r.type.getClass().getName());
            o.addProperty("instance_count", r.instances.size());
            JsonArray inst = new JsonArray();
            for (Object i : r.instances) {
                inst.add(fields(i));
            }
            o.add("instances", inst);
            arr.add(o);
        }
        out.add("instancers", arr);
        return out;
    }

    private static JsonArray vecOf(double x, double y, double z) {
        JsonArray a = new JsonArray();
        a.add(x);
        a.add(y);
        a.add(z);
        return a;
    }

    /** Model identities known at record time: PartialModels by resource id (the registry is read by reflection). */
    static final class Names {
        private final Map<Model, String> partial = new IdentityHashMap<>();
        private String registryError;

        static Names build() {
            Names n = new Names();
            try {
                Field all = PartialModel.class.getDeclaredField("ALL");
                all.setAccessible(true);
                for (Map.Entry<?, ?> en : ((Map<?, ?>) all.get(null)).entrySet()) {
                    PartialModel pm = (PartialModel) en.getValue();
                    n.partial.put(Models.partial(pm), String.valueOf(en.getKey()));
                }
            } catch (Throwable t) {
                n.registryError = t.getClass().getName() + ": " + t.getMessage();
            }
            return n;
        }

        JsonObject describe(Model m) {
            JsonObject j = new JsonObject();
            String id = partial.get(m);
            if (id != null) {
                j.addProperty("partial_model", id);
            }
            if (registryError != null) {
                j.addProperty("registry_error", registryError);
            }
            j.addProperty("model_class", m.getClass().getName());
            j.addProperty("mesh_count", m.meshes().size());
            j.add("bounding_sphere", vec(m.boundingSphere()));
            return j;
        }

        private static JsonArray vec(org.joml.Vector4fc v) {
            JsonArray a = new JsonArray();
            a.add(v.x());
            a.add(v.y());
            a.add(v.z());
            a.add(v.w());
            return a;
        }
    }

    /** The instance's own non-static fields (declared on the class chain), as text. */
    static JsonObject fields(Object instance) {
        JsonObject j = new JsonObject();
        for (Class<?> c = instance.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) {
                    continue;
                }
                try {
                    f.setAccessible(true);
                    Object v = f.get(instance);
                    if (v == null) {
                        j.add(f.getName(), null);
                    } else if (v instanceof Number || v instanceof Boolean || v instanceof String || v instanceof Enum<?>) {
                        j.addProperty(f.getName(), String.valueOf(v));
                    } else if (v.getClass().isArray()) {
                        continue;
                    } else {
                        j.addProperty(f.getName(), String.valueOf(v));
                    }
                } catch (Throwable t) {
                    j.addProperty(f.getName(), "inaccessible");
                }
            }
        }
        return j;
    }
}
