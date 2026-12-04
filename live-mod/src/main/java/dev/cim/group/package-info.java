/**
 * Moving block groups: the layer side of the universal render path for block sets that move and turn as one
 * (Sable sub-levels now; Create contraptions, bearings and elevators later).
 *
 * <h2>Model</h2>
 * A group has a stable id, a rigid pose ({@code world(p) = position + orientation * (scale * (p - pivot))}) and
 * a set of block states at integer local cells. The layer runs the real mods, so the blocks live in the
 * layer's own levels; Paper receives only the pose and the cells, never the layer's chunks.
 *
 * <h2>Layer (this package)</h2>
 * <ul>
 *   <li>{@link dev.cim.group.MovingGroupSource}: the mod-specific part. One implementation per mod.</li>
 *   <li>{@link dev.cim.group.SableGroups}: the Sable adapter (reflection only; no compile dependency). Registered
 *       by {@link dev.cim.group.MovingGroups#register()} when the sable mod is loaded and
 *       {@code -Dcim.sable.mirror} is not false.</li>
 *   <li>{@link dev.cim.group.MovingGroups}: per Paper tick, a {@code group} pose line when a pose moved, and a
 *       {@code groupblock} line per changed cell on new groups and every {@code cim.group.scanEvery} ticks
 *       (default 10). A group that stops being reported gets a removed pose line.</li>
 *   <li>{@link dev.cim.group.BlockSnapshotDiff}: the cell diff (added or changed cells; vanished cells as air).</li>
 *   <li>{@link dev.cim.group.GroupWire}: the line formats. Paper parses them in {@code dev.cim.group.GroupLine}.</li>
 * </ul>
 *
 * <h2>Paper (paper-plugin, {@code dev.cim.group})</h2>
 * One {@code Marker} root per group at the pivot's world position. One display per cell is a passenger of the
 * root, so a move is one teleport of the root. A cell's display transformation is
 * {@code translation = Q * S * (c - pivot)}, {@code left = Q}, {@code scale = S}, where {@code c} is the cell's
 * minimum corner. A mod block uses its existing carrier ({@code dev.cim.hud.GroupCarriers}): an item display with
 * {@code left = Q * leftCarrier} and {@code right = rightCarrier}, centred on the cell. Transformations are sent
 * only when the orientation, scale or pivot change.
 *
 * <h2>Protocol</h2>
 * <pre>
 * group       TAB id TAB kind TAB dim TAB px py pz TAB qx qy qz qw TAB pivx pivy pivz TAB sx sy sz TAB removed
 * groupblock  TAB id TAB x TAB y TAB z TAB state        (minecraft:air removes the cell)
 * </pre>
 * Lines are appended to the {@code tick} answer after the placed-state lines of the same tick, each prefixed with
 * a newline.
 *
 * <h2>Switches and caps</h2>
 * {@code -Dcim.sable.mirror} (default true, only with the sable mod loaded), {@code -Dcim.group.render} on Paper
 * (default true), {@code -Dcim.group.maxCells} (default 2048 cells per group), {@code -Dcim.group.scanEvery}
 * (default 10 ticks).
 *
 * <h2>Sable model (javap of sable-neoforge 1.21.1-1.0.6)</h2>
 * {@code SubLevel} holds {@code pose}, {@code plot} (a {@code LevelPlot}) and a UUID; {@code logicalPose()} returns
 * the {@code Pose3d} (position, orientation, rotationPoint, scale). {@code Pose3dc.transformPosition} is
 * {@code position + orientation * (scale * (p - rotationPoint))}. {@code SubLevelContainer.getContainer(ServerLevel)}
 * gives {@code getAllSubLevels()}. The blocks sit in the parent level's chunks at plot coordinates
 * ({@code LevelPlot.getCenterBlock()}, {@code getLoadedChunks()}). Tracking packets to Sable's own client are
 * {@code ClientboundStartTrackingSubLevelPacket}, {@code ClientboundChangeBoundsSubLevelPacket},
 * {@code ClientboundSableSnapshotDualPacket} (entries of plotCoordinate, logicalPose, linear and angular velocity)
 * and {@code ClientboundSableSnapshotInfoDualPacket}.
 *
 * <h2>Not in this slice</h2>
 * Collisions (would need moving shulker or barrier boxes, or a seat), per-player distance culling (LOD), block
 * entities, and orphan cleanup of displays after a restart or a chunk reload.
 */
package dev.cim.group;
