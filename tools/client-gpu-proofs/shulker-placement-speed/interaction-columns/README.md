# Exact vertical interaction-target merge

All original Shulker collision carriers and mounts remain unchanged. Only the
separate non-collision Interaction targets are merged along Y when native
EntityDimensions AABB union is exactly equal. The actual original ray
intersection and owner lookup still determine interactions. Noncontiguous
or nonrepresentable groups retain the original cubes. Private fixture only.

Native EntityDimensions CPU proof: 9,061 valid random shapes, including
large world coordinates, exact union. 5,923 shapes reduce targets; total
154,926 to 71,898. The panel test is 36 to 6 Interaction targets.

Actual stock Minecraft 26.3 on December 30, 2026:
- 18 real source commits, six placement/copy/mine sequences; all settled
  RGB images exactly equal for each stage.
- All six physical placements kept 36 Shulkers, exact identical shell
  geometry digest, original stored collision and exactly equal actual
  Interaction target AABB union digest. The off route has 36 Interaction
  entities, the on route 6; copy retained identities; mines removed all.
- 20,994 captured frames. Placement median click-to-visible OFF149ms /
  ON139ms, median carrier placement32/26ms; material copy48/53ms,
  mining107/83ms. Small sample and cold/warm variation; no claim of
  general speedup. Entity count result exact; large-world tick cost and
  broader mod interaction tests remain open. No owner deployment.
