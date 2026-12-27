# The orbit acceptance instrument (15-e58 leg b)

Status: DESIGN + INSTRUMENT, riding BEFORE any rebuilt-lane code
(pre-registered in the 15-e58 continued tick, docs/worklog.md). The owner
directive (AGENTS.md "GOAL — honest models under ANY angle", 2026-12-14)
made acceptance for a rebuilt lane = the same served model judged from
MULTIPLE angles, never one fixed camera. This document is the instrument's
own law; the code is `scripts/cimscene/orbit-walk.py` (the walk) and
`scripts/cimscene/orbit-join.py` (the per-angle read), both fixture-pinned
by `scripts/cimscene/test-orbit-instrument.py` and registered in CI.

## What this instrument measures

It measures HONEST MODELS (the directive's own second kind): the same
served pack model replayed in the ours client and compared against the
truth client from a fixed set of orbit angles around the gallery wall.
It is NOT the gallery pixel ledger — pixelroute readings stay labelled as
that ledger's instrument; a cell green on the pixel route is NOT orbit-true
(the flat fake the fixture builds proves the class: green at the anchor,
absent at the wide yaw, caught).

## The orbit set (the named law — never per-run improvisation)

| id        | yaw (MC deg) | pitch | what it proves                        |
|-----------|--------------|-------|---------------------------------------|
| a0        | 0            | 0     | the anchor: the standing join camera  |
| yaw+15    | 15           | 0     | narrow parallax sweep (east side)     |
| yaw-15    | -15          | 0     | narrow parallax sweep (west side)     |
| yaw+35    | 35           | 0     | wide parallax sweep                   |
| yaw-35    | -35          | 0     | wide parallax sweep                   |
| pitch+20  | 0            | 20    | raised camera looking down            |
| pitch-15  | 0            | -15   | lowered camera looking up             |

Per wall the walk visits every angle around the wall's center pivot at the
join's own depth (DIST 8.5): the anchor FIRST at the standard `wall_<n>.png`
name (the standing join keeps reading it byte-identically — the equivalence
test pins it), the rest as `wall_<n>__<angle>.png`, and the teleported
positions ride `<shots>/orbit.tsv` (wall, angle, yaw, pitch, dist, x, y, z,
file) — the join projects from THESE, never from its own re-derivation.

## The projection law

Camera basis from the MC look vector (the same convention the `tp` command
speaks):

    forward = (-sin(yaw)cos(pitch), -sin(pitch), cos(yaw)cos(pitch))
    right   = normalize(cross(worldUp, forward))    # east at the anchor
    up      = cross(forward, right)
    depth   = dot(cell - cam, forward)
    sx      = W/2 - F * dot(cell - cam, right) / depth
    sy      = H/2 - F * dot(cell - cam, up)    / depth
    cell_px = F / depth

with (W, H, F, CAM_X, EYE_Y, DIST, the 0.92 spill factor and the int()
truncation) mirrored from `gallery-diff.py`. At the anchor this reproduces
`crop_cell` byte-exactly (the fixture compares the crops on a ramp image);
every other angle is the SAME geometry rotated: each angle's camera sits at
depth DIST from the pivot and projects the pivot to the frame center
(both exact laws, both fixture-pinned).

## The acceptance law

A rebuilt cell passes ONLY if its AE lands in the green band (the standing
60k gate, the same `best_ae` hypothesis-set chain) at the anchor angle AND
at EVERY orbit angle. Per-angle exclusions (a grazing cell projecting
off-frame or crop-degenerate — the fixture builds the real case at
pitch+20 on a 10-row wall) are named in the report with
`coverage_complete: false` and count against the orbit verdict's coverage;
they are never silently dropped, and the excluded angles' cells are not
credited as orbit-true on partial coverage.

Report shape (`orbit-join.py --out report.json`): per wall, per cell
(c,r) the per-angle AE records, `orbit_green` (the acceptance law),
`coverage_complete`; per-angle green/red/excluded counts; and the
`orbit_acceptance` summary. Every consumer of the report states WHICH of
the two it measured — this one measures honest models under multiple
angles.

## Riding order

1. e58 leg (a) — the quad-capture fidelity inventory
   (`scripts/f2v/quad-fidelity-inventory-e58.py`, receipt-only, rides this
   tick).
2. e58 leg (b) — THIS instrument (design + walk + join + fixtures, rides
   this tick).
3. The rebuilt-lane code (the model-space capture rebuild of
   `GalleryPack.synthesizeQuadModel`'s fidelity gaps, per the inventory's
   named axes) — accepted by THIS instrument, never by the pixel ledger
   alone.

## The judge per family (15-e63 leg (a) readiness)

The e62 landing's pre-registration names the judge's form: the gradient's
measured leaders + the barnacles widening judged PER FAMILY on the shot
budget's return — the scope extends on named wins, the flip rides. The
join carries the grouping already (`per_family` in the report, fixture-pinned
by `scripts/cimscene/test-orbit-instrument.py`):

- The family law: the cell's state's `ns:block` prefix — the MEASURED
  spelling only, the property list stripped, never a `contains()` guess
  (the e47 wrong-surface lesson's own law; the supplementaries barnacles
  namesake rides its own family, never biomesoplenty's).
- The per-family verdict: `named-win` = every measured cell of the family
  is orbit-green with COMPLETE coverage (the scope law extends to exactly
  these families; LIGHT_GRADIENT_LIVE flips on the judge's own read);
  `partial` = some green; `red` = none. The exclusions count against the
  family's own coverage (`excluded_angles`), never silently dropped.
- The backward-compat law: a manifest without the `state` column rides no
  family grouping; the unified acceptance law is unchanged.
- The judge's measurement list (which families fire when the shot budget
  returns) rides the re-harvest tick's ledger:
  `scripts/f2v/dig/red-census-e63.json` → `orbit_judge_measurement_list`
  (the gradient's measured leaders + the barnacles widening, each with its
  current cell keys and verdicts).

## What the orbit set cannot carry (named honestly)

- State/motion behavior: the orbit set is a static-camera family; a door
  mid-swing is judged by the per-state capture routes, not by an angle.
- Reflections/shadows the truth's renderer computes per frame beyond the
  captured mesh: the inventory's post-effects axis (IDEAS.md) is the
  territory; the orbit read compares the served model against the truth's
  own render at the same angle, so those residuals land in the AE honestly.
- The grazing exclusions above: a wall far wider than the frame at a wide
  yaw leaves cells uncovered at that angle — the coverage naming is the
  contract.

## 2026-12-27 correction: scene receipts and honest coverage

The old gallery orbit artifacts cannot establish multi-angle acceptance.
Run 52083653426 (01e80369) produced orbit screenshots after the regular
wall walk, but the orbit producer only teleported the viewer: it did not
materialize the named gallery page. All pages reused the same coordinates.
The captured p14/p15 truth and ours subjects were visibly different. The
ours artifacts also duplicated page names on independent shards and the
verdict assembly flattened them, permitting overwrite. The old teleport
passed eye height as player feet height.

The corrected instrument requires:
- Stage the named page on each stack immediately before the orbit. Wait
  for a **fresh** truth completion marker and actual ours placement response.
  Hash the selected manifest before and after staging/capture.
- Convert eye to feet for teleportation, record the command-rounded pose,
  capture all seven named angles with the existing world-visible shot guard.
- Preserve the owning shard (page modulo K) and require a v2 scene receipt
  with manifest hash, placement proof and frame SHA-256 for each stack.
- Never award green on an incomplete angle set, off-frame cell, missing wall,
  mismatched camera, old receipt, or modified frame. Keep the denominator.
- A green tolerance result is not pixel-identical rendering. Lighting,
  effective FOV, independent vanilla-block calibration, animation phase,
  dynamic context and complete registry coverage remain separate evidence
  requirements. A real graphics comparison can be diagnostic without being
  an acceptance result.

The historical green summary is invalidated, not retroactively corrected
into a new renderer score. A local real-client initial diagnostic used
NeoForge 21.1.265/Create 6.0.10 and vanilla 26.3 on Xvfb :77, with 61 actual
Create states and 14 native screenshots. It yielded zero structural capture
gaps, 48 fully covered cells and 22 tolerance-green cells. Lighting and
projection were not yet synchronized/independently calibrated, so this is
**not** acceptance and is not evidence of 100% parity. No screenshot-tile
models were emitted by the generated pack.

For the separate optical ruler, place ordinary red and lime concrete blocks
at (-3,-58,40) and (3,-58,40) and teleport the spectator to
(0.5,-60,32), yaw/pitch zero. Set both clients to fixed 70° FOV with
FOV-effect scale 0, no view bob, equivalent mipmaps, fixed noon/weather.
Capture the two real 1280×720 ruler frames and run
`scripts/cimscene/orbit-camera-ruler.py --truth ... --ours ... --out ...`.
The theoretical projected cube bounds are derived from actual eight cube
corners. The tool rejects missing/mispositioned markers and edges differing
by more than 2 px; it reports the unadjusted front-face RGB difference.
The scene ruler must be separate from the model wall and removed afterward.
The tolerance score is now accompanied by raw/unshifted pixel equality
and delta counts across all seven angles. Neither one by itself proves
that geometry exists or the renderer is universally exact.

### Native physical placement correction (27 Dec)

The independent common-block ruler had identical measured bounds on the
NeoForge and vanilla clients (maximum edge difference 0 px, 0.32 px from
the theoretical bounds). Their unmodified concrete face median RGB still
differed by up to 10 channel levels: the different client versions'
lighting/color pipelines are not byte-identical by default. This is measured
baseline evidence, not permission to normalize away a model defect.

After both clients were pinned to noon and the calibrated camera, the
generated Create wall was 812 px wide (x=234..1045), versus truth 706 px
(x=287..992). The item-display block gallery used GALLERY_DZ=-1.04 blocks
and a camera-fitted subpixel xy phase law; the positional-light rig was
correctly compensated but the additional fixed-view bias moved the actual
models toward the camera. The block page/composite path now uses integer
child offsets and the actual (x+.5,y+.5,z+.5) anchor, compensating only the
entity's light-position shift. The unrelated item/fluid paths retain their
historic depth constant until independently measured.

Same native truth frames, same 61-state static-resource generated pack,
same angles, same noon/graphics settings, only the plugin placement changed:
- Truth/candidate wall width and x bounds exactly agree (706 px, 287..992),
  top y=14 px, versus the previous wall clipped at y=0.
- 0 → 32 of 61 cells pass the old tolerance across every required angle;
  48 fully covered; 13 remain incomplete. No missing captures.
- Across the same 402 valid crops (1,291,763 pixels), unadjusted mean absolute
  RGB channel difference fell from 40.4568 to 8.0714 (80.05% reduction).
- 0 raw RGB-identical cells on either run. Remaining geometry/shading gaps
  are genuine; the static pack omits runtime moving gear/shaft meshes.
- Latest CI seed pack from run 52083653426 contains actual captured #q
  models for all 61 selected states, including all 44 gearshift states.
  It contains zero px models. Next test must compare these real geometry
  captures, not claim the static-pack baseline represents the whole CI pack.

This is a calibrated native one-page improvement, not a full gallery
matrix or universal vanilla compatibility certification. Captured quad
atlas/animation and item/fluid coordinate corrections require independent
validation; there has been no main-branch deployment.

### Captured geometry replay and missing-subject correction

The source seed from run 52083653426 contains 61 actual #q meshes for
Create p0. Its 61 world-coordinate/state pairs exactly match the local
real NeoForge fixture (older enum casing and metadata differ).
`slice-gallery-pack.py` extracts a lightweight *test fixture* from the
original CI pack: source SHA1 is verified; the selected native context
hashes, 122 resolved rows and 61 states are retained; all selected paper
dispatch node values and 702 resources are preserved, with only unrelated
dispatch/atlas entries removed. No model geometry, tint, texture or sprite
is synthesized, camera-fitted, resampled, or replaced by a screenshot.

Actual native replay of that fixture exposed another silent failure: 44
gearshift cells were not rendered at all. The ctx keys are `qHASH`, but
both replay index builders dropped the leading q. Additionally the older
truth enum spelling (e.g. `part=START`) did not match canonical lower-case
resource-pack states. Preserve q in the mesh index, canonicalize only
state properties at lookup, preserve capture/position suffixes, and support
legacy bare digest inputs. Native candidate log: all 61 actual cells placed
and all 61 exact position-specific captured mesh hashes resolved; zero
missing CMD warnings. Shared mesh hashes may legitimately have more than
one resolved CMD, so compare hash identity, not only one representative's
numeric command.

The v3 ours receipt records distinct represented physical cells, not
display entity count: grouped models and real native world cells count
once, missing cells cannot pass. The actual command reports
`placed=61 represented=61 expected=61`. Old v2 ours receipts are not
sufficient, but v2 truth staging proof remains usable for the same scene.
Native seven-angle calibrated legacy-pivot report: 38/61 tolerance-green
(up from 32/61 with static-resource models); 31/31 fully covered gearshift
cells green, 13 gearshift cells incomplete, 7/16 panes and 0/1 full window
green. Raw RGB average channel difference 4.7257 (previous 8.0714; same
crop geometry, 402 samples). 0/61 raw identical. This is actual static
pose capture, not proof of moving shaft animation.

A centered orbit pivots on the actual world-cell bounding rectangle
rather than the old standing camera's eye Y. The radius, FOV, original
source resolution, angles and thresholds stay fixed. New receipts record
the pivot mode; strict joins derive the expected pose independently from
the manifest and reject the other mode. Legacy anchor mode remains
available for comparison. Centered coverage is tested separately; never
compare its tolerance score as though it used the legacy pivot.

Centered native parity: all 61 cells were fully covered at every one of
the seven angles (427 valid crops, no missing captures, no exclusions).
49/61 tolerance-green (41/44 gearshift, 8/16 panes, 0/1 full window).
Raw MAE 4.8806 over the new camera framing; raw identical cells 0. This
separate framing is evidence of full capture coverage and remaining
model/shading gaps, not a directly comparable paired MAE improvement.

### Independent physical illumination baseline
Ordinary red/lime concrete is identical in decoded source assets, as are
decoded grass/foliage colormaps. The actual native clients still differ.
`light-ruler-capture.py` and `light-ruler-report.py` verify seven real
fixed-camera states: day, sunset, night, and four increasing block-light
levels at night. Invisible native light blocks are staged and verified
via server state predicates. Camera calibration and all raw source frame
hashes must match the receipts; report raw patch medians and RGB deltas.
Baseline 1.21.1 truth vs 26.3 vanilla: noon median RGB delta red
(+8,+3,+3), lime (+6,+10,+3); sunset red (-3,+1,+4), lime (-1,-3,+3);
night deltas much smaller, highest block light near-identical. This is a
real cross-version lighting/sampling difference, not a missing mod texture.
No per-block screenshot color matching is used. Next compatibility
experiment derives lightmap sampling from the actual source client's
shader UV law (1.21.1 lacks 26.3's extra half-texel shift); test on native
light ladder first and do not ship if it regresses or is ignored.

### Native light-response shader experiment, explicitly not default
Actual 1.21.1 shader uses the legacy unshifted UV lookup into its 16×16
light texture; 26.3 adds a half-texel correction. In addition, the newer
lightmap generator uses a different nonlinear block tint and max-channel
gamma response. A candidate pack recreated the older classic Overworld
response using actual engine sky, block light and effect inputs (not fitted
to screenshots) plus the original texture-coordinate rule. Adding only
the UV rule improved independent seven-condition mean raw error
2.1643 -> 1.8228 but regressed sunset. The combined source-version response
reduced that error to 0.5587 (74.19% lower, six conditions improved;
brightest block light 0.368 -> 0.590). Native vanilla client successfully
loaded the two GLSL resource overrides; no client mod, asset recoloring,
per-camera fit, or screenshot texture. Test only, scope classic Overworld.

However the actual captured Create page with the shader, same pack and
centered camera, improved tolerance-green 49/61 -> 51/61 but increased
unshifted raw RGB error 4.8806 -> 5.9953 (427 same crops). Gearshift raw
3.464 -> 5.640; panes 8.756 -> 6.928. **Park, not a production default.**
The existing captured atlas encodes prior lighting assumptions, so the
next step is to rebuild its actual model-space texel/color/alpha treatment,
not to optimize the tolerance score or silently double-apply lighting.
The opt-in `legacy-lighting-experiment.py` reproduces the tested shader
pack exactly, verifying unchanged source model/texture resources.

### Native model-space atlas pilot (same raw quads, same centered orbit)
Actual raw mesh artifact `seed-captured-meshes` from CI run 52083653426
contains the source position/UV/color/light vertices, sprites and aliases.
We selected 61 state rows / 60 distinct actual meshes and rebuilt both
packs from the identical raw source input and client/mod assets; no
screen captures in either. The source baseline reproduced the CI fixture
(49/61 green, raw MAE 4.8692 vs 4.8806 for the exact CI pack slice).

The old ObjMesh tile sizing/optional bounds expansion relied on a fixed
wall camera projection (60.5 output px per block). The candidate pilot
`-Dcim.f2v.modelSpaceAtlas=true` chooses physical rectangle bounds and
native UV Jacobian density in source texels per model-unit. Source
non-square textures and rotated UVs are respected. Varying vertex tint
gets integer 2x source-chart oversampling, not a screen-fitted density.
No screen-space adjustment or resampling of captured screenshots.
For this selected family the 61 wrappers changed texture coordinates/
atlas resources, while the actual physical element bounds/rotations were
already identical (0 geometry extents changed); the atlas fidelity gain
does not rely on moving geometry.

Actual A/B on both calibrated real clients, same truth frames, same
centered seven-angle orbit, same stock lighting shader:
- 427/427 valid crop pairs, 61/61 represented; zero capture gaps/exclusions.
- Tolerance-green 49/61 -> 53/61 (full acacia window 0/1 -> 1/1,
  panes 8/16 -> 11/16, gearshift 41/44 unchanged).
- Raw mean absolute RGB error 4.8692 -> 3.6569 (24.90% lower), raw
  equality still 0/61. All three family mean raw errors improved:
  window 5.757->4.577, pane 8.710->7.848, gearshift 3.464->2.125.
This is a real improvement in model-space texture fidelity; no claim of
motion, arbitrary distance or full registry parity. Experimental flag
remains explicit/default-off pending wider family and close-range
validation, especially block captures that were scaled to legal model
bounds. A 512px tile cap throws visibly rather than silently lowering
resolution in the pilot. Production shader variant also remains
experimental; next compare it against the new atlas, verify native
transparency and color pipeline, expand full Create matrix and animate.

### Physically distinct packed-light groups — static native capture pilot

Re-running the classic shader on the better model-space atlas without
changing geometry produces 52/61 tolerance-green but increases raw
MAE to 4.9148 (vs 3.6569). The truth CI's world light field is a
different input from the per-quad captured light pair: every verified
page cell's front-air sample is (0,15), whereas most captured faces
are (0,14). We verified the 61 coordinate/state identities against the
source manifest before using that actual field. With the source field,
the stock shader's raw error is 7.5757 and the classic shader's 3.7908.
Do not equate front-air light with face/vertex light or choose a
setting based on tolerance alone.

A new camera-independent partition recognizes the native packed light
tail shape (41/42/47/48 columns), preserves every source row once, and
refuses unknown light, within-polygon gradient, non-final shade,
biome tint and translucent layer cases for this pilot. On the exact
61-state raw fixture there are 1,277 rows, all with constant
per-polygon light, 57 cells with multiple pairs, 326 rows whose pair
differs from the dominant per-mesh pin, and 948 whose pair differs
from the actual front-air field. The model builder emits one genuine
3D subset per pair and a whole-mesh fallback. The per-cell replay
selects explicit captured-context companion CMDs and pins each to its
own native packed light (no duplicate AO or front-air adjustment).
The flag `-Dcim.f2v.nativeLightParts=true` is required at both pack
build and runtime; default paths remain unchanged. No screenshot
resources were used. This static pilot does not yet update dynamic
world illumination, handle light gradients or animate the model.

The reusable `native-light-partition.py` and
`verify-native-light-render.py` instruments confirmed all 118
expected companion groups / native display spawns at precisely 61
cells, and compared the complete physical element multiset (1,277
polygons, unchanged bounds/orientations) against each original
wrapper. No duplicate CMDs, state selection errors or missing
placement receipts. Real dual-stack seven-angle comparison, 427
complete crops each, same centered cameras and original truth:

| Model-space atlas candidate | Tolerance-green | Raw RGB MAE |
|---|---:|---:|
| Stock shader, per-mesh capture pin | 53/61 | 3.6569 |
| Classic shader, per-mesh capture pin | 52/61 | 4.9148 |
| Stock shader, actual front-air field pin | 52/61 | 7.5757 |
| Classic shader, actual front-air field pin | 53/61 | 3.7908 |
| Native face-light groups, stock shader, field | 56/61 | 6.5465 |
| Native face-light groups, classic shader, field | 56/61 | 2.6832 |

The last candidate improves raw error by 29.22% against the same
field/classic flat pin and 26.63% against the previous atlas best.
Window 1/1, panes 14/16, gearshift 41/44; not exact RGB (0/61).
The pilot increases display count 61→118; no performance claim.
All camera rulers passed; observed a remaining background mismatch
in the real captures: ground horizon differs by 15px, and the truth
server had view-distance 4 while target had 6 despite both client
options set to 6. The earlier metrics remain paired A/B results
against the same truth, not a fully synchronized environmental test.
A new truth reference with server view-distance 6 is being captured
without changing geometry, client resolution or camera. Keep the
original evidence intact; do not silently substitute the reference.

### Matched environment acceptance (server view-distance 6 on both legs)

The fresh true NeoForge run (same modded assets, seven camera poses,
native receipt with 61 cells) eliminated the horizon discrepancy:
both clients' ground transition now sits at y=390 in the same
far-left image strip (truth used to be y=405). Independent projection
ruler still passes. Sky RGB at (50,50) is now [156,191,255] vs
[153,190,255], a real remaining cross-version color difference.
Re-join the untouched six target capture sets against the fresh
matched-distance truth, preserving original results:

| Matched-distance model-space candidate | Tolerance-green | Raw RGB MAE |
|---|---:|---:|
| Stock shader, per-mesh capture pin | 56/61 | 3.4079 |
| Classic shader, per-mesh capture pin | 55/61 | 4.6444 |
| Stock shader, actual front-air field pin | 54/61 | 7.3266 |
| Classic shader, actual front-air field pin | 56/61 | 3.5204 |
| Native face-light groups, stock shader, field | 59/61 | 6.2975 |
| Native face-light groups, classic shader, field | **59/61** | **2.4128** |

Both group variants pass all 44 gearshift states and 14/16 panes;
the complete acacia window also passes. The classic group candidate
improves raw error 29.20% from the previous atlas best under this
matched reference, or 31.46% vs the same-field/classic flat pin.
All 61 cells are represented and 427 exact corresponding crops
exist, but raw pixel-identical remains 0/61. Two genuine red pane
cells are c10,r2 (unconnected) and c9,r1 (north/south connected).
The prior three gearshift reds were sensitive to the mismatched
background; there is no evidence of exact dynamic motion yet.
Keep both experiment flags off by default. Next: isolate the two
pane cases under matched lighting and close-up orbit; then real
powered kinetic motion capture and registry expansion, not artificial
thresholds or fixed camera tiles.

Verification: Java package/selftests ALL OK including exact row
partition, gradient/tail refusals and companion ID tests; Python
native-light plan 4/4, native render receipt negative tests 3/3,
orbit instrument 16/16, legacy shader pack 2/2; shell audit 166/166,
diff check clean. Full remote CI matrix and live state/motion are
not yet measured. Captures/receipts under ignored local evidence;
the seven-angle contact sheet is a review image, not served content.

### Remaining pane discrepancy: actual base-game terrain variant RNG

The two full-orbit reds are dominated by grass behind/around the
thin panes, not a missing connected-texture primitive. The yaw+35
paired crops show almost unchanged wooden pane surfaces and widespread
grass differences. The actual 1.21.1 terrain fragment shader uses the
ordinary texture sampler; 26.3's terrain path uses derivative-assisted
nearest/rotated-grid supersampling. A diagnostic pack adds only an
explicit mipmap-0 nearest `texelFetch` terrain shader to the existing
best raw-MAE pack (independent source/target option validation; no other
resource edits). Native full seven-angle replay: 60/61 threshold-green,
raw MAE **2.470930**, versus 59/61 and **2.412829** on the unmodified
terrain path. Reject as default: tolerance improves but raw worsens.

The sharper diagnostic texture read reveals a second independent cause.
Actual client bytecode: both `Mth.getSeed(x,y,z)` implementations use
the same position hash; old `WeightedBakedModel.getQuads` chooses
`abs((int) nextLong()) % totalWeight`, whereas current
`WeightedVariants.collectParts -> WeightedList.getRandomOrThrow`
uses `nextInt(totalWeight)`. Both grass blockstates have the same four
equally weighted 90-degree rotations and same decoded texture.
`grass-variant-report.py` projects the actual ground plane at y=-60
(block Y -61) from the calibrated camera, correlates visible native
texels with the four source sprite rotations solely as a diagnostic,
and predicts rotations using the two actual random-selection laws.
153 well-observed grass blocks, **153/153 old and 153/153 new variant
predictions correct**, 106/153 different orientations. No per-pixel
background correction, no screenshot textures, and no gate changes.

Independent additional native close-orbit captures of the actual
same p0 cells (front, +35, -35, rear 180, upward; radius 2.7;
10 paired native frames, matching pose/state and whole-page
receipts). `native-model-mask-report.py` uses actual raw source
3D quads and decoded alpha sprites to predict visible selected-model
pixels, including occluders, and reports original RGB differences:
- Entire selected physical ROI: 155,030 pixels, raw MAE 1.4053.
- Source geometry/alpha-predicted foreground: 96,648 pixels, raw MAE
  0.4410; per-view 0.1667–0.5936. Interior only 0.4305; all foreground
  edges retained in the 0.4410 result.
- Other ROI: 58,382 pixels, raw MAE 3.0015.
These are supplemental geometric diagnostics, not a substitute for
the standing whole-crop gate. Actual best full-page raw metric
remains 59/61 and 2.412829; exact RGB 0. Both panes are near-matching,
not proven identical. Source/target base-grass variants are a genuine
cross-version difference; fixing mod model variant selection requires
respecting source random/context choices, not fitting the gallery.
Raw native images and direction-sensitive receipts preserved.

### First native Create motor-driven motion fixture — experimental

The source uses actual Create 6.0.10 creative motor and connected
shaft block entities in a reserved isolated world cell. No forged
shaft NBT: real ordinary neighbor updates drive the persisted
`Speed` from 0 to 16 to 0 RPM. Recorded each condition's actual
60-frame/3-second silent native client video at matching physical
pose and queried stable Speed before/after. The source shaft has
zero raw frame change at both rest conditions; while powered all
59 adjacent frame pairs changed (consecutive RGB MAE 3.0601).

The packed vanilla probe uses the real six-polygon source shaft
capture `create:shaft[axis=x,waterlogged=false]#qf8d0a3175db61654`
(CMD 100001, 6 model elements; no screenshot or substitute geometry).
Its console-only explicit `cim.f2v.kineticProbe=true` driver consumes
the source receipt's measured RPM, applies source
`KineticBlockEntityRenderer` angular law
`renderTime * speed * 3 / 10 % 360` (degrees) through native item
display transforms, preserving the captured stationary 22.5-degree
position offset and block-center pivot. This is measured RPM replay
on a native client, not automatic live bridge state propagation or
phase-locked source rendering. First video pass: target rest
0.0 adjacent-frame MAE, powered 1.8512 (58/59 changed frame pairs),
but **stop remains incorrectly moving** (3.1926 adjacent-frame MAE)
and dynamic appearance darkens due the capture's static directional
lighting and rotated item-normal correction. This is a genuine red,
not accepted motion parity. A second pilot changes only native
transform publication: skip repeated equal angles, explicitly stop
interpolation for a zero-speed sample, preserve quaternion
hemisphere on wrap. Retest against the same source videos. Source
shader/time/shading and automatic engine speed events still require
separate work.

Stop correction native retest: stop/run/stop all 60 frames each.
Vanilla powered changes every one of 59 adjacent frame pairs (MAE
1.9282); zero changes in both unpowered and stopped clips, and
before/after rest screenshot hashes are identical on each stack.
A separate chroma-only silhouette recurrence diagnostic (retaining
the original luminance-gated result to expose darkening) finds the
strongest lag at **19 frames in both real clients** at 20 Hz:
source correlation 0.98895, vanilla 0.99525. Expected source
square 90-degree recurrence at 16 RPM is 0.9375 seconds / 18.75
frames. The measured 19-frame period is genuine locomotion evidence,
not a phase comparison. Still wrong moving shading (gray area with
luminance threshold falls to zero in probe vs 5,156 source).

A third isolated native probe replaces exactly one item vertex shader
expression: use Color directly rather than extra item diffuse.
Old source block vertex shader has Color×lightmap, whereas the
target item shader mixes item diffuse before lightmap. This global
test-only bypass is not appropriate for arbitrary held items.
Native stop/run/stop again verified (58/60/60 target frames; source
60/60/60), no stop or rest motion, same 19-frame recurrence
(correlation 0.99103), gray-area range 3,141–6,391 instead of
0–6,395. It reduces severe darkening, but the animated material
still differs from source (source 5,156–6,736; powered frame delta
1.8274 vs source 3.0601). Keep experimental/default-off.

Actual Catnip/Ponder bytecode in Create's embedded
ponder-neoforge-1.0.82+mc1.21.1.jar provides a concrete next path:
`AnimationTickHolder.getRenderTime(LevelAccessor)` uses native
client ticks plus partialTicks, not server gameTime; therefore this
probe's period is right but absolute phase remains unverified.
`ShadeSeparatingSuperByteBuffer.calculateDiffuse` computes
`min(1, .6*(max(0,L0·N)+max(0,L1·N))+.4)` with normalized
renderer light directions and moving transformed normal. Its
shade-swap vertex path separates prior shading. The target item
shader already implements the same scalar formula, but the current
captured pack has source diffuse baked into texture and artificial
full-light normals. Next architecture: capture real pre-diffuse
vertex color, actual native source normal/light vectors and phase
metadata; carry normal-faithful native plane transforms and replay
true dynamic diffuse rather than globally disabling item diffuse or
baking a sequence. Feed speed/state automatically through the
native engine bridge; test phase/state changes from real mods then
expand registry. No claim of whole-world motion parity.

All source/target motion videos and native receipts retained locally.
A silent 8.9s side-by-side review clip uses original native frames
from the actual motor and experimental target; camera is matched
and crop is labelled, no frame phase warping. Close-orbit contact
sheet is also saved. Native tests ran only on private virtual
display, closed afterward. Restored best static pack/manifest;
experimental terrain and motion shaders not promoted.

## 2026-12-27 — native default instancer and pre-diffuse normal pilot

The earlier Catnip-only architectural premise was incomplete: on the
actual default Create client, the ordinary BER path is skipped in favor
of Flywheel. A source observation initially produced live motor video
and **no Catnip vertex receipt**. The isolated backend-off experiment then
captured actual Catnip source attributes; the setting was restored,
and a separate native default-backend run observed the model passed to
the real Flywheel instancer. No source shader or rendered output was
replaced by the diagnostic agent.

The version-pinned isolated Java 21 agent in
`scripts/cimscene/native-shade-agent/` records the true source renderer
locals *before* and *after* diffuse, physical normal, normalized
light directions, packed light, client render time and actual speed.
Its independently observed live Flywheel model uses 24 vertices,
36 indices, ENTITY cardinal lighting, smooth_when_embedded light shader,
AO true, mipmapped block atlas. The actual unrotated mesh colors are all
RGBA (1,1,1,1); the X shaft's actual instance quaternion is -90°
around Z, then 22.5° rest offset around X. Its native shader uses the
same entity light-direction law, rather than the alternative chunk
cardinal polynomial. Source fallback 2,355 complete actual draw samples,
56,520 vertices (1,717 rest draws, 638 at 16 RPM), match the independently
computed diffuse to 1.40e-7 and angle to 5.30e-6 radians. The fallback's
light vectors are (±.16169043,.8084522,∓.5659165); packed light at
this fixture is sky 15, block 0. This is measured fallback light,
not a blanket claim about Flywheel smooth lighting.

The actual fallback and default mesh positions and normals match
within 9.47e-8/9.26e-8 blocks/vector components after native instance
rotation and camera translation removal. The default's native UVs
are **not identical**: eight sprite-local components changed
(end-face orientation). The replay derives the true default atlas UV
into the source sprite-local coordinate system, via actual paired
vertex UVs (affine coordinate residual 6.93e-14). No image matching
or fitted lighting coefficients. All 24 original geometry corners
match within 1.70e-6 blocks. The resulting capture is separately
content-addressed `qf3e51eb8e85d2c31` instead of overwriting original
`qf8d0a3175db61654`.

The native-normal item path is scoped to an explicit hash via
`-Dcim.f2v.kineticNativeNormalHash=f3e51eb8e85d2c31` at both build and
probe runtime. It emits a true local south plane and restores the
physical rigid model rotation at the native item-node transform;
the real item diffuse now sees the actual moving normal, not a forced
full-light normal or pre-baked static diffuse. No global item shader
override. Separate classic lightmap experiment was used as in the
previous native trials. All 256 randomized corner and normal matrix
tests pass. With the new flag **absent**, the prior static Create
pack was rebuilt: all 13,418 resources exactly equal, no additions
or removals, and resolved manifest byte-identical. The best actual
static full page remains 59/61 tolerance-green, 427 crops, raw MAE
2.412829, zero exact; it was not regraded using the shaft diagnostic.

Two independent native target stop/run/stop trials used the same
source-observed 0→16→0 RPM on vanilla and the same camera. The second
trial verifies actual spawned model key + CMD from server response
(`qf3e51eb8e85d2c31`, 100001.0); hard-coded receipt labels are no
longer accepted. Source and both target runs each captured 60 frames
per condition. Both target rested and stopped clips have exactly zero
consecutive raw RGB change and matching before/after still hashes.
Source default powered consecutive RGB MAE 3.04560; new target
3.03596, independent repeat 2.96500, versus old frozen-shade
1.9282 and global bypass 1.8274 in previous native trials. This is a
motion activity metric, **not** per-frame image equality. Old target
gray area could fall to zero, new target stays 4,739–6,393 on the
repeat (source 5,157–6,735, with additional adjacent native shaft
geometry). Current source strongest chroma recurrence at 18 frames
and target at 19, earlier source at 19; native 20 Hz capture jitter
and independent sample clocks preclude absolute phase claims.

Matched rest central-side geometry diagnostic (middle 44% of shaft,
excludes source's adjoining shafts and endcaps, retains edges):
2,732 source-predicted foreground pixels; old raw channel MAE
7.379453 -> **0.141532**, same value in two independent new runs
(98.08% reduction). 865 model pixels remain nonidentical.
The full 5,890-pixel ROI raw MAE 7.375325 -> 1.919298. This is an
honest one-view model diagnostic, not a replacement for full orbit
acceptance, and does not prove exact powered phase or lighting in
all contexts. Keep opt-in.

Real recordings, renderer receipts, native bytecode, separately derived
pack and native rest-mask/motion reports are under ignored local
evidence. Java package and selftest ALL OK, 5 new negative/instrument
unit tests, 3 previous diagnostics, 166 workflow shell blocks, diff
check. Best static pack restored, Flywheel DEFAULT restored, private
virtual display and test JVMs closed.

Next: bind live layer data (not RCON receipt replay) to the normal-faithful
model via the existing `LiveBridge.track/adopt`, `LiveBridge.tick`,
and actual `save\tx\ty\tz` request for the tracked native block entity.
The existing engine's `cim.live` Function is already used by the
gallery plugin; inspect whether its save/tick receipts carry actual
Create KineticBlockEntity Speed changes. Reuse scanner proof
`KineticBytecodeScanner` and version-independent data contract.
Verify real motor placement/disconnection drives actual layer state,
automatic vanilla rotation/stop and removal without injected RPM.
Phase still needs a source client/server clock and interpolation
contract; expand to native multi-axis shaft/cog/gearbox states only
after actual bridge and arbitrary-angle tests. No changes to the
separate engine checkout in this milestone.

## 2026-12-27 — actual embedded runtime kinetic state, no RPM replay

The previous motion test consumed a source speed receipt manually.
This pass instead booted the owner's already-installed Crussty /
c-neopaper runtime in a fresh isolated fixture (copied runtime
infrastructure, **no existing Paper/layer world**, no edits to the
separate engine checkout). Actual 26.3 Paper + embedded NeoForge
1.21.1 Create 6.0.10 loaded together. Verified source engine
`cim.live` Function ready, not a harness replacement. The gallery
plugin is served on its namespaced command (the real engine also
registers /cim).

The default-off console-only `cim.f2v.kineticLayerProbe=true` pilot uses
the existing `adopt/tick/save/release` native layer protocol:
two real shafts adopted at (32,-57,9) and (33,-57,9), then actual
creative motor (31,-57,9) facing east adopted and removed. The isolated
tick owner polls actual source BE save SNBT, strictly parses **top-level
Speed** (rejects absent/invalid/duplicate/nested-only values), and
updates the true-normal native display *only on actual state changes*.
No command supplies a speed value. No source receipt supplies the
RPM; it is used only as an independent truth camera / expected state
comparison. No normal gameplay carrier-placement claim; this is the
actual embedded source + native display pilot. Source known model
key `qf3e51eb8e85d2c31` and native CMD100001 confirmed from actual
spawn commands.

Native saved shaft data really changes:
- rest: `{NeedsSpeedUpdate:1b,Speed:0.0f}`
- connected: `{Network:{Capacity:262144.0f,Id:8521215156167L,Size:3,Stress:0.0f},Source:[I;31,-57,9],Speed:16.0f}`
- disconnected: `{Speed:0.0f}`

Three live server trials (first console, two actual vanilla visuals).
Second visual run uses explicit successful ticker count and cumulative
incomplete-tick telemetry. Rest: 44→137 samples, 2 ticked BEs,
0 incomplete; powered: 189→258, 3 ticked BEs, **1 incomplete**;
stopped: 310→380, 2 ticked BEs, same 1 incomplete. The three
sampled speeds are 0→16→0; no scripted appearance/animation speed.
Real source position and network size=3 are proven, source state
removal and display despawn run through the existing layer contract.
Independent red/lime optical ruler passes both embedded client trials.

**Engine blocker found, not hidden:** actual motor's first powered
tick raises NPE in inherited ServerLevel.sendParticles
(`this.players` is null, Create KineticEffectHandler.spawnRotationIndicators).
The existing facade overrides players() but the inherited particle
method reads the uninitialized field directly. The protocol logs only
the first tick exception; our explicit successful-ticker receipt
records the one incomplete tick. Later motor ticks succeed, and real
propagated native speed is present and returns to zero. Do not equate
this isolated liveness pass with full motor/particle parity. A no-op
particle override would conceal the unsupported visual lane rather
than fix it. Next use an isolated engine worktree at the known
c-neopaper commit bf51deb if appropriate to implement actual particle
event capture/forwarding, not empty swallow; leave owner's main
checkout intact. Investigate actual RotationIndicatorParticleData
codec/renderer, preserve source parameters, and prove no ticker
failure on real motor start plus actual event delivery. Then integrate
the verified source sample path with normal tracked carrier lifecycle
and registry-wide multiple models/axes (motor and adjoining shaft
display coverage absent from this shaft-only pilot). Absolute phase
and arbitrary-angle full source/target motion parity remain unverified.

Real dual-stack video: first embedded target 46/60/60 frames
(rest/powered/stopped; first rest capture dropped frames); repeat all
60/60/60 at 20fps. Source powered adjacent raw RGB MAE3.045596,
actual target powered 2.994749 then 3.017015, **zero** changes both
rests, target start/end still hashes identical. Source strongest
recurrence 18, target 19 video frames on repeat (.99443), no phase
matching. Both actual embedded target runs reproduce the same
central-side 2,732-pixel model diagnostic MAE0.141532 (full 5,890 ROI
1.919298). This remains separate from the unchanged, honest static
full-page gate 59/61 tolerance-green, 427 crops, zero raw exact.
Actual source contains motor+neighbor; target displays only tested
shaft. Contact sheet and 9s silent cropped native review footage
label the source fixture and target shaft-only pilot, no frame warp.
All isolated inputs/evidence in .local-evidence/local-orbit-smoke
(embedded-kinetic-server, run-embedded-kinetic-server.sh, client
launchers, truth-flywheel-material-motion, vanilla-shaft-motion-embedded-layer
and -verified, both ruler reports, native motion and rest-mask reports,
server logs including motor failure). The earlier normal static
isolated server and pack were not changed. Actual embedded and
client JVMs exited and private Xvfb :77 closed. Java ALL OK, 3 new
instrument Python tests, 5 prior native-shade tests, 166 workflow
shell blocks and diff check passed. No main push.

### Native particle event receipt (engine exception repaired)

The separate c-neopaper worktree `fix/native-particle-receipts` at
6585dad (based on bf51deb; owner's main unchanged) overrides both
facade ServerLevel sendParticles overloads. Its request-scoped,
reused receipt buffer serializes real ParticleTypes.CODEC JSON with
the world registry, broadcast/recipient and force bits, the native
packet's origin/count and float delta/speed fields. It reports no
facade network deliveries; no dust substitution. Actual codec errors
remain failures; calls outside the synchronous bridge are explicitly
unsupported. Native Paper-side instrument records these rows, not
fabricated effects. Normal production multi-world routing and render
consumers remain to be implemented.

Real embedded Create6.0.10 motor toggle on isolated Paper26.3, the
same real vanilla client and camera: actual 0→16→0 RPM; 337 native
samples; 2/3/2 successful tickers, **0 incomplete** versus previous
one. Actual console-only repeat 83 samples also 0 incomplete. Both
native motor starts produce a real `create:rotation_indicator` row:
origin (31.5,-56.5,9.5), 20 requested particles, broadcast, force
false, zero delta, packet speed1; codec options color2293538,
speed10, radius1 .75, radius2 .65, life_span10, axis x. 2 actual
requests (40 requested particles), no ticker exception. These events
reached the Paper plugin as data only. **Zero custom-particle visual
credit**: vanilla neither registers this Create particle nor runs its
factory/animation. Source's actual custom sprite and native client
motion/timing must be translated, not mapped to generic dust.

Native target video 60/60/60 frames, powered adjacent RGB MAE3.025039
vs source3.045596, both unpowered/stopped 0. Central static model
2732 pixels MAE.141532 (865 nonexact), full5890 ROI1.919298. Same
native projection ruler passed. Shaft-only target vs whole source
fixture, no phase equality or full visual coverage claim. Static
page unchanged: 59/61 tolerance-green, 427 native crops, 0 exact RGB.
16 engine JUnit checks (including new scope/packet rows), Java pack
selftest ALL OK,3 receipt Python +3 prior native-layer parser tests.
No full CI matrix or hot-path profiling claimed.

Evidence under .local-evidence/local-orbit-smoke:
native-particle-engine-build-v3.log, native-particle-exact-jars.txt,
embedded-kinetic-particle-v3.log, native-particle-v3-console-repeat.log,
native-particle-v3-receipt-report.json, vanilla-shaft-motion-embedded-particle-v3/,
shaft-motion-embedded-particle-v3-report.json,
shaft-rest-mask-embedded-particle-v3-report.json, embedded-kinetic-particle-v3-ruler-report.json.
Isolated engine module candidate kept for next tests; original jar
backed up, independent static pack unchanged. Server stopped normally,
private Xvfb :77 closed. Next: capture actual short-lived rotation
indicator source frames and factory behavior (start within first
0.5s, not the existing delayed motion clips), preserve native sprite,
lifetime, billboard and path in a real vanilla-compatible representation,
prove actual visual response with native event origin and real timing.

### Real source rotation particle capture and native vanilla visual pilot

Observed actual Create 6.0.10 factory: the indicator is visible only
when local client wears goggles (or factory world is not the active
client world). Actual ordinary source viewer with no goggles creates
20 particles but renders none; with real `create:goggles` equipped,
20/20 are rendered and all expire. Source uses Minecraft glitter
sprites 7→0, lifetime=10+uniform[0,31], base quad size .075–.15
(random), initial tint (144,255,144), fades toward (34,255,34) after
half-life, alpha and radius evolve independently. Native X/Y/Z path
uses actual client animation clock; all particles spawn at same
initial phase, not individually randomized angles.

Read-only ASM probe of real Create constructor/tick/visible render
and actual move-clock records two real runs. The same Java
NativeRotationParticle evaluator used by the target was compared
against run v2's native clock, age/life and actual source state:
**1071 actual source movement/appearance samples**, 575 visible
render-age receipts, 20 visible / 20 hidden, 40 expirations.
Max position residual 0.0000622696 world units (bounded by roughly
one 65536-entry trigonometric lookup step), radius 4.84e-9,
RGB 4.99e-9, alpha 4.84e-9; no sprite mismatch. This is model-state
agreement, not equal per-frame visual output.

Build source-derived pack overlay from actual 1.21.1 eight 8x8
glitter sprites, source transparency plus alpha variants, physical
one-plane billboard models, dynamic tint and fullbright display.
2338 new resources, every base resource byte preserved. Candidate
v1 south-only face did not render on target although 20 native
displays spawned and expired. Candidate v2 double-sided plane
calibration actually renders source glitter geometry (direct item
display calibration is separately labeled, not parity proof).
Actual v4 event-driven trial: real embedded source motor activation
emits the native codec row; Paper consumes event, zero displays
without goggles fixture marker, 20 displays when the marker is
equipped, all 20 expire, 0 incomplete native ticks. The actual
vanilla screenshots contain the animated original sprite, never
a screenshot tile. 150/150 source frames, 149/150 target frames.
Independent camera ruler PASS. With goggles the source crop peak
green count exceeds its own negative control maximum by1568
pixels; target excess878. This establishes visual liveness plus
a negative control, **not pixel or phase parity**. Timing offsets
between separate source and target video recorders are not synchronized.
The target lacks motor+neighbor geometry, independently selects
native-rule random life and size, has a server clock instead of
the original client clock, and the item render pipeline visibly
darkens the sprite; exact translucency and alpha compositing are
also unverified. Target only uses explicit probe helmet marker,
not complete production goggles mapping.

Actual evidence: truth-rotation-event-v1/v2/ (native five-second
videos), truth-rotation-event-v2-native.csv, rotation-native-math-audit.json,
rotation-indicator-overlay-v1/v2/ with native sprite SHA256 receipts,
vanilla-rotation-event-v3/ failed one-face control,
rotation-v4-calibration.png, vanilla-rotation-event-v4/,
embedded-kinetic-rotation-v4.log, rotation-particle-visual-v4-report.json,
embedded-kinetic-rotation-v4-ruler-report.json,
rotation-indicator-v4-native-comparison.jpg. Prior failed trials
preserved; v4 visual-liveness gate passed. Maven offline build,
pack selftest and 6 prior parser tests passed. No full matrix or
profiling claim. Previous embedded pack 98bb44d32fccf1d93cc8398fcdc455bd8a164118
and independent static pack 0dbe31282c8787907d1e397c4b046a1fad867fa7 restored/unchanged.
Isolated server stopped normally, private display closed. No push.
Next: physically accurate fullbright/tint and transparency under
native multi-angle same-light direct carrier and particle comparison
without global item shader regressions; normal carrier registry and
world/recipient/goggles routing; full motor/neighbor geometry and
phase sync. No increase to static 59/61 tolerance-green or exact
pixel count from this pilot.

### Complete real embedded kinetic fixture (motor + neighbors)

The full CI seed already had 12 creative_motor rows (six orientations
and captured variants), but the earlier isolated pack intentionally
selected only the shaft. Captured east motor q74e5e2ebbd9916c1
has 76 faces: actual baked housing asset 70 faces, and final six
actual captured half-shaft faces (X 8..16 in block units). Reuse
exact 70 existing housing rows; derive moving part from the actual
default Flywheel `OrientedRotatingVisual` instance, not the
CI pose. Real native source captures at X31, X32 and X33:
each 24 vertices/36 indices, ENTITY diffuse, smooth embedded light;
shaft mesh X32 and X33 byte-identical. Motor base quaternion
Y+90°, shaft -Z90°, all real offset22.5 and axis X+. Shared source
atlas mapping residual 6.93e-14, existing shaft geometry match
1.69234e-6 world units. Separate q34e07f07773b4e2a housing 70
and q3821ffd578be8183 physical moving six faces with native UV
and pre-diffuse normals, existing qf3e51eb8e85d2c31 on both
connected shafts. Actual isolated combined pack also includes
source sprite particle overlay; no screenshot tiles.

Opt-in `cim.f2v.kineticFullFixture=true` bridges actual source
adopt/tick/save/release to four real vanilla display parts (two
shafts and motor housing/rotor). Lifecycle visible parts 2→4→2,
independent real top-level native Speed sampled for each BE,
shared local motion clock, source phase not synchronized.
Real render at close yaw35 and powered orbit35/125/215/305:
all five actual views represent motor housing. Source and target
have 60/60/60 motion frames, source/target powered middle-shaft
adjacent RGB delta 3.049982/3.038498, unpowered/stopped 0. Actual
2/3/2 successful tickers; 548 native source sample steps, zero
incomplete; all three real saved BE speeds16 when powered, 0
for shafts on disconnect and motor absent. Source optical ruler
vs vanilla PASS. Two rest model masks: center6306 pixels raw MAE
.155778 (2267 nonidentical), neighboring11990 pixels .159105
(4471 nonidentical); stopped same. Motor housing mask raw MAE
8.706220 close, 7.279755/6.408255/7.062062/6.394373 for four
orbit views. Motor purple pixels 7097 vs7149 close, all views
nonvacuously present. Notice residual darker housing: captured
housing uses CI context sky14 and per-face mixed lights; live
source fixture not same light context. Need native current source
housing face-light/color capture; do not fit image values.
Independent motion phase and background scenery differ, 0 exact
whole-scene claim. Static 59/61 tolerance gate unchanged.

Evidence: truth-kinetic-fixture-v2-default-x31/32/33.txt,
truth-kinetic-fixture-v2-motion/, raw-native-kinetic-fixture-v1/
fixture-model-receipt.json, classic and particle overlays,
vanilla-full-fixture-v1/, native-full-fixture-v1-report.json,
shaft-motion-full-fixture-v1-report.json, full-fixture-v1-ruler-report.json,
native-full-fixture-v1-comparison.jpg. Real screenshots delivered.
Maven offline build, Java pack selftest ALL OK, four native-layer
parser and three particle receipt tests pass. No full matrix or
profiling claimed. Both isolated pack baselines restored, servers
exited normally, private Xvfb closed.

User next asked about actual motor face-specific mini menu.
Actual Create `CreativeMotorBlockEntity.addBehaviours` creates
`KineticScrollValueBehaviour` and `MotorValueBox` with actual
rotation speed range -256..256, default16 and callback into real
kinetic update. This interaction not represented by current fixture.
Next capture native hover/hold interaction with matching player
camera and face, derive native positioning and value board, connect
actual embedded ScrollValueBehaviour and real speed propagation.
Do not claim equivalent stock client UI without real validation.

### Native value setting proof and rejected stock-dialog experiment

Actual real Create source, north face from eye at (31.4375,-56.5,6.6):
native value box 16 RPM, source right-button held opens its original
two-row board; release selected 120 and actual motor + both shafts
saved ScrollValue/Speed120. West face no UI. Native motor behavior
slot is at 31.4375,-56.5,9.21875 on north face, scale .5/font .015625.
Native original ScrollValueRenderer invokes wideOutline() which is
VALUE_BOX_HOVER_6PX from original icons.png tile (2,8), not a screenshot.
Engine proof bridge uses adopted real block outline shape clip, original
slot transform fromSide/testHit and original KineticScrollValueBehaviour
setValueSettings with actual native ValueSettings(row,magnitude).
No direct Speed NBT change; native code calls its own network callback.
This is a narrow motor proof, NOT universal production widget routing.
Actual v2 vanilla right click and native stock dialog selected 120, native
all 3 changed to 120; clicking wrong face left all 120; reverse clicked,
native all 3 -120. 930 native sample steps, zero incomplete. Source
original hold-release and target real stock dialog intentionally
different; this dialog was REJECTED by the user, and must not ship.
Actual hover icon/anchor and text are proof only. Cleanup v2 exposed a
listener-unregistration proxy failure fixed by lifetime registration;
actual separate headless v3 lifecycle repeated spawn/on/off/stop/stop
twice (70+64 samples, zero incomplete), all six releases and server exit0.
Source/target packs restored, temporary isolated op revoked, tutorial
option restored, no owner normal worlds modified. Native source and
target screenshots and log hashes: native-motor-ui-v2-report.json,
truth-motor-hover-v1-*.png, vanilla-motor-ui-v2-*.png,
native-motor-hover-v2-comparison.jpg, native-motor-ui-lifecycle-v3-receipt.txt.

Latest user explicitly rejects vanilla dialog and requires UNIVERSAL
every mod, with existing menu framework. Verified exact historical
ScreenHud, ScreenPack, HudFrame, HudPack, HudService, CameraLock,
ScreenWidgetEvent were removed by c-neopaper 43ca41b refactor
(engine extraction); c-imagine F2vPack currently reports HUD/GUI
contributions absent. Existing LiveLane is a partial port of old
ScreenHud live driver only. Restore shared menu/HUD renderer, font
atlas/camera lock/virtual pointer and widget event plumbing into
c-imagine, not stock dialog nor a separate special motor UI. Generic
schema and native behavior adapters/scanners should work across mod
families; use actual motor only as test fixture and verify additional
native widget types without per-block special UI. Actual source board
texture is original value_settings.png and real source layout logic.
Stock 26.3 cannot send raw mouse release or client GUI cursor to
server; preserve existing pointer/camera-lock architecture and test
actual packet/input semantics, explicitly report limitations. No
claim universal until registry coverage.

Native motor control engine proof commit 80c3aff.

### Shared UI restoration checkpoint (not yet a live renderer)
Recovered the original HUD shader, font, layout, frame, carrier service,
camera lock, keyboard and screen-scanner sources from the pre-43ca41b
engine tree. ScreenPointer extracts the historical virtual-pointer
calculation; ValueWidgetOpenEvent provides a renderer-independent
control descriptor and validated callback. NativeMotorUiProbe no longer
imports or opens a stock dialog: absent a consumer it explicitly refuses
to open an editor. The existing actual native motor callback is retained
as a fixture, not a universal control implementation.

F2vPack exposes an opt-in restored HUD pack contribution; runtime
installation and default-off byte comparison still pending. Maven build
v4 succeeded, HudPack font width test matched the actual client font
with zero mismatches; ScreenPack, ScreenPointer and F2vPack selftests
passed. Standalone scanner baked 38 Create scenes both in the Create
fixture and the 12-archive multimod fixture. No additional mod scene
was proved; investigate discovery gaps using real native class index.
These are offline artifacts, not proof of actual vanilla screen output.
Next: shared runtime layer and generic provider descriptors from actual
native widgets, real client rendering and input, original source art.
No user desktop testing; isolated private display only.

### Native value board schema
Inspected real Create 6.0.10 ValueSettingsScreen/ValueSettingsBoard and
AllGuiTextures bytecode (native-value-settings-screen.javap etc). The
board carries title, arbitrary row labels, max, milestone interval,
formatter icon mode, and actual selected row/value. Added native motor
describe operation that calls the real createBoard and getValueSettings
after the same native ray predicate; no inferred signed-slider layout.
This narrow provider is still specific to the proven motor behavior
whose createBoard does not read Player. Broader provider discovery and
true actor context remain pending. New shared Control passes the native
row/value model and validated original face ray through pointer motion;
ValueBoardLayout reproduces native coordinate math; 553 exhaustive
row/value round trips plus dimensions and clamp checks passed. Gallery
changed classes compile and engine Gradle tests/jar build pass. No
actual native describe receipt or rendered new UI claimed yet.

### Dynamic source sprite registry
Added WidgetAtlas to the shared ScreenPack opt-in lane. Scans every
declared static source sprite without checking mod/block IDs; exact
namespace or unique source asset only. Separate glyph range leaves
existing scene and capture IDs intact, source rectangle pixels copied
directly, unresolved sprite ledger explicit. Create scan baked 284
original sprites / 308 glyphs, 53 unresolved. Actual multimod 12-jar
scan still produced 284 sprites / 308 glyphs, 338 unresolved and 38
static scenes: more modes must be discovered, not claimed.
All 18 native Create board source fields (incl brass frame) discovered.
Compared 10 exact value-setting fields to original source PNG: 5233
pixels, zero unexpected differences (transparent advance pin allowed).
Changed classes compile; no on-screen dynamic widget draw yet.

### Real shared custom widget host, native player proof (15:44 CET)
The scoped shared host now opens original Create-style board art from
actual scanned source sprites and dynamic column/crop, row/stretch and
fill primitives. No stock vanilla dialog/inventory. One skin for native
ValueSettingsBehaviour family; other provider families remain uncovered.
Native original createBoard receipt: title Generated Speed in RPM,
rows ⟳/⟲, max256, milestone32, iconMode=false, initial row1 value16.
Actual vanilla client accepted merged pack SHA1
e8dcdf326d25848e131855437cdbe29fedcd44ad (zero asset collisions with
base), board visible in open.png. Real native scene hover and right
click opened; left click changed actual native motor 16→17 (initial
cursor half-pixel rounding issue). Actual Xvfb mouse look changed
player Rotation 0,0→126,54→156,58.5 while the camera stayed fixed,
pointer moved to 256 on screen, actual left click changed motor and
both shafts to 256 independently observed via get+fixture-status.
Wrong-face click leaves256, reopen and sneak cancel leaves256. Source
right-release cannot be observed by stock protocol; explicit left-click
confirm/sneak cancel is current custom UX. No UI event errors or
incomplete tick matches; native sample1387 confirmed actual Speed256.
Actual image moved2.png, evidence receipt.sha256 and actual-selected.txt
in restored-widget-host-v1. Vanilla tutorial and transient mount hint
remain visible; hand follows pointer look and rotates, source native
background gradient missing, non-ASCII labels show ?; not pixel-exact.
User explicitly wants shared every-mod presentation; next generic
session-local hand visibility and original source dim (native source
renderBackground alpha80 RGB16), then broader discovery of actual
native widgets. User-visible screenshot delivered. Isolated pack/jars
restored, 3 adopted cells released, op revoked, server exited0, :77 closed.

### Shared modal presentation candidate
Source ValueSettingsScreen.renderBackground bytecode computes dim
alpha80 (fade over20 ticks), RGB16: no true spatial blur in this
native reference. Added soft RGBA 0x50101010 backdrop glyph in shared
opt-in HUD and modal Dim policy. Source actual 26.3
FirstPersonHandsAndItemsRenderer reads AvatarRenderState.isInvisible
and skips empty-arm draw when true. Added session-local
ModalPresentation metadata packet carrying the current server shared
flags with only client-side invisible bit set; restores the actual
current flags at close and never mutates server gameplay visibility.
Not verified on client yet, held items remain uncovered. Initial
pointer now keeps half-pixel coordinates through native nearest
selection, no accidental 16→17 from integer rounding. Compiled changed
classes, ScreenPointer and HUD full actual-font selftest passed.
Next actual private visual proof: dim source comparison, empty arm
gone while menu, restored after close, actual server visibility
unchanged, initial no-movement selection does not change motor. User
requires these presentation behaviors universal across provider families.

### Real shared modal presentation proof (15:57 CET)
8f77561 tested via actual native Crussty + vanilla 26.3 client, served
pack SHA1 6c3cdf4df8b72081c72cb05bd170add54d189a50. Original native
board returned selected16. Actual open-settled.png shows empty hand
gone and soft background; closed.png restores arm and original
background. 45,000-pixel matched sky ROI before/open/closed means
[155.5402,191.1787,255] / [111.7679,136.1765,180] /
[155.5402,191.1787,255]. Actual alpha80/RGB16 reference formula raw
MAE0.173; closed sky byte-exact. Matched arm ROI of 25,300 pixels
changed while menu and exactly restored (MAE0). No active_effects
during screen. Actual left click without mouse motion selected16 and
all three actual native motor/shafts remained16, 2467 samples at receipt.
No matched event errors, hand metadata failures or incomplete ticks.
Transient dismount hint disappeared; unrelated tutorial disabled only
in private test client then original options restored. Real screenshot
open-settled.png delivered. Source actual background is dim, not actual
spatial blur; optional generic blur remains separate from parity.
Native local hand visibility has only been tested for an empty hand.
Not every mod yet (screen/art coverage unresolved); next actual generic
native behavior/provider discovery and additional mod UI test, glyph
coverage (actual non-ASCII row labels render '?') and optional mod-fidelity
background effects. Server exited0, private :77 closed, test op revoked,
baseline pack/jars and private options restored. Evidence directory
restored-widget-host-v2 incl screenshots/states/receipt.sha256.

### Real native widget family discovery (16:07 CET)
Added engine NativeValueWidgets provider (actual reflected loaded
ValueSettingsBehaviour API), native input handler canInteract, native
bypassesInput/mayInteract/isActive/wrench/side/testHit and unique netId.
Actual SessionServerPlayer context mirrored, not null Player; real
createBoard/getValueSettings and setValueSettings, generic row/max
validation. One-use actor-scoped original ray/token and original native
BE/control/board validation; expired/cancelled/stale/replayed selection
rejected. Paper still owns authoritative world occlusion/actor state;
this proof is isolated native fixture, NOT production interaction lane.
Read-only native anchor census uses actual slot transforms. Console
test fixture derived candidate rays from those anchors (not hardcoded
face) on 3 real Create blocks, native confirm and save:
creative_motor initial row1/16→17 (ScrollValue17,Speed17);
rotation_speed_controller row1/16→17 (ScrollValue17, Speed0);
pulse_repeater DIFFERENT BrassDiodeScrollValueBehaviour, 3 rows
Ticks/Seconds/Minutes, max60/milestone10, row0/2→3 (ScrollValue3).
Each native open rejected out-of-range value, replayed token, cancel
and separate valid apply. Full multi-packet RCON receipt actual
4623 bytes at generic-native-widget-family-v1/native-receipt-full.txt,
SHA256 5ccb797b953229855dfef2ff1e39e2b46e0e8b714266c75e23dcb988e00dae1e.
All three fixtures released; server exit0, original isolated jars and
pack baseline restored. Two engine Gradle tests/jar builds passed.
This proves engine native provider FAMILY generality, not yet actual
HUD route or other mod families. Next replace motor-specific fixture
frontend with generic provider bridge, actual visual second widget,
multi-mod sprite provenance and coverage.

### Real generic HUD second-device proof (16:15 CET)
The former motor-only presentation fixture now uses
NativeValueWidgetProbe, the generic native widget open/probe/apply/cancel
protocol (engine e15ceab), native board descriptor and shared
ValueWidgetHost. Session finish callback cancels native token on close,
refusal, sneak, or failure; apply closes even on exception. Empty hand,
operator-controlled isolated fixture only, production actor inventory and
Paper occlusion wiring pending. Motor actual click opened its generic
native board and unchanged confirm retained16. Second pulse repeater
source geometry uses existing CI-seed g54815 model (five true 3D elements,
original source textures, no framebuffer); separate direct item key and
five exact dependent pack entries, no texture collision. Same generic
provider discovered actual BrassDiodeScrollValueBehaviour, native title
Redstone Interval, Ticks/Seconds/Minutes, max60/milestone10 initial2.
Actual vanilla resource pack SHA1 e79b4ec7cc055a27207e99ce51bb2dc355743880
loaded. Actual right click opened rendered three-row modal,
actual look rotation [0,90]→[141.00002,90] moved selector 2→60 ticks,
actual left click native save ScrollValue60, State0; independent motor
remained16. Native layer 1992 samples, 4 ticking, incomplete0, failure
empty. Screenshot second-selected.png delivered. Actual source trust:
geometry/board/schema native; visual exactness vs native client
repeater menu still unmeasured, source formatter/arrow glyphs pending.
No claim universal every mod; additional mod families and source-art
discovery missing. Test server exit0, op removed, private :77 closed,
baseline pack/jars and private options restored; evidence files in
generic-native-widget-hud-v1 including receipt.sha256.

### Multi-mod source GUI discovery (16:25 CET)
Improved source resolution: exact explicit resource path; for bare paths,
single physical-archive mod namespace + actual top-level declaring
class/asset, no nested dependency suffix guessing. Source GUI roots
textures/gui, textures/guis, gui. Create 284→332 actual static fields
(+48), 53→5 unresolved candidate rectangles (the remaining 5 are
non-rendering configuration enums, not missing actual verified widgets).
Original source BUTTON crop 324 tested pixels, exact.
New generic structural SharedSheetSprites scanner requires actual
shared static ResourceLocation texture factory and four native instance
fields feeding rectangle op; reads actual constructor field stores and
default delegation, no mod/class/atlas whitelist. Real AE2 Icon enum:
all 151 fields recovered from actual /textures/guis/states.png, checked
3 actual 16x16 source icons, 768 pixels exact. Mekanism 3 real source
fields recovered via direct gui root. Multimod actual pack v4:
551 source fields (332 Create, 151 AE2, 3 Mekanism, 65 declared style
art), 1114 dynamic variants, 1700 glyphs, 165 unresolved heuristic
candidates (many non-GUI enums; not a mod coverage fraction). Seven
inferred AE2 ActionButton background fragments were identified as
Button subclasses and deliberately NOT counted as screens. 38 old
Create static scenes still, actual new art not a runtime screen claim.

Added generic DeclarativeScreenArt source schema extraction preserving
actual JSON include ordering and shallow map merge (verified native
StyleManager/BlitterDeserializer). Real AE2 53 style documents,
34 exact authored background crops, 31 image sprites, zero parse gaps.
ME Drive native JSON background 176x201 at 0,0 and storage-cell slot
layout retained; actual 35376 authored source pixels match exact
(alpha-one glyph advance pin excluded). v5 AE2 standalone also
discovers actual lifecycle registration pattern with source MenuType
field, real constructor factory handle and literal source style
ending in native RegisterMenuScreensEvent.register. 37 registered
style docs, 40 actual registration records, 33 distinct native menu
classes. ME Drive: DriveMenu.TYPE, DriveMenu, DriveScreen, source
/screens/drive.json from actual InitScreens.init. Not yet a runtime
AE2 menu or visual parity proof. Next connect actual native live menu
state to these exact source registrations, generic custom menu host
with real slots/callback and source background, on isolated AE2 native
engine and vanilla; compare against actual source AE2 client.
Create ScreenPack full actual fixture selftest ALL PASS. Source asset
scan outputs widget-atlas-provenance-multimod-v4.zip and
widget-atlas-provenance-ae2-v5.zip; no production pack change.

### Real AE2 native declarative menus and source slot parity (16:44 CET)
Engine 20a2621 adds read-only menu-layout query against an already-open
actor session; exact public native MenuType field identity, real native
semantic group membership and order. The gallery resolves the actual
client registration from the exact field and class, not block ID, and
rejects stale/ambiguous/missing layout, duplicate or overlapping slots.
Native server reported 0,0 for slot positions, so derived positions from
the source JSON and actual semantic groups using the source Position and
SlotGridLayout bytecode rules. Source client composite upgrade panel
registration is structurally found in actual constructor ancestry (20
registrations); provider positions actual active members x+1,y+6,18px
increments. The optional JSON upgrades position alone is NOT sufficient
(Drive has the JSON but does not instantiate the panel).
Actual isolated Create+AE2+GuideME embedded server loaded all three mods.
Native Drive, Condenser, Vibration Chamber real open and callbacks:
19->0 ae2:item_storage_cell_1k, 12->2 ae2:cell_component_256k,
12->39 minecraft:coal; close saved native data, reopen retained each
item; all cells released, wrong source registration rejected per menu.
Actual independent CI-seed native source client slot metadata comparison
exact 46/46,39/39,40/40 (125/125), zero gaps. The source client capture
is diagnostic only, never supplied to resolver. Paper bridge exposes
nativeMenuLayout with type/class/slot index validation. Receipt
native-menu-layout-v3/native-receipt.txt SHA256
b82eb572a0fc68035f288824b920b79855af06ffa41d6d634fde90cc0dc29637.
Two engine Gradle tests/jar builds succeeded; gallery actual source
pack and partial javac build success. Server exited0, ports closed,
original isolated plugin and both engine jars restored, AE2/GuideME
test mods removed, ops empty. No rendered AE2 HUD or fresh source
client visual proof yet; dynamic button state/art, native item
rendering, palette/source text and blur remain. Next wire
the shared camera/ScreenPointer/HudService modal to the actual LiveLane
native menu and compare actual vanilla canvas with real native source.

### Real shared custom native container HUD (17:11 CET)
Native slot schema now emits actual public enum icon field identity,
native opacity, with-item and enabled state from the real active native
slot. Render source declarative backgrounds and title/inventory text
through shared HudService, CameraLock, ScreenPointer, ModalPresentation.
Palette from actual source style is allocated into pack shader wash
palette; original ItemGlyphs numbers read from the exact served pack.
Shared host disallows overlapping value/container modal; native actor
menu class/field/slot schema revalidated on click. Separate opt-in
containerHost for this experimental family. LiveLane real menu opens
routed through NativeContainerBridge callback; native PICKUP, close,
apply inventory delta and keep actual block entity. Production authority,
stale same-class generation, right-click/drag/quick-move and concurrent
inventory cases still need coverage; default flag off.
Actual private vanilla client 26.3 showed real source 38-element
AE2 drive model (g1601, genuine geometry), pack SHA1
4d703fc0740f252d95810d0d58917123647c185d successful loaded. Real
Interaction entity right-click opened actual native AE2 DriveMenu,
46 source-derived slots. Actual mouse and left button slot19 (-74,25)
then slot0 (-9,-77), native saved item0 count1 ae2:item_storage_cell_1k,
Paper slot9 empty on close, modal=false. Actual mouse right-click
reopened native drive with persisted item displayed. The source panel
and native slot icons are composed from original source sprite art,
not any screenshots. Fresh target capture reopened-settled.png sent.
Independent actual 1.21.1 source client CI seed screenshot compared
after measured +3,+3 physical pixel offset (one GUI pixel):
33750/33750 panel and 65565/65565 empty player grid byte-exact;
22950/23004 other empty storage region exact, 54 pointer-overlap
pixels differed; title 2925/3744, inventory label 3646/4582 exact,
remaining RGB channel differences max1 (native lightmap color).
Native toolbar/help/priority callbacks and art still missing, actual
background spatial blur not implemented (dim only), cursor and
centering need correction, cell glyph currently original flat
layer0, not source LED tint; no complete visual parity claim.
Receipt close SHA256 375a6c3a581b548c0490089adca9b640d7bd4db06ee90dae1d9c08248a667ba0,
source ROI report d6a6e5c6544ea6481d38f9df52e5d8b25a22832576af1c07caefddd6f6ebd6d9.
Actual engine gradle tests/build and gallery javac passed. Private client
and Xvfb closed, server exit0, original both jars/plugin/pack SHA/options
restored, test mods/temporary fixtures removed, ops empty. User saw screenshot.

Native icon schema engine commit: 07a2f3f.

### Real native submenu navigation (17:34 CET)
SourceNavigationWidgets scans actual registered screen constructor
ancestry for source-family TabButton helper calls, real literal key,
Icon field, onPress lambda handle, actual serverbound payload factory
and PacketDistributor.sendToServer. Discovered 10 actual source
controls: six openPriority and four back, no block-ID switch.
Native menu actor now has monotonically unique generation; read-only
schema returns generation; new guarded menu-click/menu-factory reject
stale generations, invalid slot and non-public/non-payload factories.
Only public zero-arg or public MenuType static field argument factory
shape. Actual NativePayload handler dispatch (not simulated action).
Actual isolated native source Drive AND Interface used original
SwitchGuisPacket.openSubMenu, actual registered priority GuiActionPacket
callback with value37, original returnToParentMenu; generation triplets
1->2->3 and 4->5->6, both stale generations rejected, saved priority:37,
all released. Receipt SHA256
1a5c3fe6c0f4c36722b101bf16cc4b811b455a1964c0d522cd7e4d8c4b1790f1.
Same shared modal native actor state transitions instead of closing
the outer UI, source original TabButton background and icon, source
declared bounds. Actual unmodified vanilla client pack SHA1
6f3d73b8942f58df60f0c89863a9c600e4af44a2 loaded; user mouse actual
openPriority and back, epochs8 and9, then real slot19->0, native saved
actual cell count1, Paper slot9 empty, modal=false. Source actual
prior native client comparison ZERO alignment offset after one-GUI-px
origin fix: 33750 panel + 3600 priority tab + 65565 empty player grid
+ 29160 storage grid =132075 byte-exact selected pixels; title and
inventory text max1 channel delta. Screens drive-back.png,
priority-open.png, placed.png; user screenshot sent. Close receipt SHA
375a6c3a581b548c0490089adca9b640d7bd4db06ee90dae1d9c08248a667ba0,
ROI SHA 2f3cfbc0ccb7d7fb73a8b9a7b1d8fb149272a49d1309e88738ef9f9bb71e3df9.
Numeric priority editor is still missing on target (native callback
console proof, not actual UI click); next actual source NumberEntryWidget
registration/palette/text/delta buttons and source GuiActionPacket from
live generation-bound native actor, not fake values. Help opens source
client GuideME and is not translated yet; original dynamic item tint,
blur, native settings controls, complete production interaction coverage
still remain. ContainerHost experimental default off. Actual server
exit0, isolated pack/plugin/engine jars and options exact restored,
test mods removed, ops empty, :77 closed. Engine Gradle build/test and
gallery javac passed. No source screenshots are served as art.

Native menu navigation engine commit: 5d5918f.

### 18:05 CET — actual native numeric editor and private chat
Source scanner proves NumberEntryWidget registration, original source input/consumer/getIntValue/native registered action, signed button deltas and exact nine-slice artwork. Ten source variants and 6,264 authored pixels independently compared. Original AE2 Drive and Interface direct native menu tests read/write value37, stale generations and unregistered actions rejected; native saves persisted. Actual unmodified vanilla client source pack 7d9eddf4ee903816993366ff5296ab6d4d182951, mouse priority tab opened actual native PriorityMenu epoch8, original +10 button sent native value 0→10, player clicked text input and used real vanilla chat T/Enter to type 57; native action readback 57, no public <cimviewer> 57, private confirmation at 18:05:25. Screenshot priority-typing.png. User asked to remove all chat UX; silent focus and hint/error overlay prepared, with generation guards clearing on close/click-away/cancel/expiry. Candidate compiled. First UX retry boot was invalid: slow startup let launcher native RCON fallback assume 25597 before Paper could bind, async commands rejected; no UI proof from that run, clean SIGTERM world save and isolated baseline restored. Evidence native-numeric-v1; first successful logs preserved under first-live-proof. Remaining exact source whole-screen reference, source modifier keys, layered/tinted icons and broader mod support.

### 18:18 CET — pause menu and cursor architecture (candidate)
User wants one Mods button under Escape, not native vanilla UIs for mod content, and a sharper pointer. Official 1.21.6+ server registry tag minecraft:pause_screen_additions permits a single external_title Mods launcher without client mods. Actual 26.3 jar version data_major 121, default pause tag and client bytecode inspected. Custom click action is the server callback; a vanilla launch handoff is unavoidable with this protocol, but catalog and subsequent member screens use existing HudService/CameraLock/ScreenPointer on real source data. Actual clientSideCloseContainer clears the previous local screen; native ServerPlayer.closeContainer sends that packet. Data pack scripts/cimscene/pause-mods-pack, mod hub is feature-gated. Mod identities from actual source jar loader metadata, generic route registration, no fake clickable unsupported tutorials. Existing PonderBytecodeScanner recovers genuine registration→structure→story and partial timeline IR, but not native Ponder playback yet; next build actual dynamic 3D scene/timeline and source menu routes, independently compare modded tutorial at equal frames. Cursor high-density 48x66 → 8x11 GUI with antialiased edge/precise tip, corrected advance. Silent field guidance entirely in HUD; no prompt, confirmation, error or cancellation chat. Candidate compiled and actual registry datapack loaded at 18:17:56; actual client test pending. Test helper uses main-thread dispatch/actual join+resource-pack event, not unsafe launcher RCON fallback.

### 18:20–18:22 CET — actual corrected UX and ESC gateway
Engine e9308ae. Actual isolated unmodified client pack loaded; real mouse click opened source AE2 priority, focused original text field, contextual HUD “T to type | Enter to apply”, typed deliberately invalid “wrong” with real chat keyboard and saw “Invalid whole number - T to retry” beneath panel, then actual T/57/Enter accepted native priority57. No public text, no UX chat messages; client log contains only join chat. Source value in field updates to57. New high-density compact pointer visible and actual clicks hit original priority button and field. Held Shift closed and view restored. Real Escape menu shows Mods button via actual server registry data pack; clicked Mods then explicit native launcher Open Mods (necessary callback), actual PlayerCustomClickEvent opened same custom HUD host via native client close packet, six source archive labels rendered, click Create actual details version6.0.10. No mod-owned pause routes linked yet; labels honestly distinguish this from existing world UI (wording updated for clarity). Ponder playback remains pending, no fake tutorial. E2E screenshots field-focused.png, field-invalid.png, field-valid.png, esc-mods-clean.png, mods-hub-clean.png, mods-create-detail.png in pause-hub-ux-v1. Main-thread fixture helper worked even when native RCON fallback was present; server graceful exit0, helper/data pack removed, isolated level.dat/jars/pack/options restored, ops empty and :77 closed. User received actual test screenshots. Need next source Ponder real dynamic scene/time playback and other mod-specific global UI registration; complete coverage not achieved.

### 18:28 CET — revised pixel cursor and Ponder runtime truth instrument
The user rejected the antialiased desktop-style cursor as visually inconsistent. Replaced with a compact native-pixel 7x10 arrow using restrained dark blue-grey outline and near-white fill, exact 8-pixel glyph advance. Source emitted actual sprite, HudPack selftest ALL PASS with actual 26.3 client font width match, compile succeeded. Actual client visual recheck pending graphics slot; don't claim subjective acceptance.
Ponder source census from actual original Create6.0.10 profile: 179 discovered registration/story rows, 111 distinct subjects, 166 distinct structure references all present in real archive, 178 authored .nbt structures (12 not covered by scanner). Nine IR op families; six registration rows contain no reconstructed steps. Static IR is useful discovery, not playback truth. The embedded source Ponder1.0.82 actual API exposes PonderIndex.getSceneAccess→getRegisteredEntries, PonderUI.of(ResourceLocation), native PonderScene title/id/keyframe/current time/bounds/scale, actual visible WorldSectionElement native selections, animated offset/rotation and virtual PonderLevel block state. New opt-in PonderRuntimeProbe in scene-mod reads real registry and opens actual native source tutorial, records JSONL source virtual 3D section state and explicit gaps, bounded at 360 native ticks. Never uses screenshot textures or invented scene; logs unhandled visible elements and incomplete samples. Full source scene-mod javac release21 passed against locally cached actual NeoForge and client/server libraries; temporary probe jar prepared in ponder-runtime-v1. No source client runtime receipt yet. Next use Xvfb source vanilla/modded truth client once Astra releases slot: actual Ponder UI fixture, capture runtime registry, transform, text, geometry/dynamic state, verify original native sequence, then generic vanilla native 3D scene renderer/hub route. Keep gate off until real parity.

### 18:38–18:46 CET — actual native Ponder registry and runtime state; approved cursor
Real modded 1.21.1 source client on isolated Xvfb executed original PonderUI.of(create:analog_lever) from Ponder library. Actual registry 248 entries, 161 distinct subjects, 166 schematics; static evidence 179 / 111 had missed 69 registration rows and 50 distinct subjects. Actual 360 sequential native ticks, total scene384, keyframes41/152/263. 34 distinct block-state strings, actual redstone powers 0→4/7/15 and across 12 wires, native visible section changes. 38/360 samples had no *source-capture* gaps; remaining original text/input overlays explicitly marked unresolved, not a parity pass. Source view source-10.png sent and labeled original, not vanilla. Source server graceful shutdown and original client jar/options byte-compared and restored, Xvfb closed. Real source runtime evidence ponder-runtime-v1/native-runtime.jsonl.
Actual revised pixel cursor target pack SHA1 9584bb6b2110beaae3259e3fee50c53bd0bf80ec, true unmodified vanilla client priority tab click and text field T/81 real native callback. Only join chat; actual smaller native-pixel outline visible, user confirmed “ok its good”, keep approved pixel sprite. Isolated server graceful exit0, helper/datapack and original jars/options/level.dat restored. Evidence pixel-hub-v2/priority-pixel-valid.png and client/server logs.
Expanded opt-in rich PonderRuntimeProbe compiled Java21 against actual libraries: captures native projection basis in real GUI coordinates, visible section pivot/offset/rotation previous/fade, actual native source BE NBT, actual text position/palette/fade and actual input icon/key/item/anchor; explicit unresolved icons/other elements; finish reason source_finished versus bounded/closed. Need actual rich source run and native comparison next; rich probe jar in ponder-runtime-v1/cimscene-rich-ponder-probe.jar. Source capture uses runtime native structures, no screenshots as render input.
Added genuine PonderTimeline change-only state tape: parse native JSONL, immutable per-section/local-cell metadata, lossless deterministic seek/checkpoint. Actual 360 source snapshots matched 720 forward/reverse seeks. 26,965 observed cells reduced to 251 changed/removed cells plus 12 checkpoints; no claim of renderer FPS. PonderRenderPlan independently resolves all non-air native source observed cells to real vanilla block states or actual source item-model descriptors (14,755 vanilla observations, 31 unique vanilla states; 690 mod source-model observations, 2 unique source original models; one exact single-source wrapper required, not fake item). Uses source variant table, original pack archive proof and explicit unsupported overlays/BE/projection. No target renderer comparison yet; gap remains projection/light, Ponder overlays and BE native dynamic state. Next construct genuine isolated per-viewer Ponder display renderer with exact source projection basis; if using shader, confine special orthographic mode to specifically proven Ponder-only draw identity, independently prove ordinary rendering unchanged and verify real source vs real target frames. User wants no cheating, no screenshots as textures.

### 18:52 CET — genuine original index and projection truth prepared
Rich proof instrument now explicitly opens actual original PonderIndexScreen before source tutorial (145 native ticks for independent screenshot): captures sorted and filtered actual ItemEntry subject/item/localized label, actual per-page native widget positions/sizes/item IDs and runtime max rows/cols/page. It then opens the real requested original UI. Scene snapshots capture source GUI matrix (native cached column-major 4x4 including depth) plus independently projected origin and unit-axis basis, actual WorldSectionElementImpl.transformMS() matrix on a fresh stack (original pivot, rotation order and stabilization included), old/current transforms, native fade/BE NBT and original text/input overlays. No changes to native render stack. Source-native basis validation in PonderProjection: matrix + separately observed basis must agree <=1e-3 GUI pixels; carries actual GUI depth without guessed target depth. PonderRenderPlan now attaches exact source projection and section matrix and checks finite corners if actual data exists; original v1 has zero projection frames, no target rendering claimed. Java compilation passed; ready staged isolated test in ponder-runtime-v2/run-source.sh, await csARM graphics slot. Next run original index + full analog lever rich source, prove actual source projection/sections/overlays, build shared true 3D Ponder renderer and generic index route. Use original source geometry/wrappers, not images; preserve ordinary world rendering.

### 18:58–19:07 CET — full real source Ponder index, source state and first target geometry prototype
Actual rich source modded client opened original native PonderIndexScreen: native registry 248 entries/161 distinct subjects, native index filters to112 visible items, 7×4 actual first-page widgets, 4 pages at actual 427×240 GUI. Ordered original source item IDs, labels and widgets captured (native-index.png is truth only). Then actual native analog lever tutorial ran all384 native ticks, actual source_finished, 384/384 native-state capture completeness flags, zero unhandled visible source elements for that scene. Actual original projection matrix and independently projected four source basis points matched on all384; 412 original section matrices, 369 native BE tag observations (actual analog lever State changes), original text/input overlays including ICON_RMB. 35 unique real states incl lit lamp. Lossless forward/reverse 768/768, 28,765 source cell observations→276 delta edits plus12 checkpoints. All 131,816 source block corner projections finite. 15,739 actual vanilla-state carriers (32 states) and738 actual source-model carriers (2 models), required original model wrapper for casing, no missing original geometry; remaining actual target projection/lighting/fade/BE dynamic renderer comparison. User wants true native 3D, no screenshots as textures.
First proof-only target route compiled: PonderNativeCatalog keeps native filtered ordering, PonderDemoData validates actual source receipt and served exact model definitions, PonderDisplayRenderer real private BlockDisplay + ItemDisplay geometry with actual source matrix converted to view-conditioned affine plane and compressed native depth. This is intentionally an approximate first projection experiment, not final ortho/lighting parity; no global shaders or vanilla texture overrides. Native source caption/title drawn by existing HudService, actual state timeline and explicit play/seek/close. Feature gates cim.ponder.targetProof and cim.ponder.models, no default route or cheating. Candidate isolated pack SHA1 47fd481726bb387b2fe04e018574db231251ecae, seven source asset files and one exact generated model wrapper included (no added vanilla overrides), original AE2/shared HUD unchanged. Candidate target proof not yet launched; first test source sample147, then genuine playback/seek/scene compare. Dynamic analog lever BE handle, exact orthographic mode and source UI art/lighting still require real validation.

Branding: user asked to respect original F2V and rename our renderer **CIM Render**. Local commit 025585e, actual emitter new description format97.1, original credits unchanged. User authorized push of branding specifically: based separate branch on latest remote main ca8ca4a, resolved only branding conflicts with upstream, verified pushed chore/cim-render-branding at 7c6ce91d1481b19214bcaae949dabda38d9da149. Main unchanged; no WIP Ponder changes pushed.

### 19:12–19:15 CET — actual geometric prototype on unmodified vanilla
Actual target pack47fd4817... loaded, native ESC Mods → Create → Ponder proof route via real mouse, actual player-private renderer created 43 actual BlockDisplay/ItemDisplay geometry carriers (no screenshot textures). Source sample147/story148 paused, screenshot target-ponder-first.png actual geometry matches source shape/outline closely but lever BE handle absent, background and title/input/timeline chrome incomplete, source color/fade/diffuse/depth parity NOT measured. Actual Play click advanced through native story ticks148→384, lamp switched from unlit to lit and wires visibly changed from real source state changes; actual target-end.png, 43 native entities throughout. No 100% claim. Server exit0 and displays released, isolated jar/pack/options/level.dat restored. Next source dynamic BE geometry and exact original UI/lighting/projection after resolving provenance.
