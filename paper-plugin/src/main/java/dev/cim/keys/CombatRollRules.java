package dev.cim.keys;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Combat Roll 2.0.6 (NeoForge 1.21.1) roll rules, pure Java.
 *
 * <p>Ported from the decompiled jar: {@code MinecraftClientMixin.tryRolling} (gates and
 * velocity), {@code RollManager} (charges, recharge, cooldown), {@code CombatRoll.Attributes}
 * (attribute defaults and ranges), {@code ServerConfig} (defaults) and the enchantment data
 * under {@code data/combat_roll/enchantment/}. The Bukkit side lives in {@link CombatRollAdapter}.
 *
 * <p>Known gaps, all on the client in the original and not observable on the server: the attack
 * key gate (a held attack key blocks the roll), the right-click delay, and BetterCombat's upswing
 * cancel. The roll sets the velocity through the server, so the client's own move-prediction is
 * not reproduced.
 */
public final class CombatRollRules {

    // ServerConfig (server.json5) lives in Config below; defaults() == ServerConfig.<init>.

    // CombatRoll.Attributes: entry(name, base, min, max, syncable) -> RangedAttribute(base, min, max).
    public static final double DISTANCE_BASE = 3.0;
    public static final double DISTANCE_MIN = 1.0;
    public static final double DISTANCE_MAX = 24.0;
    public static final double RECHARGE_BASE = 20.0;
    public static final double RECHARGE_MIN = 0.1;
    public static final double RECHARGE_MAX = 200.0;
    public static final double COUNT_BASE = 1.0;
    public static final double COUNT_MIN = 0.0;
    public static final double COUNT_MAX = 20.0;

    /** Grass block friction: the reference the friction scale divides by. */
    static final float GRASS_FRICTION = 0.6f;

    private CombatRollRules() {
    }

    /** A Vec3 as the client builds it. */
    public record Vec(double x, double y, double z) {
        Vec scale(double s) {
            return new Vec(x * s, y * s, z * s);
        }
    }

    /** Levels of the three enchantments that feed the attributes; zero when absent. */
    public record Enchants(int longfooted, int acrobat, int multiRoll) {
    }

    /** The three attribute values a player has (already clamped to the ranges). */
    public record Loadout(double distance, double recharge, double count) {
    }

