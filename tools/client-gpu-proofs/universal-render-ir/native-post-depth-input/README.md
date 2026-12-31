# Stock 26.3 native framebuffer depth input (source-only proof)

The stock requested-post-effect path can sample the actual main framebuffer
depth attachment without a client mod. Its exact native JSON input is:

```json
{"sampler_name":"MainDepth","target":"minecraft:main","use_depth_buffer":true,"bilinear":false}
```

This binds `MainDepthSampler` to the native `RenderTarget.getDepthTextureView()`.
A color input uses `use_depth_buffer:false`. Native `PostPass.TargetInput`
rejects a missing target or missing requested depth view; it does not fall back
to color. This is a separate capability from ordinary text/geometry rendering.

## Native target and ordering evidence

The installed stock client jar SHA-256 is
`4508d006323f24fa02876310c192d739af56516eb259000ac50f0909a68c9a2d`.
The actual native JVM definitions inspected are:

- `PostChainConfig.TargetInput.CODEC` and `PostPass.TargetInput.texture()`.
  The `use_depth_buffer` and `bilinear` fields both default false.
- `PostChain.getReferencedExternalTargets`, `PostChain.createPass`, and
  `PostPass`: input views are sampled; output targets have a separate color
  attachment. The post pipeline starts from
  `RenderPipelines.POST_PROCESSING_SNIPPET`, without a depth-stencil state, and
  uses the default no-blend RGBA8 full color write. Native render-pass creation
  uses optional empty color and depth clear values. The code must not
  sample an output attachment in that same pass.
- `GameRenderer.preparePostEffects` accepts the requested chains using
  `LevelTargetBundle.MAIN_TARGETS` (only `minecraft:main`).
  A nonempty applied post-effect list makes `GameRenderer.render3dHud` use a
  separate HUD3D depth target, so the main level depth is not cleared for the
  hand. It applies the requested post chains after rendering the level and
  compositing the outline, before clearing main depth for the GUI.
  When no requested post chain is active, the separate hand-depth path is
  not guaranteed. This is not a proof of equality to a mod's original
  in-world translucent or custom renderer submission point.
- `MainTarget` uses RGBA8_UNORM and D32_FLOAT; internal post targets also
  use RGBA8_UNORM and D32_FLOAT. Stock 26.3 uses reversed projection depth
  and clears main depth to zero. A valid normalized depth sample is **not**
  proof of actual hit geometry; the raw depth alone cannot distinguish a
  far-plane hit from clear background.

## Generic use

A qualified effect can directly use the nearest `MainDepthSampler` and a
separate main color sampler, with its output directed to a temporary target.
The next pass may exactly copy that temporary color to main. No additional
per-frame server render, pack reload, or fabricated source depth is necessary
for the native input *capability*. The helper `native_post_depth.glsl`
provides stock raw depth reads, exact sampled float32-bit packing into the
available RGBA8 target, and explicit source-window-space reprojection. A
source projection is not assumed to be the target projection. Geometry-derived
depth requires a same-frame projection, same-ray and same-scene-layer
qualification and a surface-depth witness. A clear value is mapped only if
both rays are independently known empty. The post pipeline has native Globals,
not an automatically bound full world view/projection matrix; those matrices
need an independently qualified same-frame bridge.

Depth may be consumed directly without the snapshot if a qualified source
operation requires only the current native target. A snapshot is available
for multiple dependent stages but is not a history replacement. Do not copy
last frame's depth into this frame as if it were current.

## Private diagnostic

`stage_native_post_depth.py` creates a standalone requested chain
`cim:native_depth_witness_v1`. It does not override the stock entity-outline
chain, any existing common text shader, or an installed pack. Three passes:

1. Sample current main depth into a full-resolution temporary RGBA8 target
   using little-endian sampled float32 bits.
2. Independently sample current main depth and compare against the packed
   snapshot at every pixel. Output original main color except explicit
   red/magenta mismatch diagnostics and a 192x4 visual readback strip (eight
   actual sampled float words and validity/equality indicators).
3. Copy the temporary color exactly to main. The native post pipeline has
   no depth-write state. No shader writes gl_FragDepth.

This diagnostic is **not a real source effect** and must not be used in a
live owner pack. Its original game GPU execution is still pending. The
readback strip, if run later in a private authorized client, represents
only actual depth samples, never a fake ghost or gameplay image.

## Reproduce CPU-only

Use the authorized installed stock 26.3 client jar and classpath, and a
private output directory. Original source code/assets are not in this source
module. The original source-jar audit consumes an authorized local source
jar and records only relevant declaration fields and hashes.

```sh
python stage_native_post_depth.py /path/to/stock/client.jar /private/out
for f in /private/out/*.frag; do
  glslangValidator -l /private/out/stock-screenquad-link.vert "$f" > "$f.link.log"
done
javac -J-Xmx256m -classpath "$NATIVE_CLIENT_CLASSPATH" -d /private/out/classes NativePostDepthProof.java
java -Xmx220m -classpath "/private/out/classes:$NATIVE_CLIENT_CLASSPATH" NativePostDepthProof /private/out/native-depth-witness.json > /private/out/native-depth-codec-proof.log
python verify_native_post_depth.py /private/out /path/to/authorized-original-aeronautics.jar
```

The stock screenquad used in offline OpenGL linking substitutes the stock
Vulkan-style vertex identifier with GL's vertex identifier; the staged
resource pack retains the actual original stock screenquad untouched.
The native JVM proof uses actual codec and actual native TargetInput texture
selection against separate CPU sentinel identities, not a graphics context.
On the exact source inputs, all three offline stock links, native codec
round-trip, five native target input identity dispatches, two native missing
depth/target refusals, three native no-depth-stencil pipeline descriptors,
101,031 CPU raw byte controls and 2,048 synthetic projection controls passed.

## Original Aeronautics scope

The authorized original 1.21.1 Aeronautics source artifact declares
`DiffuseDepthSampler` from `minecraft:main:depth` for levitite, and
`MainDepthSampler` from the same framebuffer for soft_light. These
declarations establish the need for native depth sampling, not effect parity.
The original levitite effect also uses its own actual source vertex and
tessellation geometry, noise texture, source ProjMat and ScreenSize, state,
fog and blending. The secondary soft-light input is an independent original
layer/color+depth target. No such geometry, second source layer, original
texture sampler policy, exact source render timing or same-frame source
projection receipt is supplied by the stock main-depth capability. They
remain explicitly unqualified. Do not use a fixed near/far, a global
brightness adjustment, main color, or synthetic geometry as a substitute.
