# Native 26.3 food particle item template test
Compile both Java classes against the actual locally authorized Paper 26.3
server + libraries on JDK25, jar them with plugin.yml. Run ONLY as an
isolated native private QA server plugin, never owner world automatically.
Set cim.privateFoodParticleFixture=true, cim.nativeFoodParticlePrivateProof
to a fresh local output JSON, cim.nativeFoodParticleSource to the original
source item census items.jsonl. Native standalone Bootstrap is insufficient
in 26.3: item prototype components are bound during real server startup.
Actual Paper server registryAccess is used after startup.

Five actual original Create food profiles, each two controlled target hosts
(PAPER and APPLE), native ItemParticleOption STREAM_CODEC and
ItemStackTemplate.create round-trip. 61 actual native checks, preserves
exact allocated item_model, current stack component patch, original food
nutrition/saturation/alwaysEat and native consumable configuration.
Actual private server completed and shut down; no owner inventory or
in-game eating/particle screenshot. This isolates the native packet
template path as correct for controlled inputs, not every live CIM carrier.