    /** ServerConfig (server.json5), the 10 user keys. defaults() == the jar's ServerConfig.&lt;init&gt;. */
    public record Config(int invulnerableTicksUponRoll, int rollDuration,
                         boolean allowAutoJumpWhileRolling, boolean allowJumpWhileRolling,
                         boolean allowRollingWhileWeaponCooldown, boolean allowRollingWhileAirborn,
                         float exhaustOnRoll, float foodLevelRequired,
                         float rollCooldownSeconds, float additionalRollDistance) {

        public static Config defaults() {
            return new Config(0, 8, true, false, false, false, 0.1f, 6.0f, 4.0f, 0.0f);
        }

        /**
         * Parse server.json5 text. // and /* *\/ comments stripped outside strings first
         * (the user file carries them); top-level-not-object / unparseable throws
         * IllegalArgumentException (adapter catches -&gt; defaults + log). Per key:
         * absent, JSON null or wrong primitive type -&gt; that key's default; unknown
         * keys ignored. Pure (no I/O, no Bukkit) so the selftest can drive it —
         * same posture as DamageTypeRegistry.parse (DamageTypeRegistry.java:54,
         * Gson shipped by Paper, CimPlugin.java:1437).
         */
        public static Config parse(String raw) {
            String stripped = stripComments(raw);
            JsonObject doc;
            try {
                JsonElement el = JsonParser.parseString(stripped);
                if (el == null || !el.isJsonObject()) {
                    throw new IllegalArgumentException("top level is not a JSON object");
                }
                doc = el.getAsJsonObject();
            } catch (IllegalArgumentException e) {
                throw e;
            } catch (RuntimeException e) {
                throw new IllegalArgumentException(e.getMessage(), e);
            }
            return new Config(
                    intKey(doc, "invulnerable_ticks_upon_roll", 0),
                    intKey(doc, "roll_duration", 8),
                    booleanKey(doc, "allow_auto_jump_while_rolling", true),
                    booleanKey(doc, "allow_jump_while_rolling", false),
                    booleanKey(doc, "allow_rolling_while_weapon_cooldown", false),
                    booleanKey(doc, "allow_rolling_while_airborn", false),
                    floatKey(doc, "exhaust_on_roll", 0.1f),
                    floatKey(doc, "food_level_required", 6.0f),
                    floatKey(doc, "roll_cooldown", 4.0f),
                    floatKey(doc, "additional_roll_distance", 0.0f));
        }

        /** Single pass comment strip tracking in-string (" + \ escape); outside strings drop // to EOL and /*...*&#47;. */
        static String stripComments(String raw) {
            StringBuilder out = new StringBuilder(raw.length());
            boolean inString = false;
            for (int i = 0; i < raw.length(); i++) {
                char c = raw.charAt(i);
                if (inString) {
                    out.append(c);
                    if (c == '\\' && i + 1 < raw.length()) {
                        out.append(raw.charAt(++i));
                    } else if (c == '"') {
                        inString = false;
                    }
                    continue;
                }
                if (c == '"') {
                    inString = true;
                    out.append(c);
                } else if (c == '/' && i + 1 < raw.length() && raw.charAt(i + 1) == '/') {
                    while (i < raw.length() && raw.charAt(i) != '\n') {
                        i++;
                    }
                    if (i < raw.length()) {
                        out.append('\n');
                    }
                } else if (c == '/' && i + 1 < raw.length() && raw.charAt(i + 1) == '*') {
                    i += 2;
                    while (i + 1 < raw.length() && !(raw.charAt(i) == '*' && raw.charAt(i + 1) == '/')) {
                        i++;
                    }
                    i += 1;
                } else {
                    out.append(c);
                }
            }
            return out.toString();
        }

        private static int intKey(JsonObject doc, String key, int def) {
            if (!doc.has(key) || doc.get(key).isJsonNull()) {
                return def;
            }
            try {
                return doc.get(key).getAsInt();
            } catch (RuntimeException e) {
                return def;
            }
        }

        private static boolean booleanKey(JsonObject doc, String key, boolean def) {
            if (!doc.has(key) || doc.get(key).isJsonNull()) {
                return def;
            }
            try {
                return doc.get(key).getAsBoolean();
            } catch (RuntimeException e) {
                return def;
            }
        }

        private static float floatKey(JsonObject doc, String key, float def) {
            if (!doc.has(key) || doc.get(key).isJsonNull()) {
                return def;
            }
            try {
                return doc.get(key).getAsFloat();
            } catch (RuntimeException e) {
                return def;
            }
        }
    }

    /**
     * Attribute value from the enchantment modifiers. longfooted (feet) is add_value of
     * {@code 1.0 + 1.0*(L-1)} = L on distance; acrobat (chest) is add_multiplied_base of
     * {@code 0.2 + 0.2*(L-1)} = 0.2L on recharge; multi_roll (head) is add_value of L on count.
     */
    public static Loadout loadout(Enchants e) {
        double distance = DISTANCE_BASE + addValue(e.longfooted(), 1.0, 1.0);
        double recharge = RECHARGE_BASE + RECHARGE_BASE * addValue(e.acrobat(), 0.2, 0.2);
        double count = COUNT_BASE + addValue(e.multiRoll(), 1.0, 1.0);
        return new Loadout(clamp(distance, DISTANCE_MIN, DISTANCE_MAX),
                clamp(recharge, RECHARGE_MIN, RECHARGE_MAX), clamp(count, COUNT_MIN, COUNT_MAX));
    }

    /** Linear enchantment amount for a level (0 when the enchantment is absent). */
    static double addValue(int level, double base, double perLevelAboveFirst) {
        return level <= 0 ? 0.0 : base + perLevelAboveFirst * (level - 1);
    }

    static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    /**
     * The per-player state RollManager keeps. Starts like the client's constructor: rolled
     * 10 ticks ago, no charges, no cooldown length yet.
     */
    public static final class RollState {
        final Config cfg;
        int timeSinceLastRoll = 10;
        float cooldownProgress;
        int cooldownLength;
        int maxRolls = 1;
        int availableRolls;
        int invulnerableTicks;

        public RollState() {
            this(Config.defaults());
        }

        public RollState(Config cfg) {
            this.cfg = cfg;
        }

