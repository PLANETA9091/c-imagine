# Original Voxy output interoperability (no CIM LOD generator)

Authorized source runtime observation: original Voxy 0.2.15-beta Fabric 1.21.1 on actual native RTX4050, source native WorldSection/BuiltSection/MDICSectionRenderer. Every geometry word and texture mip in these compiler inputs is produced by Voxy itself. This folder contains only new interoperability code, not original Voxy jar/shaders/disassembly/assets/mesh or private user files.

## Source input / validation

- CPU mesh receipts use actual native BuiltSection, including exact section key, native packed AABB, child existence, eight group starts, native raw64 geometry digest.
- GPU mesh receipts use actual native resident GPU SectionMeta, raw64 geometry, original draw commands and lookup tables. Child existence is unknown (sentinel 256) on GPU-only records.
- Native actual render material receipts use original GPU model metadata (64 bytes), source original four RGBA8 atlas mip tiles (48×32, 24×16, 12×8, 6×4), and actual original colour-buffer entries referenced by raw source model/biome facts. A source life binds all identities; never reuse an old allocation or map ID as a model identity after source reload.
- The lossless map body alphabet is base192. Each map body is at most 16,128 symbols. Pack/footer and publication remain external.
- Reproduce with `python voxy_native_mesh_wire.py SOURCE_CAPTURE OUTPUT`; `python voxy_native_material_wire.py SOURCE_CAPTURE OUTPUT`; `python native_voxy_face_geometry.py SOURCE_CAPTURE PROOF_JSON`. Python3 standard library only. Source capture must contain authenticated native receipts and original raw binary files; the compiler refuses an absent or inconsistent capture.
- GLSL330 original mesh/material callbacks take authenticated body-local symbol offsets. Header parsers are intended for validation outside per-fragment ray loops; repeated user data hash validation belongs to the source publication boundary.

## Integration ABI

Each mesh payload has 80 header symbols: version, model width, native LOD level, original 64-bit section key (5 low-word digits + 5 high-word digits), AABB, child flag, total section quad count, first source quad, map-local count, eight absolute source group counts, first 32 bits of source raw SHA, upper-attribute palette count, radix-group size and radix digits. Full source SHA and immutable scene lifetime are external mandatory attestations. Pages reconstruct the original raw64 quad sequence in original absolute order; exact contiguous page coverage required before section publication. Its 26-bit lower packed geometry is literal; upper attributes are losslessly dictionary/grouped. `cimVoxyMeshRawQuad` yields original uint32 low/high words. Actual source group indices are authoritative: translucent, double-sided, down/up, north/south, west/east. Do not select a render pass by model translucency flags alone.

Material map body header32, 16 original model metadata u32 words as 5 digits each, then exact RGBA u32 palette and grouped native atlas pixel indices. Native color map header16 then sorted (native color index, raw native u32 color word) rows, 3+5 symbols each. Source color-address uint32 wrapping is preserved; original unused out-of-bounds reads are not invented as colors. A source actual rendered tint requiring unavailable raw lookup is explicitly refused.

`native_voxy_mesh_abi.glsl` decodes original key/quad fields; `native_voxy_face_geometry.glsl` provides source-data-derived face rectangle positions, repeating UV and original attributes. Use actual section level and world/local origin; no coarse level generation. Mesh renderer needs exact scene coverage/source generation/revision binding and actual original section group selection; never overlay stale or unknown source sections. This CPU typed geometry audit does not claim actual original transformed GPU-vertex readback.

## Limits

Original material mip values only; no mip generation. Original finite captured mip tiles do not by themselves establish exact native atlas sampling across adjacent model boundaries, derivative/mipmap/anisotropy behavior, source native light/fog/blend/depth, or stock target visible output. Actual source screenshot exists but is not target parity proof. Source actual native full Voxy original Fabric world is distinct from same-registry NeoForge VSS ingress; original modded source/Voxy integration remains a separate gate. No production pack or owner server change.
