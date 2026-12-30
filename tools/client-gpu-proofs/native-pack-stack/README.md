# Native stacked resource pack proof
Keep the exact authorized base CIM pack byte identity and layer a separate
resource ZIP only after the actual base UUID reports SUCCESSFULLY_LOADED.
Native per-UUID tracker must invalidate raw carriers on overlay failure/pop
and preserve the existing base. A generic last resource-pack status is not
a pair receipt; actual overlay ACCEPTED/DOWNLOADED reports overwrite it.

derive-overlay.py BASE_PACK CERTIFIED_FULL_CANDIDATE FRESH_OUT creates an
asset-only QA overlay and receipt. It refuses removed resources/nonasset
changes; effective equivalence still requires real tests, especially
shader/render/layout changes. Compile NativeEffectiveResourceStackProof on
JDK25 against the actual authorized local stock 26.3 client libraries.
Pass STOCK_CLIENT_JAR BASE_PACK OVERLAY_PACK FULL_PACK RECEIPT_JSON.
NativeAtlasMissingSpriteProof from ../source-atlas-dependencies also
accepts a separate overlay in native MultiPackResourceManager.

Compile NativePackStackStateProof against JDK25 actual native Paper26.3
server/libraries; run with receipt JSON and output JSON. Actual native
push/status/specific-pop packet codecs, controlled connection state/nonce
sequence, 41 checks. No runtime owner integration.

Actual private network test: exact original V54 base e772b5c… plus 183,054
byte particle overlay88d7a906b3ba6e35834b7fe5aae66c9ca2c73809 derived from
full verified particle fix. Actual native ResourceManager effective57
resource bytes/precedence (114 checks),83 exact native sprite/decode/
material/layer checks (338 total), all5,399 old atlas IDs retained.

Private-plugin/NativePackStackPrivate.java is the specific verified actual
stock native test fixture, NOT a production plugin. Compile with JDK25
local Paper26.3 + libraries and package with plugin.yml. Serve exact base
and overlay on private loopback HTTP25594; run only private local server
with cim.privatePackStackFixture=true and private stock client resource
pack acceptance. Actual stock native client downloaded both HTTP ZIPs,
base ACCEPTED/DOWNLOADED/SUCCESS, addResourcePack overlay distinct UUID
ACCEPTED/DOWNLOADED/SUCCESS, client resource manager showed exact base
then exact base+overlay. removeResourcePack(overlayId) caused base-only
reload + base SUCCESS again. Explicit pop did not emit overlay DISCARDED,
so server clears overlay state immediately at pop. Base and overlay each
took about10s native resource reload in this verified private test. No
owner pack/world changes. All generated or private files stay local.