        public boolean isRolling() {
            return timeSinceLastRoll <= cfg.rollDuration();
        }

        public int availableRolls() {
            return availableRolls;
        }

        public int cooldownLength() {
            return cooldownLength;
        }

        public int invulnerableTicks() {
            return invulnerableTicks;
        }

        /** RollManager.isRollAvailable: enabled, not rolling, a charge, not dead, can move. */
        public boolean isAvailable(boolean dead, double moveSpeed) {
            return !isRolling() && availableRolls > 0 && !dead && moveSpeed > 0.0;
        }

        /** RollManager.tick (one client tick: count from the attribute, then recharge). Returns true when a charge came back. */
        public boolean tick(Loadout loadout) {
            maxRolls = (int) loadout.count();
            timeSinceLastRoll++;
            boolean recharged = false;
            if (availableRolls < maxRolls) {
                cooldownProgress += increment(loadout);
                if (cooldownProgress >= (float) cooldownLength) {
                    rechargeRoll();
                    recharged = true;
                }
            }
            if (availableRolls == maxRolls) {
                cooldownProgress = 0.0f;
            }
            if (availableRolls > maxRolls) {
                availableRolls = maxRolls;
            }
            if (invulnerableTicks > 0) {
                invulnerableTicks--;
            }
            return recharged;
        }

        /** RollManager.onRoll: spends a charge and restarts the roll timer. */
        public void onRoll() {
            availableRolls--;
            timeSinceLastRoll = 0;
            updateCooldownLength();
        }

        /** The server side of a roll: invulnerability for the configured ticks (set, not added). */
        public void startInvulnerability() {
            invulnerableTicks = cfg.invulnerableTicksUponRoll();
        }

        private void rechargeRoll() {
            availableRolls++;
            cooldownProgress = Math.max(cooldownProgress - (float) cooldownLength, 0.0f);
            updateCooldownLength();
        }

        private void updateCooldownLength() {
            cooldownLength = Math.round(cfg.rollCooldownSeconds() * 20.0f);
        }

        /** RollManager.increment: recharge attribute / 20 per tick, as a float. */
        static float increment(Loadout loadout) {
            return (float) (loadout.recharge() / 20.0);
        }
    }

    /** ClientPlayerEntityMixin aiStep injection: manual jump zeroed while rolling. */
    public static boolean manualJumpBlocked(RollState s) {
        return !s.cfg.allowJumpWhileRolling() && s.isRolling();
    }

    /** canAutoJump HEAD injection, null-guard mirrored by configPresent. */
    public static boolean autoJumpBlocked(RollState s, boolean configPresent) {
        return configPresent && !s.cfg.allowAutoJumpWhileRolling() && s.isRolling();
    }

    /** The movement-relevant bits of MinecraftClientMixin.tryRolling. */
    public record Body(boolean onGround, int food, boolean swimming, boolean inVehicle,
                       boolean usingItemOrBlocking, double attackStrength) {
    }

    /** Every gate of tryRolling that the server can see, in the client's order. */
    public static boolean gatesPass(RollState state, double moveSpeed, boolean dead, Body body) {
        return refusal(state, moveSpeed, dead, body) == null;
    }

    /**
     * The first gate that refuses the roll, or null when the roll may go. Same order as
     * {@link #gatesPass}; the adapter logs the reason so a refused press is visible in the server log.
     */
    public static String refusal(RollState state, double moveSpeed, boolean dead, Body body) {
        if (!state.isAvailable(dead, moveSpeed)) {
            return "charges=" + state.availableRolls() + " rolling=" + state.isRolling() + " dead=" + dead
                    + " moveSpeed=" + moveSpeed;
        }
        if (!state.cfg.allowRollingWhileAirborn() && !body.onGround()) {
            return "airborne";
        }
        // Food must be strictly ABOVE foodLevelRequired to roll. tryRolling (2.0.6 bytecode):
        // if ((float) foodLevel <= config.food_level_required) return; so food 6 is refused
        // and food 7 is the first allowed level at the default 6.0.
        if (!((float) body.food() > state.cfg.foodLevelRequired())) {
            return "food=" + body.food();
        }
        if (body.swimming() || body.inVehicle() || body.usingItemOrBlocking()) {
            return "swimming/vehicle/using";
        }
        if (!state.cfg.allowRollingWhileWeaponCooldown() && body.attackStrength() < 0.95) {
            return "attackStrength=" + body.attackStrength();
        }
        return null;
    }

