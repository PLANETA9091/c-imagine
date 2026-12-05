package dev.cim.live;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;
import java.util.function.Function;

/**
 * Paper's way in. The plugin and the layer share no class, so the session is driven with
 * text: one JVM-wide {@code Function<String, String>} under the system property key
 * {@value #KEY}, a command in and the menu's state out. Item stacks travel whole, as the
 * JSON of {@link ItemStack#OPTIONAL_CODEC}: a filter's settings and a backpack's contents
 * are the mod's own data components and come back to Paper unchanged.
 *
 * <pre>
 * in:   open-item  TAB uuid TAB name        then one line per inventory slot: inv TAB i TAB stack
 *       click      TAB uuid TAB slot TAB button TAB PICKUP|QUICK_MOVE|...
 *       close      TAB uuid
 * out:  menu TAB type TAB class   (or: none)
 *       slot TAB n TAB menuIndex TAB player|menu TAB containerSlot TAB stack   (active slots, in order)
 *       carried TAB stack
 *       inv TAB i TAB stack
 *       drop TAB stack            (what the mod's code dropped from the player)
 * </pre>
 */
public final class LiveProtocol {

    public static final String KEY = "cim.live";

    /** The block each session opened, to hand its block entity's data back on close. */
    private static final HeldBlocks BLOCKS = new HeldBlocks();

    /**
     * The held blocks by id, with a position index: {@link #holds} is a hash lookup (it was a containsValue
     * scan, O(n), once per neighbour of every changed tick write). Only put and remove are used on it.
     */
    private static final class HeldBlocks extends java.util.HashMap<UUID, net.minecraft.core.BlockPos> {
        private static final long serialVersionUID = 1L;
        private final java.util.HashMap<net.minecraft.core.BlockPos, Integer> count = new java.util.HashMap<>();

        @Override
        public net.minecraft.core.BlockPos put(UUID id, net.minecraft.core.BlockPos pos) {
            net.minecraft.core.BlockPos old = super.put(id, pos);
            if (old != null) {
                dec(old);
            }
            count.merge(pos, 1, Integer::sum);
            return old;
        }

        @Override
        public net.minecraft.core.BlockPos remove(Object id) {
            net.minecraft.core.BlockPos old = super.remove(id);
            if (old != null) {
                dec(old);
            }
            return old;
        }

        @Override
        public void clear() {
            super.clear();
            count.clear();
        }

        /** True when some held block sits at {@code p}. */
        boolean holds(net.minecraft.core.BlockPos p) {
            return count.containsKey(p);
        }

        private void dec(net.minecraft.core.BlockPos p) {
            count.computeIfPresent(p, (k, v) -> v == 1 ? null : v - 1);
        }
    }

    private LiveProtocol() {
    }

    private static void appendBounds(StringBuilder out, String type,
                                     double x1, double y1, double z1, double x2, double y2, double z2) {
        out.append(type).append('\t').append(x1).append('\t').append(y1).append('\t').append(z1)
                .append('\t').append(x2).append('\t').append(y2).append('\t').append(z2).append('\n');
    }

    /** Publishes the entry point; called once the registries are complete. */
    static void publish() {
        Function<String, String> call = LiveProtocol::call;
        System.getProperties().put(KEY, call);
    }

