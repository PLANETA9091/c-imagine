package dev.cim.renderflywheel;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.RotatingInstance;
import com.simibubi.create.content.kinetics.base.SingleAxisRotatingVisual;
import dev.cim.renderflywheel.RecordingContext.RecordingHandle;
import dev.cim.renderflywheel.RecordingContext.RecordingInstancer;
import dev.engine_room.flywheel.api.model.Model;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import java.util.Locale;
import org.joml.Vector3f;

/**
 * Stage 4 check. One Create shaft visual, a recording context, no GL.
 * Prints PASS/FAIL lines and exits 1 on any failure.
 */
public final class Check {

    private static int failures;
    private static int checks;

    private Check() {}

    static void check(String name, boolean ok, String detail) {
        checks++;
        if (!ok) {
            failures++;
        }
        System.out.println((ok ? "PASS " : "FAIL ") + name + " : " + detail);
    }

    static String fmt(double... v) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < v.length; i++) {
            sb.append(i == 0 ? "" : ", ").append(String.format("%.9f", v[i]));
        }
        return sb.append("]").toString();
    }

    static String shaftName(RecordingContext ctx) {
        return ShaftScene.modelName(ctx.provider(), ShaftScene.shaftModel());
    }

    static void writeFile(String name, String text) {
        String dir = System.getenv().getOrDefault("HARNESS_OUT", "build");
        try {
            java.nio.file.Path p = java.nio.file.Path.of(dir, name);
            java.nio.file.Files.createDirectories(p.getParent());
            java.nio.file.Files.writeString(p, text);
            System.out.println("WROTE " + p.toAbsolutePath());
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static double[] vec(Vector3f v) {
        return new double[] {v.x, v.y, v.z};
    }

    public static void main(String[] args) {
        Locale.setDefault(Locale.ROOT);
        long t0 = System.nanoTime();
        HeadlessBoot.boot();
        System.out.printf("boot_ms %.1f%n", (System.nanoTime() - t0) / 1e6);

        RecordingContext ctx = new RecordingContext();
        KineticBlockEntity be = ShaftScene.shaft(new BlockPos(0, 64, 0), Direction.Axis.Y, 32f);
        SingleAxisRotatingVisual<KineticBlockEntity> visual = ShaftScene.visual(ctx, be, 0f);

        // B. Model identity: one instancer, the SHAFT PartialModel's Model.
        Model shaftModel = ShaftScene.shaftModel();
        RecordingInstancer<?> instancer = ctx.provider().instancerFor(shaftModel);
        check("instancer.count", ctx.provider().instancers().size() == 1,
            "instancers=" + ctx.provider().instancers().size());
        check("instancer.model", instancer != null, "model=" + ShaftScene.modelName(ctx.provider(), shaftModel));
        check("instancer.type", instancer != null && instancer.type == com.simibubi.create.foundation.render.AllInstanceTypes.ROTATING,
            "type=ROTATING");

        // C. Instance data at construction.
        check("instances.count", instancer.instances.size() == 1, "instances=" + instancer.instances.size());
        RotatingInstance r = (RotatingInstance) instancer.instances.get(0);
        long[] s0 = ShaftScene.snapshot(r);
        check("axis", r.rotationAxisX == 0 && r.rotationAxisY == 127 && r.rotationAxisZ == 0,
            "axis bytes=(" + r.rotationAxisX + "," + r.rotationAxisY + "," + r.rotationAxisZ + ") (127 = 1.0)");
        check("speed.stored", r.rotationalSpeed == 6.0f * 32f,
            "rotationalSpeed=" + r.rotationalSpeed + " deg/s, 6.0f*32 RPM");
        check("speed.physical", r.rotationalSpeed == Oracle.degPerSecond(32.0),
            "physical 360*32/60=" + Oracle.degPerSecond(32.0) + " deg/s");
        System.out.println("INFO rotationOffset=" + r.rotationOffset + " pos=(" + r.x + "," + r.y + "," + r.z + ")"
            + " rotQuat=(" + r.rotation.x + "," + r.rotation.y + "," + r.rotation.z + "," + r.rotation.w + ")"
            + " color=(" + (r.red & 0xff) + "," + (r.green & 0xff) + "," + (r.blue & 0xff) + "," + (r.alpha & 0xff) + ")"
            + " light=" + r.light + " overlay=" + r.overlay);

        // D. Oracle: the shader angle (offset + renderSeconds * speed) against the physical angle and Rodrigues.
        double[] vertex = {0.5, 0.25, -0.125};
        double[] axis = {0, 1, 0};
        double maxAngleErr = 0;
        double maxRodErr = 0;
        double maxJomlErr = 0;
        int[] ticksList = {0, 1, 20, 50, 333, 2400};
        for (int ticks : ticksList) {
            double pt = 0.5;
            double renderSeconds = (ticks + pt) / 20.0;
            double shaderDeg = r.rotationOffset + renderSeconds * r.rotationalSpeed;
            double oracleDeg = Oracle.expectedAngleDeg(32.0, r.rotationOffset, ticks + pt);
            maxAngleErr = Math.max(maxAngleErr, Math.abs(shaderDeg - oracleDeg));
            double[] glsl = Oracle.glslKinetic(vertex, axis, shaderDeg);
            double[] rod = Oracle.rodrigues(vertex, axis, oracleDeg);
            maxRodErr = Math.max(maxRodErr, Oracle.maxAbsDiff(glsl, rod));
        }
        check("oracle.angle", maxAngleErr < 1e-3, "max |shader - physical| deg = " + maxAngleErr);
        check("oracle.glsl-vs-rodrigues", maxRodErr < 1e-9, "max |glsl port - Rodrigues| = " + maxRodErr);

        // D2. Static orientation: the instance's quaternion, JOML's own transform vs the GLSL port.
        Vector3f jv = new Vector3f(0.3f, -0.4f, 0.2f);
        double[] portStatic = Oracle.rotateByQuaternion(new double[] {0.3, -0.4, 0.2},
            new double[] {r.rotation.x, r.rotation.y, r.rotation.z}, r.rotation.w);
        r.rotation.transform(jv);
        maxJomlErr = Oracle.maxAbsDiff(portStatic, vec(jv));
        check("oracle.static-quat-vs-joml", maxJomlErr < 1e-6, "max |port - JOML| = " + maxJomlErr);

        // E. Hand-computed literals (worked out by hand, not from code).
        // RPM 32, 50 ticks, offset 0: 32 RPM = 192 deg/s, 2.5 s, 480 deg = 120 deg.
        // Rotating (1,0,0) about +Y by 120 deg gives (cos120, 0, -sin120) = (-0.5, 0, -0.8660254).
        double[] lit1 = Oracle.rodrigues(new double[] {1, 0, 0}, new double[] {0, 1, 0}, Oracle.expectedAngleDeg(32, 0, 50));
        double[] lit1Glsl = Oracle.glslKinetic(new double[] {1, 0, 0}, new double[] {0, 1, 0}, 120.0);
        check("hand.literal.rpm32-50t", Math.abs(lit1[0] + 0.5) < 1e-12 && Math.abs(lit1[2] + 0.8660254037844386) < 1e-12
            && Math.abs(lit1Glsl[0] + 0.5) < 1e-12 && Math.abs(lit1Glsl[2] + 0.8660254037844386) < 1e-12,
            "rodrigues=" + fmt(lit1) + " glsl=" + fmt(lit1Glsl) + " expected (-0.5, 0, -0.8660254)");
        // RPM -16, 20 ticks (1 s): -96 deg. (0,0,1) about +Y by -96 deg gives (sin(-96), 0, cos(-96)).
        // sin(-96 deg) = -0.9945219, cos(-96 deg) = -0.1045285.
        double[] lit2 = Oracle.rodrigues(new double[] {0, 0, 1}, new double[] {0, 1, 0}, Oracle.expectedAngleDeg(-16, 0, 20));
        check("hand.literal.rpm-16-20t", Math.abs(lit2[0] + 0.9945219) < 1e-6 && Math.abs(lit2[2] + 0.1045285) < 1e-6,
            "rodrigues=" + fmt(lit2) + " expected (-0.9945219, 0, -0.1045285)");

        // F. Per-update behaviour: game ticks at 20 Hz, 4 render frames per tick. Create's visual calls
        // update(partialTick) every render frame. Count the writes and the changed fields.
        RecordingHandle h = (RecordingHandle) instancer.handles.get(0);
        long[] prev = s0;
        StringBuilder csv = new StringBuilder(
            "game_tick,partial_tick,render_seconds,changes_this_update,changed_fields,model,axis_x,axis_y,axis_z,pos_x,pos_y,pos_z,"
            + "rotational_speed_deg_s,rotation_offset_deg,rot_x,rot_y,rot_z,rot_w,red,green,blue,alpha,light,overlay\n");
        int steadyChangedTotal = 0;
        long steadyWrites = 0;
        int frames = 0;
        for (int tick = 0; tick < 6; tick++) {
            if (tick == 2) {
                be.setSpeed(64f);
            }
            if (tick == 4) {
                be.setSpeed(0f);
            }
            visual.tick(null);
            for (int f = 0; f < 4; f++) {
                long w0 = h.changes;
                visual.update(f / 4f);
                long[] now = ShaftScene.snapshot(r);
                int changed = ShaftScene.changedFields(prev, now);
                steadyWrites += h.changes - w0;
                csv.append(String.format(Locale.ROOT, "%d,%.2f,%.4f,%d,%d,%s,%d,%d,%d,%.1f,%.1f,%.1f,%.1f,%.3f,%.4f,%.4f,%.4f,%.4f,%d,%d,%d,%d,%d,%d%n",
                    tick, f / 4f, (tick + f / 4f) / 20.0, h.changes - w0, changed, shaftName(ctx),
                    r.rotationAxisX, r.rotationAxisY, r.rotationAxisZ, r.x, r.y, r.z,
                    r.rotationalSpeed, r.rotationOffset, r.rotation.x, r.rotation.y, r.rotation.z, r.rotation.w,
                    r.red & 0xff, r.green & 0xff, r.blue & 0xff, r.alpha & 0xff, r.light, r.overlay));
                String label = "frame tick=" + tick + " pt=" + f / 4f + " speed=" + be.getSpeed();
                if (tick == 2 && f == 0) {
                    check("update.speed-change", changed == 1 && now[6] == Float.floatToRawIntBits(384f),
                        label + " changedFields=" + changed + " (expect 1: rotationalSpeed=384)");
                } else if (tick == 4 && f == 0) {
                    check("update.speed-stop", changed == 1 && now[6] == 0L, label + " changedFields=" + changed + " (expect 1)");
                } else if (tick == 0 && f == 0) {
                    check("update.first", changed == 0, label + " changedFields=" + changed + " (same as construction)");
                } else {
                    steadyChangedTotal += changed;
                }
                prev = now;
                frames++;
            }
        }
        writeFile("frames.csv", csv.toString());
        check("update.steady-changes", steadyChangedTotal == 0, "changed fields over steady frames = " + steadyChangedTotal
            + " (frames=" + frames + ")");
        check("update.writes-per-frame", steadyWrites == frames, "setChanged calls = " + steadyWrites + " over " + frames
            + " update() calls (Create writes every frame)");

        // G. Derived display data and end-to-end comparison against the shader formula.
        // The frame loop ended at speed 0. Restore 32 RPM first, so the kinetic term is not trivially zero.
        be.setSpeed(32f);
        visual.update(0f);
        check("e2e.speed-restored", r.rotationalSpeed == 192.0f, "rotationalSpeed=" + r.rotationalSpeed + " (expect 192)");
        // Display data: model, axis, speed (deg/s), offset (deg), pivot, static quaternion.
        // Display runtime at time T (seconds): angle = offset + speed * T, rotate about the pivot.
        double[] pivot = {r.x + 0.5, r.y + 0.5, r.z + 0.5};
        double[] ax = {r.rotationAxisX / 127.0, r.rotationAxisY / 127.0, r.rotationAxisZ / 127.0};
        double maxE2E = 0;
        double[] times = {0.0, 0.05, 1.3, 7.77, 123.45};
        double[][] pts = {{0, 0, 0}, {1, 1, 1}, {0.25, 0.75, 0.5}, {0.9, 0.1, 0.4}};
        for (double T : times) {
            for (double[] p : pts) {
                double[] local = {p[0] - 0.5, p[1] - 0.5, p[2] - 0.5};
                // Shader path (rotating.vert): flw_renderSeconds = T, degrees = offset + T * speed.
                double shaderDeg = r.rotationOffset + T * r.rotationalSpeed;
                double[] staticRot = Oracle.rotateByQuaternion(local, new double[] {r.rotation.x, r.rotation.y, r.rotation.z}, r.rotation.w);
                double[] kin = Oracle.glslKinetic(staticRot, ax, shaderDeg);
                double[] shaderFinal = {kin[0] + pivot[0], kin[1] + pivot[1], kin[2] + pivot[2]};
                // Display runtime path: static orientation via JOML, kinetic angle offset + speed * T via Rodrigues.
                Vector3f jl = new Vector3f((float) local[0], (float) local[1], (float) local[2]);
                r.rotation.transform(jl);
                double[] displayRot = {jl.x, jl.y, jl.z};
                double displayDeg = r.rotationOffset + r.rotationalSpeed * T;
                double[] rod = Oracle.rodrigues(displayRot, ax, displayDeg);
                double[] displayFinal = {rod[0] + pivot[0], rod[1] + pivot[1], rod[2] + pivot[2]};
                maxE2E = Math.max(maxE2E, Oracle.maxAbsDiff(shaderFinal, displayFinal));
            }
        }
        check("e2e.display-vs-shader", maxE2E < 1e-5, "max |display runtime - shader| over " + times.length
            + " times x " + pts.length + " points = " + maxE2E);
        writeFile("display-data.csv", "model,axis_x,axis_y,axis_z,pivot_x,pivot_y,pivot_z,rot_x,rot_y,rot_z,rot_w,speed_deg_s,offset_deg\n"
            + String.format(Locale.ROOT, "%s,%.6f,%.6f,%.6f,%.4f,%.4f,%.4f,%.6f,%.6f,%.6f,%.6f,%.4f,%.4f%n",
                ShaftScene.modelName(ctx.provider(), shaftModel), ax[0], ax[1], ax[2], pivot[0], pivot[1], pivot[2],
                r.rotation.x, r.rotation.y, r.rotation.z, r.rotation.w, r.rotationalSpeed, r.rotationOffset));
        System.out.println("INFO display data: model=" + ShaftScene.modelName(ctx.provider(), shaftModel)
            + " axis=" + fmt(ax) + " pivot=" + fmt(pivot) + " speed_deg_s=" + r.rotationalSpeed + " offset_deg=" + r.rotationOffset);

        // H. Guard: no GL class may be loaded. LWJGL jars are not on this classpath, so a touch would throw too.
        String[] forbidden = {"org.lwjgl.system.MemoryUtil", "org.lwjgl.opengl.GL11", "com.mojang.blaze3d.systems.RenderSystem"};
        for (String name : forbidden) {
            boolean loaded = ClassLoaderProbe.isLoaded(name);
            check("guard.not-loaded " + name, !loaded, loaded ? "LOADED" : "not loaded");
        }
        // Positive control: the probe must see a class this run did load.
        check("guard.probe-positive", ClassLoaderProbe.isLoaded("net.minecraft.core.MappedRegistry"),
            "net.minecraft.core.MappedRegistry is loaded (expect true)");

        System.out.printf("RESULT checks=%d failures=%d total_ms=%.1f%n", checks, failures, (System.nanoTime() - t0) / 1e6);
        if (failures > 0) {
            System.exit(1);
        }
    }
}
