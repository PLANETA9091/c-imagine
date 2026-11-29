package dev.cim.hud;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The layer's stack JSON, read and rewritten for the Paper side. Pure: no server, so the selftest
 * runs it on its own.
 *
 * <p>The layer writes a stack as its {@code ItemStack} codec does ({@code id}, {@code count}, and
 * {@code components} holding only what differs from the prototype), plus two top-level keys for a
 * mod item the prototype defines: {@code max_damage} (its durability, present when the item is
 * damageable) and {@code enchantable} (its enchantment value, present when above 0). The prototype
 * values are not in the components, so the layer has to send them; the Paper carrier takes them as
 * its {@code minecraft:max_damage} and {@code minecraft:enchantable} components.
 */
public final class LayerStackData {

    private LayerStackData() {
    }

    /** The top-level keys the layer adds for a mod item's prototype; the layer's codec does not read them. */
    static final String MAX_DAMAGE = "max_damage";
    static final String ENCHANTABLE = "enchantable";
    static final String DAMAGE = "minecraft:damage";
    static final String ENCHANTMENTS = "minecraft:enchantments";
    /** The 1.21.1 prototype object (CarrierComponents maps it to 26.3 components; the carrier keeps none of it). */
    static final String PROTOTYPE = "prototype";

    private static JsonObject object(String json) {
        JsonElement el = JsonParser.parseString(json);
        return el.isJsonObject() ? el.getAsJsonObject() : new JsonObject();
    }

    private static JsonObject components(JsonObject obj) {
        return obj.has("components") && obj.get("components").isJsonObject() ? obj.getAsJsonObject("components") : null;
    }

    /** The stack's damage: the {@code minecraft:damage} component, 0 when absent. */
    public static int damageOf(String json) {
        JsonObject comps = components(object(json));
        return comps != null && comps.has(DAMAGE) ? comps.get(DAMAGE).getAsInt() : 0;
    }

    /** The prototype's max damage (the top-level {@code max_damage}), 0 when the item is not damageable. */
    public static int maxDamageOf(String json) {
        JsonObject obj = object(json);
        return obj.has(MAX_DAMAGE) ? obj.get(MAX_DAMAGE).getAsInt() : 0;
    }

    /** The prototype's enchantment value, or null when the layer sent none (the item is not enchantable). */
    public static Integer enchantableOf(String json) {
        JsonObject obj = object(json);
        return obj.has(ENCHANTABLE) ? obj.get(ENCHANTABLE).getAsInt() : null;
    }

    /**
     * The enchantment value to set on a Paper item meta: the prototype's {@code enchantable} when it is
     * above 0, otherwise 0 meaning "no component". Paper rejects {@code setEnchantable(0)}.
     */
    public static int enchantableComponentOf(String json) {
        Integer value = enchantableOf(json);
        return value == null || value <= 0 ? 0 : value;
    }

