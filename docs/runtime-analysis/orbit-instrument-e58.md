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