    static synchronized String call(String request) {
        try {
            String[] lines = request.split("\n");
            String[] head = lines[0].split("\t");
            if (head[0].equals("tick")) {
                return tick(head, lines);
            }
            // Whether the real server is up: interactions need its resources (no player, no uuid).
            if (head[0].equals("ready")) {
                net.minecraft.server.MinecraftServer real = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
                return real == null || real instanceof FacadeServer || !real.isReady() ? "wait\n" : "ready\n";
            }
            // block id TAB declaring class, for each block whose animateTick a class declares (client-only particles)
            if (head[0].equals("animate-classes")) {
                return animateClasses();
            }
            if (head[0].equals("item-ids")) {
                return "item-ids\n" + net.minecraft.core.registries.BuiltInRegistries.ITEM.keySet().stream()
                        .map(Object::toString).sorted().collect(java.util.stream.Collectors.joining("\n"));
            }
            // The mod recipes of the real server, once its data is loaded (no player, no uuid).
            if (head[0].equals("recipes")) {
                return recipes();
            }
            // Placed mod blocks of loaded Paper chunks: no player, so no uuid.
            if (head[0].equals("adopt")) {
                return adopt(head, lines);
            }
            if (head[0].equals("release")) {
                return release(head);
            }
            if (head[0].equals("save")) {
                return save(head);
            }
            // Stateless answers about blocks and tools: no player, so no uuid.
            if (head[0].equals("blockinfo")) {
                return blockInfo(head);
            }
            if (head[0].equals("fresh")) {
                return fresh(head);
            }
            if (head[0].equals("digspeed")) {
                return digSpeed(head);
            }
            if (head[0].equals("blockat")) {
                return blockAt(head);
            }
            // inspect-be TAB x TAB y TAB z: "be TAB <json>" for the block entity the facade holds, else "none".
            if (head[0].equals("inspect-be")) {
                return inspectBe(head);
            }
            if (head[0].equals("door-outline")) {
                var lookup = net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup();
                var state = net.minecraft.commands.arguments.blocks.BlockStateParser
                        .parseForBlock(lookup, head[1], false).blockState();
                if (!(state.getBlock() instanceof net.minecraft.world.level.block.DoorBlock)) {
                    return "";
                }
                var shape = state.getShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE,
                        net.minecraft.core.BlockPos.ZERO);
                StringBuilder out = new StringBuilder("door-shape\n");
                for (var box : shape.toAabbs()) {
                    appendBounds(out, "box", box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
                }
                for (var box : state.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE,
                        net.minecraft.core.BlockPos.ZERO).toAabbs()) {
                    appendBounds(out, "collision", box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
                }
                shape.forAllEdges((x1, y1, z1, x2, y2, z2) ->
                        appendBounds(out, "edge", x1, y1, z1, x2, y2, z2));
                return out.toString();
            }
            UUID id = UUID.fromString(head[1]);
            return switch (head[0]) {
                case "open-item" -> {
                    // open-item TAB uuid TAB name [TAB sneaking 1|0]
                    SessionServerPlayer player = LiveMenus.session(id, head[2]);
                    player.closeContainer();
                    readInventory(player, lines);
                    player.setShiftKeyDown(head.length > 3 && head[3].equals("1"));
                    try {
                        yield state(player, LiveMenus.useHeld(player, player.getMainHandItem()));
                    } finally {
                        player.setShiftKeyDown(false);
                    }
                }
                case "door-use" -> {
                    var player = LiveMenus.session(id, head[2]);
                    var bottom = pos(head, 3);
                    var level = LiveMenus.level();
                    var lookup = net.minecraft.core.registries.BuiltInRegistries.BLOCK.asLookup();
                    var lower = net.minecraft.commands.arguments.blocks.BlockStateParser
                            .parseForBlock(lookup, head[6], false).blockState();
                    var upper = net.minecraft.commands.arguments.blocks.BlockStateParser
                            .parseForBlock(lookup, head[7], false).blockState();
                    var direction = net.minecraft.core.Direction.byName(head[8]);
                    if (direction == null || lower.getBlock() != upper.getBlock()
                            || !(lower.getBlock() instanceof net.minecraft.world.level.block.DoorBlock)) {
                        yield "";
                    }
                    var top = bottom.above();
                    var originalLower = level.getBlockState(bottom);
                    var originalUpper = level.getBlockState(top);
                    level.setBlock(bottom, lower, 3);
                    level.setBlock(top, upper, 3);
                    try {
                        var hit = new net.minecraft.world.phys.BlockHitResult(
                                net.minecraft.world.phys.Vec3.atCenterOf(bottom), direction, bottom, false);
                        var result = lower.useWithoutItem(level, player, hit);
                        var after = level.getBlockState(bottom);
                        yield result.consumesAction() && after.hasProperty(net.minecraft.world.level.block.DoorBlock.OPEN)
                                ? "door\t" + after.getValue(net.minecraft.world.level.block.DoorBlock.OPEN) : "";
                    } finally {
                        level.setBlock(top, originalUpper, 3);
                        level.setBlock(bottom, originalLower, 3);
                    }
                }
                case "open-block" -> {
                    // open-block TAB uuid TAB name TAB blockId TAB x TAB y TAB z, then inv lines and an
                    // optional "be TAB snbt" line: the block entity's data as Paper kept it.
                    SessionServerPlayer player = LiveMenus.session(id, head[2]);
                    player.closeContainer();
                    readInventory(player, lines);
                    net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(
                            Integer.parseInt(head[4]), Integer.parseInt(head[5]), Integer.parseInt(head[6]));
                    net.minecraft.world.level.block.state.BlockState wanted =
                            net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
                                    net.minecraft.resources.ResourceLocation.parse(head[3])).defaultBlockState();
                    // The state it was placed with (Paper's kept text), when the field is there.
                    net.minecraft.world.level.block.state.BlockState kept =
                            placedStateOf(head.length > 7 ? head[7] : null, wanted.getBlock());
                    if (kept != null) {
                        wanted = kept;
                    }
                    FacadeServerLevel level = LiveMenus.level();
                    boolean fresh = false;
                    for (int i = 1; i < lines.length; i++) {
                        fresh |= lines[i].equals("fresh");
                    }
                    if (fresh) {
                        // As just placed: the old block entity goes with the old block.
                        level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                    }
                    setPlaced(level, pos, wanted, kept != null);
                    for (int i = 1; i < lines.length; i++) {
                        if (lines[i].startsWith("be\t")) {
                            // As a chunk loads it: the data first, then the level and onLoad, which
                            // a mod builds its runtime state in from that data (measured: a placed
                            // Sophisticated Backpack, loaded after onLoad, kept an empty wrapper).
                            loadKept(level, pos, lines[i].substring(3));
                        }
                    }
                    BLOCKS.put(id, pos);
                    // Where a player stands to click it: the menu's own reach check holds.
                    player.setPos(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5);
                    yield state(player, LiveMenus.clickBlock(player, pos));
                }
                case "break" -> {
                    // break TAB uuid TAB name TAB blockId TAB x TAB y TAB z, then inv lines (the held
                    // stack, the tool, in slot 0) and an optional "be TAB snbt" line: the player
                    // breaks a mod block of Paper's world, by the block's own code as a server's
                    // game mode does. An optional "state TAB ns:id[k=v,...]" line is the state the block
                    // was placed with (Paper's kept text): the break runs on that state, else on the
                    // block's default state. What it spilled comes back as "spill TAB stack" lines.
                    SessionServerPlayer player = LiveMenus.session(id, head[2]);
                    player.closeContainer();
                    readInventory(player, lines);
                    net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(
                            Integer.parseInt(head[4]), Integer.parseInt(head[5]), Integer.parseInt(head[6]));
                    FacadeServerLevel level = LiveMenus.level();
                    // S5: the real neighbourhood Paper sent (nb lines) stands in the facade, so the neighbour
                    // shape pass below can recompute the connections the broken block leaves (fences, walls, panes).
                    java.util.Map<net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState> breakSeeded =
                            new java.util.LinkedHashMap<>();
                    for (Neighbour n : Neighbour.parse(lines)) {
                        net.minecraft.world.level.block.state.BlockState real =
                                BlockStates.parse(Neighbour.layerState(n.state()));
                        if (real != null) {
                            breakSeeded.put(new net.minecraft.core.BlockPos(n.x(), n.y(), n.z()), real);
                        }
                    }
                    for (var seed : breakSeeded.entrySet()) {
                        level.setBlock(seed.getKey(), seed.getValue(), 3);
                    }
                    level.store().beginPlacement();
                    level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                    net.minecraft.world.level.block.Block breakBlock = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
                            net.minecraft.resources.ResourceLocation.parse(head[3]));
                    net.minecraft.world.level.block.state.BlockState placedAs = null;
                    for (int i = 1; i < lines.length; i++) {
                        if (lines[i].startsWith("state\t")) {
                            placedAs = placedStateOf(lines[i].substring(6), breakBlock);
                        }
                    }
                    level.setBlock(pos, placedAs != null ? placedAs : breakBlock.defaultBlockState(), 3);
                    for (int i = 1; i < lines.length; i++) {
                        if (lines[i].startsWith("be\t")) {
                            loadKept(level, pos, lines[i].substring(3));
                        }
                    }
                    player.setPos(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 1.5);
                    FacadeServerLevel.takeSpilled();
                    net.minecraft.world.level.block.state.BlockState st = level.getBlockState(pos);
                    net.minecraft.world.level.block.entity.BlockEntity be = level.getBlockEntity(pos);
                    net.minecraft.world.item.ItemStack tool = player.getMainHandItem();
                    net.minecraft.world.item.ItemStack used = tool.copy();
                    org.slf4j.LoggerFactory.getLogger("cimlive").info("[cimlive] break tool held={} count={} correctTool={} requiresTool={} destroySpeed={}",
                            net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(tool.getItem()), tool.getCount(),
                            tool.isCorrectToolForDrops(st), st.requiresCorrectToolForDrops(), st.getDestroySpeed(level, pos));
                    boolean canHarvest = st.canHarvestBlock(level, pos, player);
                    st = st.getBlock().playerWillDestroy(level, pos, st, player);
                    boolean removed = st.onDestroyedByPlayer(level, pos, player, canHarvest, level.getFluidState(pos));
                    if (removed) {
                        st.getBlock().destroy(level, pos, st);
                        tool.mineBlock(level, st, pos, player);
                        if (canHarvest) {
                            BreakLoot.Probe probe = BreakLoot.probe(level, player, pos, st, be, used);
                            int spillBefore = FacadeServerLevel.spilledCount();
                            st.getBlock().playerDestroy(level, player, pos, st, be, used);
                            int spilled = BreakFallback.spilledBy(spillBefore, FacadeServerLevel.spilledCount());
                            boolean fallback = BreakLoot.fallback(probe.tableFound(),
                                    BreakFallback.modded(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getNamespace()),
                                    spilled);
                            if (fallback) {
                                FacadeServerLevel.spill(new net.minecraft.world.item.ItemStack(st.getBlock().asItem()));
                            }
                            BreakLoot.log(probe, spilled, fallback);
                        } else {
                            BreakLoot.logSkipped(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).toString(), true, false);
                        }
                    } else {
                        BreakLoot.logSkipped(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).toString(), false, canHarvest);
                    }
                    level.store().updateNeighbourShapes();
                    java.util.Map<net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState> breakWrites =
                            level.store().endPlacement();
                    StringBuilder out = new StringBuilder(state(player, null));
                    out.append("broken\t").append(removed).append('\n');
                    for (net.minecraft.world.item.ItemStack spilled : FacadeServerLevel.takeSpilled()) {
                        out.append("spill\t").append(encode(spilled)).append('\n');
                    }
                    // the cells the break changed besides the broken one (its neighbours' new shapes), for Paper
                    for (var write : breakWrites.entrySet()) {
                        var p = write.getKey();
                        var now = level.getBlockState(p);
                        if (p.equals(pos) || now == write.getValue()) {
                            continue;
                        }
                        out.append("placed\t").append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(now.getBlock()))
                                .append('\t').append(p.getX()).append('\t').append(p.getY()).append('\t').append(p.getZ())
                                .append('\t').append(net.minecraft.commands.arguments.blocks.BlockStateParser.serialize(now))
                                .append('\n');
                    }
                    for (var write : breakWrites.entrySet()) {
                        level.setBlock(write.getKey(), write.getValue(), 3);
                    }
                    for (net.minecraft.core.BlockPos seededAt : breakSeeded.keySet()) {
                        level.setBlock(seededAt, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                    }
                    level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                    yield out.toString();
                }
                case "use-on" -> {
                    // use-on TAB uuid TAB name TAB x TAB y TAB z TAB face TAB clickedBlock TAB sneaking
                    // [TAB hitX TAB hitY TAB hitZ TAB feetX TAB feetY TAB feetZ TAB yaw TAB pitch], then
                    // inv lines (the held stack in slot 0): a right click with a mod item on a block
                    // in Paper's world, done by the item's own code as a client's click is. The
                    // real neighbourhood (nb lines, see Neighbour) stands in the facade around the
                    // target cell: the clicked block as itself, as stone only when Paper sent no nb
                    // line for it (an older Paper). The seeded blocks are cleared after the action
                    // like the target cell is. A block the item placed is reported (id, position, its block
                    // entity's data) for Paper to put down; a menu it opened is the answer's menu.
                    SessionServerPlayer player = LiveMenus.session(id, head[2]);
                    player.closeContainer();
                    readInventory(player, lines);
                    net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(
                            Integer.parseInt(head[3]), Integer.parseInt(head[4]), Integer.parseInt(head[5]));
                    net.minecraft.core.Direction face = net.minecraft.core.Direction.byName(head[6]);
                    if (face == null) {
                        face = net.minecraft.core.Direction.UP;
                    }
                    FacadeServerLevel level = LiveMenus.level();
                    net.minecraft.world.level.block.state.BlockState stand = head[7].equals("-")
                            ? net.minecraft.world.level.block.Blocks.STONE.defaultBlockState()
                            : net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
                                    net.minecraft.resources.ResourceLocation.parse(head[7])).defaultBlockState();
                    net.minecraft.core.BlockPos into = pos.relative(face);
                    // The real neighbourhood of the target, as Paper sent it (see Neighbour); a
                    // block it sent is seeded as it is, the target cell and the clicked block as
                    // stone or air only when no line named them.
                    java.util.Map<net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState> seeded =
                            new java.util.LinkedHashMap<>();
                    for (Neighbour n : Neighbour.parse(lines)) {
                        net.minecraft.world.level.block.state.BlockState real =
                                BlockStates.parse(Neighbour.layerState(n.state()));
                        if (real != null) {
                            seeded.put(new net.minecraft.core.BlockPos(n.x(), n.y(), n.z()), real);
                        }
                    }
                    for (var seed : seeded.entrySet()) {
                        level.setBlock(seed.getKey(), seed.getValue(), 3);
                    }
                    if (!seeded.containsKey(pos)) {
                        level.setBlock(pos, stand, 3);
                    }
                    if (!seeded.containsKey(into)) {
                        level.setBlock(into, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                    }
                    // Out of the way of what it places, facing the clicked face.
                    net.minecraft.core.BlockPos stand_at = into.relative(face, 2);
                    player.setPos(stand_at.getX() + 0.5, stand_at.getY(), stand_at.getZ() + 0.5);
                    player.setShiftKeyDown(head.length > 8 && head[8].equals("1"));
                    // The real player's place, look and hit point, when Paper sent them (see UseContext).
                    UseContext context = UseContext.parse(head);
                    float savedYaw = player.getYRot();
                    float savedPitch = player.getXRot();
                    net.minecraft.world.phys.Vec3 hitAt = net.minecraft.world.phys.Vec3.atCenterOf(pos).relative(face, 0.5);
                    if (context != null) {
                        player.setPos(context.feetX(), context.feetY(), context.feetZ());
                        player.setYRot(context.yaw());
                        player.setXRot(context.pitch());
                        player.yRotO = context.yaw();
                        player.xRotO = context.pitch();
                        player.yHeadRot = context.yaw();
                        player.yHeadRotO = context.yaw();
                        player.yBodyRot = context.yaw();
                        player.yBodyRotO = context.yaw();
                        hitAt = new net.minecraft.world.phys.Vec3(context.hitX(), context.hitY(), context.hitZ());
                    }
                    // A mod block clicked (its id is named): the block's kept block entity (clickbe, Paper's
                    // data) is loaded over the seeded one, as a chunk loads it, before its own code runs.
                    boolean modBlock = !head[7].equals("-");
                    if (modBlock) {
                        for (int li = 1; li < lines.length; li++) {
                            if (lines[li].startsWith("clickbe\t")) {
                                loadKept(level, pos, lines[li].substring("clickbe\t".length()));
                            }
                        }
                    }
                    BLOCKS.put(id, pos);
                    net.minecraft.world.item.ItemStack stack = player.getItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND);
                    net.minecraft.world.phys.BlockHitResult hit = new net.minecraft.world.phys.BlockHitResult(
                            hitAt, face, pos, false);
                    var store = level.store();
                    store.beginPlacement();
                    firstTickBeforeUse(level, pos);
                    java.util.Map<net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState> writes;
                    // NeoForge's ServerPlayerGameMode.useItemOn order, for a mod block clicked with ANY
                    // held stack (empty included): unless sneaking with a stack in hand, the block's
                    // useItemOn, then its useWithoutItem when that passes; only then the item's own useOn
                    // and use (an axe's strip is the item's useOn -> block.getToolModifiedState).
                    boolean sneak = head.length > 8 && head[8].equals("1");
                    boolean blockActed = false;
                    try {
                        boolean bothEmpty = stack.isEmpty() && player.getOffhandItem().isEmpty();
                        if (modBlock && (!sneak || bothEmpty)) {
                            var clickedState = level.getBlockState(pos);
                            var blockResult = clickedState.useItemOn(stack, level, player,
                                    net.minecraft.world.InteractionHand.MAIN_HAND, hit);
                            if (blockResult == net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION) {
                                blockActed = clickedState.useWithoutItem(level, player, hit).consumesAction();
                            } else {
                                blockActed = blockResult.consumesAction();
                            }
                        }
                        if (!blockActed) {
                            var result = stack.useOn(new net.minecraft.world.item.context.UseOnContext(
                                    player, net.minecraft.world.InteractionHand.MAIN_HAND, hit));
                            if (!result.consumesAction() && player.opened() == null) {
                                stack.use(level, player, net.minecraft.world.InteractionHand.MAIN_HAND);
                            }
                        }
                        // S5: the cells around what the action changed recompute their shapes (fence and wall connections)
                        store.updateNeighbourShapes();
                    } finally {
                        player.setShiftKeyDown(false);
                        if (context != null) {
                            player.setYRot(savedYaw);
                            player.setXRot(savedPitch);
                            player.yRotO = savedYaw;
                            player.xRotO = savedPitch;
                            player.yHeadRot = savedYaw;
                            player.yHeadRotO = savedYaw;
                            player.yBodyRot = savedYaw;
                            player.yBodyRotO = savedYaw;
                        }
                        writes = store.endPlacement();
                    }
                    {
                        var heldNow = player.getItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND);
                        var afterNow = level.getBlockState(pos);
                        org.slf4j.LoggerFactory.getLogger("cimlive").info("[cimlive] use-on item={} block={} sneak={} changed={} blockAfter={} writes={}",
                                net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(heldNow.getItem()),
                                head[7], sneak, !writes.isEmpty(),
                                net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(afterNow.getBlock()), writes.size());
                    }
                    StringBuilder out = new StringBuilder(state(player, player.opened()));
                    for (var write : writes.entrySet()) {
                        var p = write.getKey();
                        var now = level.getBlockState(p);
                        if (now == write.getValue()) {
                            continue;
                        }
                        out.append("placed\t").append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(now.getBlock()))
                                .append('\t').append(p.getX()).append('\t').append(p.getY()).append('\t').append(p.getZ())
                                .append('\t').append(net.minecraft.commands.arguments.blocks.BlockStateParser.serialize(now))
                                .append('\n');
                        for (var box : now.getCollisionShape(level, p, net.minecraft.world.phys.shapes.CollisionContext.empty()).toAabbs()) {
                            out.append("placedbox\t").append(box.minX).append('\t').append(box.minY)
                                    .append('\t').append(box.minZ).append('\t').append(box.maxX)
                                    .append('\t').append(box.maxY).append('\t').append(box.maxZ).append('\n');
                        }
                        var be = level.getBlockEntity(p);
                        if (be != null) {
                            out.append("placedbe\t").append(be.saveWithFullMetadata(level.registryAccess())).append('\n');
                        }
                    }
                    // The clicked block's own interaction changed its block entity (a depot took the
                    // item): its data goes back to Paper, which keeps it on the block.
                    if (blockActed && modBlock && !writes.containsKey(pos)) {
                        var usedBe = level.getBlockEntity(pos);
                        if (usedBe != null) {
                            out.append("usedbe\t").append(usedBe.saveWithFullMetadata(level.registryAccess())).append('\n');
                        }
                    }
                    if (blockActed) {
                        out.append("blockacted\t1\n");
                    }
                    if (player.opened() == null) {
                        for (var write : writes.entrySet()) {
                            level.setBlock(write.getKey(), write.getValue(), 3);
                        }
                        level.setBlock(into, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                        level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                        for (net.minecraft.core.BlockPos seededAt : seeded.keySet()) {
                            level.setBlock(seededAt, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                        }
                        BLOCKS.remove(id);
                    }
                    yield out.toString();
                }
                case "payload" -> {
                    // payload TAB uuid TAB class TAB value;value...: a record payload a real
                    // client's press sent, rebuilt from its plain values, to the mod's handler.
                    SessionServerPlayer player = LiveMenus.session(id, "cimlive");
                    java.util.List<String> values = head.length > 3 && !head[3].isEmpty()
                            ? java.util.List.of(head[3].split(";")) : java.util.List.of();
                    String pressed = LivePayloads.record(player, head[2], values);
                    AbstractContainerMenu menu = player.opened();
                    if (menu != null) {
                        menu.broadcastChanges();
                    }
                    yield "pressed\t" + pressed + "\n" + state(player, menu);
                }
                case "vanilla" -> {
                    // vanilla TAB uuid TAB kind TAB n: a vanilla menu packet a screen's button sends
                    // (button: a menu button id; trade: a merchant offer), through the server's own
                    // packet handler, as the real client's press reaches it.
                    SessionServerPlayer player = LiveMenus.session(id, "cimlive");
                    AbstractContainerMenu menu = player.opened();
                    if (menu == null) {
                        yield "error\tno open menu";
                    }
                    int n = Integer.parseInt(head[3]);
                    if (head[2].equals("button")) {
                        player.connection.handleContainerButtonClick(
                                new net.minecraft.network.protocol.game.ServerboundContainerButtonClickPacket(menu.containerId, n));
                    } else if (head[2].equals("trade")) {
                        player.connection.handleSelectTrade(new net.minecraft.network.protocol.game.ServerboundSelectTradePacket(n));
                    } else {
                        yield "error\tunknown vanilla press " + head[2];
                    }
                    menu.broadcastChanges();
                    yield "pressed\tvanilla:" + head[2] + "#" + n + "\n" + state(player, player.opened());
                }
                case "state" -> {
                    // What the open menu holds now, after ticks moved it.
                    SessionServerPlayer player = LiveMenus.session(id, "cimlive");
                    yield state(player, player.opened());
                }
                case "widgets" -> {
                    // widgets TAB uuid, then one line per widget: ordinal TAB active-expr TAB visible-expr.
                    // Answers each widget's live state on the open menu: ordinal TAB active TAB visible.
                    SessionServerPlayer player = LiveMenus.session(id, "cimlive");
                    net.minecraft.world.inventory.AbstractContainerMenu menu = player.opened();
                    net.minecraft.core.BlockPos pos = BLOCKS.get(id);
                    Object be = pos == null ? null : LiveMenus.level().getBlockEntity(pos);
                    StringBuilder out = new StringBuilder();
                    for (int k = 1; k < lines.length && menu != null; k++) {
                        String[] w = lines[k].split("\t", -1);
                        if (w.length < 3) {
                            continue;
                        }
                        Boolean active = w[1].isEmpty() || w[1].equals("null") ? Boolean.TRUE : LivePredicates.eval(w[1], menu, be);
                        Boolean visible = w[2].isEmpty() || w[2].equals("null") ? Boolean.TRUE : LivePredicates.eval(w[2], menu, be);
                        out.append("widget\t").append(w[0]).append('\t').append(active).append('\t').append(visible).append('\n');
                    }
                    yield out.toString();
                }
                case "open-use" -> {
                    // open-use TAB uuid TAB name TAB opener TAB x TAB y TAB z: the walk's proven opener
                    // done in the facade, as the walk did it on the real server:
                    //   place+item:I        I used on a block beneath, then what it placed clicked;
                    //   use+item:I@B        B put down, then I used on it (settle+use the same).
                    SessionServerPlayer player = LiveMenus.session(id, head[2]);
                    player.closeContainer();
                    readInventory(player, lines);
                    String opener = head[3];
                    net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(
                            Integer.parseInt(head[4]), Integer.parseInt(head[5]), Integer.parseInt(head[6]));
                    FacadeServerLevel level = LiveMenus.level();
                    level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
                    player.setPos(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 2.5);
                    BLOCKS.put(id, pos);
                    if (opener.startsWith("place+item:")) {
                        // place+item:I#C: the item with the components C the walk's player held
                        // (an item a mod wants tuned before it places, Create's factory gauge).
                        String itemSpec = opener.substring("place+item:".length());
                        String components = null;
                        if (itemSpec.contains("#")) {
                            components = itemSpec.substring(itemSpec.indexOf('#') + 1);
                            itemSpec = itemSpec.substring(0, itemSpec.indexOf('#'));
                        }
                        net.minecraft.world.item.ItemStack stack = new net.minecraft.world.item.ItemStack(
                                net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                                        net.minecraft.resources.ResourceLocation.parse(itemSpec)));
                        if (components != null) {
                            try {
                                stack.applyComponents(net.minecraft.core.component.DataComponentPatch.CODEC.parse(
                                        level.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE),
                                        net.minecraft.nbt.TagParser.parseTag(components)).getOrThrow());
                            } catch (Exception e) {
                                BLOCKS.remove(id);
                                yield "error\tcomponents of " + itemSpec + ": " + e;
                            }
                        }
                        net.minecraft.core.BlockPos below = pos.below();
                        level.setBlock(below, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
                        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
                        stack.useOn(new net.minecraft.world.item.context.UseOnContext(player,
                                net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(
                                net.minecraft.world.phys.Vec3.atCenterOf(below).relative(net.minecraft.core.Direction.UP, 0.5),
                                net.minecraft.core.Direction.UP, below, false)));
                        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
                                net.minecraft.world.item.ItemStack.EMPTY);
                        // What it placed is clicked next: an entity it hung (Create's blueprint)
                        // first, else the block.
                        for (net.minecraft.world.entity.Entity made : java.util.List.copyOf(level.store().placedEntities())) {
                            if (player.opened() != null) {
                                break;
                            }
                            if (!made.interactAt(player, net.minecraft.world.phys.Vec3.ZERO,
                                    net.minecraft.world.InteractionHand.MAIN_HAND).consumesAction()) {
                                made.interact(player, net.minecraft.world.InteractionHand.MAIN_HAND);
                            }
                        }
                        if (player.opened() == null) {
                            LiveMenus.clickBlock(player, pos);
                        }
                        if (player.opened() == null) {
                            // A click the mod takes in its own right-click handler (Create's value
                            // boxes on a factory gauge): the server's game mode, which posts the
                            // event first, over each quarter of the placed block's floor.
                            double[] at = {0.25, 0.75};
                            for (double dx : at) {
                                for (double dz : at) {
                                    if (player.opened() != null) {
                                        break;
                                    }
                                    player.gameMode.useItemOn(player, level, net.minecraft.world.item.ItemStack.EMPTY,
                                            net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(
                                                    new net.minecraft.world.phys.Vec3(pos.getX() + dx, pos.getY() + 0.06, pos.getZ() + dz),
                                                    net.minecraft.core.Direction.UP, pos, false));
                                }
                            }
                        }
                        yield state(player, player.opened());
                    }
                    if (opener.startsWith("entity:")) {
                        // A mob the walk spawned and clicked (Supplementaries' red merchant): made
                        // in the facade beside the player, and clicked the way a client's click is.
                        net.minecraft.world.entity.EntityType<?> type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE
                                .get(net.minecraft.resources.ResourceLocation.parse(opener.substring("entity:".length())));
                        net.minecraft.world.entity.Entity made = type.create(level);
                        if (made == null) {
                            BLOCKS.remove(id);
                            yield "error\tno entity " + opener;
                        }
                        // As the walk spawns it: placed, added, one tick of its own.
                        made.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0f, 0f);
                        level.addFreshEntity(made);
                        made.tick();
                        if (made.isRemoved()) {
                            BLOCKS.remove(id);
                            yield "error\tthe entity removed itself: " + opener;
                        }
                        if (!made.interactAt(player, net.minecraft.world.phys.Vec3.ZERO,
                                net.minecraft.world.InteractionHand.MAIN_HAND).consumesAction()) {
                            made.interact(player, net.minecraft.world.InteractionHand.MAIN_HAND);
                        }
                        yield state(player, player.opened());
                    }
                    String plain = opener.replace("settle+", "");
                    if (plain.startsWith("use+item:")) {
                        String[] pair = plain.substring("use+item:".length()).split("@", 2);
                        level.setBlock(pos, net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
                                net.minecraft.resources.ResourceLocation.parse(pair[1])).defaultBlockState(), 3);
                        net.minecraft.world.item.ItemStack stack = new net.minecraft.world.item.ItemStack(
                                net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                                        net.minecraft.resources.ResourceLocation.parse(pair[0])));
                        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
                        net.minecraft.world.phys.BlockHitResult hit = new net.minecraft.world.phys.BlockHitResult(
                                net.minecraft.world.phys.Vec3.atCenterOf(pos).relative(net.minecraft.core.Direction.UP, 0.5),
                                net.minecraft.core.Direction.UP, pos, false);
                        firstTickBeforeUse(level, pos);
                        net.minecraft.world.level.block.state.BlockState st = level.getBlockState(pos);
                        if (opener.startsWith("settle+")) {
                            // As the walk does it: the server's own right-click handling (NeoForge's
                            // onItemUseFirst first: AE2's network tool on a node).
                            player.gameMode.useItemOn(player, level, stack, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
                            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
                                    net.minecraft.world.item.ItemStack.EMPTY);
                            yield state(player, player.opened());
                        }
                        net.minecraft.world.ItemInteractionResult r = st.useItemOn(stack, level, player,
                                net.minecraft.world.InteractionHand.MAIN_HAND, hit);
                        if (r == net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION) {
                            if (!st.useWithoutItem(level, player, hit).consumesAction() && player.opened() == null) {
                                stack.useOn(new net.minecraft.world.item.context.UseOnContext(player,
                                        net.minecraft.world.InteractionHand.MAIN_HAND, hit));
                            }
                        } else if (!r.consumesAction()) {
                            stack.useOn(new net.minecraft.world.item.context.UseOnContext(player,
                                    net.minecraft.world.InteractionHand.MAIN_HAND, hit));
                        }
                        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
                                net.minecraft.world.item.ItemStack.EMPTY);
                        // What the use put into the world is clicked next, as the walk's player
                        // clicks it (a robit set down on its chargepad opens its own menu).
                        for (net.minecraft.world.entity.Entity made : java.util.List.copyOf(level.store().placedEntities())) {
                            if (player.opened() != null) {
                                break;
                            }
                            if (!made.interactAt(player, net.minecraft.world.phys.Vec3.ZERO,
                                    net.minecraft.world.InteractionHand.MAIN_HAND).consumesAction()) {
                                made.interact(player, net.minecraft.world.InteractionHand.MAIN_HAND);
                            }
                        }
                        yield state(player, player.opened());
                    }
                    BLOCKS.remove(id);
                    yield "error\tunsupported opener " + opener;
                }
                case "click" -> {
                    SessionServerPlayer player = LiveMenus.session(id, "cimlive");
                    LiveMenus.click(player, Integer.parseInt(head[2]), Integer.parseInt(head[3]),
                            ClickType.valueOf(head[4]));
                    yield state(player, player.opened());
                }
                case "button" -> {
                    // button TAB uuid TAB payloadClass TAB constructorDesc TAB arg...
                    SessionServerPlayer player = LiveMenus.session(id, "cimlive");
                    java.util.List<String> args = new java.util.ArrayList<>(java.util.Arrays.asList(head).subList(4, head.length));
                    String pressed = LivePayloads.press(player, head[2], head[3], args);
                    yield "pressed\t" + pressed + "\n" + state(player, player.opened());
                }
                case "close" -> {
                    SessionServerPlayer player = LiveMenus.session(id, "cimlive");
                    player.closeContainer();
                    String out = state(player, null);
                    net.minecraft.core.BlockPos pos = BLOCKS.remove(id);
                    if (pos != null) {
                        // The block entity's data after the menu closed: Paper keeps it with the block.
                        net.minecraft.world.level.block.entity.BlockEntity be = LiveMenus.level().getBlockEntity(pos);
                        if (be != null) {
                            out += "be\t" + be.saveWithoutMetadata(LiveMenus.level().registryAccess()) + "\n";
                        }
                    }
                    LiveMenus.end(id);
                    yield out;
                }
                case "roll-deliver" -> {
                    // roll-deliver TAB uuid TAB vx TAB vy TAB vz: the roll's payload, to Combat Roll's handler.
                    SessionServerPlayer player = LiveMenus.session(id, "cimlive");
                    // The real ServerPlayer the Paper side put under its key (null when none).
                    Object real = System.getProperties().get("cim.roll.player." + id);
                    yield RollDelivery.deliver(player, real, Double.parseDouble(head[2]),
                            Double.parseDouble(head[3]), Double.parseDouble(head[4]));
                }
                default -> "error\tunknown command " + head[0];
            };
        } catch (Throwable t) {
            return "error\t" + t.getClass().getSimpleName() + ": " + oneLine(t.getMessage()) + trace(t);
        }
    }

    /**
     * A message or frame text as one reply field: the reply is split on newlines and tabs, so
     * neither may survive into it.
     */
    private static String animateClasses() {
        StringBuilder out = new StringBuilder("animate-classes");
        for (var entry : net.minecraft.core.registries.BuiltInRegistries.BLOCK.entrySet()) {
            Class<?> declaring = declaringAnimateTick(entry.getValue().getClass());
            if (declaring != null && declaring != net.minecraft.world.level.block.Block.class) {
                out.append('\n').append(entry.getKey().location()).append('\t').append(declaring.getName());
            }
        }
        return out.toString();
    }

    /** The class among c and its superclasses that declares animateTick(BlockState, Level, BlockPos, RandomSource), or null. */
    private static Class<?> declaringAnimateTick(Class<?> c) {
        for (Class<?> k = c; k != null && k != Object.class; k = k.getSuperclass()) {
            try {
                k.getDeclaredMethod("animateTick", net.minecraft.world.level.block.state.BlockState.class,
                        net.minecraft.world.level.Level.class, net.minecraft.core.BlockPos.class,
                        net.minecraft.util.RandomSource.class);
                return k;
            } catch (NoSuchMethodException none) {
                // not declared on this class: the superclass may declare it
            }
        }
        return null;
    }

    private static String oneLine(String s) {
        return s == null ? "null" : s.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ');
    }

    /**
     * The top five frames of a throwable and of its cause, on one line for an error reply:
     * {@code  at Class.method(File:line) <- Class.method(File:line) ... caused by Cls: msg at ...}.
     */
    private static String trace(Throwable t) {
        StringBuilder sb = new StringBuilder();
        Throwable cur = t;
        for (int depth = 0; cur != null && depth < 2; depth++) {
            if (depth == 0) {
                sb.append(" at ");
            } else {
                sb.append(" caused by ").append(cur.getClass().getSimpleName()).append(": ")
                        .append(oneLine(cur.getMessage())).append(" at ");
            }
            StackTraceElement[] frames = cur.getStackTrace();
            for (int i = 0; i < Math.min(5, frames.length); i++) {
                if (i > 0) {
                    sb.append(" <- ");
                }
                StackTraceElement f = frames[i];
                sb.append(oneLine(f.getClassName())).append('.').append(oneLine(f.getMethodName())).append('(')
                        .append(f.getFileName() == null ? "?" : oneLine(f.getFileName())).append(':')
                        .append(f.getLineNumber()).append(')');
            }
            cur = cur.getCause();
        }
        return sb.toString();
    }

    /**
     * One server tick for the block entities of open menus, driven by Paper's own tick: a
     * machine works, a condenser destroys what was put into its trash slot, at the rate the
     * real server runs them. Nothing else in the facade ticks.
     */
    private static int ticks;

    /** Paper's ticks since the layer's live menus started: the facade server's tick count. */
    static int ticks() {
        return ticks;
    }

    /**
     * The placed mod block entities of Paper's loaded chunks: each ticks every server tick
     * while it is adopted, with or without a menu open. Keyed by position, valued by block id.
     * {@link #tickList} is the same set as an array, rebuilt on change, so the tick allocates
     * nothing for it.
     */
    private static final java.util.Map<net.minecraft.core.BlockPos, String> TICKING = new java.util.HashMap<>();
    /** Block-entity classes whose tick failure has been logged: once per class, not per process. */
    private static final java.util.Set<String> TICK_FAILURE_LOGGED =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    /**
     * The layer ticks the mod entities its placements made (the layer-only store), as a server ticks its
     * entities. {@code -Dcim.layer.tickEntities=false} turns the pass off for an A/B run; default on.
     */
    static final boolean TICK_ENTITIES = Boolean.parseBoolean(System.getProperty("cim.layer.tickEntities", "true"));
    private static final EntityTickPass<net.minecraft.world.entity.Entity> ENTITY_TICKS =
            new EntityTickPass<>(java.util.concurrent.ConcurrentHashMap.newKeySet());
    private static final EntityTickPass.Hooks<net.minecraft.world.entity.Entity> ENTITY_HOOKS =
            new EntityTickPass.Hooks<>() {
                @Override
                public boolean removed(net.minecraft.world.entity.Entity entity) {
                    return entity.isRemoved();
                }

                @Override
                public void tick(net.minecraft.world.entity.Entity entity) {
                    entity.tick();
                }

                @Override
                public String classOf(net.minecraft.world.entity.Entity entity) {
                    return entity.getClass().getName();
                }

                @Override
                public void firstFailure(String className, Throwable cause) {
                    org.slf4j.LoggerFactory.getLogger("cimlive").warn(
                            "[cimlive] entity tick failed for {} (first failure of this class): {}", className,
                            firstFrames(cause, 8));
                }
            };

    /**
     * Ticks the layer-only mod entities once and drops the ones that have left the world. Returns those
     * entities, so the tick response can report their removal.
     */
    private static java.util.List<net.minecraft.world.entity.Entity> tickPlacedEntities(FacadeLevel store) {
        EntityTickPass.Result<net.minecraft.world.entity.Entity> result =
                ENTITY_TICKS.run(java.util.List.copyOf(store.placedEntities()), ENTITY_HOOKS);
        for (net.minecraft.world.entity.Entity gone : result.removed()) {
            store.removePlaced(gone);
        }
        return result.removed();
    }

    /**
     * One {@code entity} line per placed mod entity, after this tick (the mirror Paper's rigs follow): uuid,
     * registry key, x y z, yRot, xRot, headYRot, bodyYRot, walk position and speed, health, bounding box width
     * and height, removed (0/1), custom name. A removed entity gets one line with removed=1 and leaves the store.
     */
    static void appendPlacedStates(StringBuilder out, FacadeLevel store,
                                   java.util.List<net.minecraft.world.entity.Entity> left) {
        for (net.minecraft.world.entity.Entity gone : left) {
            appendEntityLine(out, gone, true);
        }
        for (net.minecraft.world.entity.Entity e : java.util.List.copyOf(store.placedEntities())) {
            if (e.isRemoved()) {
                store.removePlaced(e);
                appendEntityLine(out, e, true);
            } else {
                appendEntityLine(out, e, false);
            }
        }
    }

    private static void appendEntityLine(StringBuilder out, net.minecraft.world.entity.Entity e, boolean removed) {
        float body = e.getYRot();
        float walkPos = 0f;
        float walkSpeed = 0f;
        float health = 0f;
        if (e instanceof net.minecraft.world.entity.LivingEntity living) {
            body = living.yBodyRot;
            walkPos = living.walkAnimation.position();
            walkSpeed = living.walkAnimation.speed();
            health = living.getHealth();
        }
        String name = e.hasCustomName() ? e.getCustomName().getString().replaceAll("[\\t\\n\\r]", " ") : "";
        out.append("\nentity\t").append(e.getUUID()).append('\t')
                .append(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType())).append('\t')
                .append(e.getX()).append('\t').append(e.getY()).append('\t').append(e.getZ()).append('\t')
                .append(e.getYRot()).append('\t').append(e.getXRot()).append('\t').append(e.getYHeadRot()).append('\t')
                .append(body).append('\t').append(walkPos).append('\t').append(walkSpeed).append('\t')
                .append(health).append('\t').append(e.getBbWidth()).append('\t').append(e.getBbHeight()).append('\t')
                .append(removed ? 1 : 0).append('\t').append(name);
    }

    /** The first frames of a failure: enough to name the failing member without a full dump. */
    static String firstFrames(Throwable t, int max) {
        StringBuilder sb = new StringBuilder(t.toString());
        StackTraceElement[] st = t.getStackTrace();
        for (int i = 0; i < Math.min(max, st.length); i++) {
            sb.append("\n\tat ").append(st[i]);
        }
        return sb.toString();
    }
    private static net.minecraft.core.BlockPos[] tickList = new net.minecraft.core.BlockPos[0];

    private static void refreshTickList() {
        tickList = TICKING.keySet().toArray(new net.minecraft.core.BlockPos[0]);
    }

    private static net.minecraft.core.BlockPos pos(String[] head, int at) {
        return new net.minecraft.core.BlockPos(Integer.parseInt(head[at]), Integer.parseInt(head[at + 1]),
                Integer.parseInt(head[at + 2]));
    }

    /**
     * adopt TAB x TAB y TAB z TAB blockId [TAB state], then an optional "be TAB snbt" line: a placed block starts
     * ticking. The state is the block's full state text as Paper kept it (absent: the block's default state).
     */
    private static String adopt(String[] head, String[] lines) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        net.minecraft.core.BlockPos pos = pos(head, 1);
        FacadeServerLevel level = LiveMenus.level();
        net.minecraft.world.level.block.state.BlockState wanted =
                net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
                        net.minecraft.resources.ResourceLocation.parse(head[4])).defaultBlockState();
        // The registry answers air for an id it does not know: a block the layer lacks never ticks.
        if (wanted.isAir() && !head[4].equals("minecraft:air")) {
            return "error\tunknown block " + head[4];
        }
        net.minecraft.world.level.block.state.BlockState kept = placedStateOf(head.length > 5 ? head[5] : null, wanted.getBlock());
        if (kept != null) {
            wanted = kept;
        }
        setPlaced(level, pos, wanted, kept != null);
        for (int i = 1; i < lines.length; i++) {
            if (lines[i].startsWith("be\t")) {
                loadKept(level, pos, lines[i].substring(3));
            }
        }
        TICKING.put(pos, head[4]);
        refreshTickList();
        refreshTickSections();
        return "adopted\t" + TICKING.size() + "\n";
    }

    /**
     * release TAB x TAB y TAB z [TAB gone]: the block leaves the ticking set (its chunk unloaded, or it was
     * broken). Its data goes back as a "be" line, unless a menu holds it open. "gone": Paper no longer holds
     * a block there (a fill, an explosion, a piston), so the facade's block at the cell goes too; else it stays
     * as the facade's (a chunk unload keeps it for the next adopt).
     */
    private static String release(String[] head) {
        net.minecraft.core.BlockPos pos = pos(head, 1);
        FacadeServerLevel level = LiveMenus.level();
        boolean gone = head.length > 4 && head[4].equals("gone");
        StringBuilder out = new StringBuilder(save(head));
        if (TICKING.remove(pos) != null) {
            refreshTickList();
            refreshTickSections();
        }
        if (!BLOCKS.containsValue(pos)) {
            // removeBlockEntity only: no onRemove, so nothing a mod drops is spilled into the facade.
            level.removeBlockEntity(pos);
            if (gone) {
                level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
            }
        }
        return out.append("released\t").append(TICKING.size()).append('\n').toString();
    }

    /**
     * recipes: the mod recipes of the real server (namespace other than minecraft), one line each:
     * <pre>
     * recipe TAB shaped TAB id TAB result TAB w TAB h TAB token...      (w*h tokens, row by row)
     * recipe TAB shapeless TAB id TAB result TAB token...
     * recipe TAB smelting|blasting|smoking|campfire TAB id TAB result TAB ticks TAB xp TAB token
     * recipe TAB stonecutting TAB id TAB result TAB token
     * skip TAB type TAB id TAB reason                                    (the layer's other recipes)
     * </pre>
     * A token is "-" for an empty slot, or "[!]id,id,..." listing the items an ingredient takes;
     * "!" marks an ingredient whose items carry components of their own (not expressible on Paper),
     * "?" one that takes no item at all. Answers "wait" until the real server has loaded its data.
     */
    private static String recipes() {
        net.minecraft.server.MinecraftServer real = net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer();
        if (real == null || real instanceof FacadeServer) {
            return "wait\n";
        }
        java.util.Collection<net.minecraft.world.item.crafting.RecipeHolder<?>> all = real.getRecipeManager().getRecipes();
        if (all.isEmpty()) {
            return "wait\n";
        }
        StringBuilder out = new StringBuilder();
        net.minecraft.core.HolderLookup.Provider access = real.registryAccess();
        for (net.minecraft.world.item.crafting.RecipeHolder<?> holder : all) {
            if (holder.id().getNamespace().equals("minecraft")) {
                continue;
            }
            // One recipe that fails to read is a skip line, never the whole export's error.
            try {
                recipe(out, holder, access);
            } catch (RuntimeException e) {
                out.append("skip\tunreadable\t").append(holder.id())
                        .append("\tfailed: ").append(e.getClass().getSimpleName()).append('\n');
            }
        }
        return out.toString();
    }

    private static void recipe(StringBuilder out, net.minecraft.world.item.crafting.RecipeHolder<?> holder,
                               net.minecraft.core.HolderLookup.Provider access) {
        net.minecraft.world.item.crafting.Recipe<?> r = holder.value();
        net.minecraft.resources.ResourceLocation id = holder.id();
        String type = net.minecraft.core.registries.BuiltInRegistries.RECIPE_TYPE.getKey(r.getType()).toString();
        String result = encode(r.getResultItem(access));
        if (r instanceof net.minecraft.world.item.crafting.ShapedRecipe shaped) {
            out.append("recipe\tshaped\t").append(id).append('\t').append(result)
                    .append('\t').append(shaped.getWidth()).append('\t').append(shaped.getHeight());
            for (net.minecraft.world.item.crafting.Ingredient ing : shaped.getIngredients()) {
                out.append('\t').append(token(ing));
            }
            out.append('\n');
        } else if (r instanceof net.minecraft.world.item.crafting.ShapelessRecipe shapeless) {
            out.append("recipe\tshapeless\t").append(id).append('\t').append(result);
            for (net.minecraft.world.item.crafting.Ingredient ing : shapeless.getIngredients()) {
                out.append('\t').append(token(ing));
            }
            out.append('\n');
        } else if (r instanceof net.minecraft.world.item.crafting.AbstractCookingRecipe cooking) {
            String kind = r instanceof net.minecraft.world.item.crafting.SmeltingRecipe ? "smelting"
                    : r instanceof net.minecraft.world.item.crafting.BlastingRecipe ? "blasting"
                    : r instanceof net.minecraft.world.item.crafting.SmokingRecipe ? "smoking"
                    : r instanceof net.minecraft.world.item.crafting.CampfireCookingRecipe ? "campfire" : null;
            if (kind == null) {
                out.append("skip\t").append(type).append('\t').append(id).append("\tunknown cooking\n");
                return;
            }
            out.append("recipe\t").append(kind).append('\t').append(id).append('\t').append(result)
                    .append('\t').append(cooking.getCookingTime()).append('\t').append(cooking.getExperience())
                    .append('\t').append(token(cooking.getIngredients().get(0))).append('\n');
        } else if (r instanceof net.minecraft.world.item.crafting.StonecutterRecipe cutting) {
            out.append("recipe\tstonecutting\t").append(id).append('\t').append(result)
                    .append('\t').append(token(cutting.getIngredients().get(0))).append('\n');
        } else {
            out.append("skip\t").append(type).append('\t').append(id).append("\tnot expressible\n");
        }
    }

    private static String token(net.minecraft.world.item.crafting.Ingredient ing) {
        if (ing.isEmpty()) {
            return "-";
        }
        net.minecraft.world.item.ItemStack[] items = ing.getItems();
        if (items.length == 0) {
            return "?";
        }
        StringBuilder sb = new StringBuilder();
        boolean data = false;
        for (net.minecraft.world.item.ItemStack s : items) {
            data |= !s.getComponentsPatch().isEmpty();
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()));
        }
        return (data ? "!" : "") + sb;
    }

    /** A block id's default state, or an error for an id the layer does not know (the registry would answer air). */
    private static net.minecraft.world.level.block.state.BlockState blockState(String id) {
        net.minecraft.resources.ResourceLocation rl = net.minecraft.resources.ResourceLocation.parse(id);
        if (!net.minecraft.core.registries.BuiltInRegistries.BLOCK.containsKey(rl)) {
            throw new IllegalArgumentException("unknown block " + id);
        }
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(rl).defaultBlockState();
    }

    /**
     * blockinfo TAB blockId: "block TAB hardness TAB requiresTool" (1 or 0). The hardness is the
     * block's destroy time as the game has it (-1 unbreakable, 0 instant); cached on Paper per id.
     */
    private static String blockInfo(String[] head) {
        net.minecraft.world.level.block.state.BlockState st = blockState(head[1]);
        return "block\t" + st.getDestroySpeed(LiveMenus.level(), net.minecraft.core.BlockPos.ZERO) + "\t"
                + (st.requiresCorrectToolForDrops() ? 1 : 0) + "\n";
    }

    /**
     * digspeed TAB modBlockId TAB refBlockId TAB heldStack TAB refStack: "digspeed TAB speed TAB correct TAB refSpeed".
     * The held stack's destroy speed on the mod block and whether it is a correct tool for the mod block's
     * drops; the ref stack (what Paper actually holds: a mod item's host vanilla item) gives the speed on the
     * reference block, the one Paper's own break progress runs at. Stacks are their JSON ("-" for none).
     */
    private static String digSpeed(String[] head) {
        ItemStack held = decode(head[3]);
        ItemStack refHeld = decode(head[4]);
        net.minecraft.world.level.block.state.BlockState mod = blockState(head[1]);
        net.minecraft.world.level.block.state.BlockState ref = blockState(head[2]);
        return "digspeed\t" + held.getDestroySpeed(mod) + "\t" + (held.isCorrectToolForDrops(mod) ? 1 : 0) + "\t"
                + refHeld.getDestroySpeed(ref) + "\n";
    }

    /**
     * blockat TAB x TAB y TAB z: "state TAB ns:id[k=v,...]" when the facade holds a state at the position, else "none".
     */
    private static String blockAt(String[] head) {
        net.minecraft.world.level.block.state.BlockState held = LiveMenus.level().store().heldStateAt(pos(head, 1));
        return held == null ? "none\n" : "state\t" + BlockStates.format(held) + "\n";
    }

    /**
     * inspect-be TAB x TAB y TAB z: the layer's real block entity at the position as JSON (its
     * saveWithFullMetadata, see {@link NbtJson}), "be TAB json", or "none" when it holds none there.
     */
    private static String inspectBe(String[] head) {
        net.minecraft.world.level.block.entity.BlockEntity be = LiveMenus.level().getBlockEntity(pos(head, 1));
        return be == null ? "none\n"
                : "be\t" + NbtJson.of(be.saveWithFullMetadata(LiveMenus.level().registryAccess())) + "\n";
    }

    /** The state {@code text} names when its block is {@code block}, else null (the block's default then). */
    private static net.minecraft.world.level.block.state.BlockState placedStateOf(String text,
            net.minecraft.world.level.block.Block block) {
        net.minecraft.world.level.block.state.BlockState parsed = BlockStates.parse(text);
        return parsed == null || parsed.getBlock() != block ? null : parsed;
    }

    /**
     * Puts a placed block's state into the facade: when the block differs, or when a kept state is to be
     * set over the one there (Paper's kept state is the placed one). Without a kept state an existing
     * state of the same block is left as it is.
     */
    private static void setPlaced(FacadeServerLevel level, net.minecraft.core.BlockPos pos,
            net.minecraft.world.level.block.state.BlockState wanted, boolean kept) {
        net.minecraft.world.level.block.state.BlockState now = level.getBlockState(pos);
        if (now.getBlock() != wanted.getBlock() || (kept && now != wanted)) {
            level.setBlock(pos, wanted, 3);
        }
    }

    /** save TAB x TAB y TAB z: the block entity's data as it is now, for Paper to keep. */
    private static String save(String[] head) {
        net.minecraft.world.level.block.entity.BlockEntity be = LiveMenus.level().getBlockEntity(pos(head, 1));
        return be == null ? "" : "be\t" + be.saveWithoutMetadata(LiveMenus.level().registryAccess()) + "\n";
    }

    /** The gamerule randomTickSpeed, as Paper last sent it (vanilla default 3). */
    private static int randomTickSpeed = 3;
    /** Vanilla's per-cell draws: the seeded LCG of the layer's random ticks (see RandomTickMath). */
    private static final RandomTickMath RANDOM_CELLS = new RandomTickMath(0);
    /** The random source a random tick and a scheduled tick draw from (the facade's seeded source). */
    private static final net.minecraft.util.RandomSource RANDOM = net.minecraft.util.RandomSource.create(0L);
    /** The section keys (x>>4, y>>4, z>>4 packed) of the placed blocks, rebuilt when the ticking set changes. */
    private static long[] tickSections = new long[0];
    /** The packed positions of the ticking blocks, sorted: the random-tick hit test without a BlockPos per draw. */
    private static long[] tickKeys = new long[0];

    private static long sectionKey(net.minecraft.core.BlockPos p) {
        return ((long) (p.getX() >> 4) & 0x3FFFFFFL) | (((long) (p.getZ() >> 4) & 0x3FFFFFFL) << 26)
                | (((long) (p.getY() >> 4) & 0xFFFL) << 52);
    }

    private static void refreshTickSections() {
        java.util.HashSet<Long> keys = new java.util.HashSet<>();
        for (net.minecraft.core.BlockPos p : TICKING.keySet()) {
            keys.add(sectionKey(p));
        }
        long[] out = new long[keys.size()];
        int i = 0;
        for (Long k : keys) {
            out[i++] = k;
        }
        tickSections = out;
        long[] ticking = new long[TICKING.size()];
        int t = 0;
        for (net.minecraft.core.BlockPos p : TICKING.keySet()) {
            ticking[t++] = net.minecraft.core.BlockPos.asLong(p.getX(), p.getY(), p.getZ());
        }
        java.util.Arrays.sort(ticking);
        tickKeys = ticking;
    }

    /**
     * tick TAB speed|- , then optional "neighbour TAB x TAB y TAB z TAB blockId" lines (Paper's neighbour events).
     * Order per tick: neighbour updates, block entity ticks, scheduled ticks, random ticks.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static String tick(String[] head, String[] lines) {
        ticks++;
        if (head.length > 1 && !head[1].equals("-")) {
            randomTickSpeed = Integer.parseInt(head[1]);
        }
        FacadeServerLevel level = LiveMenus.level();
        int ticked = 0;
        SPILLS.setLength(0);
        StringBuilder spills = SPILLS;
        // Menu-open block entities first, each once however many sessions hold it open; a placed one
        // that a menu also holds ticks once, here.
        int held = 0;
        // S3c: the cells this tick changes are recorded (reused buffer) and reported when they are near a tracked block
        FacadeLevel store = level.store();
        store.beginTickRecording();
        java.util.List<net.minecraft.world.entity.Entity> left = java.util.List.of();
        try {
            for (net.minecraft.core.BlockPos pos : BLOCKS.values()) {
                if (!earlierHolder(pos, held++)) {
                    if (tickAt(level, pos)) {
                        ticked++;
                    }
                    drainSpills(spills, pos);
                }
            }
            for (net.minecraft.core.BlockPos pos : tickList) {
                if (!BLOCKS.containsValue(pos)) {
                    if (tickAt(level, pos)) {
                        ticked++;
                    }
                    drainSpills(spills, pos);
                }
            }
            for (int i = 1; i < lines.length; i++) {
                if (lines[i].startsWith("neighbour\t")) {
                    neighbour(level, lines[i].split("\t", 5));
                }
            }
            if (TICK_ENTITIES) {
                left = tickPlacedEntities(store);
            }
            scheduledTicks(level);
            randomTicks(level);
        } finally {
            store.endTickRecording();
        }
        appendTickChanges(spills, store);
        appendKinetic(spills, level);
        // the server-side particles the ticks sent (Paper spawns their sprite carriers)
        ParticleRelay.drainTo(spills);
        appendPlacedStates(spills, store, left);
        for (SessionServerPlayer p : LiveMenus.openSessions()) {
            if (p.opened() != null) {
                p.opened().broadcastChanges();
            }
        }
        return "ticked\t" + ticked + spills;
    }

    /**
     * Spin runtime: the speed and axis of each tracked kinetic block that changed this tick, as "kinetic" lines,
     * and "kinetic-gone" for those no longer tracked. Only changes are sent, not every tick.
     */
    private static void appendKinetic(StringBuilder out, FacadeServerLevel level) {
        KineticLines.begin();
        for (net.minecraft.core.BlockPos pos : BLOCKS.values()) {
            KineticLines.observe(out, pos, level.getBlockEntity(pos), level.getBlockState(pos));
        }
        for (net.minecraft.core.BlockPos pos : TICKING.keySet()) {
            if (!BLOCKS.containsValue(pos)) {
                KineticLines.observe(out, pos, level.getBlockEntity(pos), level.getBlockState(pos));
            }
        }
        KineticLines.end(out);
    }

    /**
     * A Paper neighbour event: the cell at x y z changed to blockId, so each tracked block next to it gets its
     * neighborChanged (vanilla's neighbour update, the source being the changed cell).
     */
    private static void neighbour(FacadeServerLevel level, String[] p) {
        net.minecraft.core.BlockPos at = pos(p, 1);
        net.minecraft.world.level.block.Block source = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
                net.minecraft.resources.ResourceLocation.parse(p[4]));
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
            net.minecraft.core.BlockPos n = at.relative(d);
            if (TICKING.containsKey(n)) {
                net.minecraft.world.level.block.state.BlockState state = level.getBlockState(n);
                try {
                    state.handleNeighborChanged(level, n, source, at, false);
                } catch (Throwable t) {
                    // A machine that cannot take the update keeps its state.
                }
            }
        }
    }

    /** Due scheduled block ticks (the facade's LevelTicks, game time = the layer's tick count). */
    private static void scheduledTicks(FacadeServerLevel level) {
        level.getBlockTicks().tick(ticks, 1000, (net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.Block block) -> {
            net.minecraft.world.level.block.state.BlockState state = level.getBlockState(pos);
            if (state.is(block)) {
                try {
                    state.tick(level, pos, RANDOM);
                } catch (Throwable t) {
                    // A block that cannot tick here drops its tick.
                }
            }
        });
    }

    /**
     * vanilla tickChunk for the sections holding placed blocks: randomTickSpeed cells drawn per section per tick
     * (RandomTickMath); a drawn cell that is a placed block and randomly ticks gets randomTick. Neighbour context
     * is what Paper last sent (not refreshed per tick: a known gap). Allocates only per drawn tracked cell.
     */
    private static void randomTicks(FacadeServerLevel level) {
        if (randomTickSpeed <= 0 || tickSections.length == 0) {
            return;
        }
        int[] cells = RANDOM_CELLS_BUF;
        for (long key : tickSections) {
            int x0 = (int) ((key & 0x3FFFFFFL) << 38 >> 38) << 4;
            int z0 = (int) (((key >> 26) & 0x3FFFFFFL) << 38 >> 38) << 4;
            int y0 = (int) (((key >> 52) & 0xFFFL) << 52 >> 52) << 4;
            int n = RANDOM_CELLS.drawSection(randomTickSpeed, cells);
            for (int k = 0; k < n; k++) {
                int c = cells[k];
                int px = x0 + (c & 15);
                int py = y0 + (c >> 8);
                int pz = z0 + ((c >> 4) & 15);
                // A primitive search over the ticking keys: a BlockPos is built only for a hit.
                if (java.util.Arrays.binarySearch(tickKeys, net.minecraft.core.BlockPos.asLong(px, py, pz)) >= 0) {
                    net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(px, py, pz);
                    net.minecraft.world.level.block.state.BlockState state = level.getBlockState(pos);
                    if (state.isRandomlyTicking()) {
                        try {
                            state.randomTick(level, pos, RANDOM);
                        } catch (Throwable t) {
                            // A block that cannot random-tick here skips this draw.
                        }
                    }
                }
            }
        }
    }

    private static final int[] RANDOM_CELLS_BUF = new int[16];

    /**
     * S3c: the cells a tick changed that lie within one block of a tracked (ticking or menu-held) block, as
     * "placed" lines (the layout the break and use-on replies use): the block id, position and state text the
     * cell now holds. Paper applies them like a use's placements. A tick that changes nothing near them appends nothing.
     */
    private static void appendTickChanges(StringBuilder out, FacadeLevel store) {
        java.util.Map<net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState> writes = store.tickWrites();
        if (writes.isEmpty()) {
            return;
        }
        for (var write : writes.entrySet()) {
            net.minecraft.core.BlockPos p = write.getKey();
            var now = store.getBlockState(p);
            if (now == write.getValue() || !nearTracked(p)) {
                continue;
            }
            out.append("\nplaced\t").append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(now.getBlock()))
                    .append('\t').append(p.getX()).append('\t').append(p.getY()).append('\t').append(p.getZ())
                    .append('\t').append(net.minecraft.commands.arguments.blocks.BlockStateParser.serialize(now));
        }
    }

    /** True when {@code p} is a tracked block's cell or one of its 26 neighbours (the cells Paper is told about). */
    private static boolean nearTracked(net.minecraft.core.BlockPos p) {
        for (int[] d : NEIGHBOURS) {
            net.minecraft.core.BlockPos q = new net.minecraft.core.BlockPos(p.getX() + d[0], p.getY() + d[1], p.getZ() + d[2]);
            if (TICKING.containsKey(q) || BLOCKS.holds(q)) {
                return true;
            }
        }
        return false;
    }

    /** The 27 offsets of a cell and its neighbours (dx, dy, dz in -1..1), built once. */
    private static final int[][] NEIGHBOURS = neighbourOffsets();

    private static int[][] neighbourOffsets() {
        int[][] out = new int[27][];
        int i = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    out[i++] = new int[] {dx, dy, dz};
                }
            }
        }
        return out;
    }

    /** What the tick spilled, reused across ticks: the common tick allocates no buffer. */
    private static final StringBuilder SPILLS = new StringBuilder();

    /** True when one of the first {@code n} menu-held positions is {@code pos}: it already ticked. */
    private static boolean earlierHolder(net.minecraft.core.BlockPos pos, int n) {
        int i = 0;
        for (net.minecraft.core.BlockPos earlier : BLOCKS.values()) {
            if (i++ >= n) {
                break;
            }
            if (earlier.equals(pos)) {
                return true;
            }
        }
        return false;
    }

    /** What a tick spilled at {@code pos} goes out as "spill" lines, for Paper to drop there. */
    private static void drainSpills(StringBuilder out, net.minecraft.core.BlockPos pos) {
        if (!FacadeServerLevel.hasSpilled()) {
            return;
        }
        for (net.minecraft.world.item.ItemStack stack : FacadeServerLevel.takeSpilled()) {
            out.append("\nspill\t").append(pos.getX()).append('\t').append(pos.getY()).append('\t')
                    .append(pos.getZ()).append('\t').append(encode(stack));
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static boolean tickAt(FacadeServerLevel level, net.minecraft.core.BlockPos pos) {
        net.minecraft.world.level.block.entity.BlockEntity be = level.getBlockEntity(pos);
        if (be == null) {
            return false;
        }
        net.minecraft.world.level.block.state.BlockState state = level.getBlockState(pos);
        net.minecraft.world.level.block.entity.BlockEntityTicker ticker =
                state.getTicker(level, (net.minecraft.world.level.block.entity.BlockEntityType) be.getType());
        if (ticker == null) {
            return false;
        }
        try {
            ticker.tick(level, pos, state, be);
            return true;
        } catch (Throwable t) {
            // A machine that cannot run here stops ticking; its menu stays as it is. The first
            // failure is logged with its stack, so a missing facade member shows where it is.
            String cls = be.getClass().getName();
            if (TICK_FAILURE_LOGGED.add(cls)) {
                org.slf4j.LoggerFactory.getLogger("cimlive").warn(
                        "[cimlive] tick failed at {} for {} (first failure of this class): {}", pos,
                        cls, firstFrames(t, 8));
            }
            return false;
        }
    }

    /** Block entities whose first tick has run (see {@link FirstTickGate}). */
    private static final FirstTickGate FIRST_TICKS = new FirstTickGate();

    /**
     * Before a player's interaction reaches a block entity: its first tick, once, when it has not had
     * one. The first tick runs the block entity's own setup (Create's deployer builds its fake player in
     * initialize, on the first tick), so a use right after placement finds it set up, as a real server
     * does (the server ticks it before the next click). Generic: any block entity with a ticker.
     */
    private static void firstTickBeforeUse(FacadeServerLevel level, net.minecraft.core.BlockPos pos) {
        net.minecraft.world.level.block.entity.BlockEntity be = level.getBlockEntity(pos);
        if (be == null || !FIRST_TICKS.claim(be)) {
            return;
        }
        boolean ran = tickAt(level, pos);
        org.slf4j.LoggerFactory.getLogger("cimlive").info(
                "[cimlive] first tick of {} at {} before its interaction (ticked={})",
                be.getClass().getName(), pos, ran);
    }

    private static void readInventory(SessionServerPlayer player, String[] lines) {
        player.getInventory().clearContent();
        for (int i = 1; i < lines.length; i++) {
            String[] p = lines[i].split("\t", 3);
            if (p.length == 3 && p[0].equals("inv")) {
                player.getInventory().setItem(Integer.parseInt(p[1]), decode(p[2]));
            }
        }
    }

    /**
     * A block entity's kept data loaded as a chunk loads it: the data first, then the level
     * and onLoad, which a mod builds its runtime state in from that data (a placed
     * Sophisticated Backpack, loaded after onLoad, kept an empty wrapper). Data saved without
     * its metadata names no type: the block's own block entity type is it.
     */
    private static void loadKept(FacadeServerLevel level, net.minecraft.core.BlockPos pos, String snbt)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        net.minecraft.nbt.CompoundTag tag = net.minecraft.nbt.TagParser.parseTag(snbt);
        net.minecraft.world.level.block.entity.BlockEntity existing = level.getBlockEntity(pos);
        if (!tag.contains("id") && existing != null) {
            tag.putString("id", String.valueOf(net.minecraft.world.level.block.entity.BlockEntityType.getKey(existing.getType())));
        }
        net.minecraft.world.level.block.entity.BlockEntity loaded =
                net.minecraft.world.level.block.entity.BlockEntity.loadStatic(pos, level.getBlockState(pos), tag,
                        level.registryAccess());
        if (loaded != null) {
            level.removeBlockEntity(pos);
            level.setBlockEntity(loaded);
            loaded.onLoad();
        } else if (existing != null) {
            existing.loadWithComponents(tag, level.registryAccess());
        }
    }

    private static String state(SessionServerPlayer player, AbstractContainerMenu menu) {
        StringBuilder out = new StringBuilder();
        if (menu == null) {
            out.append("none\n");
        } else {
            String type;
            try {
                type = String.valueOf(net.minecraft.core.registries.BuiltInRegistries.MENU.getKey(menu.getType()));
            } catch (UnsupportedOperationException none) {
                type = "null";
            }
            out.append("menu\t").append(type).append('\t').append(menu.getClass().getName()).append('\n');
            int n = 0;
            for (int i = 0; i < menu.slots.size(); i++) {
                Slot slot = menu.slots.get(i);
                if (!slot.isActive()) {
                    continue;   // the screen does not draw it, the capture does not list it
                }
                out.append("slot\t").append(n++).append('\t').append(i).append('\t')
                        .append(slot.container == player.getInventory() ? "player" : "menu").append('\t')
                        .append(slot.getContainerSlot()).append('\t').append(encode(slot.getItem()))
                        .append('\t').append(slot.x).append('\t').append(slot.y)
                        // A slot nobody takes from is the mod's display (Create's attribute summary).
                        .append('\t').append(slot.mayPickup(player) ? 1 : 0).append('\n');
            }
            out.append("carried\t").append(encode(menu.getCarried())).append('\n');
        }
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (!stack.isEmpty()) {
                out.append("inv\t").append(i).append('\t').append(encode(stack)).append('\n');
            }
        }
        for (ItemStack stack : player.takeDropped()) {
            out.append("drop\t").append(encode(stack)).append('\n');
        }
        return out.toString();
    }

    static String encode(ItemStack stack) {
        if (stack.isEmpty()) {
            return "-";
        }
        RegistryOps<JsonElement> ops = LiveMenus.level().registryAccess().createSerializationContext(JsonOps.INSTANCE);
        return withPrototype(ItemStack.OPTIONAL_CODEC.encodeStart(ops, stack).getOrThrow(), stack, ops).toString();
    }

    /**
     * A mod item's prototype the codec leaves out (its components hold only what differs from them).
     * Top-level {@code max_damage} when it is damageable, {@code enchantable} when its enchantment value is
     * above 0, and one {@code prototype} object with the 1.21.1 values the carrier needs as 26.3 components
     * (LayerStackData, CarrierComponents on Paper): the food, tool, attribute modifier, fire resistance,
     * rarity and max stack components, encoded with their own codecs, plus the equipment slot and sound
     * (Equipable), the glider flag (ElytraItem) and the use animation of a food item. Vanilla items are not
     * touched.
     */
    static JsonElement withPrototype(JsonElement json, ItemStack stack, RegistryOps<JsonElement> ops) {
        if (!json.isJsonObject() || stack.isEmpty()) {
            return json;
        }
        if (net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals("minecraft")) {
            return json;
        }
        JsonObject obj = json.getAsJsonObject();
        if (stack.isDamageableItem()) {
            obj.addProperty("max_damage", stack.getMaxDamage());
        }
        int enchantable = stack.getItem().getEnchantmentValue();
        if (enchantable > 0) {
            obj.addProperty("enchantable", enchantable);
        }
        JsonObject proto = prototype(stack, ops);
        if (proto.size() > 0) {
            obj.add("prototype", proto);
        }
        return obj;
    }

    /** The prototype object of a mod item (see withPrototype); empty for an item with none of these. */
    static JsonObject prototype(ItemStack stack, RegistryOps<JsonElement> ops) {
        JsonObject proto = new JsonObject();
        net.minecraft.world.item.Item item = stack.getItem();
        net.minecraft.core.component.DataComponentMap components = item.components();
        for (net.minecraft.core.component.DataComponentType<?> type : PROTOTYPE_COMPONENTS) {
            Object value = components.get(type);
            if (value == null) {
                continue;
            }
            try {
                proto.add(net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type).toString(),
                        encodeComponent(type, value, ops));
            } catch (RuntimeException e) {
                // A component whose codec cannot encode it is left out; the rest still reach Paper.
            }
        }
        if (item instanceof net.minecraft.world.item.Equipable equipable) {
            proto.addProperty("equip_slot", equipable.getEquipmentSlot().getName());
            net.minecraft.resources.ResourceLocation sound = net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT
                    .getKey(equipable.getEquipSound().value());
            if (sound != null) {
                proto.addProperty("equip_sound", sound.toString());
            }
        }
        if (item instanceof net.minecraft.world.item.ElytraItem) {
            proto.addProperty("glider", true);
        }
        if (components.has(net.minecraft.core.component.DataComponents.FOOD)) {
            proto.addProperty("use_animation", item.getUseAnimation(stack).name().toLowerCase(java.util.Locale.ROOT));
        }
        return proto;
    }

    /** The 1.21.1 components a carrier takes from its prototype (CarrierComponents maps them to 26.3). */
    private static final java.util.List<net.minecraft.core.component.DataComponentType<?>> PROTOTYPE_COMPONENTS = java.util.List.of(
            net.minecraft.core.component.DataComponents.FOOD,
            net.minecraft.core.component.DataComponents.TOOL,
            net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS,
            net.minecraft.core.component.DataComponents.FIRE_RESISTANT,
            net.minecraft.core.component.DataComponents.RARITY,
            net.minecraft.core.component.DataComponents.MAX_STACK_SIZE);

    @SuppressWarnings("unchecked")
    private static <T> JsonElement encodeComponent(net.minecraft.core.component.DataComponentType<?> type, Object value,
            RegistryOps<JsonElement> ops) {
        net.minecraft.core.component.DataComponentType<T> typed = (net.minecraft.core.component.DataComponentType<T>) type;
        return typed.codecOrThrow().encodeStart(ops, (T) value).getOrThrow();
    }

    /** fresh TAB itemId: "fresh TAB stack" for the item at count 1 with its prototype data, or "fresh TAB -". */
    private static String fresh(String[] head) {
        net.minecraft.world.item.Item item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                net.minecraft.resources.ResourceLocation.parse(head[1]));
        if (item == null || item == net.minecraft.world.item.Items.AIR) {
            return "fresh\t-\n";
        }
        return "fresh\t" + encode(new ItemStack(item)) + "\n";
    }

    static ItemStack decode(String json) {
        if (json.equals("-")) {
            return ItemStack.EMPTY;
        }
        RegistryOps<JsonElement> ops = LiveMenus.level().registryAccess().createSerializationContext(JsonOps.INSTANCE);
        return ItemStack.OPTIONAL_CODEC.parse(ops, JsonParser.parseString(json)).getOrThrow();
    }
}
