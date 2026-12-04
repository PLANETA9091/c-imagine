package dev.cim.renderflywheel;

import dev.engine_room.flywheel.api.instance.Instance;
import dev.engine_room.flywheel.api.instance.InstanceHandle;
import dev.engine_room.flywheel.api.instance.InstanceType;
import dev.engine_room.flywheel.api.instance.Instancer;
import dev.engine_room.flywheel.api.instance.InstancerProvider;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.api.visualization.VisualEmbedding;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;

/**
 * A VisualizationContext that records instancing and does no rendering. Our own implementation of
 * Flywheel's API interfaces. Each instancer keeps the instances it created and their handles, so the
 * harness can read every instance's CPU-side fields after each update.
 */
public final class RecordingContext implements VisualizationContext {

    private final RecordingInstancerProvider provider = new RecordingInstancerProvider();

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
        // Not used by the shaft or cogwheel visuals. Fail loudly if a visual starts to use it.
        throw new UnsupportedOperationException("createEmbedding: not supported by the recording context");
    }

    public RecordingInstancerProvider provider() {
        return provider;
    }

    public static final class RecordingInstancerProvider implements InstancerProvider {

        private final Map<Model, RecordingInstancer<?>> byModel = new IdentityHashMap<>();
        private final List<RecordingInstancer<?>> all = new ArrayList<>();

        @Override
        @SuppressWarnings("unchecked")
        public <I extends Instance> Instancer<I> instancer(InstanceType<I> type, Model model, int initialCapacity) {
            RecordingInstancer<?> existing = byModel.get(model);
            if (existing != null) {
                if (existing.type != type) {
                    throw new IllegalStateException("same model, different instance type");
                }
                return (Instancer<I>) existing;
            }
            RecordingInstancer<I> created = new RecordingInstancer<>(type, model);
            byModel.put(model, created);
            all.add(created);
            return created;
        }

        public List<RecordingInstancer<?>> instancers() {
            return all;
        }

        public RecordingInstancer<?> instancerFor(Model model) {
            return byModel.get(model);
        }
    }

    public static final class RecordingInstancer<I extends Instance> implements Instancer<I> {

        public final InstanceType<I> type;
        public final Model model;
        public final List<I> instances = new ArrayList<>();
        public final List<RecordingHandle> handles = new ArrayList<>();

        RecordingInstancer(InstanceType<I> type, Model model) {
            this.type = type;
            this.model = model;
        }

        @Override
        public I createInstance() {
            RecordingHandle handle = new RecordingHandle();
            I instance = type.create(handle);
            instances.add(instance);
            handles.add(handle);
            return instance;
        }

        @Override
        public void stealInstance(I instance) {
            throw new UnsupportedOperationException("stealInstance: not used by the harness");
        }
    }

    /** Counts writes. A real backend would upload on each change. Here the count is the measurement. */
    public static final class RecordingHandle implements InstanceHandle {

        public long changes;
        public boolean deleted;
        private boolean visible = true;

        @Override
        public void setChanged() {
            changes++;
        }

        @Override
        public void setDeleted() {
            deleted = true;
        }

        @Override
        public void setVisible(boolean visible) {
            this.visible = visible;
        }

        @Override
        public boolean isVisible() {
            return visible;
        }
    }
}
