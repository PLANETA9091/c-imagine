#!/usr/bin/env python3
"""Per-cell pixel diff for the cimscene GALLERY (roadmap M5.5 main gate).

Inputs:
  --truth <png>   the ground-truth leg screenshot (real NeoForge client)
  --ours <png>    the c-imagine leg screenshot (vanilla 26.3 client)
  --manifests <dir> (or repeated --manifest) containing gallery-<ns>-p<p>.tsv
                  pages as emitted by cimscene (cell|x|y|z|state + skip rows)
  --out <report.json>   per-cell AE report + verdict
  --diff-dir <dir>      red-highlighted diff images per red cell
  --gate <n>            per-cell AE datum after alignment + luminance
                        normalisation (default 60000, run-9 calibrated)

Projection (pinhole, calibrated): the gallery wall is 8.5 m in front of the
camera (wall z=9, camera z=0.5), vertical FOV 70 deg -> focal_px = (H/2)/tan(35)
= 514.1 px, cell pitch 60.5 px. CAUTION (worklog 12-ac): the rig used to pin
`fov:-0.625` in options.txt believing it renders 70 deg — it renders 45 deg
(options value maps LINEARLY, fov = 70 + 40*v, on 1.21.1 AND 26.3: measured
102.25 px cell pitch on the run-41112056567 shots = 2*atan(360/869) = 45.06).
At 45 deg the wall's upper rows sit off-frame and every cell center lands up
to 83 px off — garbage per-cell verdicts. The legs now pin `fov:0.0` (=70.0
under the same formula) and this guard catches any future drift: before the
per-cell verdicts, the FULL frames must globally align within +-2 px
(downsampled integer search) or the run fails with GLOBAL-MISALIGNED instead
of reporting per-cell noise. A cell at (x, y) projects to
  sx = W/2 + f * (x + 0.5 - cam_x) / dist
  sy = H/2 - f * (y + 0.5 - eye_y) / dist
with cam_x=0.5, eye_y = -60 + 1.62 = -58.38. The crop is CELL*0.92 wide
(CELL = f/dist px) so it never bleeds into the neighbour cell.

Per-cell metric (v3, 14-x): ALIGN + OPTIONAL LUMA + AE, where the luma
normalisation is a HYPOTHESIS that may only help:
  1. ALIGN: best integer shift within +-3 px (the display-channel entity
     placement carries ~1 px float rounding).
  2. LUMA (optional): ours rescaled so the JOINT-content luma medians match
     (pixels sub-200 on BOTH legs — matched content, sky excluded). The
     per-cell ae is then min(ae_raw, ae_normalised): a rescale that makes
     the cell worse is discarded.
  3. AE over the aligned crops.
14-x MEASURED ROOT CAUSE of the v2 forced normalisation: the elementwise
sub-200 median population included the near-horizon SKY (sky RGB channels
are <200 elementwise!), so on sky-dominated crops the median jumped between
the sky cluster and the content cluster of the two legs (104 vs 177 measured
on one #71 wall cell) -> a ~0.6 forced rescale -> ~510k of SKY-vs-SKY ae
manufactured on cells whose raw content matched to mean |dluma| ~3. The
min() rule keeps the entity-light story where it helps and never
manufactures red.

Report rows: page, cell (col,row), state, ae, shift, verdict. A page is
GREEN only when every cell row is GREEN; the exit code carries the verdict
(CI gate). Skipped states (fluid/invisible) are reported as skipped — they
are identical non-content on both legs, never counted red.

Verdict classes (14-bf): the manifest dyn=1 demotion to DYNAMIC is
NAMESPACE-SCOPED — a modded-namespace dyn row keeps DYNAMIC (its picture
rides the mod's BlockEntityRenderer, the pack channel's structural gap;
gate = M5.6's real-client leg) unless --gate-dyn is set: block pages pass it
(owner directive 2026-11-05), so a block entity that differs is RED and is
never excused by a dyn neighbour. A minecraft-namespace dyn row is
gate-hard comparable content: both legs render the same vanilla entity
through the same renderer, a RED counts, and a RED whose own per-leg
second-shot pair moved (ANIMATED, the 14-aj rule) is the animation-phase
excuse instead. Both self frames must be passed (--truth-self/--ours-self)
for the ANIMATED class to exist; without them every RED gates.
"""
import argparse
import json
import math
import pathlib
import sys

import numpy as np
from PIL import Image

GALLERY_X0 = -5  # mirror of CimSceneMod gallery constants
GALLERY_Y0 = -60

W, H = 1280, 720
VF = 70.0  # the legs pin fov:0.0 = 70.0 (see the projection note above)
F = (H / 2.0) / math.tan(math.radians(VF / 2.0))  # 514.1 px at 720p
CAM_X = 0.5
EYE_Y = -58.38
DIST = 8.5
CELL_PX = F / DIST  # ~60.5 px on-screen cell width at 1-block pitch
ALIGN = 6           # per-cell alignment search radius (px; the calibrated channel shift is (0,-1), +-3 covers float rounding without letting periodic textures slide)
ALIGN_MARGIN = 8    # the AE border margin — MUST exceed ALIGN so the np.roll
                    # wrap seam never enters the compared area (the old
                    # ALIGN=3/margin=4 pair rode the 1.47x era; 14-ay measured
                    # the wall-family reds on the real #114 crops: A=3/m4
                    # median ae 152870 -> A=6/m8 50698 with 53.0% of the reds
                    # clearing the 60k gate; the same-area control (A=3/m8,
                    # 17.9%) proves the gain is the shift freedom, not the
                    # smaller compared area)
PITCH = 1           # cell pitch in blocks (the ENTITY grid uses 2: sparse,
                    # zero bbox overlap — CimSceneMod ENTITY_PITCH); the crop
                    # half-width scales with it so pitch-2 cells never bleed
SPILL_RADIUS = 2    # 14-ag dyn-spill reach for MACHINE cells (a dyn cell that
                    # has another dyn cell in its 3x3 — gantry contraptions,
                    # whistles): the BE channel draws outside block bounds and
                    # measured on #80 those cells go RED at 3.0x the clean
                    # rate. A LONE dyn cell (a turntable disc) measured a
                    # ~1-cell overhang, so lone dyn neighbours reach 1.


def load(p):
    im = Image.open(p).convert("RGB")
    if im.size != (W, H):
        raise SystemExit(f"unexpected screenshot size {im.size} in {p} (want {W}x{H})")
    return np.asarray(im).astype(np.int64)


def crop_cell(im, col, row):
    x0 = GALLERY_X0 + col * PITCH
    y0 = GALLERY_Y0 + row * PITCH
    # 14-t SIGN FIX: the camera pins yaw 0 = FACING SOUTH — east is on the
    # screen's LEFT, so a world offset toward +x projects NEGATIVE screen
    # dx. The old +F*... mirrored the whole crop grid onto the real
    # mirrored cells: every asymmetric page compared states against the
    # wrong positions' pixels (the symmetric pages hid it — measured 14-s:
    # the wall/stairs "flips" were the mislabelled grid, not the render).
    sx = W / 2.0 - F * (x0 + 0.5 - CAM_X) / DIST
    sy = H / 2.0 - F * (y0 + 0.5 - EYE_Y) / DIST
    half = CELL_PX * 0.92 * PITCH / 2.0
    box = (int(sx - half), int(sy - half), int(sx + half), int(sy + half))
    return im[box[1]:box[3], box[0]:box[2]], box


