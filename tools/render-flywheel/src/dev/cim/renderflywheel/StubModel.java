package dev.cim.renderflywheel;

import com.simibubi.create.AllPartialModels;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.joml.Vector4f;
import org.joml.Vector4fc;

/**
 * Placeholder Flywheel Model for a PartialModel. Stub: Models.partial() bakes the PartialModel through
 * BakedModelBufferer, which needs Minecraft.getInstance().getBlockRenderer() (null here, no client).
 * So the mesh list is empty and the bounding sphere is a unit sphere. The identity and the location
 * are real. The static mesh is not captured in Stage 4.
 */
public final class StubModel implements Model {

    private static final Map<PartialModel, StubModel> CACHE = new HashMap<>();

    public final String name;

    private StubModel(String name) {
        this.name = name;
    }

    public static synchronized StubModel of(PartialModel partial) {
        return CACHE.computeIfAbsent(partial, p -> new StubModel(p.modelLocation().toString()));
    }

    public static StubModel shaft() {
        return of(AllPartialModels.SHAFT);
    }

    @Override
    public List<ConfiguredMesh> meshes() {
        return List.of();
    }

    @Override
    public Vector4fc boundingSphere() {
        return new Vector4f(0, 0, 0, 1);
    }

    @Override
    public String toString() {
        return "StubModel(" + name + ")";
    }
}
