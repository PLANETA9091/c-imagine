# Universal renderer compiler: immutable resource IR

The first, intentionally small compiler pass consumes the existing actual source resource census. It does not interpret arbitrary Java or assume a resolved texture implies a proven render. Original source identities and texture metadata retain explicit per-resource bindings; content dedup is only for identical canonical source payloads. Shader programs are all UNBOUND pending real native draw/behavior lowering.

Use:
```
python compile_resource_ir.py SOURCE_CENSUS OUT_IR
python emit_compact_ir.py OUT_IR OUT_GPU_DICTIONARY
python test_resource_ir.py SOURCE_CENSUS
python test_compact_ir.py OUT_IR OUT_GPU_DICTIONARY
```

Actual native source-archive census: 9,332 model relation entries, 6,451 original texture resources, 6,221 unique hashed texture content+metadata payloads, 143 bound animated textures, 22 original atlas directives. 7,191 resource dependency resolved; 1,535 runtime-special lowering required; 274 native capture required; 332 unresolved dependencies. Every program remains explicitly unbound. The immutable compact resource metadata table is 109,750 unsigned 24-bit words / 329,250 binary bytes, 256×429 RGB data PNG, one texel fetch per word, upper bound 439,296 bytes if stock uses RGBA8 GPU storage. 13,971 role-aware dependency pairs. CPU PNG round-trip exact; native stock atlas readback not proven here.

Five actual resource-graph/fail-closed tests and three compact table tests passed, including every individual resource and dependency record. Preserve dictionary IDs append-only within a generation lineage; retain old unused IDs reserved, stable hash-bound source inputs. Public source-only transform, no actual texture/model assets or world data bundled. The separate native draw compiler must attach validated program slots and capability/latency proofs before any runtime use. Favor multiple bounded specialized shared shader families; an enormous all-feature per-pixel interpreter is not an efficient architecture.

Actual stock 26.3 native NativeImage CPU readback passed 109,824/109,824 opaque texels; 329,250 payload bytes exact, 222 zero padding. SHA256 4de17439a2cf104f2d42dbb44c747198a814ad5c8e83bd89f6e1a2c796a5b823. Native texture decode proof, not GPU atlas placement or shader sampling yet.
