# Narrow existing live collision precision update
This is a method-only source patch for the exact existing live class, not the
new universal renderer. The original source-authoritative generic plugin is
a different candidate and cannot wholesale replace the existing deployed
test-server plugin (different class/resource surface).

The old live CarrierCollision uses three-decimal coordinate storage and
removes/recreates existing Shulkers after source shape changes. These authored
replacement methods preserve exact binary64 coordinate text, the original
Interaction owner mapping and unchanged proxy UUIDs, validate actual new native
Shulker boxes before retiring old proxies, and distinguish exact full cell
from approximate near-full source shape. No old source receipt means no change.

Compile the donor and ASM patcher against the exact existing live plugin,
installed target Paper and ASM 9.9.1. The patcher refuses any different
original CarrierCollision class SHA and transplants 3 methods plus a helper,
updates two known selftest expectations. No other original JAR entry changes.
The private witness must run in a marked loopback private Paper server, with
original source partial geometry supplied through an explicit local receipt
path. It must not be installed as a live server plugin. Verify actual native
Shulker bounds, source unchanged/holder rewrite UUID preservation, current
selection interaction ownership, refusal retaining old proxies and actual
full-cell cleanup. Legacy resource pack and all other original JAR entries stay
unchanged. No rotated/actor-specific equivalence or universal renderer claim.
