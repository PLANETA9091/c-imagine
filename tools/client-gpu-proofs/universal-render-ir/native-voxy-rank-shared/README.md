# Original native Voxy source output on shared rank renderer

Private source-only candidate. Original native Voxy 0.2.15 actual GPU draw
witness (not CIM-generated LOD) already exists. This stage preserves actual
original source packed quad words, original source section key/level, actual
opaque draw command range and native face+known-gutter material bank. The
existing independently authored original Voxy page compiler is called with
data cap 15800 to reserve the shared current native rank tail. The three
previous pages exceeding it cause two extra partitions; no re-meshing or LOD
generation. Exact original source verifier rechecks the full actual source
GPU command/geometry/atlas/lookup stream, then the rank binder proves full
canonical page bytes restored by reverse mapping. All private pages remain
immutable and unadmitted (no carriers, no live publication).
 
Stage into latest shared native text shader with `stage_voxy_rank_shared.py`,
passing the existing authored `original-voxy-common-render-bridge-v2` root and
actual private rank generation. The original source group selection is
performed from original section key and client camera. Original native
Voxy did not cull individual source face rays by direction, so the prior
extra ray backface check is removed. Native opaque path only; recognized
source Voxy pages discard explicitly in non-opaque passes. Existing
terrain/actor/particle/ground-item/resource behavior is unchanged. No new
varying locations. Source original lighting/fog/SSAO/translucent ordering
and complete live hierarchy are **not** admitted: target stock lightmap/fog
are diagnostic only. Original source native visible levels 0–3, 64 captured
opaque draw commands, 9,202 native original quads / 123 rank pages exact.
Original built LOD4 not actual visible proof, uncaptured source commands
remain absent. No whole-mod support or target FPS/visual claim.

Private target fixture: stage only with `stage_private_voxy_frame45.py` using
exact rank page catalog frame45 (9 maps /333 original quads from actual
original LOD2, all nine actual original camera-selected opaque commands).
Install generated plugin only in isolated known combined QA world with
named private marker, localhost:25581 and private sole cimviewer. Console
`cimvoxy camera` sets source original eye [257.5,64.61999988555908,101.5],
yaw/pitch0, original 720x405 FOV70. For this isolated scene set client
render distance >=12 so true Voxy source world geometry isn't clipped by
short target projection. Then capture actual baseline, `cimvoxy show`,
capture actual shown, `cimvoxy hide`, capture actual removed; no other
client/source work is needed in this one session. Plugin uploads original
raw source rank page bytes to native map carriers; physical near-camera
frames are only draw initiators, no custom LOD geometry. Numeric
`verify_voxy_frame45_visibility.py` computes conservative original raw
geometry envelope from actual captured native source projection and source
quad/model records; no generated frame images. Actual target screenshot
comparison reports changed pixels inside/outside envelope and removal
residual, not material/light pixel parity. Original source screenshot is
an actual existing source frame (not generated).
