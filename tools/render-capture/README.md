# render-capture: headless capture of mod client geometry

A standalone JVM harness (not the server). It loads the vanilla 1.21.1 client classes from the NeoForge merged jar, bakes a mod's `LayerDefinition`, and renders the resulting `ModelPart` into a capturing `VertexConsumer` through a RenderType-keyed `MultiBufferSource`. No window and no GL context.

## Files

- `src/dev/cim/rendercapture/CaptureVertexConsumer.java`: records every emitted vertex (position after PoseStack transform, UV, normal, ARGB, packed overlay and light). Groups vertices into quads.
- `src/dev/cim/rendercapture/CaptureBufferSource.java`: one capture consumer per RenderType (texture and state grouping).
- `src/dev/cim/rendercapture/HeadlessBoot.java`: brings vanilla registries up in a plain JVM (seeds FML's `LoadingModList`, detects the game version, calls `Bootstrap.bootStrap()`).
- `src/dev/cim/rendercapture/CapturePoc.java`: the proof of concept. Whole-model capture, per-cube capture with cumulative poses from `ModelPart.visit`, a self-check, and cost measurements.
- `test/dev/cim/rendercapture/CaptureVertexConsumerTest.java`: unit tests for the capture consumer (no bootstrap needed).
- `run.sh`: compiles and runs `test` or `poc`.

## Inputs

Nothing is downloaded or hardcoded. Set these environment variables:

- `MC_CP`: colon-separated classpath. First the NeoForge 21.1.x merged jar (Mojang names, client and server classes), then its libraries. Guava 31 or newer and LWJGL 3.3.x are needed in addition to the server library set.
- `LWJGL_NATIVES` (poc only): directory with the unpacked `lwjgl-*-natives-linux` jars. `RenderSystem` loads `liblwjgl.so` in its static initializer, so the native library is needed even though no GL call is made.
- `MOD_JAR` (poc only): a 1.21.1 NeoForge mod jar that contains the model class (default example: Ecologics, `samebutdifferent.ecologics.client.model.SquirrelModel`).
- `CAPTURE_OUT` (optional): build output directory. Defaults to `tools/render-capture/build`, which is git-ignored.

## Run

    MC_CP=... ./run.sh test
    MC_CP=... LWJGL_NATIVES=... MOD_JAR=... ./run.sh poc [modelClass] [textureId]

`poc` prints the quads of the first two groups (set `-Dcapture.dump=true` for all), the cube groups with their origins, the self-check result, and `BUDGET` lines with the measured costs.

## What the PoC verifies

- Client render classes load and initialize headless, given the four steps in `HeadlessBoot`.
- A `ModelPart` renders into the capture consumer with no GL call.
- Per-cube local quads, transformed by the cube's cumulative pose, reproduce the whole-model render (self-check).
- The texture id is recoverable from the RenderType state (reflection over `net.minecraft.*` fields).

It does not verify a live entity renderer, the model bakery (block models), Flywheel, Sable, or shaders.

## Stage 2: the real `setupAnim` pose path (Ecologics squirrel)

Sources: `src-pose/` (compiled only by the `pose*` modes, which need `MOD_JAR`), `oracle/`. The existing
`test` and `poc` modes do not compile `src-pose/` and do not need the Ecologics jar.

- `SquirrelStub.java`: a minimal entity. `SquirrelModel.setupAnim` reads only `isBaby()` from the entity
  (javap: two `invokevirtual Squirrel.isBaby` sites and no other entity member), so the stub overrides
  that one method. It is allocated with `Unsafe.allocateInstance`, so no Level or registry is needed.
- `PoseMath.java`: a ModelPart's local transform (translate `(x, y, z) / 16`, then `rotationZYX(zRot, yRot, xRot)`,
  as vanilla `ModelPart.translateAndRotate` does) and composition down the hierarchy as (translation, quaternion).
- `SquirrelPoseCheck.java`: runs the real `setupAnim` per case, writes every part's pose and its display transform
  to CSV, and checks each display transform against vanilla's own matrices (`translateAndRotate` chained root to part).
  It also runs a negative control that composes X, Y, Z instead of Z, Y, X, which must disagree with vanilla.
- `SquirrelPoseBench.java`: cost of `setupAnim` and of pose extraction per instance (see the stage 2 result doc).
- `oracle/squirrel_setupanim_oracle.py`: an oracle that shares no code with the Java side. Every formula is
  transcribed by hand from `javap -c` of `SquirrelModel.setupAnim`, and the rest pose from `createBodyLayer`, with
  byte offsets in the comments. It also emulates `Mth.cos`, which is a 65536-entry table in 1.21.1, not `math.cos`.
  It composes the world transform with explicit `Rz * Ry * Rx` matrices and compares it with the Java quaternions.
- `oracle/cases.tsv`: the inputs. One row is a negative case: the harness gets a limbSwingAmount 0.05 larger than
  the oracle's, and the oracle must report mismatches for it.

Usage (Java 21, the NeoForge target, is found at `JDK21`, default `/usr/lib/jvm/java-21-openjdk`):

    MC_CP=... MOD_JAR=/path/to/ecologics-1.21.1-2.3.3.jar ./run.sh pose
    MC_CP=... MOD_JAR=... ./run.sh pose-bench [runs]
    MC_CP=... MOD_JAR=... ./run.sh guard-selftest

Guard: every stage 2 run writes a `-Xlog:class+load` log and fails if any `org.lwjgl.*`,
`com.mojang.blaze3d.systems.*` (this includes `RenderSystem`), `com.mojang.blaze3d.platform.*` or
`net.minecraft.client.Minecraft` class is loaded. `guard-selftest` loads `RenderSystem` on purpose and
checks that the guard rejects it. `pose` runs without `-Dorg.lwjgl.librarypath`, so the path needs no natives.
`pose` also writes `client-classes-loaded.txt` and `client-classes-initialized.txt`.