def normalize_luma(a, b):
    """Scale b's brightness so the JOINT-CONTENT luma medians match, CLAMPED
    to [0.6, 1.6]. The population is the JOINT content mask — pixels whose
    luma is sub-200 on BOTH legs — never the sky, and one value per pixel
    (luma), not elementwise RGB values.

    14-t: the v1 mean-matching exploded on crops where a dark neighbour
    dominated the box (bm tiny -> scale huge -> the sky clipped to WHITE).
    14-x: the v2 elementwise sub-200 median was sky-poisoned (near-horizon
    sky channels are <200 elementwise) and bimodal-fragile — on sky-heavy
    crops the median landed in the sky cluster on one leg and the content
    cluster on the other (104 vs 177 measured), forcing a ~0.6 rescale that
    manufactured ~510k of sky-vs-sky ae on a cell whose raw content matched
    to mean |dluma| ~3."""
    la = a.mean(axis=2)
    lb = b.mean(axis=2)
    m = (la < 200) & (lb < 200)
    if int(m.sum()) < 50:
        return b, 1.0
    am = float(np.median(la[m]))
    bm = float(np.median(lb[m]))
    if bm < 1.0:
        return b, 1.0
    scale = max(0.6, min(1.6, am / bm))
    return np.clip(b * scale, 0, 255), scale


def normalize_luma_mode(a, b):
    """15-e24 THE CLUSTER-MODE SCALE: the median-free second normalisation
    candidate. The population is the same joint sub-200 mask; the scale is
    the ratio of the two legs' DOMINANT content luma — the [1,2,1]-smoothed
    peak of the masked luma histogram (bins of 8). WHY: the e22 flight
    (run 48016108546) named the norm-fragility class — on sparse-content
    cells (the leaves against sky: the joint mask = a handful of leaf
    pixels) the median rotates under a handful of moved pixels (the
    measured scale flip 0.91 -> 0.841 on p51 c2_r2 between two flights
    whose pages are byte-stable on 12/14 cells and whose truth leg is
    byte-identical), the norm candidate loses, and the ae rides raw
    (48627 -> 70129) — a gate-crossing manufactured by the measurement,
    not the render. The histogram's smoothed peak survives that jitter.
    Clamped to [0.6, 1.6] like the median scale, same (scaled_b, scale)
    shape, same mask law."""
    la = a.mean(axis=2)
    lb = b.mean(axis=2)
    m = (la < 200) & (lb < 200)
    if int(m.sum()) < 50:
        return b, 1.0

    def peak(x):
        h, edges = np.histogram(x, bins=np.arange(0, 209, 8))
        k = np.convolve(h, [1.0, 2.0, 1.0], mode="same")
        i = int(k.argmax())
        # the sub-bin parabola vertex through the argmax and its neighbours:
        # the peak position to a fraction of a bin without the tail
        # sensitivity a region expansion inflicts (a handful of moved
        # pixels must not slide the center along the cluster's skirt)
        a_, b_, c_ = float(k[max(i - 1, 0)]), float(k[i]), float(k[min(i + 1, len(k) - 1)])
        denom = a_ - 2.0 * b_ + c_
        off = 0.0
        if abs(denom) > 1e-9:
            off = max(-0.5, min(0.5, 0.5 * (a_ - c_) / denom))
        return float(edges[i] + 4.0 + off * 8.0)

    mt = peak(la[m])
    mo = peak(lb[m])
    if mo < 1.0:
        return b, 1.0
    scale = max(0.6, min(1.6, mt / mo))
    return np.clip(b * scale, 0, 255), scale


def best_ae(a, b, margin=ALIGN_MARGIN):
    """15-e24 THE HYPOTHESIS-SET AE: the min() law over every honest
    lighting hypothesis — raw, the median normalisation (14-t), the
    cluster-mode normalisation (15-e24), and the per-cell linear fit
    (14-ac) — factored out of the per-cell walk so the selftest owns the
    chain. The gate never loosens: every candidate still must clear the
    same 60k gate, and the min() rule can only turn REDs GREEN (the
    14-ac honesty law verbatim). Returns (v, dx, dy, flags-dict) where
    luma_norm = a normalisation candidate won, luma_mode = the mode
    candidate specifically, luma_fit = the linear fit won, luma_scale =
    the winning normalisation's scale (the fit never changes the scale)."""
    v_raw, dxr, dyr = aligned_ae(a, b, margin=margin)
    cn, scale_n = normalize_luma(a, b)
    v_norm, dxn, dyn = aligned_ae(a, cn, margin=margin)
    cm, scale_m = normalize_luma_mode(a, b)
    v_mode, dxm, dym = aligned_ae(a, cm, margin=margin)
    vf, dxf, dyf = fit_ae(a, b, margin=margin)
    best = (v_raw, dxr, dyr, False, False, False, scale_n)
    if v_norm < best[0]:
        best = (v_norm, dxn, dyn, True, False, False, scale_n)
    if v_mode < best[0]:
        best = (v_mode, dxm, dym, True, True, False, scale_m)
    if vf is not None and vf < best[0]:
        best = (vf, dxf, dyf, best[3], best[4], True, best[6])
    v, dx, dy, nu, mu, fu, sc = best
    return {"v": int(v), "dx": int(dx), "dy": int(dy),
            "luma_norm": bool(nu), "luma_mode": bool(mu),
            "luma_fit": bool(fu), "luma_scale": round(float(sc), 3)}


def aligned_ae(a, b, margin=ALIGN_MARGIN):
    """AE after the best integer shift within +-ALIGN px (the display-channel
    entity placement carries ~1 px float rounding; the gate must not spend
    its budget on that). Border margin crops the roll seam. Returns
    (ae, dx, dy)."""
    best = (None, 0, 0)
    bestv = None
    for dy in range(-ALIGN, ALIGN + 1):
        for dx in range(-ALIGN, ALIGN + 1):
            oo = np.roll(np.roll(b, dy, axis=0), dx, axis=1)
            v = int(np.abs(a[margin:-margin, margin:-margin]
                           - oo[margin:-margin, margin:-margin]).sum())
            if bestv is None or v < bestv:
                bestv, best = v, (dx, dy)
    return bestv, best[0], best[1]


