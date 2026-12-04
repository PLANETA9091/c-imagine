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
