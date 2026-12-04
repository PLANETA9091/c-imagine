# render-flywheel: Create kinetic instances through a recording Flywheel context

Stage 4 of the universal render design. A standalone JVM (JDK 21, the NeoForge target), no window,
no GL. One Create 6.0.10 shaft visual (`SingleAxisRotatingVisual`) runs against our own
`VisualizationContext` and `InstancerProvider`. The recorder keeps every instance and reads its
CPU-side fields after each update. From the recorded data it derives display data: a model, an axis,
an angular speed, an offset, a pivot and a static quaternion.

## Files

- `src/dev/cim/renderflywheel/RecordingContext.java`: our implementation of `VisualizationContext`,
  `InstancerProvider`, `Instancer`, `InstanceHandle`. The handle counts `setChanged()` calls.
- `src/dev/cim/renderflywheel/ShaftScene.java`: builds a `KineticBlockEntity` (shaft) and its visual,
  and snapshots the 18 CPU-side fields of a `RotatingInstance` (raw float bits, exact compare).
- `src/dev/cim/renderflywheel/StubModel.java`: placeholder Flywheel `Model` (see stubs).
- `src/dev/cim/renderflywheel/Stubs.java`: registry unfreeze for block and block-entity-type constructors.
- `src/dev/cim/renderflywheel/Oracle.java`: independent math (physical RPM, Rodrigues, a port of
  Flywheel's `quaternion.glsl`). No Minecraft or Create code.
- `src/dev/cim/renderflywheel/Check.java`: 23 checks, exit 1 on failure. Writes `frames.csv` and
  `display-data.csv` to `$HARNESS_OUT` (default `build/`).
- `src/dev/cim/renderflywheel/Bench.java`: benchmarks per 100 instances, 3 warm-up and 31 timed trials.
- `src/dev/cim/renderflywheel/ClassLoaderProbe.java`: asks the JVM whether a class was loaded.
- `run.sh`: compiles, runs `check` or `bench`, and applies the GL guard to the class-load log.

## Inputs

- `MC_CP`: NeoForge 21.1.x merged jar and libraries. Any `org/lwjgl` entry is removed by `run.sh`, so
  an LWJGL class load fails. See `tools/render-capture/README.md`.
- `CREATE_JAR`: Create 6.0.10 mod jar.
- `FLYWHEEL_DIR`: directory with the jar-in-jar files from the Create jar: `flywheel-neoforge-1.21.1-1.0.6.jar`,
  `ponder-neoforge-1.0.82+mc1.21.1.jar` (contains Catnip), `Registrate-MC1.21-1.3.0+67.jar`.
- `JAVA_HOME` (optional, default `/usr/lib/jvm/java-21-openjdk`).

## Run

    MC_CP=... CREATE_JAR=... FLYWHEEL_DIR=... ./run.sh check
    MC_CP=... CREATE_JAR=... FLYWHEEL_DIR=... ./run.sh bench

## Guards

- LWJGL jars are not on the classpath. Any `org.lwjgl` class load throws `NoClassDefFoundError`.
- `run.sh` greps the `-Xlog:class+load` output for `org.lwjgl`, `blaze3d.systems.RenderSystem`,
  `blaze3d.platform.GlStateManager`, `blaze3d.platform.Window` and `GLFW`, and fails on a hit. A positive
  control checks that the log does record loaded classes.
- `Check` asks the JVM directly (`findLoadedClass`) for the same names, with a positive control.

## Stubs (each one was forced by a failure)

| Where it fails without the stub | Cause | Stub |
|---|---|---|
| `Block.<init>` via `ShaftBlock` | `BuiltInRegistries.BLOCK` is frozen after bootstrap. Create registers its blocks in its mod constructor, which this run does not call. | `Stubs.unfrozenBlockRegistry`: clears the frozen flag during one constructor call. The block is not added to the registry map. |
| `BlockEntityType.<init>` via `Builder.build` | Same, for `BLOCK_ENTITY_TYPE`. | `Stubs.unfrozenBlockEntityTypeRegistry`. |
| `BlockEntity.isValidBlockState` | The block entity type must accept the shaft state. Create's `AllBlockEntityTypes` is not registered. | An unregistered `BlockEntityType` that accepts the shaft block. |
| `BakedModelBufferer.bufferModel` via `Models.partial` | Flywheel bakes the PartialModel through `Minecraft.getInstance().getBlockRenderer()`, which is null with no client. | `StubModel`, passed to the public `SingleAxisRotatingVisual` constructor that `shaft()` also calls. The mesh list is empty. |
| not hit | `level` is null (no world). Light is not computed (`light` stays 0), and `updateLight` is not called. | None. Gap, documented. |
| not hit | `createEmbedding` is not used by the shaft visual. | Throws `UnsupportedOperationException` to fail loudly. |

Not stubbed and not needed: `AllInstanceTypes` static init (builds `ROTATING`), `AllPartialModels`
static init (`PartialModel.of`), `TickableVisual.Context` (`tick(null)`: the shaft's tick does not use it).

## Not covered

- The static mesh (`Model.meshes()`). It needs the block bakery (stage 1).
- A real display entity or any client-side animation. The display side is a model in this harness.
- Light, overlay from a real level, and any other visual type.
