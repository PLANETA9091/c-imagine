# Private original-native terminal draw capture (source compile only)

Generic fallback for original renderers that do not use BakedQuad, independent of mod class. It is opt-in discovery/census tooling, not an installed vanilla client renderer or a server-per-frame render loop.

## Boundary and authority

An original source engine observer supplies an authenticated source lifetime, source registry digest, resource generation, native source epoch and exact scope identity (e.g. original GUI, held item, entity, particle, or other original rendering callback). The terminal capture attaches actual vertex indices to that scope at native `BufferBuilder.beginVertex`, retains disjoint ownership ranges through `MeshData.storeMesh`, records actual `RenderType.draw` identity, and reads only those exact native vertex byte ranges immediately before original `VertexBuffer.upload`. It records the actual draw return, including deferred buffered draw order, exact native vertex format elements/stride, primitive mode, index type/count and explicit native index bytes where the entire vertex buffer is owned. Shared connected or sorted index streams fail structural independent-range admission; no guessed splitting or foreign vertices are emitted.

In the original native shader draw wrapper, vanilla `setDefaultUniforms` and `ShaderInstance.apply` run unchanged. The actual native draw is invoked exactly once. The capture then records the raw model-view/projection/texture transforms, declared shader identity and raw CPU-backed uniforms, actual local sampler/texture bindings and registered resource identities. Local source resource files are read through the actual ResourceManager, bounded/deduplicated and hashed; dynamic/atlas or offscreen textures without exact file identity remain explicit gaps and require independent native material evidence. Texture identity is not proof of actual GPU texel contents. Direct draws without the original declared shader wrapper have unqualified shader semantics. Custom direct GL/buffer implementations outside these native boundaries remain explicit gaps.

No screenshot pixels, source-computed visibility, target rendering admission, or assumed equivalence with custom shader semantics. Actual native terminal draw data can be lowered into client-side reusable programs only after a separately qualified source compiler decides the supported primitive/material/state semantics. This fixture has not been runtime launched.

## Private activation

All of these are required:

- JVM `-Dcim.nativeTerminalMeshPrivateCapture=true`
- JVM `-Dcim.nativeTerminalMeshPrivateGame=<private-source-game-directory>`
- marker `<private-source-game-directory>/cim-private-terminal-mesh-capture` containing `CIM-PRIVATE-TERMINAL-MESH-V1`
- JVM `-Dcim.nativeTerminalMeshPrivateOutput=<new-private-output-directory>`
- an actual source boundary observer calls the source scope bridge below.

The mod publishes `cim.nativeTerminalMeshScope.v1` System property with a `Function<Map<String,Object>,AutoCloseable>` only when enabled. A private source observer supplies `sourceLifetime` (UUID string), `sourceRegistrySHA256`, `resourceGenerationSHA256`, `sourceEpoch` (Number), `sourceKind`, and `sourceKey`. Close the returned lease at the actual original scope exit, in `finally`. Deferred meshes remain bound to the exact original scope after exit. The bridge does not accept a guessed item name or any source rendering command. Direct callers may use `NativeTerminalMeshCapture.beginScope(Identity)`. `cim.nativeTerminalMeshIdle.v1` and `cim.nativeTerminalMeshRefused.v1` are `BooleanSupplier`s for private fixture completion; await idle before terminating a capture.

Output `draws.jsonl` and raw `.bin` sidecars are private. Raw vertex/index budget 64MiB, local source texture resource budget 32MiB, 4096 draw receipts, bounded writer queue. Source motion/primitive indices are preserved rather than guessed. If a scope, format, material binding, or writer cannot be authenticated, capture reports an explicit gap or stops without modifying original rendering.

## Exact common source mesh compiler

For indexed sequential native meshes, the capture calls the original source engine's pure index generator, verifies the original relative template against each owned primitive group, and records the originating class-resource digest. It does not allocate or bind GL buffers to infer indices. Explicit native indices retain original order; unqualified shared or connected topology is refused.

Run `python3 compile_terminal_mesh_ir.py <original-capture-dir> <new-typed-dir> --capture-sha256 <externally-pinned-draws-jsonl-sha256>`. It verifies contained source sidecars and hashes, scope/resource epoch, exact native layout, primitive ownership, observed index authority, source draw ordering and original shader/matrices. Supported QUADS/TRIANGLES produce exact V9 and triangle-order word streams. Unsupported vertex attributes, index topology and custom renderer semantics remain explicit gaps. Output retains raw source upload coordinates; scene binding/visibility and target runtime admission remain false.

The optional CIJ1 data-only bank route additionally requires `--shared-native-encoder`, its SHA256, `--native-palette`, `--original-material-witness` and its SHA256. A material witness must bind the exact native draw and scope, original resource generation, native sampler identity, shader semantics admission, and actual RGBA bytes/UV bounds. Raw local texture file identity by itself is insufficient. The route uses the shared native encoder and independent exact bank decoder; successful source data banks do not establish native scene visibility, arbitrary custom shader execution, or pixel parity. No source runtime receipt from this terminal observer has been captured yet.

Synthetic source-only structural controls: `python3 -m unittest -q test_terminal_mesh_ir.py`.