    /**
     * The roll impulse, as tryRolling builds it. {@code forward} and {@code left} are the
     * vanilla impulses (-1, 0, 1); with no input the direction is straight ahead. {@code waterHeight}
     * is the water fluid height in [0, 1] when {@code inWater} (ignored otherwise). {@code friction}
     * is the friction of the block under the feet.
     */
    public static Vec impulse(float yawDegrees, float forward, float left, double distance,
                              boolean inWater, double waterHeight, boolean inLava, float friction,
                              Config cfg) {
        Vec dir = (forward == 0.0f && left == 0.0f) ? new Vec(0.0, 0.0, 1.0)
                : normalize(new Vec(left, 0.0, forward));
        float angle = (float) Math.toRadians(-1.0 * yawDegrees);
        dir = yRot(dir, angle);
        Vec v = dir.scale(0.475 * (distance + cfg.additionalRollDistance()));
        if (inWater) {
            double fh = Math.min(waterHeight, 1.0);
            v = v.scale(Math.max(1.0 - fh * 3.0, 0.3));
        }
        if (inLava) {
            v = v.scale(0.3);
        }
        if (friction > GRASS_FRICTION) {
            float f = GRASS_FRICTION / friction;
            v = v.scale(f * f);
        }
        return v;
    }

    /** Vec3.normalize: the zero vector when the length is under 1e-4. */
    static Vec normalize(Vec v) {
        double d = Math.sqrt(v.x() * v.x() + v.y() * v.y() + v.z() * v.z());
        return d < 1.0E-4 ? new Vec(0.0, 0.0, 0.0) : new Vec(v.x() / d, v.y() / d, v.z() / d);
    }

    /** Vec3.yRot: x' = x*cos + z*sin, z' = z*cos - x*sin. */
    static Vec yRot(Vec v, float angle) {
        float cos = (float) Math.cos(angle);
        float sin = (float) Math.sin(angle);
        return new Vec(v.x() * cos + v.z() * sin, v.y(), v.z() * cos - v.x() * sin);
    }

    /** Friction of the block a player stands on (Block.getFriction for the blocks that differ). */
    public static float friction(String blockKey) {
        return switch (blockKey) {
            case "minecraft:ice", "minecraft:packed_ice" -> 0.98f;
            case "minecraft:slime_block" -> 0.8f;
            default -> GRASS_FRICTION;
        };
    }

    // ---- selftest ------------------------------------------------------------

