package dev.cim.renderflywheel;

import com.simibubi.create.AllPartialModels;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.content.kinetics.base.RotatingInstance;
import com.simibubi.create.content.kinetics.base.SingleAxisRotatingVisual;
import com.simibubi.create.content.kinetics.simpleRelays.ShaftBlock;
import dev.engine_room.flywheel.api.model.Model;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

/** Builds a Create shaft block entity and its SingleAxisRotatingVisual, and reads the recorded instances. */
public final class ShaftScene {

    private ShaftScene() {}

    /** Field names for {@link #snapshot}, in order. Floats are compared by raw bits. */
    public static final String[] FIELDS = {
        "axisX", "axisY", "axisZ", "x", "y", "z", "rotationalSpeed", "rotationOffset",
        "rotX", "rotY", "rotZ", "rotW", "red", "green", "blue", "alpha", "light", "overlay"
    };

    private static final ShaftBlock SHAFT = Stubs.unfrozenBlockRegistry(() -> new ShaftBlock(BlockBehaviour.Properties.of()));

    /**
     * An unregistered BlockEntityType that accepts the shaft block. Create registers its own type in
     * its mod constructor, which this harness does not run. BlockEntity's constructor needs a type
     * that accepts its state (stub: no datafixer, no registry entry).
     */
    private static final BlockEntityType<KineticBlockEntity> TYPE = Stubs.unfrozenBlockEntityTypeRegistry(
        () -> BlockEntityType.Builder.<KineticBlockEntity>of((pos, state) -> null, SHAFT).build(null));

    public static KineticBlockEntity shaft(BlockPos pos, Direction.Axis axis, float speed) {
        BlockState state = SHAFT.defaultBlockState().setValue(RotatedPillarKineticBlock.AXIS, axis);
        KineticBlockEntity be = new KineticBlockEntity(TYPE, pos, state);
        be.setSpeed(speed);
        return be;
    }

    /**
     * The shaft visual. Same constructor that SingleAxisRotatingVisual.shaft() calls, with a placeholder
     * Model in place of Models.partial(AllPartialModels.SHAFT) (see StubModel).
     */
    public static SingleAxisRotatingVisual<KineticBlockEntity> visual(RecordingContext ctx, KineticBlockEntity be, float partialTick) {
        return new SingleAxisRotatingVisual<>(ctx, be, partialTick, StubModel.shaft());
    }

    public static Model shaftModel() {
        return StubModel.shaft();
    }

    /** Reads every CPU-side field of a RotatingInstance. Returns raw bits so comparisons are exact. */
    public static long[] snapshot(RotatingInstance r) {
        return new long[] {
            r.rotationAxisX, r.rotationAxisY, r.rotationAxisZ,
            Float.floatToRawIntBits(r.x) & 0xffffffffL,
            Float.floatToRawIntBits(r.y) & 0xffffffffL,
            Float.floatToRawIntBits(r.z) & 0xffffffffL,
            Float.floatToRawIntBits(r.rotationalSpeed) & 0xffffffffL,
            Float.floatToRawIntBits(r.rotationOffset) & 0xffffffffL,
            Float.floatToRawIntBits(r.rotation.x) & 0xffffffffL,
            Float.floatToRawIntBits(r.rotation.y) & 0xffffffffL,
            Float.floatToRawIntBits(r.rotation.z) & 0xffffffffL,
            Float.floatToRawIntBits(r.rotation.w) & 0xffffffffL,
            r.red, r.green, r.blue, r.alpha,
            r.light, r.overlay
        };
    }

    /** Number of fields that differ between two snapshots. */
    public static int changedFields(long[] a, long[] b) {
        int n = 0;
        for (int i = 0; i < a.length; i++) {
            if (a[i] != b[i]) {
                n++;
            }
        }
        return n;
    }

    /** Maps each recorded PartialModel's Model identity to its ResourceLocation, for the instancer names. */
    public static String modelName(RecordingContext.RecordingInstancerProvider provider, Model model) {
        return model instanceof StubModel m ? m.name : "unknown-model";
    }
}
