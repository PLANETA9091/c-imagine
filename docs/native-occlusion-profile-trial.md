# Original occlusion and adjacent contact shading

The actual same-view source vs CIM radiant casing comparison exposed the next gap: original source light field and model pin operate, but the floor contact shading remains different. The current display carrier is a physical full collision barrier. It is not necessarily the same occlusion shape or shade profile as the original source state.

## Exact target registry probe

An isolated standalone actual Paper 26.3-277 server booted with one diagnostic plugin (`scripts/cimscene/TargetOcclusionAudit.java`, registered name `CimTargetOcclusionAudit`, api-version 1.21) and a private offline world, not the owner's server. Native registry iteration captured **35,723 actual registered states / 1,286 blocks**, 2,859 static opaque full-collision states, three air states, zero exceptions. Context-sensitive states are explicitly neutral-context-only; no universal shape claim. Server cleanly stopped.

Actual neutral-context default profiles:

| Target native state | Can occlude | Solid render | Full occlusion | Full collision | Shade brightness | View blocking |
|---|---:|---:|---:|---:|---:|---:|
| barrier | false | false | false | true | 1.0 | true |
| note block | true | true | true | true | 0.2 | true |
| stone / smooth stone | true | true | true | true | 0.2 | true |
| brown mushroom / mushroom stem | true | true | true | true | 0.2 | true |
| light / structure void | false | false | false | false | 1.0 | false |

This explains why exact source light alone cannot restore the native adjacent contact shadow from an original opaque source block represented by a barrier. **No production carrier allocation change made.** Do not choose an opaque carrier merely because its collision looks full: compare actual original source profile, ensure reversible state mapping preserving existing real vanilla states, and preserve native original geometry, collision, interactions, particles, sounds and source light. Partial/dynamic shapes and block-entity materials are separate gates; no invisible full collider for partial source shapes. A fixture-only native source/target occlusion test can validate whether a compatible physical state restores original surrounding AO; production state allocation cannot silently hijack original vanilla variants.

The original source registry occlusion profile audit is compiled next, and actual same-camera source/contact rendering remains the visual acceptance gate.

## Private client-only projection feasibility (prepared)

Rather than change the real physical block to a note block, the private fixture keeps the original authoritative barrier and normal source-rendered display. Before/after only, a local console diagnostic `TargetOcclusionProjectionProof.java` authenticates the original source state marker+display marker, the completed original source registry profile, exact native target occlusion profile (solid, full shape and collision, shade, view blocking and shape-for-light), and viewer's tracked chunk. It issues the actual Bukkit native client block-change packet for one certified opaque source cell, then restores the real physical barrier's view. No server physical-state changes. Source original occlusion profile is observed through original 1.21.1 APIs in the actual embedded runtime.

The **private test pack only** derives 1,350 note-block state variants from the actual registered target census and the actual unmodified 26.3 client `note_block` model: all 1,349 non-alias states keep the original model exactly; a single selected alias has an empty model, letting the real source display remain the visual. The test world has no original note blocks. This is a feasibility experiment, not a production carrier allocator: production must preserve genuine vanilla states even if using a reserved state as a client-visible alias, and handle all chunk/block deltas, original selection and audio. No owner pack changes or per-block hardcoded source identity; source state is certified against the native source profile at runtime. Actual source/target contact screenshot test not yet run.

V11 live proof: original source neutral profile census completed 58,073 states (50,011 static-neutral-context, 8,062 contextual, zero profile errors). The radiant casing's actual source profile has opaque full collision/occlusion, shade0.2, viewBlocking=true, lightBlock15 and source emission12. Matching target alias and restore accepted with real physical block still barrier. Actual vanilla contact/near-floor brightness ratio changed from 1.064 (no contact shadow) to 0.806 (opaque projected), but actual overall floor mean fell 110.57→54.75 because local native client block-change invalidated source light. Restoring barrier alone left floor dark (55.42). **No combined light + AO parity claim.** V12 adds explicit private diagnostic republish of exact still-current source field sections after client-side projection/restore, never a new artificial emitter. Both target pieces compiled, exact V11 QA originals and diagnostic plugin cleanup verified, owner pack HTTP200. Actual V12 run pending.

## V12 actual combined source light and contact shadow

Actual unmodified vanilla client: after the private projection and native source coordinator's explicit current-field republish (8 accepted fields), the original modded contact-region RGB error decreased 25.07→4.26 (83%), floor 2.69→1.61, top 5.86→4.98, center 3.92→4.57. Original floor mean 110.12; target baseline 111.09, alias alone 54.75, combined 109.05. Original contact mean 93.48; target baseline 118.55, combined 97.36. Restoring actual barrier plus original source field republish returned the original target contact ratio 1.067. The private images were captured from the actual client, not authored reference graphics. Exact QA configuration, pack, jars and client options restored; owner public resource pack still HTTP200. No production mapping change.

## V13 native reversible packet encoding feasibility

Actual isolated Paper 26.3-277 with original target registry, detached native chunk and installed diagnostic `scripts/cimscene/TargetOcclusionPacketProof.java`. Physical barrier→opaque note alias applies to one explicitly certified position only; genuine reserved vanilla note state escapes to same note/instrument opposite powered flag, unmarked barrier and other states unchanged. Encoded/decoded actual native full chunk, native section updates and single update; fail closed on unready or extra-packet chunk. Final native run passed **198,180 assertions**, 98,304 cells, 1,536 biome samples (mixed desert/forest included), 23/24 untouched section spans byte-identical, two mapped cells, original block entity tags, heightmap arrays and serialized light bytes identical, detached authoritative fixture unchanged. First run caught the inclusive last-section bound; use native sections count and min section Y, not max-exclusive assumption. No packet interception in production, no real note sound/interaction equivalence yet. Next gates: authenticated source certificate lifecycle, packet ordering and real vanilla client chunk load/update + genuine notes with exact sound and placement behavior before considering deployment. Explicitly not a general solution for partial, dynamic or nonopaque original shapes.