    private static int check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        return ok ? 0 : 1;
    }

    private static boolean near(double a, double b, double tol) {
        return Math.abs(a - b) <= tol;
    }

    private static boolean vecNear(Vec v, double x, double y, double z) {
        return near(v.x(), x, 1e-6) && near(v.y(), y, 1e-6) && near(v.z(), z, 1e-6);
    }

    /** {@code CombatRollRules --selftest}. Expected values are worked by hand from the decompiled formula. */
    public static void main(String[] args) {
        int bad = 0;
        Loadout base = loadout(new Enchants(0, 0, 0));
        bad += check(base.distance() == 3.0 && base.recharge() == 20.0 && base.count() == 1.0,
                "attribute defaults: distance 3, recharge 20, count 1");
        Loadout tuned = loadout(new Enchants(2, 3, 3));
        bad += check(tuned.distance() == 5.0, "longfooted L2: distance 3 + 2 = 5");
        bad += check(near(tuned.recharge(), 32.0, 1e-9), "acrobat L3: recharge 20 * (1 + 0.6) = 32");
        bad += check(tuned.count() == 4.0, "multi_roll L3: count 1 + 3 = 4");
        bad += check(loadout(new Enchants(30, 0, 0)).distance() == 24.0 && loadout(new Enchants(0, 0, 99)).count() == 20.0,
                "attributes clamp to the RangedAttribute ranges");

        // Gates. Start from a state with one charge and no roll in progress.
        RollState ready = new RollState();
        for (int i = 0; i < 2; i++) {
            ready.tick(base);
        }
        Body onGround = new Body(true, 20, false, false, false, 1.0);
        bad += check(ready.availableRolls() == 1, "first tick after join gives the one charge");
        bad += check(gatesPass(ready, 0.1, false, onGround), "gates: on ground, fed, ready -> roll");
        bad += check(!gatesPass(ready, 0.1, false, new Body(false, 20, false, false, false, 1.0)),
                "gates: airborne refused (allow_rolling_while_airborn is false)");
        bad += check(!gatesPass(ready, 0.1, false, new Body(true, 6, false, false, false, 1.0)),
                "gates: food 6 refused (tryRolling: food <= 6 returns)");
        bad += check(gatesPass(ready, 0.1, false, new Body(true, 7, false, false, false, 1.0)),
                "gates: food 7 allowed (first level strictly above 6)");
        bad += check(!gatesPass(ready, 0.1, false, new Body(true, 5, false, false, false, 1.0)),
                "gates: food 5 refused");
        bad += check(gatesPass(ready, 0.1, false, new Body(true, 20, false, false, false, 1.0)),
                "gates: food 20 (full) allowed");
        bad += check(refusal(ready, 0.1, false, new Body(true, 5, false, false, false, 1.0)) != null,
                "refusal names the gate when refused");
        bad += check(!gatesPass(ready, 0.1, false, new Body(true, 20, false, false, false, 0.94)),
                "gates: attack strength 0.94 refused (needs 0.95)");
        bad += check(!gatesPass(ready, 0.1, false, new Body(true, 20, true, false, false, 1.0)),
                "gates: swimming refused");
        bad += check(!gatesPass(ready, 0.1, false, new Body(true, 20, false, false, true, 1.0)),
                "gates: using an item or blocking refused");
        bad += check(!gatesPass(ready, 0.0, false, onGround), "gates: zero movement speed refused");
        bad += check(!gatesPass(ready, 0.1, true, onGround), "gates: dead refused");

        // Cooldown: 80 ticks at recharge 20, one charge back at tick 80 exactly.
        RollState one = new RollState();
        for (int i = 0; i < 300; i++) {
            one.tick(base);
        }
        bad += check(one.availableRolls() == 1 && one.cooldownLength() == 80,
                "cooldown length is 4 s = 80 ticks, one charge");
        one.onRoll();
        bad += check(one.availableRolls() == 0 && one.isRolling(), "after a roll: no charge, rolling");
        int ticksToCharge = 0;
        while (one.availableRolls() == 0 && ticksToCharge < 500) {
            one.tick(base);
            ticksToCharge++;
        }
        bad += check(ticksToCharge == 80, "charge returns after 80 ticks at recharge 20, got " + ticksToCharge);

        // Charges: multi_roll L1 gives two charges.
        RollState two = new RollState();
        Loadout twoCharges = loadout(new Enchants(0, 0, 1));
        for (int i = 0; i < 300; i++) {
            two.tick(twoCharges);
        }
        bad += check(two.availableRolls() == 2, "multi_roll L1: two charges");
        two.onRoll();
        two.onRoll();
        bad += check(!two.isAvailable(false, 0.1) && two.availableRolls() == 0, "two rolls spend both charges");
        for (int i = 0; i < 9; i++) {
            two.tick(twoCharges);
        }
        bad += check(two.isRolling() == false && two.availableRolls() == 0,
                "roll timer is over after 9 ticks, but no charge until the recharge");

        // Velocity. Magnitude is 0.475 * distance = 1.425 at the default distance 3.
        Vec none = impulse(0.0f, 0.0f, 0.0f, 3.0, false, 0.0, false, 0.6f, Config.defaults());
        bad += check(vecNear(none, 0.0, 0.0, 1.425), "no input, yaw 0 -> (0, 0, 1.425)");
        Vec diag = impulse(0.0f, 1.0f, 1.0f, 3.0, false, 0.0, false, 0.6f, Config.defaults());
        bad += check(vecNear(diag, 1.0076271632, 0.0, 1.0076271632),
                "forward+left, yaw 0 -> normalized (1,0,1)/sqrt2 * 1.425");
        Vec west = impulse(90.0f, 1.0f, 0.0f, 3.0, false, 0.0, false, 0.6f, Config.defaults());
        bad += check(vecNear(west, -1.425, 0.0, 0.0), "forward, yaw 90 -> (-1.425, 0, 0)");
        Vec backLeft = impulse(0.0f, -1.0f, 0.0f, 3.0, false, 0.0, false, 0.6f, Config.defaults());
        bad += check(vecNear(backLeft, 0.0, 0.0, -1.425), "backward, yaw 0 -> (0, 0, -1.425)");
        Vec ice = impulse(0.0f, 0.0f, 0.0f, 3.0, false, 0.0, false, 0.98f, Config.defaults());
        bad += check(vecNear(ice, 0.0, 0.0, 1.425 * 0.37484384), "ice friction 0.98 -> scaled by (0.6/0.98)^2");
        bad += check(friction("minecraft:ice") == 0.98f && friction("minecraft:stone") == 0.6f,
                "friction table: ice 0.98, stone 0.6");
        Vec water02 = impulse(0.0f, 0.0f, 0.0f, 3.0, true, 0.2, false, 0.6f, Config.defaults());
        bad += check(vecNear(water02, 0.0, 0.0, 1.425 * 0.4), "water fluid height 0.2 -> scale 1-0.6 = 0.4");
        Vec water05 = impulse(0.0f, 0.0f, 0.0f, 3.0, true, 0.5, false, 0.6f, Config.defaults());
        bad += check(vecNear(water05, 0.0, 0.0, 1.425 * 0.3), "water fluid height 0.5 -> floor 0.3");
        Vec lava = impulse(0.0f, 0.0f, 0.0f, 3.0, false, 0.0, true, 0.6f, Config.defaults());
        bad += check(vecNear(lava, 0.0, 0.0, 1.425 * 0.3), "lava -> scale 0.3");
        Vec longfoot = impulse(0.0f, 0.0f, 0.0f, 5.0, false, 0.0, false, 0.6f, Config.defaults());
        bad += check(vecNear(longfoot, 0.0, 0.0, 2.375), "distance 5 -> magnitude 2.375");
        bad += check(vecNear(normalize(new Vec(0, 0, 0)), 0, 0, 0), "normalize of zero stays zero");

        // Config (agent-149 spec): defaults, parse, float-law charge-back, scenario shape, variants.
        Config dflt = Config.defaults();
        bad += check(dflt.invulnerableTicksUponRoll() == 0 && dflt.rollDuration() == 8
                        && dflt.allowAutoJumpWhileRolling() && !dflt.allowJumpWhileRolling()
                        && !dflt.allowRollingWhileWeaponCooldown() && !dflt.allowRollingWhileAirborn()
                        && dflt.exhaustOnRoll() == 0.1f && dflt.foodLevelRequired() == 6.0f
                        && dflt.rollCooldownSeconds() == 4.0f && dflt.additionalRollDistance() == 0.0f,
                "config defaults: (0, 8, true, false, false, false, 0.1f, 6.0f, 4.0f, 0.0f)");

        String fixture = "// leading comment\n"
                + "{\n"
                + " /* block */ \"invulnerable_ticks_upon_roll\": 20, // trailing\n"
                + "\"roll_duration\": 4,\n"
                + "\"allow_auto_jump_while_rolling\": false,\n"
                + "\"allow_jump_while_rolling\": true,\n"
                + "\"allow_rolling_while_weapon_cooldown\": true,\n"
                + "\"allow_rolling_while_airborn\": true,\n"
                + "\"exhaust_on_roll\": 0.10000000149011612,\n"
                + "\"food_level_required\": 10.0,\n"
                + "\"roll_cooldown\": 2.0,\n"
                + "\"additional_roll_distance\": 1.0,\n"
                + "\"unknown_note\": \"a // not a comment /* neither */\"\n"
                + "}\n";
        Config parsed = Config.parse(fixture);
        bad += check(parsed.invulnerableTicksUponRoll() == 20 && parsed.rollDuration() == 4
                        && !parsed.allowAutoJumpWhileRolling() && parsed.allowJumpWhileRolling()
                        && parsed.allowRollingWhileWeaponCooldown() && parsed.allowRollingWhileAirborn(),
                "config parse: ints/booleans from commented fixture (string-aware strip, unknown ignored)");
        bad += check(parsed.exhaustOnRoll() == 0.1f,
                "config parse: exhaust 0.10000000149011612 lands exactly on 0.1f");
        bad += check(parsed.foodLevelRequired() == 10.0f && parsed.rollCooldownSeconds() == 2.0f
                        && parsed.additionalRollDistance() == 1.0f,
                "config parse: floats food 10, cooldown 2, additional 1");
        bad += check(Config.parse("{}").equals(Config.defaults()),
                "config parse: {} == defaults");
        Config partial = Config.parse("{\"food_level_required\":10.0}");
        bad += check(partial.foodLevelRequired() == 10.0f && partial.rollDuration() == 8,
                "config parse: partial falls back per-key (food 10, duration 8)");

        // Acrobat L3: ideal 80/1.6 = 50, but float32 accumulation 50*1.6f = 79.99996f < 80, so 51.
        Loadout acro = loadout(new Enchants(0, 3, 0));
        RollState acroState = new RollState();
        for (int i = 0; i < 300; i++) {
            acroState.tick(acro);
        }
        bad += check(acroState.availableRolls() == 1, "acrobat: primed one charge");
        acroState.onRoll();
        int acroTicks = 0;
        while (acroState.availableRolls() == 0 && acroTicks < 500) {
            acroState.tick(acro);
            acroTicks++;
        }
        bad += check(acroTicks == 51, "acrobat L3 charge-back is 51 ticks (float32 law), got " + acroTicks);

        // Scenario-shaped cooldown at defaults: +30 refused, +80 allowed.
        RollState scen = new RollState();
        for (int i = 0; i < 300; i++) {
            scen.tick(base);
        }
        bad += check(scen.availableRolls() == 1 && scen.cooldownLength() == 80,
                "scenario cooldown: primed charge, cooldownLength 80");
        scen.onRoll();
        for (int i = 0; i < 30; i++) {
            scen.tick(base);
        }
        String scenRefusal = refusal(scen, 0.1, false, onGround);
        bad += check(!scen.isAvailable(false, 0.1) && !gatesPass(scen, 0.1, false, onGround)
                        && scenRefusal != null && scenRefusal.contains("charges=0"),
                "scenario cooldown +30 refused (refusal: " + scenRefusal + ")");
        for (int i = 0; i < 50; i++) {
            scen.tick(base);
        }
        bad += check(scen.isAvailable(false, 0.1) && gatesPass(scen, 0.1, false, onGround),
                "scenario cooldown +80 allowed");

        // Variant food 10.
        Config foodCfg = new Config(0, 8, true, false, false, false, 0.1f, 10.0f, 4.0f, 0.0f);
        RollState foodState = new RollState(foodCfg);
        for (int i = 0; i < 2; i++) {
            foodState.tick(base);
        }
        bad += check(!gatesPass(foodState, 0.1, false, new Body(true, 10, false, false, false, 1.0)),
                "config food10: food 10 refused");
        bad += check(gatesPass(foodState, 0.1, false, new Body(true, 11, false, false, false, 1.0)),
                "config food10: food 11 allowed");

        // Variant cooldown 2.0s = 40 ticks.
        Config coolCfg = Config.parse("{\"roll_cooldown\":2.0}");
        RollState coolState = new RollState(coolCfg);
        for (int i = 0; i < 300; i++) {
            coolState.tick(base);
        }
        bad += check(coolState.cooldownLength() == 40, "config cooldown2.0: cooldownLength 40");
        coolState.onRoll();
        int coolTicks = 0;
        while (coolState.availableRolls() == 0 && coolTicks < 500) {
            coolState.tick(base);
            coolTicks++;
        }
        bad += check(coolTicks == 40, "config cooldown2.0: charge back at exactly 40 ticks, got " + coolTicks);

        // Variant invulnerable 20.
        Config invCfg = Config.parse("{\"invulnerable_ticks_upon_roll\":20}");
        RollState invState = new RollState(invCfg);
        invState.startInvulnerability();
        bad += check(invState.invulnerableTicks() == 20, "config invuln20: starts at 20");
        invState.tick(base);
        bad += check(invState.invulnerableTicks() == 19, "config invuln20: one tick -> 19");
        for (int i = 0; i < 19; i++) {
            invState.tick(base);
        }
        bad += check(invState.invulnerableTicks() == 0, "config invuln20: drained to 0");
        invState.tick(base);
        bad += check(invState.invulnerableTicks() == 0, "config invuln20: never negative");

        // Variant airborne / weapon-cooldown gates are wired, not just stored.
        Config airCfg = Config.parse("{\"allow_rolling_while_airborn\":true}");
        RollState airState = new RollState(airCfg);
        for (int i = 0; i < 2; i++) {
            airState.tick(base);
        }
        bad += check(gatesPass(airState, 0.1, false, new Body(false, 20, false, false, false, 1.0)),
                "config airborn true: airborne body passes gates");
        Config weapCfg = Config.parse("{\"allow_rolling_while_weapon_cooldown\":true}");
        RollState weapState = new RollState(weapCfg);
        for (int i = 0; i < 2; i++) {
            weapState.tick(base);
        }
        bad += check(gatesPass(weapState, 0.1, false, new Body(true, 20, false, false, false, 0.0)),
                "config weaponCooldown true: attackStrength 0 passes gates");

        // Variant impulse distance.
        Config distCfg = Config.parse("{\"additional_roll_distance\":1.0}");
        Vec extra = impulse(0.0f, 0.0f, 0.0f, 3.0, false, 0.0, false, 0.6f, distCfg);
        bad += check(vecNear(extra, 0.0, 0.0, 1.9),
                "config additional 1.0: impulse distance 3 -> (0,0,1.9)");

        // Jump predicates: defaults window t=0..8 blocked, t=9 free (pins <=).
        RollState jumpDef = new RollState();
        for (int i = 0; i < 2; i++) {
            jumpDef.tick(base);
        }
        jumpDef.onRoll();
        boolean jumpDefOk = true;
        boolean autoDefOk = true;
        for (int t = 0; t <= 9; t++) {
            if (manualJumpBlocked(jumpDef) != (t <= 8)) {
                jumpDefOk = false;
            }
            if (autoJumpBlocked(jumpDef, true)) {
                autoDefOk = false;
            }
            if (t < 9) {
                jumpDef.tick(base);
            }
        }
        bad += check(jumpDefOk, "jump defaults: manual blocked t=0..8, free at t=9");
        bad += check(autoDefOk, "jump defaults: auto never blocked");

        Config jumpCfg = Config.parse("{\"allow_jump_while_rolling\":true}");
        RollState jumpVar = new RollState(jumpCfg);
        for (int i = 0; i < 2; i++) {
            jumpVar.tick(base);
        }
        jumpVar.onRoll();
        boolean jumpVarOk = true;
        for (int t = 0; t <= 9; t++) {
            if (manualJumpBlocked(jumpVar)) {
                jumpVarOk = false;
            }
            if (t < 9) {
                jumpVar.tick(base);
            }
        }
        bad += check(jumpVarOk, "jump cfg true: manual never blocked t=0..9");

        Config autoCfg = Config.parse("{\"allow_auto_jump_while_rolling\":false}");
        RollState autoVar = new RollState(autoCfg);
        for (int i = 0; i < 2; i++) {
            autoVar.tick(base);
        }
        autoVar.onRoll();
        boolean autoTrueOk = true;
        boolean autoFalseOk = true;
        for (int t = 0; t <= 9; t++) {
            if (autoJumpBlocked(autoVar, true) != (t <= 8)) {
                autoTrueOk = false;
            }
            if (autoJumpBlocked(autoVar, false)) {
                autoFalseOk = false;
            }
            if (t < 9) {
                autoVar.tick(base);
            }
        }
        bad += check(autoTrueOk, "jump cfg auto=false: auto blocked t=0..8, free t=9 (configPresent=true)");
        bad += check(autoFalseOk, "jump cfg auto=false: auto never blocked when configPresent=false");

        Config durCfg = Config.parse("{\"roll_duration\":4}");
        RollState durVar = new RollState(durCfg);
        for (int i = 0; i < 2; i++) {
            durVar.tick(base);
        }
        durVar.onRoll();
        boolean durOk = true;
        for (int t = 0; t <= 9; t++) {
            if (manualJumpBlocked(durVar) != (t <= 4)) {
                durOk = false;
            }
            if (t < 9) {
                durVar.tick(base);
            }
        }
        bad += check(durOk, "jump cfg duration=4: manual blocked t=0..4, free at t=5 (config-live window)");

        System.out.println(bad == 0 ? "CombatRollRules selftest: ALL PASS" : "CombatRollRules selftest: " + bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }
}