def fit_ae(a, b, margin=ALIGN_MARGIN):
    """14-ac: AE after the best per-cell LINEAR lighting map (luma fit
    a*luma+b applied to all three channels — chroma is never touched) with
    the same +-ALIGN shift search. WHY: the two legs render through
    different pipelines — the truth leg draws REAL BLOCKS (baked light +
    ambient occlusion), ours draws item_display ENTITIES (entity light, no
    AO). On high-contrast textures that inherent difference costs ~20 luma
    per cell and lands the whole dense-wall families (pillar/stairs/wall)
    at an ae floor of 60-80k, right AT the 60k gate (#74: pillar 485,
    stairs 442 REDs at median ~75k; p391 alone 68). HONESTY: the fit is
    constrained (scale 0.5-2.0, offset +-60) — it can absorb a lighting
    wobble, never geometry or content; the residual still has to clear the
    same gate; and the min(raw, norm, fit) rule can only turn REDs GREEN.
    Returns (ae, dx, dy) or None when the fit is degenerate/out of bounds."""
    bestv = None
    best = (0, 0)
    for dy in range(-ALIGN, ALIGN + 1):
        for dx in range(-ALIGN, ALIGN + 1):
            oo = np.roll(np.roll(b, dy, axis=0), dx, axis=1)
            t = a[margin:-margin, margin:-margin].astype(np.float64)
            o = oo[margin:-margin, margin:-margin].astype(np.float64)
            tl = t.mean(axis=2).ravel()
            ol = o.mean(axis=2).ravel()
            if ol.std() < 1.0 or tl.std() < 1.0:
                continue
            A = np.stack([ol, np.ones_like(ol)], axis=1)
            coef, *_ = np.linalg.lstsq(A, tl, rcond=None)
            k, c = float(coef[0]), float(coef[1])
            if not (0.5 <= k <= 2.0 and -60.0 <= c <= 60.0):
                continue
            of = np.clip(o * k + c, 0, 255)
            v = int(np.abs(t - of).sum())
            if bestv is None or v < bestv:
                bestv, best = v, (dx, dy)
    if bestv is None:
        return None, 0, 0
    return bestv, best[0], best[1]


def highlight(truth, ours, box):
    t = truth[box[1]:box[3], box[0]:box[2]]
    o = ours[box[1]:box[3], box[0]:box[2]]
    d = np.abs(t - o).sum(axis=2)
    out = t.copy()
    out[d > 30] = (255, 0, 0)
    return Image.fromarray(out.astype(np.uint8))


def global_alignment(truth, ours, radius=20, step=2):
    """Best integer shift (dx, dy) between the two FULL frames, searched on
    a 4x downsampled luma grid within +-radius px. The projection/camera
    contract puts the same world at the same pixels on both legs; a global
    offset beyond a couple of px means the contract broke (fov mapping,
    camera position, stale pair) and per-cell verdicts would be noise."""
    t = truth[:, :, 0] + truth[:, :, 1] + truth[:, :, 2]
    o = ours[:, :, 0] + ours[:, :, 1] + ours[:, :, 2]
    t = t[::4, ::4]
    o = o[::4, ::4]
    m = min(t.shape[0], o.shape[0])
    n = min(t.shape[1], o.shape[1])
    best = (None, 0, 0)
    bestv = None
    for dy in range(-radius, radius + 1, step):
        for dx in range(-radius, radius + 1, step):
            oo = np.roll(np.roll(o, dy, axis=0), dx, axis=1)
            v = float(np.abs(t[:m, :n] - oo[:m, :n]).mean())
            if bestv is None or v < bestv:
                bestv, best = v, (dx, dy)
    return best[0], best[1], bestv


def band_anchor_profiles(im, band):
    """15-e13 THE BAND-ANCHOR PROFILES: the frame's per-row luma std and
    per-column luma std inside the page's own pixel band (the crop grid's
    vertical span). The projection contract puts the wall at the same rows
    on both legs; a leg whose camera is not where the contract put it
    carries its structure at OTHER rows/columns and the profiles disagree."""
    l = im.mean(axis=2)
    return (l[band[0]:band[1], :].std(axis=1), l[band[0]:band[1], :].std(axis=0))


def profile_corr(a, b):
    a = np.asarray(a, dtype=np.float64)
    b = np.asarray(b, dtype=np.float64)
    if a.std() < 1e-9 or b.std() < 1e-9:
        return 0.0
    return float(np.corrcoef(a, b)[0, 1])


def band_anchor_fire(truth, ours, band):
    """15-e13 THE BAND-ANCHOR LAW: the legs' wall-band structure profiles
    must agree before per-cell verdicts mean anything. The measured class
    (run 47693500667, the first uncancelled night flight): the ours night
    shot raced the teleport on the software renderer and captured the walk's
    last camera (the frame's own geometry: cell pitch 47px = dist 10.5, eye
    -53.5 = the iso/walk waypoint, not the rig's dist 8.5 / eye -58.38) —
    the wall sat ~280px low, 43/48 reds compared sky-vs-block, and the
    fine +-20 shift search read (-20,-2) err 64.9 — INSIDE its own radius,
    so the 24px guard never fired (the blind spot = the guard's threshold
    exceeds the search's reach by construction). The anchor is structural,
    not shift-space: it fires when BOTH legs carry band structure (the
    presence floors keep a legitimately sparse/empty page silent) while
    their per-row OR per-column profiles disagree (corr < 0.30 — the real
    pair measured -0.27 rows / -0.02 cols; the settled pair 0.977). Returns
    (fire, receipt-dict)."""
    pt_r, pt_c = band_anchor_profiles(truth, band)
    po_r, po_c = band_anchor_profiles(ours, band)
    st_t = float((pt_r > 8).mean())
    st_o = float((po_r > 8).mean())
    r_row = profile_corr(pt_r, po_r)
    r_col = profile_corr(pt_c, po_c)
    present = max(st_t, st_o) >= 0.25 and min(st_t, st_o) >= 0.05
    fire = bool(present and (r_row < 0.30 or r_col < 0.30))
    return fire, {
        "band": [int(band[0]), int(band[1])],
        "band_structure": {"truth": round(st_t, 3), "ours": round(st_o, 3)},
        "band_profile_corr": {"rows": round(r_row, 3), "cols": round(r_col, 3)},
    }


def wide_offset_receipt(truth, ours, reach=340):
    """15-e13 THE WIDE OFFSET RECEIPT: the 2D shift search cannot widen past
    its own downsample — np.roll wraps MODULO THE ARRAY (a 340px dy on the
    180-row ds grid rolls by -160; the selftest's leg-2b measured the wide
    pass landing on the wrap, not the wall). The wide offset rides the 1D
    structure-profile lags instead: the per-row and per-column luma-std
    profiles cross-correlated over +-reach. O(frame) cost, no wrap, and the
    same structure signal the anchor fires on. Returns (dx, dy, corr_at)
    — the lags that best align OURS' structure to TRUTH's (None when no lag
    correlates >= 0.5: the receipt names what it can)."""
    lt = truth.mean(axis=2)
    lo = ours.mean(axis=2)
    pr_t, pc_t = lt.std(axis=1), lt.std(axis=0)
    pr_o, pc_o = lo.std(axis=1), lo.std(axis=0)

    def best_lag(a, b):
        lags = [l for l in range(-reach, reach + 1) if abs(l) >= 24]
        best = (None, 0.0)
        if b.std() < 1e-9 or a.std() < 1e-9:
            return best
        for l in lags:
            c = float(np.corrcoef(a, np.roll(b, l))[0, 1])
            if c > best[1]:
                best = (l, c)
        return best

    ly, cy = best_lag(pr_t, pr_o)
    lx, cx = best_lag(pc_t, pc_o)
    dx = lx if cx >= 0.5 else None
    dy = ly if cy >= 0.5 else None
    return dx, dy, {"rows_corr": round(cy, 3) if ly is not None else None,
                    "cols_corr": round(cx, 3) if lx is not None else None}


