# render-capture: headless capture of mod client geometry

A standalone JVM harness (not the server). It runs the vanilla 1.21.1 client classes from the NeoForge merged jar
with no window, no GL context and no Mixin. It captures what a renderer emits into a capturing `MultiBufferSource`:
a `ModelPart` (PoC), a block model baked through the real model bakery (R1), and one Create kinetic
`BlockEntityRenderer.render()` (R1, stage 2 input).

Target: NeoForge 21.1.265 (Minecraft 1.21.1). Nothing here was run on 26.3. Tested on this machine only.

## Files

- `src/.../CaptureVertexConsumer.java`, `CaptureBufferSource.java`: record every emitted vertex (position after PoseStack, UV, normal, ARGB, overlay, light), group into quads, one consumer per RenderType.
- `src/.../CubeOracle.java`: independent expected geometry for box cubes (the standard entity box layout, written from the documented convention, not from ModelPart code). Compares by sorted corners, normal and UV rectangle.
- `src/.../CapturePoc.java`: ModelPart capture of a model class. The texture id is a required argument, supplied, not derived. Self-check (whole render vs cube-local x pose) and benchmarks.
- `src/.../HeadlessBoot.java`: the bootstrap steps (LoadingModList, ModList, version, Bootstrap).
- `src/.../HeadlessResources.java`: a ResourceManager over jars (PathPackResources per jar).
- `src/.../BlockBakery.java`: the vanilla bake (ModelManager's steps, without the atlas upload) and binding of extra (partial) models.
- `src/.../BlockBakeProbe.java`: `bake` mode. Registers stand-in blocks, bakes, prints quads per state and the timings.
- `src/.../BerCaptureProbe.java`: `ber` mode and `setup()` for the BER test. One Create `KineticBlockEntityRenderer.render()` into the capture source.
- `src/.../HeadlessClientStubs.java`, `HeadlessMinecraftShell.java`, `HeadlessGeometryLoaders.java`, `HeadlessRegistry.java`, `HeadlessNeoForgeConfig.java`, `HeadlessCatnipHooks.java`: the stubs listed below.
- `overlay/.../RenderSystemAccessor.java`: replaces Ponder's Mixin-only accessor (see stubs). Shadows the jar's class because `run.sh` puts `overlay` first on the classpath.
- `headless-services/META-INF/services/...ModClientHooksHelper`: ServiceLoader entry for the headless Catnip hooks, first on the classpath.
- `test/.../CaptureVertexConsumerTest.java` (15 checks), `CubeOracleTest.java` (5 checks, including 3 negatives), `BakeTest.java` (13 checks), `BerTest.java` (5 checks, including 2 negatives).
- `run.sh`: compile and run. Modes below.

## Inputs

Nothing is downloaded or hardcoded. Set these environment variables:

- `MC_CP`: colon-separated classpath. The NeoForge 21.1.265 merged jar first, then its server libraries (`cim-testserver/layer1211/libraries`, without the NeoForge and Minecraft jars), Guava 32.1.2 (or newer), LWJGL 3.3.3 jars, the Create nested jars (Flywheel, Ponder, Registrate, extracted from `META-INF/jarjar`), and the Jetbrains annotations jar.
- `LWJGL_NATIVES`: a directory with the `liblwjgl*.so` files (extracted from the `lwjgl-*-natives-linux` jars). Needed by the bake and BER modes (`NativeImage` uses STB for the atlas stitch). Not needed by `test`/`poc` (checked: the oracle test passes without `org.lwjgl.librarypath`).
- `BAKE_JARS` (bake, bake-test, ber, ber-test): the vanilla client resources jar (`neoforge-21.1.265-client-extra-aka-minecraft-resources.jar`), then BOP and Create, then the Flywheel nested jar.
- `MOD_JAR` (poc): a 1.21.1 mod jar that contains the model class. `pose`, `pose-bench`, `guard-selftest`: the Ecologics 2.3.3 jar (required).
- `CAPTURE_OUT` (optional): build output dir (default `tools/render-capture/build`, git-ignored).

## Modes

    ./run.sh test                                   CaptureVertexConsumer tests, then the box-oracle test
    ./run.sh poc <modelClass> <textureId>           ModelPart capture (texture supplied, not derived)
    ./run.sh bake [blockId...]                      headless bake, quads per state, timings
    ./run.sh bake-test                              bake checks (counts, ranges, partial binding)
    ./run.sh ber                                    Create kinetic BER render, timings
    ./run.sh ber-test                               BER capture equals the baked quads under one rotation
    ./run.sh pose                                   stage 2 setupAnim pose check (see the Stage 2 section)
    ./run.sh pose-bench [runs]                      stage 2 benchmark, one JVM per run
    ./run.sh guard-selftest                         proves the client-class guard rejects a forced RenderSystem load

Every mode that boots the client classes records the JVM class-load log (`classload-<mode>.log` in the build dir)
and fails if any `org.lwjgl.opengl` class was loaded. `RenderSystem` is loaded by `RenderType` in some runs, so it
is reported, not rejected. The guard was not run against a deliberately GL-calling negative (not checked).

## Proven here (1.21.1, measured)

- ModelPart capture (PoC): 72 quads, 288 vertices in 12 cube groups for the Ecologics squirrel. The self-check is
  consistency between two vanilla paths (whole render vs cube-local x pose), 288/288. It is not an independent check.
- Independent oracle: `CubeOracleTest` on a synthetic model (body box and an arm box with a translation and a grow)
  matches the capture exactly (12 quads, positions, normals, UVs). Negatives: a 1 px offset change, a grow change and
  a texU change are each detected. The squirrel is not oracle-checked (child rotations are outside the oracle).
- Block bake through the real `ModelManager` steps (no upload):
  - vanilla `oak_planks` 1 state, 6 quads; `oak_fence` 32 multipart states, 832 quads.
  - BOP `fir_planks` 6 quads; `fir_fence` (multipart) 32 states, 832 quads; `fir_log` 3 axis states, 18 quads.
  - Create `shaft` (ShaftBlock) 6 states (axis x waterlogged), 36 quads.
  - Flywheel `PartialModel` bound from the bake: `create:block/shaft` 6 quads, `create:block/cogwheel_shaftless` 36 quads.
- Kinetic BER: `KineticBlockEntityRenderer.render()` on a shaft block entity (axis y, speed 0) emits one RenderType,
  6 quads, equal to the baked quads of the same state under one rotation of -22.5 deg about the block's vertical axis
  (Create's per-position shaft offset at clock 0). A rotation 0.3 rad away and the x-axis model do not match.

## Timings (single machine, one JVM per mode; numbers vary between runs)

- Bake, cold JVM: boot 2.5 to 8.7 s (varies by run); resource load 0.18 s; block model JSON parse 0.48 to 1.1 s
  for 7,795 files; atlas stitch 0.26 to 1.4 s (blocks, items, GUI atlases); bake 0.47 to 0.92 s for 28,071
  top-level models (about 17 to 33 us per model, cold). Heap after bake about 170 MB (after GC).
- Block state lookup after bake: `oak_planks` 27 us; `oak_fence` 32 states 0.3 to 8 ms (cold).
- ModelPart capture, steady state: median 11.7 us, p95 27.6 us per model (2000 runs, 300 warm-up).
- Pose update, steady state: 741 ns median, 812 ns p95 per instance-tick for 12 cubes (9 geometry-bearing parts), 30 batches.
- BER capture, steady state: median 13.6 us, p95 34.8 us (1000 runs, 200 warm-up). First call in a JVM: about 73 ms
  (class initialisation; single sample).

## Client stubs needed (what, why, how)

Each stub is a probe-level workaround, not a production design. The production capture sidecar must choose between
running Mixin and avoiding these paths (see the design doc, R1).

| # | Class or state | Why it is needed | How |
|---|---|---|---|
| 1 | `net.neoforged.fml.ModList` | `ClientHooks` posts FML events through `ModList.get()`; `BlockColors.createDefault` hits it | `ModList.of(...)`, then `setLoadedMods(List.of())` by reflection |
| 2 | `RenderSystem` render-thread assert | `TextureAtlas`, `RenderSystem.maxSupportedTextureSize` assert the render thread | `RenderSystem.initRenderThread()` on the bake thread |
| 3 | `RenderSystem.MAX_SUPPORTED_TEXTURE_SIZE` | Read from GL (`GlStateManager._getInteger`) | Set to 16384 by reflection (a fixed stub value) |
| 4 | `ModelManager.apply` / `AtlasSet.StitchResult.upload()` | `TextureAtlas.upload` calls `glGenTextures` (fails with "No GLCapabilities") | Skipped. The rest of `apply` is reproduced field for field (`BlockBakery.applyWithoutUpload`). Sprites and UV rects come from the real stitch. |
| 5 | `NativeImage` / STB | Atlas stitch decodes PNGs | Real, with `org.lwjgl.librarypath` pointed at the natives |
| 6 | NeoForge `neoforge:obj`, `neoforge:composite` loaders | Registered in a mod-bus event that does not run headless; 43 OBJ and 7 composite models in Create and BOP | Registered directly into `GeometryLoaderManager` (`HeadlessGeometryLoaders`) |
| 7 | `ObjLoader` constructor | Reads `Minecraft.getInstance().getResourceManager()` | A `Minecraft` singleton allocated with `Unsafe.allocateInstance`, `resourceManager` set to a `ReloadableResourceManager` (`HeadlessMinecraftShell`) |
| 8 | Registry entries for mod blocks | Mod `DeferredRegister`s run at FML load; headless, BOP and Create blocks are absent | Real registry API in an unfrozen window. Stand-ins: BOP `Block`, `FenceBlock`, `RotatedPillarBlock` with the mod's property sets; Create's real `ShaftBlock` (it implements `IRotate`). |
| 9 | `BlockEntityType` for the shaft | A BE validates its state against its type, and the type needs a registry holder | Built and registered in an unfrozen window of `BLOCK_ENTITY_TYPE` |
| 10 | NeoForge configs (`ModConfigSpec`) | `ConfigValue.get()` throws before a config is loaded | In-memory defaults through FML's `LoadedConfig` (sealed interface, built by reflection) |
| 11 | `Minecraft.blockRenderer`, `options`, `particleEngine`, `gui`, `timer`, level | Create's kinetic path reads them through `Minecraft.getInstance()` | Allocated, fields set: `BlockRenderDispatcher` over the baked shaper; `Options` with `ambientOcclusion`; a `ParticleEngine` with an empty providers map; a `Gui` with a debug overlay (off); a `DeltaTracker.Timer` (fixed clock at 0); a `ClientLevel` shell with a `TickRateManager` (so `render()` runs, since it skips a BE with no level) |
| 12 | Catnip `ModClientHooksHelper` (ServiceLoader, `findFirst`) | The NeoForge provider reads Ponder's `ParticleEngineAccessor`, which exists only after Mixin | `HeadlessCatnipHooks` is first on the classpath. The geometry hook delegates to `BakedModelBuffererImpl`; the other hooks throw, so an unexpected call fails the run. |
| 13 | Ponder `RenderSystemAccessor.catnip$getShaderLightDirections()` | Its body is `throw new AssertionError()`; Mixin rewrites it to read `RenderSystem.shaderLightDirections` | Overlay class (`overlay/`) reads the field directly |
| 14 | `RenderSystem` shader light directions | Set by the level renderer each frame; null until set | `com.mojang.blaze3d.platform.Lighting.setupLevel()` (vanilla, CPU state) |
| 15 | `Sheets` static init | Logs "loaded too early" (`ModelManager.<clinit>` touches `Sheets`). Non-fatal, not investigated. | None |

Not stubbed, not reached: `TextureAtlas.upload`, any GL call, Flywheel's visualization (`VisualizationManager` returns
the non-Flywheel path here), Sable, Veil.

## Where the BER path stopped, and what is left

The kinetic BER now runs end to end with the stubs above. Three of the stubs are the same problem: Create, Ponder and
Catnip depend on Mixin-applied interfaces and accessors (`ParticleEngineAccessor`, `RenderSystemAccessor`,
`LevelRendererAccessor`). Each one was replaced by hand. Without Mixin, every new Create client path adds a stub.
The stub count is the cost signal for R1: the bake needed stubs 1 to 9, and the BER needed 10 to 14 on top
(12 and 13 are Mixin placeholders). Not measured: a production path with Mixin running, or Flywheel's instancer API
(stage 4), which might avoid `KineticBlockEntityRenderer` altogether.

## Not verified

- 26.3 (the design's target). All numbers are 1.21.1.
- Flywheel instancer capture (stage 4), Sable, Veil, shaders, post effects.
- A live entity renderer (`EntityRenderer.render` with a `LivingEntity`).
- `setupAnim` with a real entity (the PoC sets `xRot` directly).
- The guard against a deliberate GL call (not run as a negative).
- Whether the `ParticleEngine` shell (stub 11) is still needed now that the Catnip provider is replaced (not checked).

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
