# Original native GUI / first-person context input observer

Opt-in Java21 original NeoForge source client fixture only (property
`cim.nativeItemContextPrivateFile`, new private local output file). Hooks the
actual source ItemRenderer context entry/return, the existing
ClientHooks.handleCameraTransforms, native effective model/pass/render-type
selection, original ordered getQuads requests, actual selected native
RenderType/foil buffer, and successful native VertexConsumer.putBulkData
submission arguments. Each original callback still executes exactly once.
Returned pass/layer/quad lists are left intact without a second iteration;
actual pass, layer, bucket and submission order give observed identities.
Native base BakedQuad/sprite raw resource inputs are read; custom subclasses
are explicitly refused rather than invoke arbitrary custom getters again.
Original custom renderer callback is preserved and its class observed without
pretending its arbitrary output is a static BakedModel.

The actual source entry pose, before/after camera transform, native local
submission pose and raw light/overlay/tint are distinct facts. Native GUI,
first-person left/right contexts are distinct; a stale/incomplete render
scope at source postframe disables private observation. No final-frame
geometry, source image, guessed item component state or stock visual authority
is claimed. Full raw stack component, source custom render and actual target
visual lifetime/visibility remain external admission gates.

The old actual native random20 fixture captured static GUI/right-hand
ItemRenderer mesh receipts separately, but only captured GROUND raw neutral
passes and transforms; they do not prove actual GUI/hand context raw model
selection. Normal vanilla stock inventory/hand items take the item_model
component and resource-pack stock items/model/atlas route, independently of
CIMI filled-map text carriers. Current common item shader direct metadata
markers operate on native bound item atlas and model tint; they cannot read
MapTextureManager pages or substitute an unqualified raw ground-render pose.