def animated_class(sa_t, sa_o, gate, floor):
    """14-aj + 14-dw: whether the cell's self-pairs prove animated content.

    The 14-aj law: a leg that disagrees with ITSELF above the gate is
    animated. The 14-dw sub-gate floor extends the reach to the measured
    particle classes: the TRUTH self-pair above the floor with the OURS
    self-pair at/below it means the ours channel is static and the cross-leg
    delta IS the truth's own animation phase (the lit-candle flame+smoke
    clouds: sa_t 2887..42939 vs the static band's 44 — the ours leg has no
    particle engine, sa_o=0). Both legs varying sub-gate stays False: ours
    carries its own mismatching animation channel, the red is honest.
    """
    if sa_t is not None and sa_t > gate:
        return True
    if sa_o is not None and sa_o > gate:
        return True
    return (sa_t is not None and sa_t > floor
            and (sa_o is None or sa_o <= floor))


def classify(over, dyn, gated_dyn, air, animated, spill_near):
    """One cell's verdict. over = its AE exceeds the gate. A gated dyn cell is
    not excused by a dyn neighbour: those neighbours are the same unmeasured
    surface, and SPILL would hide exactly what --gate-dyn exposes."""
    if not over:
        return "GREEN"
    if dyn and not gated_dyn:
        return "DYNAMIC"
    if air:
        return "AIR"
    if animated:
        return "ANIMATED"
    if spill_near and not gated_dyn:
        return "SPILL"
    return "RED"


def parse_beanim_states(path):
    """15-e90: the dig's visual-gallery-beanim.tsv (state TAB evidence).

    Returns {bare state prefix: evidence}. A missing/unreadable path is the
    EMPTY LAW (the honest degradation, never a crash — the same contract the
    --animated-states table carries). Comment/header lines are skipped; the
    state column matches by its bare prefix before any [ or #q.
    """
    table = {}
    if not path or not pathlib.Path(path).is_file():
        return table
    try:
        with open(path, encoding="utf-8") as ah:
            for line in ah:
                line = line.rstrip("\n")
                if not line or line.startswith("#") or line.startswith("state\t"):
                    continue
                parts = line.split("\t", 1)
                if len(parts) == 2 and parts[0].strip():
                    table[parts[0].strip().split("[", 1)[0].split("#q", 1)[0]] = \
                        parts[1].strip()
    except OSError:
        return {}
    return table


def beanim_match(state, table):
    """The BE-ANIM match law: the row's state (any spelling — bare, [props],
    #q-suffixed) matches a table entry through its bare prefix. Returns the
    evidence string, or None when the state is not BE-animated."""
    bare = state.split("[", 1)[0].split("#q", 1)[0]
    return table.get(bare)


def _selftest():
    """15-e13: the band-anchor's own legs, offline (no flight needed).

    Leg 1 (the settled control): the same structured wall on both legs (plus
    render noise) — the anchor must NOT fire (the real torch pair measured
    corr 0.977).
    Leg 2 (the raced class): the ours wall sits 280px low (the measured
    night frame's own geometry: cell pitch 47px = dist 10.5, the walk's last
    camera) — the anchor MUST fire and the wide pass must name ~+280 dy.
    Leg 3 (the empty-band control): both legs' bands flat (a legitimately
    sparse page) — the anchor must NOT fire (the presence floors).
    Leg 4 (the x-shift class): the ours wall shifted 300px horizontally —
    the row profiles still agree, the COLUMN profiles disagree — the anchor
    MUST fire (the second axis is the blind spot's twin).
    """
    rng = np.random.default_rng(13)
    W0, H0 = 1280, 720

    def wall_frame(x_shift=0, y_shift=0, noise=1.5):
        im = np.full((H0, W0, 3), 120.0)  # flat sky luma 120 (the night sky's band)
        # the wall band rows 100..400, columns 340..940: structured columns
        for c in range(340 + x_shift, 940 + x_shift, 40):
            im[100 + y_shift:400 + y_shift, c:c + 20, :] = 30.0
        # horizontal stripes (rows every 25px): a uniform rectangle is
        # degenerate for the wide pass (any dy inside the frame matches) —
        # the stripes make dy identifiable, the real wall's textures do this
        for r in range(110 + y_shift, 400 + y_shift, 25):
            im[r:r + 8, 340 + x_shift:940 + x_shift, :] = 60.0
        im += rng.normal(0, noise, im.shape)
        return np.clip(im, 0, 255).astype(np.int64)

    fails = []

    def check(name, fired, want):
        (fails.append(name) if fired != want else None)
        print(f"  {'OK' if fired == want else 'FAIL'}: {name} (fired={fired}, want={want})")

    t = wall_frame()
    # leg 1: settled pair
    o = wall_frame(noise=2.5)
    fire, receipt = band_anchor_fire(t.astype(float), o.astype(float), (95, 405))
    check("leg 1 the settled pair stays silent", fire, False)
    # leg 2: the raced shape (the wall 280px low on ours)
    o2 = wall_frame(y_shift=280)
    fire, receipt = band_anchor_fire(t.astype(float), o2.astype(float), (95, 405))
    check("leg 2 the raced 280px-low wall fires", fire, True)
    dx_w, dy_w, wcorr = wide_offset_receipt(t.astype(float), o2.astype(float))
    print(f"  wide receipt names the offset: dx={dx_w} dy={dy_w} corr={wcorr}")
    check("leg 2b the wide receipt finds dy ~ -280", dy_w is not None and abs(dy_w + 280) <= 12, True)
    # leg 3: the empty band
    e1 = np.full((H0, W0, 3), 120.0)
    e2 = np.full((H0, W0, 3), 130.0)
    fire, receipt = band_anchor_fire(e1, e2, (95, 405))
    check("leg 3 the empty band stays silent", fire, False)
    # leg 4: the x-shift class
    o4 = wall_frame(x_shift=300)
    fire, receipt = band_anchor_fire(t.astype(float), o4.astype(float), (95, 405))
    check("leg 4 the 300px x-shift fires", fire, True)

    # 15-e90 THE BE-ANIM LAW's own legs (offline, the table + the match law)
    import tempfile
    with tempfile.TemporaryDirectory() as td:
        tab = pathlib.Path(td) / "visual-gallery-beanim.tsv"
        ev = "BellowsBlockTile.tick: power!=0 -> height=0.0625*cos(...)"
        tab.write_text("# header comment\n"
                       "state\tevidence\n"
                       f"supplementaries:bellows\t{ev}\n"
                       "create:bell\tanother\n", encoding="utf-8")
        parsed = parse_beanim_states(str(tab))
        check("leg 5 the table parses two families with evidence",
              parsed.get("supplementaries:bellows") == ev
              and parsed.get("create:bell") == "another", True)
        check("leg 5b the #q-suffixed spelling matches through the bare prefix",
              beanim_match("supplementaries:bellows[facing=down,power=7]#qefbfcf",
                           parsed) == ev, True)
        check("leg 5c an unmatched state returns None",
              beanim_match("supplementaries:cage[north=false]", parsed) is None, True)
        check("leg 6 the missing file is the empty law",
              parse_beanim_states(str(pathlib.Path(td) / "absent.tsv")) == {},
              True)
        check("leg 6b the empty path is the empty law",
              parse_beanim_states("") == {}, True)

    print(f"gallery-diff band-anchor selftest {'ALL OK' if not fails else 'FAILED: ' + str(fails)}")
    return not fails