    /** The enchantments the stack carries: id to level, from {@code minecraft:enchantments.levels}. */
    public static Map<String, Integer> enchantmentsOf(String json) {
        Map<String, Integer> out = new LinkedHashMap<>();
        JsonObject comps = components(object(json));
        if (comps == null || !comps.has(ENCHANTMENTS) || !comps.get(ENCHANTMENTS).isJsonObject()) {
            return out;
        }
        JsonObject component = comps.getAsJsonObject(ENCHANTMENTS);
        if (component.has("levels") && component.get("levels").isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : component.getAsJsonObject("levels").entrySet()) {
                out.put(e.getKey(), e.getValue().getAsInt());
            }
        }
        return out;
    }

    /** The stack JSON with its {@code minecraft:damage} set to {@code damage}; 0 removes the component. */
    public static String withDamage(String json, int damage) {
        JsonObject obj = object(json);
        JsonObject comps = components(obj);
        if (damage <= 0) {
            if (comps != null) {
                comps.remove(DAMAGE);
                if (comps.size() == 0) {
                    obj.remove("components");
                }
            }
            return obj.toString();
        }
        if (comps == null) {
            comps = new JsonObject();
            obj.add("components", comps);
        }
        comps.addProperty(DAMAGE, damage);
        return obj.toString();
    }

    /** The stack JSON without the prototype keys the layer's codec would not use (what Paper keeps is the layer's own data). */
    public static String stripPrototype(String json) {
        JsonObject obj = object(json);
        if (!obj.has(MAX_DAMAGE) && !obj.has(ENCHANTABLE) && !obj.has(PROTOTYPE)) {
            return json;
        }
        obj.remove(MAX_DAMAGE);
        obj.remove(ENCHANTABLE);
        obj.remove(PROTOTYPE);
        return obj.toString();
    }

    /** The stack's prototype object (the 1.21.1 values for the carrier's components), or null when the layer sent none. */
    public static JsonObject prototypeOf(String json) {
        JsonObject obj = object(json);
        return obj.has(PROTOTYPE) && obj.get(PROTOTYPE).isJsonObject() ? obj.getAsJsonObject(PROTOTYPE) : null;
    }

    /**
     * One stack's JSON parsed once: the accessors read the same values as the static methods above, so
     * {@code LiveBridge.toPaper} parses a modded stack a single time instead of once per field.
     */
    public static final class Parsed {
        private final String json;
        private final JsonObject obj;

        Parsed(String json) {
            this.json = json;
            this.obj = object(json);
        }

        /** Same as {@link LayerStackData#damageOf}. */
        public int damage() {
            JsonObject comps = components(obj);
            return comps != null && comps.has(DAMAGE) ? comps.get(DAMAGE).getAsInt() : 0;
        }

        /** Same as {@link LayerStackData#maxDamageOf}. */
        public int maxDamage() {
            return obj.has(MAX_DAMAGE) ? obj.get(MAX_DAMAGE).getAsInt() : 0;
        }

        /** Same as {@link LayerStackData#enchantableComponentOf}. */
        public int enchantableComponent() {
            Integer value = obj.has(ENCHANTABLE) ? obj.get(ENCHANTABLE).getAsInt() : null;
            return value == null || value <= 0 ? 0 : value;
        }

        /** Same as {@link LayerStackData#enchantmentsOf}. */
        public Map<String, Integer> enchantments() {
            Map<String, Integer> out = new LinkedHashMap<>();
            JsonObject comps = components(obj);
            if (comps == null || !comps.has(ENCHANTMENTS) || !comps.get(ENCHANTMENTS).isJsonObject()) {
                return out;
            }
            JsonObject component = comps.getAsJsonObject(ENCHANTMENTS);
            if (component.has("levels") && component.get("levels").isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : component.getAsJsonObject("levels").entrySet()) {
                    out.put(e.getKey(), e.getValue().getAsInt());
                }
            }
            return out;
        }

        /**
         * Same as {@link LayerStackData#stripPrototype}. Re-parses before removing keys, so the parsed view
         * stays intact for the other accessors.
         */
        public String stripped() {
            if (!obj.has(MAX_DAMAGE) && !obj.has(ENCHANTABLE) && !obj.has(PROTOTYPE)) {
                return json;
            }
            JsonObject copy = object(json);
            copy.remove(MAX_DAMAGE);
            copy.remove(ENCHANTABLE);
            copy.remove(PROTOTYPE);
            return copy.toString();
        }
    }

    /** Parses a stack's JSON once for the {@link Parsed} accessors. */
    public static Parsed parse(String json) {
        return new Parsed(json);
    }

    // ---- selftest ----

    private static int check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        return ok ? 0 : 1;
    }

    /** Stack JSON as the layer sends it: bare, damaged, enchanted, prototype-carrying, and not an object. */
    static final String[] CORPUS = {
        "{\"id\":\"create:cardboard_sword\",\"count\":1,\"components\":{\"minecraft:damage\":7},\"max_damage\":59}",
        "{\"id\":\"a:b\",\"count\":1}",
        "{\"id\":\"create:cardboard_sword\",\"count\":1,\"components\":{\"minecraft:enchantments\":"
            + "{\"levels\":{\"create:capacity\":2,\"minecraft:sharpness\":3}}},\"enchantable\":15}",
        "{\"id\":\"create:brass_gear\",\"count\":3,\"max_damage\":250,\"enchantable\":0,"
            + "\"prototype\":{\"components\":{\"minecraft:food\":{\"nutrition\":4}}},"
            + "\"components\":{\"minecraft:damage\":12,\"minecraft:enchantments\":{\"levels\":{\"minecraft:sharpness\":3}}}}",
    };

    /** The toPaper-style read set, the old per-field parses against one parse: {@code LayerStackData --selftest --bench}. */
    private static void bench() {
        int sink = 0;
        String json = CORPUS[3];
        int n = 1_000_000;
        for (int w = 0; w < 200_000; w++) {
            sink += oldReads(json);
            sink += newReads(json);
        }
        long t0 = System.nanoTime();
        for (int i = 0; i < n; i++) {
            sink += oldReads(json);
        }
        long t1 = System.nanoTime();
        for (int i = 0; i < n; i++) {
            sink += newReads(json);
        }
        long t2 = System.nanoTime();
        System.out.printf("bench per modded stack: per-field parses %.0f ns, parse-once %.0f ns (sink %d)%n",
                (t1 - t0) / (double) n, (t2 - t1) / (double) n, sink);
    }

    private static int oldReads(String json) {
        return maxDamageOf(json) + damageOf(json) + enchantmentsOf(json).size() + enchantableComponentOf(json)
                + stripPrototype(json).length();
    }

    private static int newReads(String json) {
        Parsed p = parse(json);
        return p.maxDamage() + p.damage() + p.enchantments().size() + p.enchantableComponent() + p.stripped().length();
    }

    /** {@code LayerStackData --selftest}. */
    public static void main(String[] args) {
        int bad = 0;
        String pick = "{\"id\":\"create:cardboard_sword\",\"count\":1,\"components\":{\"minecraft:damage\":7},\"max_damage\":59}";
        bad += check(damageOf(pick) == 7, "the damage component reads as the layer's damage");
        bad += check(maxDamageOf(pick) == 59, "the prototype max reads from the top-level key");
        bad += check(damageOf("{\"id\":\"create:wrench\",\"count\":1}") == 0, "no components: damage 0");
        bad += check(maxDamageOf("{\"id\":\"create:wrench\",\"count\":1}") == 0, "no max_damage key: not damageable");
        bad += check(enchantableOf("{\"id\":\"x:y\",\"count\":1}") == null, "no enchantable key: not enchantable");
        bad += check(enchantableOf("{\"id\":\"x:y\",\"count\":1,\"enchantable\":14}") == 14, "enchantable reads its value");
        String hurt = withDamage(pick, 8);
        bad += check(damageOf(hurt) == 8 && maxDamageOf(hurt) == 59, "withDamage sets the damage and keeps the max");
        String healed = withDamage(hurt, 0);
        bad += check(damageOf(healed) == 0 && !healed.contains("minecraft:damage"), "damage 0 drops the component");
        bad += check(!withDamage("{\"id\":\"a:b\",\"count\":1}", 0).contains("components"),
                "damage 0 on a bare stack adds no components");
        String stripped = stripPrototype(pick);
        bad += check(!stripped.contains("max_damage") && damageOf(stripped) == 7, "stripPrototype drops max_damage, keeps damage");
        bad += check(stripPrototype("{\"id\":\"a:b\",\"count\":1}").equals("{\"id\":\"a:b\",\"count\":1}"),
                "stripPrototype leaves a bare stack as it is");
        String enchanted = "{\"id\":\"create:cardboard_sword\",\"count\":1,\"components\":{\"minecraft:enchantments\":"
                + "{\"levels\":{\"create:capacity\":2,\"minecraft:sharpness\":3}}},\"enchantable\":15}";
        Map<String, Integer> levels = enchantmentsOf(enchanted);
        bad += check(levels.size() == 2 && levels.get("create:capacity") == 2 && levels.get("minecraft:sharpness") == 3,
                "enchantmentsOf reads id to level");
        bad += check(enchantmentsOf(pick).isEmpty(), "no enchantments component: empty map");
        bad += check(enchantableOf(enchanted) == 15, "enchantable beside enchantments");
        bad += check(damageOf("{\"id\":\"a:b\",\"count\":1,\"components\":{}}") == 0, "an empty components object: damage 0");
        bad += check(enchantableComponentOf("{\"id\":\"x:y\",\"count\":1,\"enchantable\":0}") == 0,
                "enchantable 0 is no component (toPaper must not call setEnchantable(0))");
        bad += check(enchantableComponentOf("{\"id\":\"x:y\",\"count\":1,\"enchantable\":-3}") == 0,
                "negative enchantable is no component");
        bad += check(enchantableComponentOf("{\"id\":\"x:y\",\"count\":1}") == 0, "absent enchantable is no component");
        bad += check(enchantableComponentOf("{\"id\":\"x:y\",\"count\":1,\"enchantable\":9}") == 9,
                "positive enchantable is set");
        // The parse-once view must read exactly what the static methods read, on every corpus stack.
        for (String corpus : CORPUS) {
            LayerStackData.Parsed p = parse(corpus);
            bad += check(p.damage() == damageOf(corpus) && p.maxDamage() == maxDamageOf(corpus)
                    && p.enchantableComponent() == enchantableComponentOf(corpus)
                    && p.enchantments().equals(enchantmentsOf(corpus)) && p.stripped().equals(stripPrototype(corpus)),
                    "Parsed equals the static methods: " + corpus);
        }
        if (java.util.Arrays.asList(args).contains("--bench")) {
            bench();
        }
        System.out.println(bad == 0 ? "LayerStackData selftest: ALL PASS" : "LayerStackData selftest: " + bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }
}
