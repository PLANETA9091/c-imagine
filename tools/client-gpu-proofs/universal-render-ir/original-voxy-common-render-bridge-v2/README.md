# Original native Voxy output in shared stock text carrier

Only new source-only interop code: no Voxy jar, original shader source,
native user source materials, mesh captures, worlds, or screenshots here.
The source producer must be actual original Voxy native WorldEngine,
WorldSection/BuiltSection/MDICSectionRenderer; CIM does not generate LODs.

## Runtime capability

- Shared text marker CIVX = 0x43495658; flat proxy mode 0xfffffff8.
- Reuse existing common varying locations, no new locations. Existing legacy
  HUD location 15 stays reserved; source GUI, items, particles and CT remain.
- v1 has full original source model mip tiles and a diagnostic nearest
  mip0 sampler. v2 retains original native model metadata and all original
  required face mip core texels, plus exact captured source left/top gutter
  texels needed by the native source tangent margin. Original unavailable
  gutters are explicitly unknown. V2 implements native nearest / linear
  mip interpolation from target ray-plane gradients; exact source hardware
  textureGrad parity is not established.
- v2 source page version distinguishes it from v1. A v1 pack does NOT admit
  v2 pages. Do not mix catalog pin versions.
- Native source raw mesh words preserved in source native key, section
  absolute range, group and original opaque command ordering. The bounded
  BVH indexes existing source face bounds only, never creates mesh/LOD.
- Original source opaque/cutout/double-sided draw stream only; translucent
  original pass and source Voxy-era exact lightmap/directional shading/fog
  not qualified. The opt-in diagnostic samples the stock target lightmap
  with original Voxy raw light IDs; no production visual equivalence claim.
- All source captures are private authorized source resource generation,
  lifetime and original source digest bound externally. Unknown source
  model/mip or stale source authority must fail closed.

## Reproduce

Python 3 standard library only. Actual original source capture directory must
contain authenticated native GPU receipts, source command buffers/metadata,
original source raw packed mesh, model records and original atlas mip bytes.
The compiler validates their native hashes and geometry rather than using
pre-rendered images. The native palette JSON must be exact current target
stock packet palette. Existing common shader base and actual offline expanded
native text variants are input to stage tool. No third-party original source
assets are embedded in these new source-only files.

    python v2/stage_voxy_common_stock.py --base COMMON.zip --out PACK --linked-dir EXISTING_NATIVE_EXPANDED_VARIANTS
    python v2/compile_voxy_face_bank_pages.py SOURCE_CAPTURE OUT --pack-sha1 EXACT_FINAL_SHA1 --palette NATIVE_PALETTE.json
    python v2/verify_voxy_face_bank_pages.py SOURCE_CAPTURE OUT NATIVE_PALETTE.json PROOF.json

For v1 use its corresponding compiler and verifier. Pack generation modifies
only common text shader files; original base non-text entries unchanged.
After final existing HUD/stable pack composition, repin catalog packSha1
only if the exact page ABI remains present. Do not register private diagnostic
catalogs on owner/test server without actual stock qualification.

## Map layout / publication

Native map packet = 16,384 native map palette bytes. Optical body source
symbols base192, header160, mutable mesh/BVH allocation [160,4096), static
material bank [4096,16384). Header includes full native section key words,
source draw command, original raw section/quad range, source group, native
geometry/map sizes and source-life/digest prefix. Outer metadata validates
full source SHA, source world lifetime/dimension, source revision and
immutable material bank hash. Half-open mutable ranges
[25,75),[100,150),[155,4096) expose only raw source command/mesh and index
changes; material bank identity and source section/lifetime remain immutable.

Native source original draw group ordering is authoritative; do not infer
pass order simply from the model translucent flag. Native map catalog source
carrier registration is empty by default. Private NORTH anchors must be
explicitly verified for visibility, pickability, camera and source world
scope before registration. No collision proxies are modified.

Native original source first frame45 contained complete all9 original opaque
commands, 333 actual raw native source quads. v1 transports 18 maps, v2 9 maps.
Across 4 bounded source snapshots, actual captured native source opaque
commands 64, 9,202 native quad words, v1 333 maps, v2 121 maps. Later source
frames have explicitly uncaptured original source command ranges. These are
source data/structure measurements, not source or stock-client FPS.
