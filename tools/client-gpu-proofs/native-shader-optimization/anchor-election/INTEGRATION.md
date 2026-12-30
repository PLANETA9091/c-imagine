# CIM optional raw-carrier election (separate from palette-index)
The Python 3.9+ standard-library transform takes the exact palette-index vertex and fragment source files plus a new output directory. It verifies both input/output hashes; it changes only the vertex source. This code is intentionally an isolated candidate, not an instruction to hot-swap an owner's server.

The optional per-view transport marker applies only to the 80 fixed SOUTH, rotation-zero, radius-18 Fibonacci item-frame relay. It must not be sent for single, 26, other orientations, or arbitrary users' maps. The shader does not collect player input, compute simulation state, or need server-supplied camera direction. It elects one carrier only when its conservative sphere fits both the stock frustum and original 22-degree selection cone; it leaves the legacy cone unchanged for unsupported matrices, missing/invalid certificates, >3-block camera drift, and when a native submitted vertex cannot be matched to the certified carrier topology. It cannot produce geometry if a very narrow FOV prevents the unmodified stock CPU from submitting any map carrier; use a different pathway there.

**Packet contract:** run the reference Java codec on an immutable and already source-verified 16,384-symbol canonical tag-54 page. It returns an independent 18-symbol patch only when the range is demonstrably free (all zero, outside used texture bank, before the epoch area), with pinned profile/version magic and the exact integer center actually used to generate the spawn positions. Convert the symbols to actual native map palette bytes (do not send symbol IDs as colors); the native patch is x=104, y=125, width=18, height=1. Use the actual relay's once-quantized stored center (Math.rint), not recomputed client/player/server floating-point eye coordinates. If no room, leave that page in legacy mode.

Bind the optional footer to the map/owner view and relay generation. Include it together with corresponding frame removal/spawn in the **same clientbound bundle**; verify existing insertion order or refuse upgrade. On a canonical full-map resend or any patch overlapping the footer, overlay/reapply the same 18 native bytes within that same logical update. Keep rollback bytes from the original authoritative native page; restore them when leaving the certified profile. Never write these bytes back to source state or to a shared global map.

Do not assert that a modified file or packet has an unchanged checksum. The **canonical page** stays untouched and its own digest stays unchanged; outgoing wire bytes have a separate digest, and removing the overlay exactly recovers the original. The **resource pack** changes identity once when the compiled shader is first installed; placements, material changes, reanchors and rotations do not regenerate or reload the pack. Verify full live join/leave/reanchor ordering before owner deployment.

**Where to attach it in the current private code:** In `NativeRawTilePublisher.stage`, leave `planner.stagedNative(page)`, `Binding.published`, `sync` and every later equality/source receipt canonical. Modify only the outgoing cloned 128×128 packet payload via `overlayExistingPatch`, using the actual center that `NativeFarPacketMapRelay.add` will use. This staged frame is still invisible (`VISIBILITY=143` untouched). In `activate` and the regular/fast/repair/rollback/delta paths calculate the canonical diffs exactly as before; decorate only a cloned outgoing map rectangle if it intersects the footer. For subsequent center movement, in `NativeFarPacketMapRelay.updateAnchor` compute the single `now=quantized(eye())` once. In the existing ONE packet bundle use old-frame removal → each map's certified new 18-color footer → new spawn/metadata from `build(map,now,packets)` (same MapId). Commit per-view active footer/anchor only on successful dispatch. Unchanged orientation sends nothing. If storage layout stops being eligible, restore the latest canonical native bytes for exactly the 18 covered cells and retire the certificate before using the fallback. On packet failure re-use the existing fail-closed recovery. Dimension changes, leaves and map-slot reuse must discard per-view certificates. Never send a footer for a physical/map owner the relay did not certify.

## Actual private vanilla gameplay integration gate
The target sources under target/ demonstrate the specific audited private
fixture integration. Canonical published data and stored native map colors
remain unchanged. The per-view optional transport footer is updated by
wire clone, retired on fallback, and bundled with initial/updated frames
from the actual relay center. A private testing-only toggle compares
fallback and elected renderers within the same active MapId and camera.

Real stock Minecraft 26.3 on RTX 4050 at 720x405 passed:
- one normal pack load, genuine physical blank placement, material copy and
  mining, exact all four screenshots vs prior native-safe 80-anchor renderer,
  exact initial/final restoration;
- source page/MapId preserved across four on/off transitions (all four
  same-view full images equal) and two movement reanchors (same MapId,
  exact full image restored after traveling 3 blocks away and back);
- repeated uncapped actual F3 for same filled Copycat scene: off 74 and 72,
  on 281 and 265 respectively; 3.78x ratio of medians. These are actual
  same-scene observations, not a low-end GPU guarantee or universal FPS;
- 7,865 continuous frames, click-to-matching screen 202/76/713ms; server
  send-to-screen 43/20/28ms. Mining delay occurred before publish, not
  shader draw. Source witness/target phase timings were individually small.

The complete installed source/target dual-stack test for arbitrary rotations,
all FOV/camera modes, large scenes, multiplayer, reconnects and low-end GPUs
remains open; do not promote this private fixture as universal or hot-swap
the owner server. No copyrighted game asset bytes distributed.