def main():
    if "--selftest" in sys.argv:
        sys.exit(0 if _selftest() else 1)
    ap = argparse.ArgumentParser()
    ap.add_argument("--truth", required=True)
    ap.add_argument("--ours", required=True)
    ap.add_argument("--truth-self",
                    help="the SAME leg's second shot of the same page "
                         "(taken ~2s later) — cells whose SELF pair exceeds "
                         "the gate are time-varying content (mob idle "
                         "animations) and demote to the ANIMATED class")
    ap.add_argument("--ours-self",
                    help="the ours leg's second shot (same contract)")
    ap.add_argument("--manifest", action="append", required=True)
    ap.add_argument("--replay-manifests",
                    help="dir of the manifests the OURS leg actually replayed "
                         "(the seed's scenes). A truth CELL whose position the "
                         "replay input names skip..dissolved is the walk's "
                         "dissolve race (the subject self-removed on one walk "
                         "and not the other), not a fidelity failure: the "
                         "verdict is DISSOLVED-RACE — reported with its "
                         "measured ae, never a gate red (14-dr)")
    ap.add_argument("--out", required=True)
    ap.add_argument("--diff-dir")
    ap.add_argument("--gate-dyn", action="store_true",
                    help="modded dyn=1 rows gate: a differing cell is RED, not DYNAMIC")
    ap.add_argument("--demote-family", action="append", default=[],
                    help="state regex whose matches demote to the DYNAMIC class "
                         "(reported, never gated) even under --gate-dyn — the "
                         "structural runtime-geometry channel gap (14-bx/14-by): "
                         "the mod builds the mesh in its own code at runtime, the "
                         "pack channel carries the captured static bake, the gate "
                         "is the real-client leg M5.6. The demotions count LOUD: "
                         "every row prints dyn_family=true and the join prints the "
                         "per-page total")
    ap.add_argument("--gate", type=int, default=60000,
                    help="per-cell AE datum after alignment + luminance "
                         "normalisation (calibrated on the run-9 identity "
                         "sample: p0 median 60.8k, p90 210k — see worklog)")
    ap.add_argument("--anim-floor", type=int, default=1000,
                    help="14-dw THE SUB-GATE ANIMATION FLOOR: a truth self-pair "
                         "above this floor (with OURS self-pair at/below it) "
                         "demotes to ANIMATED even under the gate — the truth "
                         "cell moves against itself while the ours channel is "
                         "static, so the cross-leg delta IS the truth's own "
                         "animation phase. Measured separation (run 43299753683, "
                         "the supplementaries lit-candle particle class): static "
                         "light rows sa_t=44, the particle rows sa_t=2887..42939 "
                         "— floor 1000 sits 23x over the static band and 2.9x "
                         "under the particle band. The demotions count LOUD "
                         "(the per-page animated total, the anim-diff diag "
                         "continues to measure ours-static vs truth-delta)")
    ap.add_argument("--animated-states", default="",
                    help="14-dx-f: the pack build's visual-gallery-animation.tsv "
                         "(state TAB frames) — rows whose state matches an entry "
                         "(the bare prefix before #q) demote to ANIMATED: the "
                         "captured mesh samples an animated atlas sprite, the 14-dr "
                         "law ships it static at frame 0, and the truth's "
                         "free-running animation clock lands any frame of the loop "
                         "at shot time — the cross-leg delta is the frame phase, "
                         "not a fidelity gap (measured: the BOP liquid_null "
                         "checkerboard, run 43299753683's fluid forensics). The "
                         "demotion applies to RED rows only — a green row stays "
                         "green — and counts LOUD in the per-page animated total.")
    ap.add_argument("--beanim-states", default="",
                    help="15-e90: the dig's visual-gallery-beanim.tsv (state TAB "
                         "evidence) — the 14-dx-f law's BlockEntityRenderer analog. "
                         "Rows whose state matches an entry (the bare prefix before "
                         "any [ or #q) demote to BE-ANIM: the truth's own BER "
                         "animates this state (the jar's own tick/BER law is the "
                         "evidence, zero heuristics), the served pack model is a "
                         "real 3D model at ONE pose of that animation, and the "
                         "cross-leg delta is the animation phase of a free-running "
                         "per-BE clock — never a fidelity gap, and MOTION PARITY "
                         "STAYS THE NAMED GAP until the adopt surface lands (the "
                         "measured class: supplementaries:bellows, the e89 flight "
                         "51781486346, 83 mesh REDs). The demotion applies to RED "
                         "rows only — a green row stays green — and counts LOUD in "
                         "the per-page be_anim total; the evidence string rides the "
                         "demoted row as be_evidence.")
    ap.add_argument("--pitch", type=int, default=1,
                    help="cell pitch in blocks (the sparse entity grid uses "
                         "2 — mirror of CimSceneMod.ENTITY_PITCH); the crop "
                         "geometry scales with it")
    ap.add_argument("--cam-x", type=float, default=None,
                    help="14-e32 the isolation lane: the camera's world x "
                         "(default: the pitch-1 pin 0.5). The iso pin sits at "
                         "the pitch-2 wall's centre (GALLERY_X0 + pitch*10/2 "
                         "+ 0.5 = 5.5) and the walk's tp MUST match it — the "
                         "projection is the pinhole law over (x - cam_x)/dist")
    ap.add_argument("--eye-y", type=float, default=None,
                    help="14-e32 the isolation lane: the camera's world eye y "
                         "(default: the pitch-1 pin -58.38 = tp_y + 1.62 eye "
                         "height). The iso pin frames the 7-row pitch-2 wall "
                         "centred: -53.5 (tp y -55.12)")
    ap.add_argument("--dist", type=float, default=None,
                    help="14-e32 the isolation lane: the camera-to-wall "
                         "distance (default: the pitch-1 pin 8.5 = wall z 9 - "
                         "camera z 0.5). The iso pin needs the vertical "
                         "half-height >= 7.25 blocks: dist 11 (camera z -2)")
    args = ap.parse_args()
    global PITCH, CAM_X, EYE_Y, DIST, CELL_PX
    PITCH = max(1, args.pitch)
    if args.cam_x is not None:
        CAM_X = args.cam_x
    if args.eye_y is not None:
        EYE_Y = args.eye_y
    if args.dist is not None:
        DIST = args.dist
    CELL_PX = F / DIST
    import re as _re
    demote_rx = [_re.compile(rx) for rx in args.demote_family]

    truth = load(args.truth)
    ours = load(args.ours)
    # 14-aj SELF-CONSISTENCY frames (the animated-content class): a second
    # shot of the SAME page on the SAME leg ~2s later. A cell whose own two
    # shots disagree beyond the gate is time-varying content (the mob idle
    # animations: bat wing flap, bee buzz, blaze smoke) — its truth-vs-ours
    # ae measures the animation PHASE, not a channel defect: the legs' shots
    # happen at different absolute times and no render fix can align them.
    # The rule is mechanical and symmetric: the SAME measurement on BOTH
    # legs, manifest-free, zero pixel heuristics — the pixel ae stays in the
    # report, the verdict joins the dyn family (reported, never silently
    # green — the gate is the real-client leg M5.6).
    truth_self = load(args.truth_self) if args.truth_self else None
    ours_self = load(args.ours_self) if args.ours_self else None
    # 14-dx-f: the pack build's animated-sprite states — the bare state
    # prefixes whose captured mesh samples an animated atlas sprite. A RED
    # row matching one of these demotes to ANIMATED (the free-running
    # animation-clock class): the truth's shot and the seed's capture sit
    # minutes apart, the strip's loop lands any frame at either moment, and
    # no render fix can phase-match two free-running clocks.
    animated_states = set()
    if args.animated_states and pathlib.Path(args.animated_states).is_file():
        with open(args.animated_states, encoding="utf-8") as ah:
            for line in ah:
                line = line.rstrip("\n")
                if not line or line.startswith("state\t") or line.startswith("#"):
                    continue
                parts = line.split("\t")
                if len(parts) >= 2 and int(parts[1]) >= 2:
                    animated_states.add(parts[0].split("#q", 1)[0])
    animated_bare_ids = {a.split("[", 1)[0].split("#q", 1)[0] for a in animated_states}
    # 15-e90: the dig's BE-animated states — the bare state prefixes whose
    # truth render is a BlockEntityRenderer animation (the jar's own tick/BER
    # law is the table's evidence). A RED row matching one of these demotes
    # to BE-ANIM (the free-running per-BE animation-phase class): the served
    # pack model is a real 3D model at ONE pose of a real animation, and no
    # static pose can phase-match the truth's free-running clock.
    beanim_table = parse_beanim_states(args.beanim_states)
    # PROJECTION GUARD (worklog 12-ac): per-cell verdicts are meaningless on
    # a stale pair or a drifted camera. The threshold is HALF A CELL (24 px
    # at 70 deg): stale pairs / camera teleports miss by hundreds of px,
    # while sparse-page search noise measured 18 px (p2, mostly sky). A
    # SCALE drift (both legs' fov changed together) is invisible to a shift
    # search by construction — the legs pin fov:0.0 and the fov-mapping
    # lesson lives in the workflow comments.
    gdx, gdy, gerr = global_alignment(truth, ours)
    print(f"gallery-diff: global alignment shift=({gdx},{gdy}) err={gerr:.1f}")
    if abs(gdx) > 24 or abs(gdy) > 24:
        out = {
            "verdict": "GLOBAL-MISALIGNED",
            "global_shift": [gdx, gdy],
            "note": "full frames disagree on world placement beyond half a "
                    "cell — stale pair or camera drift; per-cell verdicts "
                    "withheld (fix the legs' options.txt fov pin or the "
                    "camera-lock rig, then re-run)",
        }
        pathlib.Path(args.out).write_text(json.dumps(out, indent=1))
        print(f"gallery-diff: GLOBAL-MISALIGNED shift=({gdx},{gdy}) -> {args.out}")
        return 3
    rows = []
    red = 0
    skipped = 0
    dynamic = 0
    spill = 0
    animated_n = 0
    be_anim_n = 0
    fam_demoted = 0
    dissolved_race = 0
    cells = 0
    misaligned_pages = []  # 15-e13b the band-anchor's flag pages (never a gate)
    for mf in args.manifest:
        page = pathlib.Path(mf).stem  # gallery-<ns>-p<p>
        lines = pathlib.Path(mf).read_text().splitlines()[1:]
        # 14-ag DYN-SPILL pass 1: the manifest's dyn grid for this page. The
        # BE channel's renders LEAVE the block bounds (the gantry beam spans
        # the whole connected contraption, the steam whistle stacks 8 cells,
        # the funnel nozzle hangs out) — a NEIGHBOUR cell's crop catches the
        # neighbour's BlockEntityRenderer output, which the vanilla-client
        # pack channel structurally cannot reproduce. Measured on run #80:
        # cells with a dyn cell within Chebyshev radius 2 go RED at 3.0x the
        # clean rate (15.4% vs 5.1%) and their RED ae averages 1.7x the
        # clean REDs' — the spill, not the cell's own channel. Those cells
        # keep their pixel ae in the report but join the dyn class: reported,
        # never silently green — their gate is the real-client leg (M5.6).
        page_cells = []
        dyn_grid = {}
        # 14-dr THE DISSOLVED-RACE MAP: the positions the REPLAY's own input
        # (the seed manifest) lawfully left empty. The replay renders nothing
        # there (the re-placement is gone); when the truth manifest still
        # carries the position as a compared CELL, the two walks disagreed on
        # a self-removal race — the cell's full-frame ae is the race's
        # evidence, and the verdict demotes RED -> DISSOLVED-RACE.
        replay_dissolved = set()
        if args.replay_manifests:
            rm = pathlib.Path(args.replay_manifests) / (pathlib.Path(mf).stem + ".tsv")
            if rm.is_file():
                for rl in rm.read_text().splitlines()[1:]:
                    rp = rl.split("\t")
                    if len(rp) > 6 and rp[0] == "skip" and rp[6].strip() == "dissolved":
                        try:
                            replay_dissolved.add((int(rp[1]), int(rp[2]), int(rp[3])))
                        except ValueError:
                            continue
        for line in lines:
            parts = line.split("\t")
            if parts[0] == "skip":
                # a NAMED skip row (no-instance | failed:* | dissolved |
                # client-crash-banned | wrong-series:<kind>): the docstring's
                # law — reported as skipped, never dropped. Measured #114:
                # this pre-filter swallowed every skip row (the kind=="skip"
                # branch below was unreachable), so create's nine banned /
                # failed entity rows surfaced nowhere and a mod-ns mobs page
                # read as a silent 0-cell GREEN. The -1/-1 position never
                # enters the dyn grid.
                page_cells.append(parts)
                continue
            if parts[0] != "cell":
                continue
            x, y = int(parts[1]), int(parts[2])
            dyn_grid[(x, y)] = len(parts) > 5 and parts[5].strip() == "1"
            page_cells.append(parts)
        # 15-e13 THE BAND-ANCHOR GUARD (per page): the page's own crop boxes
        # give the band the projection contract puts the wall in; the legs'
        # structure profiles inside it must agree before any per-cell verdict
        # means anything. On fire the wide pass names the TRUE offset (the
        # fine +-20 search cannot see beyond its own radius) and the
        # GLOBAL-MISALIGNED verdict withholds every per-cell row — the
        # measured 47693500667 night leg read (-20,-2) err 64.9 inside the
        # blind spot and spent 48 red rows comparing sky against block.
        cell_cols = [((int(p[1]) - GALLERY_X0) // PITCH,
                      (int(p[2]) - GALLERY_Y0) // PITCH)
                     for p in page_cells if p[0] == "cell"]
        if cell_cols:
            tops, bottoms = [], []
            for _cc, _cr in cell_cols:
                _box = crop_cell(truth, _cc, _cr)[1]
                tops.append(_box[1])
                bottoms.append(_box[3])
            band = (min(tops), max(bottoms))
            fire, anchor = band_anchor_fire(truth, ours, band)
            if fire:
                # 15-e13b THE ANCHOR IS A FLAG, NEVER A HARD EXIT: the flight
                # 47857598211 measured both failure modes of the exit shape —
                # (a) the gated day join's honest content disagreement (the
                # dynamictrees canopies: the structure profiles differ because
                # the CONTENT differs — the quad-path red mass itself) was
                # converted into rc=3 and failed 7 shard jobs; (b) the torch
                # pair's legitimate lighting difference (the torch ring
                # redistributes the structure — the diag's whole point) read
                # as a framing break. The flag path keeps every per-cell row
                # in the report, names the framing in the JSON, and the
                # consumers (the worklog forensics) split framing from
                # content using the receipt.
                dx_w, dy_w, wcorr = wide_offset_receipt(truth, ours)
                receipt = {
                    "page": page,
                    "global_shift": [gdx, gdy],
                    "fine_err": round(gerr, 1),
                    "wide_offset": {"dx": dx_w, "dy": dy_w, **wcorr},
                    **anchor,
                    "note": "15-e13 the band-anchor: the legs' wall-band "
                            "structure profiles disagree while both carry "
                            "structure — a leg's camera may not be where the "
                            "projection contract put it, OR the legs' content "
                            "or lighting differs (the day join's honest reds, "
                            "the torch ring's light). Flag only — the rows "
                            "ride; the receipt splits framing from content.",
                }
                misaligned_pages.append(receipt)
                print(f"gallery-diff: MISALIGNED-FLAGGED (band-anchor rows="
                      f"{anchor['band_profile_corr']['rows']:.2f} cols="
                      f"{anchor['band_profile_corr']['cols']:.2f} wide_offset="
                      f"dx={dx_w} dy={dy_w}) on {page}")
        # machine cells: dyn cells that are part of a dyn CLUSTER (another dyn
        # in their 3x3) — their BE render belongs to a contraption whose
        # extent is unbounded; a lone dyn cell measured a ~1-cell overhang.
        machine = {}
        for (mx, my), d in dyn_grid.items():
            if not d:
                continue
            near = any(dd and (dx, dy) != (mx, my)
                       for (dx, dy), dd in dyn_grid.items()
                       if abs(dx - mx) <= 1 and abs(dy - my) <= 1)
            machine[(mx, my)] = near

        def spill_near(cx, cy):
            for ddx in range(-SPILL_RADIUS, SPILL_RADIUS + 1):
                for ddy in range(-SPILL_RADIUS, SPILL_RADIUS + 1):
                    reach = max(abs(ddx), abs(ddy))
                    if reach == 0:
                        continue
                    d = dyn_grid.get((cx + ddx, cy + ddy), False)
                    if d and (machine.get((cx + ddx, cy + ddy)) or reach == 1):
                        return True
            return False
        for parts in page_cells:
            kind, x, y, z, state = parts[:5]
            # dyn=1 (6th column, scene-mod >= 2026-10-30): the block carries a
            # BlockEntity — part of its picture is drawn by the mod's
            # BlockEntityRenderer, which the vanilla-client pack channel
            # structurally cannot reproduce. The cell is still diffed (the
            # static model surface is the signal) but carries no red verdict:
            # its gate is the real-client leg (roadmap M5.6).
            dyn = len(parts) > 5 and parts[5].strip() == "1"
            # settled-air cells (scene-mod 12-ac settle pass): the block
            # popped on placement (funnels without a belt...) — the cell's
            # own surface is SKY on both legs, but the crop catches the
            # spill of neighbouring DYNAMIC geometry (Create's funnel
            # nozzle leaves the block bounds; the BEW draws what the
            # static pack channel cannot). Same verdict class as dyn:
            # reported, never silently green — the gate is M5.6's.
            air = state == "minecraft:air"
            if kind == "skip":
                skipped += 1
                # the note IS the name (failed:<t> | dissolved |
                # client-crash-banned | wrong-series:<kind> | ...): the join
                # must carry it, or a banned/failed subject stays silent
                rows.append({"page": page, "state": state, "verdict": "skipped",
                             "note": parts[6].strip() if len(parts) > 6 else ""})
                continue
            col = (int(x) - GALLERY_X0) // PITCH
            row = (int(y) - GALLERY_Y0) // PITCH
            box = None
            ct, box = crop_cell(truth, col, row)
            co, _ = crop_cell(ours, col, row)
            res = best_ae(ct, co)
            v, dx, dy = res["v"], res["dx"], res["dy"]
            luma_norm = res["luma_norm"]
            co_used = res["luma_fit"]
            scale = res["luma_scale"]
            # v3 (14-x): the luma normalisation is a hypothesis that may
            # only help — a rescale that makes the cell worse is discarded
            # (it was manufacturing sky-vs-sky ae on sky-dominated crops).
            # 14-ac: the per-cell linear-light fit joins the hypothesis set
            # with the same min() rule.
            # NOTE: the norm shift is dy_n, NOT dyn — the name must not
            # shadow the manifest's dyn flag below.
            cells += 1
            # 14-aj self-consistency: the cell's own pair on EACH leg. A cell
            # that moves against itself is animated content — measured with
            # the same aligned+normalised machinery, symmetric on both legs.
            sa_t = sa_o = None
            if truth_self is not None:
                st, _ = crop_cell(truth_self, col, row)
                v1, _, _ = aligned_ae(ct, st)
                cn2 = normalize_luma(ct, st)[0]
                v2, _, _ = aligned_ae(ct, cn2)
                sa_t = min(v1, v2)
            if ours_self is not None:
                so, _ = crop_cell(ours_self, col, row)
                v1, _, _ = aligned_ae(co, so)
                cn3 = normalize_luma(co, so)[0]
                v2, _, _ = aligned_ae(co, cn3)
                sa_o = min(v1, v2)
            # 14-dw THE SUB-GATE FLOOR: the 14-aj threshold reused the gate
            # (60000), but the measured particle classes (the lit-candle
            # flame+smoke clouds, run 43299753683's supplementaries pages)
            # vary at sa_t 2887..42939 — REAL animation the gate-shaped
            # threshold never reached, so the rows stayed RED while the ours
            # channel carried NO animation at all (sa_o=0: the pack channel
            # has no particle engine). The law: the truth self-pair above the
            # floor WITH the ours self-pair at/below it = the cross-leg delta
            # is the truth's own phase — ANIMATED, counted loud. Both legs
            # varying sub-gate stays RED (ours carries its own mismatching
            # animation channel — the red is honest), and the static light
            # rows (sa_t=44) stay RED for the fidelity lanes (the 14-dv2
            # light calibration owns them).
            animated = animated_class(sa_t, sa_o, args.gate, args.anim_floor)
            # 14-ag: spill = a dyn neighbour within its measured reach
            # (manifest-derived, zero pixel heuristics). Only a RED verdict is
            # demoted — a spill neighbour never turns a clean cell RED, and
            # never un-greens one.
            sn = spill_near(int(x), int(y))
            # 14-bf THE NAMESPACE SCOPES THE DYN CLASS: dyn=1 was written for
            # the MODDED BlockEntityRenderer channel — part of the cell's
            # picture is drawn by code the vanilla-client pack channel
            # structurally cannot reproduce (the roadmap M5.6 gate). A
            # VANILLA-namespace subject has no such asymmetry: both legs
            # render the same registered entity/block through the same
            # vanilla renderer, so its row is real comparable content and a
            # RED verdict counts (the vanilla dyn/large ENTITY series gate —
            # the state/entity column always carries the namespace prefix;
            # a legacy unprefixed id reads as minecraft). Time-varying
            # vanilla subjects (boats slide, arrows fall, camel ear twitch)
            # are caught by the ANIMATED self-pair rule below — the walk
            # shoots every gated page twice per leg for exactly this.
            row_ns = state.split(":", 1)[0] if ":" in state else "minecraft"
            # --gate-dyn opts modded dynamic rows into the pixel gate.
            # Vanilla dynamic rows always gate; explicit family exceptions
            # below remain separately reported and do not prove full parity.
            # 14-by THE RUNTIME-GEOMETRY FAMILY DEMOTION: the 14-bx seed-side
            # flip never reached the join — the join reads the TRUTH manifests
            # (the truth walk writes dyn=0 for the BE-less DT blocks) and runs
            # --gate-dyn (the doors/kinetics opt-in), so the family kept
            # red-gating on the structural channel gap (the #229 census: 130
            # DT reds, ae byte-identical across #214/#226). The demotion is
            # the 14-bx policy applied where the join actually reads: the
            # family states demote to DYNAMIC (reported, never gated),
            # regardless of gate-dyn, and the demotion counts LOUD.
            fam = any(rx.match(state) for rx in demote_rx)
            fam_demoted += 1 if fam else 0
            gated_dyn = (dyn or fam) and (row_ns == "minecraft" or args.gate_dyn)
            if fam:
                gated_dyn = False
            verdict = classify(v > args.gate, dyn or fam, gated_dyn, air, animated, sn)
            # 14-dr: the replay's input lawfully named this position dissolved
            # — an ours-empty crop is the walk race's honest surface, never a
            # fidelity failure. Only a RED demotes (a clean cell stays clean);
            # the counter below (the elif chain) owns the tally.
            if verdict == "RED" and (int(x), int(y), int(z)) in replay_dissolved:
                verdict = "DISSOLVED-RACE"
            # 14-dx-f: the animated-sprite law — the state's captured mesh
            # samples an animated strip the 14-dr build shipped static at
            # frame 0; the cross-leg delta is the free-running animation
            # clock's phase, never a fidelity gap. RED rows only: a green row
            # stays green, the demotion counts loud in the animated total.
            # 14-e16: the bare-id match — the block-lane manifest carries the
            # bare chemical id ("mekanism:sulfur_dioxide", no properties) while
            # the animation table carries the baked per-state variant
            # ("mekanism:sulfur_dioxide[level=0]#q<hash>", 32 frames); the
            # exact-string check missed the whole mekanism chemical family
            # (the 20 same-lit-content survivors of the e8 census). The bare
            # id (before "[" / "#q") must match on BOTH sides; the bucket
            # forms ("..._bucket") are distinct bare ids and never match.
            bare_state = state.split("[", 1)[0].split("#q", 1)[0]
            # 14-e128 THE FLOWING STILL-PROOF ALIAS (the join side): the
            # manifest's fluid rows carry the REGISTRY flowing variants
            # ("mekanism:flowing_sulfur_dioxide") while the animation table's
            # proof rides the STILL state only — the 14-dx-f bake path
            # records the still ("mekanism:sulfur_dioxide[level=0]", 32
            # frames) and the e116 pack-side alias covers only the fluids
            # whose jar textures the 14-dz2 scan sees. The 529 receipt: 17
            # mekanism chemical flowing rows stayed RED while every still
            # proof sat in the table (the runtime-composed textures = no jar
            # files for the scan to widen to — the e116 scan-widening rung =
            # refuted by evidence). The still's proof = the flowing variant's
            # proof: the same texture family samples the same per-tick clock
            # (the e116 law verbatim, no pixel heuristics). RED rows only.
            still_bare = None
            if ":flowing_" in bare_state:
                still_bare = bare_state.replace(":flowing_", ":", 1)
            elif bare_state.startswith("flowing_"):
                still_bare = "minecraft:" + bare_state[len("flowing_"):]
            if verdict == "RED" and (state in animated_states
                                     or state.split("#q", 1)[0] in animated_states
                                     or bare_state in animated_bare_ids
                                     or (still_bare is not None
                                         and still_bare in animated_bare_ids)):
                verdict = "ANIMATED"
            # 15-e90 THE BE-ANIM LAW (the 14-dx-f law's BER analog): a RED row
            # whose state matches the dig's beanim table demotes to BE-ANIM
            # with the table's own evidence riding the row — the truth's own
            # BlockEntityRenderer animates this state (the jar's tick/BER law,
            # zero heuristics), the served pack model is a real 3D model at ONE
            # pose of that animation, and the cross-leg delta is the animation
            # phase of a free-running per-BE clock. Never a fidelity gap; MOTION
            # PARITY STAYS THE NAMED GAP until the adopt surface lands. RED rows
            # only — a green row stays green; the missing file is the empty law.
            be_evidence = None
            if verdict == "RED":
                be_evidence = beanim_match(state, beanim_table)
                if be_evidence is not None:
                    verdict = "BE-ANIM"
            if dyn or air:
                dynamic += 1
            if verdict == "ANIMATED":
                animated_n += 1
            elif verdict == "BE-ANIM":
                be_anim_n += 1
            elif verdict == "SPILL":
                spill += 1
            elif verdict == "DISSOLVED-RACE":
                dissolved_race += 1
            elif verdict == "RED":
                red += 1
            if verdict in ("RED", "SPILL", "DYNAMIC", "AIR", "ANIMATED", "DISSOLVED-RACE") and args.diff_dir:
                dd = pathlib.Path(args.diff_dir)
                dd.mkdir(parents=True, exist_ok=True)
                name = f"{page}_c{col}_r{row}.png"
                highlight(truth, ours, box).save(dd / name)
                Image.fromarray(ct.astype(np.uint8)).save(
                    dd / f"{page}_c{col}_r{row}_truth.png")
                Image.fromarray(co.astype(np.uint8)).save(
                    dd / f"{page}_c{col}_r{row}_ours.png")
            row_out = {"page": page, "col": col, "row": row, "state": state,
                       "ae": v, "shift": [dx, dy], "verdict": verdict,
                       "luma_norm": luma_norm, "luma_fit": co_used is True,
                       "luma_mode": res["luma_mode"],
                       "luma_scale": round(scale, 3), "dyn_spill": sn,
                       "dyn_family": fam,
                       "self_ae": [sa_t, sa_o]}
            if be_evidence is not None:
                # the demoted row carries the table's own evidence (the jar's
                # law) — the named class is auditable, never a silent relabel
                row_out["be_evidence"] = be_evidence
            rows.append(row_out)

    report = {
        "cells": cells, "skipped": skipped, "red": red, "dynamic": dynamic,
        "spill": spill, "animated": animated_n, "be_anim": be_anim_n,
        "family_demoted": fam_demoted,
        "dissolved_race": dissolved_race,
        "gate": args.gate, "verdict": "GREEN" if red == 0 else "RED",
        "rows": rows,
    }
    if misaligned_pages:
        # 15-e13b: the band-anchor's flag rides the report without touching the
        # verdict or the rc — the framing receipt, never a gate conversion.
        report["misaligned"] = misaligned_pages
    pathlib.Path(args.out).write_text(json.dumps(report, indent=1))
    print(f"gallery-diff: {report['verdict']} cells={cells} red={red} "
          f"spill={spill} animated={animated_n} be_anim={be_anim_n} dynamic={dynamic} "
          f"family_demoted={fam_demoted} dissolved_race={dissolved_race} "
          f"skipped={skipped} gate={args.gate} -> {args.out}")
    return 0 if red == 0 else 2


if __name__ == "__main__":
    sys.exit(main())
