# Patched NeoForge ambient-occlusion diagonal fallback

The actual installed NeoForge 21.1.265 Minecraft 1.21.1 client differs from the earlier vanilla reference: blocked diagonal corners 0/1 use the corner-0 member of their adjacent pair, and corners 2/3 use the corner-1 member. The exact source correction is applied to both fragment and cached vertex paths. It does not alter source shape, geometry, material, UV2 or Shulker collision.

- 6,144 all-face / closure / corner controls, 164 exact actual native shade+UV2 vertices. Twelve unknown context vertices omitted instead of guessed.
- Actual installed stock 26.3 native ShaderSource / PipelineBuilder / GlPipelineRecompiler succeeded in 12 unique text pipeline define families. Actual vanilla GPU pack load then succeeded.
- Candidate pack c9f42521 differs from base 532930f5 in only text.vsh and text.fsh; 29,638 other ZIP entries byte-exact. Its gallery differs only in the single-pack ledger binding; 1,002 entries unchanged. The six current input dictionary bindings can be migrated by exact top-level pack identity only; historical shader-execution receipts are not promoted to new proof.
- Actual original Create and actual stock same-camera actor face interior comparison (no fitted alignment or color):
  - Lower north blank panel: 5,115 / 5,123 exact pixels, mean absolute channel error 4.888 to 0.001 (0–255 scale).
  - Lower north filled panel: 7,152 / 7,157 exact, MAE 3.929 to 0.0032. This was the final chronological captured actual continuous ROI after exact raw commit, not a separately settled full screenshot.
  - Filled panel east 397 / 397, top 13 / 13 exact. Valid six subsequently placed casings match previous source-comparison results exactly.
- The full physical trial was interrupted at actual memory floor before the upper panel and full candidate A/B completed. The OFF phase fell back after two raw commits; those screenshots do not certify new AO. ON established fresh raw activation and eight commits. The blocked-cohort recovery problem is a separate pre-existing issue, not solved by this shader change. No owner deployment or broad vanilla parity claim.

Source-only reproducible transform and current-input binding stage, not a published compiled pack. Both inputs are exact local previously verified assets.
