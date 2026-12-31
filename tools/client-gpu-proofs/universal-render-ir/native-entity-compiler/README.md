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
