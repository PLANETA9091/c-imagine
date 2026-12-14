package dev.cim.scenemod;

import java.util.List;
import java.util.Set;

/**
 * Agent-85 S2 Step 0 (swarm-board/agent-80-modelspace-design.md §3/§3.1c):
 * the entity bufferStates probe contract — pure Java, zero Minecraft
 * references, so the server settle pass ({@code CimSceneMod}) and the
 * client quad dump ({@code QuadDump}) share ONE gate/grammar without the
 * server ever loading client classes.
 *
 * <p>Gate: presence of {@code -Dcim.entityprobe} (the house boolean-prop
 * convention: {@code cim.screenart}, {@code cim.quietToasts}). The value is
 * ignored. OFF (default) = zero behavior change: no {@code .entbt} rows are
 * built or written, no probe file, no extra log lines — every existing
 * path stays byte-identical. ON = the probe legs below run and nothing
 * else changes (no spawning, no hosting, no manifest mutation).
 *
 * <p>Server leg ({@code CimSceneMod.settleGalleryEntity}): beside each
 * {@code gallery-entity<series>-<ns>-p<N>.tsv} manifest a sibling
 * {@code .entbt} (the {@code .benbt} law: no {@code .tsv} suffix, so every
 * manifest glob stays blind to it), one row per settled {@code cell}:
 * cell coords + entity id + gzip/base64 entity NBT ({@code saveWithoutId}
 * — the 1.21.1 entity spelling of the {@code saveWithoutMetadata} the
 * design names for block entities; the tag already embeds any
 * {@code Passengers} list) + explicit pose ({@code yaw,pitch,headYaw,
 * tickCount}) + {@code passengerChain} (recursive passenger id roster,
 * {@code ;}-joined, {@code -} when none — ids only: their NBTs already
 * ride inside the main tag) + {@code support} (placed support blockstates
 * as {@code state@dx,dy,dz}, {@code ;}-joined, {@code -} when none).
 * Skip/dissolved/wrong-series cells stay absent, never fabricated.
 *
 * <p>Client leg ({@code QuadDump.probeEntities}): for the probe subjects
 * only, reconstruct the entity (from {@code .entbt} when present, fresh
 * by type otherwise), render it once through the real
 * {@code EntityRenderDispatcher} into a recording-only buffer source
 * that logs every requested RenderType {@code toString} (the 14-dn
 * {@code bufferStates()} question) and discards all vertices — no quads
 * are written, nothing is hosted. Results land in
 * {@code <scenes>/entity-probe.tsv} plus {@code capture-diag.log} lines.
 */
final class EntityProbe {
    /** Presence activates the probe; the value is ignored (flight: {@code -Dcim.entityprobe=1}). */
    static final String PROP = "cim.entityprobe";

    /** S2 pilot subjects (agent-80 §6 S2): the atlas-hosting case and the plain-skin case. */
    private static final Set<String> SUBJECTS = Set.of("mekanism:robit", "supplementaries:plunderer");

    /** The {@code .entbt} sibling grammar (mirrors the {@code .benbt} header law). */
    static final String HEADER =
            "cell\tx\ty\tz\tentity\tnbt\tyaw\tpitch\theadYaw\ttickCount\tpassengerChain\tsupport";

    /** The client probe output grammar ({@code <scenes>/entity-probe.tsv}). */
    static final String PROBE_HEADER = "entity\tx\ty\tz\tsource\tstatus\tpassengers\tbuffers";

    private EntityProbe() {
    }

    static boolean enabled() {
        return System.getProperty(PROP) != null;
    }

    static boolean isSubject(String entityId) {
        return SUBJECTS.contains(entityId);
    }

    /** One {@code .entbt} data row. Every field must be tab/newline-free (callers guarantee it). */
    static String row(int x, int y, int z, String entityId, String nbtB64,
                      float yaw, float pitch, float headYaw, int tickCount,
                      String passengerChain, String support) {
        return "cell\t" + x + '\t' + y + '\t' + z + '\t' + entityId + '\t' + nbtB64 + '\t'
                + yaw + '\t' + pitch + '\t' + headYaw + '\t' + tickCount + '\t'
                + passengerChain + '\t' + support;
    }

    /** Recursive passenger id roster: {@code -} when empty, else {@code ;}-joined. */
    static String chainJoin(List<String> passengerIds) {
        return passengerIds.isEmpty() ? "-" : String.join(";", passengerIds);
    }

    /** One support entry: canonical blockstate at a cell-relative offset. */
    static String supportEntry(String state, int dx, int dy, int dz) {
        return state + "@" + dx + "," + dy + "," + dz;
    }

    /** Support column: {@code -} when empty, else {@code ;}-joined entries. */
    static String supportJoin(List<String> entries) {
        return entries.isEmpty() ? "-" : String.join(";", entries);
    }
}
