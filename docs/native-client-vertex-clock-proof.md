# CIM native-client vertex clock experiment

This experimental lane is **not deployed**. It tests a native vanilla 26.3 resource-pack vertex shader, not a screen-space image replay or client mod. Its input is an actual original registered source instance mesh and source instance payload. The current proof accepts only the observed rotating GLSL schema, not arbitrary scripts or shaders.

## Transport

- Retain the source-derived native baked model and original texture pixels.
- Obtain each actual native target corner with `NativeClientVertexMetadata.java` (26.3 `FaceInfo` and `CuboidRotation`).
- Write a separate data area alongside the unchanged original atlas sheet. Each vertex receives a two-signature record containing its native local offset, original UV and source axis. Vertex shader texture fetch restores the actual UV; the fragment shader still samples original texture pixels.
- Source quaternion is applied by the ordinary static native display transform; per-instance speed and phase use native `custom_model_data.colors`. The bounded codec refuses unrepresentable source states. No fixed world coordinates or source block IDs are necessary for the vertex math.
- Use the original vanilla `Globals.GameTime` for local time, and transform both position and normal before projection and vanilla light mixing. Other item and CIM cracking paths remain untouched by the data branch.

## Actual private fixture evidence, 2026-12-29

- Original submitted source `create:instance/rotating.vert` receipt, native mesh `a95790be49a96081cf60b8d8ef22669acf79ea1c750fcc37b19d5ec1825edd46`, source instance raw hash `44e882d372b00ed153eda60b3b2195b63a2f620acf42ea6b08c7912c97f27020`. 1,276 actual original faces, 5,104 per-corner records, original 1024² texture sheet preserved byte-for-byte in a 2048×1024 data sprite. Source speed −48 degrees/second, phase 22.5 degrees, original axis and quaternion.
- Actual unmodified vanilla 26.3 on a private stock Paper server (zero plugins); two native display entities created once with original model and different native tint state. Four actual frames recorded with no repeated state mutation. Moving ROI changed 7,557, 6,862 and 7,893 pixels; independent stationary control ROI and background ROI changed zero pixels. Before/after server item and transform readbacks identical. No source/server GPU required. These are counts of changed image pixels, not original fidelity metrics.
- Experimental target pack SHA1 `1b38fac9fcded414ffc7d63d7872838093efe52e`. No original mod assets or third-party recordings are committed with this experiment. Native source and real-client fixture input must be generated locally from the authorized installation.

## Open gates

1. Source renderer clock is not the same as world game time in every frame under lag. Establish authoritative synchronization; do not silently approximate source phase. Native `GameTime` wraps after 24,000 ticks. Derive and verify wrap handling and representable source states.
2. Compare the exact same target pose rendered by vertex shader vs native CPU transform, including UV, depth, normals and lighting. Original source-specific material/light behavior is not established by this proof.
3. Source dynamic shader/state translation must be driven by authenticated source shader schema, with exact representability certificates and CPU fallback. Unknown material, deformation, custom shaders or dynamic topology remain explicit gaps. A finite native resource-pack data channel cannot be assumed capable of arbitrary mod code.
4. Only use the live authoritative state, not the independent proof fixture, for real gameplay. Measure server bandwidth, CPU/TPS and actual client performance for large contraptions. Do not equate absence of per-frame transform packets with a proven performance number.
