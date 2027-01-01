# Source-driven native shadow lanes (private QA, source only)
 
Fast conditional lane: the actual stock 26.3 native ItemDisplay renderer returns
without body geometry for an empty item. Actual stock EntityRenderDispatcher
submits the independent shadow feature even when that body returns early. The
native Display's render-state radius and strength getters interpolate vanilla
synced values. Native world receiver lookup, camera falloff and material render
remain entirely in the stock client. Do not send final alpha or shadow vertices.
Native source/target decoded shadow texture RGBA is exact 4096/4096. Original
renderer raw base strength literal 1.0, raw class program 0/1/2 for radius, and
source actor scale/baby/current/previous positions are independently qualified
by exact original class resource SHA. This lane is not the arbitrary source
render backend.

NativeDisplayShadowProbe.java uses real native renderer, dispatcher, feature
renderer and packet codec. It injects a synthetic receiver into native render
state solely to prove independent stock shadow submission; it does not execute
native Level extraction, GPU rendering, or assert real pixels. The exact raw
source receipt compiler uses V5 actual source identity/pose epoch, no actor type
alias, and leaves active render admission false until source/target receiver
matching is separately established. For held visible dry actors only, bind
per-recipient packet-only ItemDisplay to exact source UUID/lifetime/epoch,
no body item/no interaction alias. Native metadata: type ID73, shared flags
0 BYTE=0 (NOT invisible), silent4 BOOL=true, no gravity5 BOOL=true, position
interpolation10 INT=0, view range17 FLOAT=1, radius18 FLOAT=original effective
source radius, strength19 FLOAT=original raw strength, width20/height21 FLOAT=0,
item23 EMPTY. Native constructor noPhysics/noCulling; base isPickable,
isPushable, canBeCollidedWith false. Remove by packet on source lifetime end.
Never install a physical duplicate server entity.

Native target vertical search differs from original source, min(strength/.5-1,
radius) vs original min(strength/.5,radius). Modern target OIT and source ordered
color-only rendering may differ. Do not claim pixel parity or universal shadows
from this fast route.

Future exact generic lane: cim_native_shadow_operation.glsl evaluates an
independent CISH raw shadow receiver draw operation on the client. Requires
source exact ordered color-only blend, no depth write, original projection,
receiver depth, raw source facts and bounded position split. No ordinary map
text (depth writes) or weighted OIT (different blend). It takes a native map
logical word decoder and independent target layer authority; caller executes
in original source order. The page carries raw source class radius program,
base radius, scale and baby inputs, raw strength/ambient/partial, native
source previous/current positions and raw receiver facts. No source output
shadow vertices, final alpha, final radius, finished color or geometry.
compile_cish_raw_receivers.py requires genuine completed original dispatcher
and batch captures, exact source actor/tick identity and caster batch count
agreement. Those actual captures do not yet exist in this QA lane; compiler
correctly emits zero pages with explicit refusal. Source operation compiled
standalone with GLSL330 and a diagnostic unbound raw decoder. Not active in
stock shader pack. Its original authored helper and private source static
material are dependencies from existing source-only evidence; generated
source resources, screenshots, native class bytes, packet receipts and
private source facts are intentionally excluded from this source archive.
