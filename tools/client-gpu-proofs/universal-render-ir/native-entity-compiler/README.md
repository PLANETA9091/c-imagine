# Original source entity animation program lowering
Compile exact original loaded class resource method bytecode to restricted f32 SSA.
Part paths are discovered from actual source headParts/bodyParts iterable bytecode and
verified against native pre/post ModelPart witnesses. Model code is immutable; raw source
method arguments are independent per native animation invocation. The generic GLSL
interpreter consumes fixed four-u32 operations (arg/const/get/set/arithmetic/native Mth
sin/cos), source part schema, raw f32 arguments and native pre-pose. Native source sine
and f32 round barriers supplied by existing item math ABI. Unknown control flow,
typed entity object/array access, custom native fields and dynamic visibility refuse.
The shader compiler validates bounds and immutable operation checksum; live lifecycle
and transport must bind source entity identity, resource generation, animation order and
source clock before calling it. This is not a production-installed renderer.

## Generic affine source lane and separate native shadow witness
- Original server `poseCreate` is a binary64 point transform, not the native
  original visual model. `native_affine_endpoint_wire.py` preserves its 96
  bytes per endpoint exactly, including signed zero; explicit held selection,
  origin rebasing, inverse and normal arithmetic only. Intermediate endpoint
  interpolations and reflected/singular matrices refuse.
- The exact original source renderer code first calls virtual
  `applyLocalTransforms` and independently uses xOld/current and native Mth
  lerp for its world matrix. Some actual source overrides add a native nudge,
  rider offset, nested contraption transform, and dynamic angle. The source
  method compiler scans exact local original class bytes: the return-only
  identity local root program qualifies at source level, other paths do not.
- Source-native deterministic nudge is computed client-side from the raw
  original source runtime identity. JVM direct original default-method proof
  is 693,228 exact f32 words, no source frames manufactured. Source-native
  angle candidate admits only exact pre-existing 1/128-degree raw input grid
  and bounded partial unless native getAngle takes its exact current branch.
  Original JVM controls 200,000 + 1,350 exact; wider values demonstrably fail
  and remain unqualified. GLSL link alone is not target native GPU parity.
- The new source-only observers in `source-native-affine-shadow` compile
  against original native Java21/Create and original dispatcher signature.
  `NativeContraptionPoseObserverMixin` records actual native source matrix
  setup, but not a draw completion; separately capture actual renderer/native
  mesh ownership and stock world proof before activation. Receiver shadow hook
  observes original dispatcher invocation, original source renderer/raw camera
  and actor states, original raw receiver shape and optical values; original
  shadow vertices are explicitly an independent oracle. The source shadow
  shader requires native correct color-only blend and receiver depth semantics;
  never fold it into source body opacity or blindly darken pixels.
- No production owner changes, no automatic private launch. Original behavior
  source private-v3 evidence had real Sable transforms but no actual active
  Create affine scene rows; actual Create native renderer fixture is required
  to bind these source program candidates.
