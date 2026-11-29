#!/usr/bin/env python3
"""Generate census-driven parity scenarios (families: place-break, interact, item-use, craft).

Usage: python3 -I gen_census.py [--census DIR] [--mods DIR] [--out DIR]
                                [--craft-per-mod N] [--families place-break,interact,item-use,craft]

Inputs (census directory, from the census builder):
  blocks.csv, items.csv, menus.csv, recipes.csv
Inputs (mods directory, read-only): the mod jars. The census CSV keeps the recipe ingredient list
but loses the pattern-key mapping (which character is which item), so shaped recipes are read from
the jar's recipe JSON (data/<ns>/recipe/<path>.json). Only the crafting family needs the jars.

Output: OUT/<family>/<id>.json, one scenario per file (the family directory is rebuilt on each run),
and OUT/_skipped.csv (family, source, reason) for everything the census gave but no scenario was made.

Families and ids (all scenarios use the runner's standard reset prelude: survival, cleared inventory,
platform rebuilt, player at 308 121 308; every scenario also refills its own target cell):
  place-break  pb-<ns>-<name>   give the block item (+ tool from the census tool tag and tier),
               place it at 308 121 311, observe block, break, collect, observe block + inventory.
  interact     ia-<menu>--<ns>-<name>   place the menu block at 308 121 310, interact, observe screen, close.
               Only menus.csv rows with opener_kind=block (item openers are not in this family).
  item-use     fu-<ns>-<name>   food (MODDED_FOOD, from the jar bytecode): food_to 18, use_item hold 2 s,
               observe player and inventory.
  tool         tl-<ns>-<name>   modded tools with a real tool class (MODDED_TOOLS, from the jar bytecode):
               a vanilla block for the tool kind is set at 308 121 311, the tool is selected, the block and the
               inventory (with durability) are observed, the block is broken and collected, observe again.
  craft        cr-<ns>-<recipe>  crafting_shaped only; sample evenly spaced from the feasible recipes of each
               mod (default 20 per mod). Crafting table placed, interact, ingredients click_slot'ed into grid
               cells (left-pick the hotbar stack, right-click one cell per item), observe screen (result).

Assumptions (recorded in each scenario's notes): `give` fills hotbar slots 0,1,2... in setup order
when the inventory is empty (vanilla behaviour; modded `give` on OURS is translated to /cim give,
not verified here). A mismatch shows up in the first observe inventory step of craft scenarios.
"""
import argparse
import csv
import glob
import io
import json
import os
import re
import sys
import zipfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from census_validate import runpy_schema, validate_scenario  # noqa: E402  (run.py schema, see census_validate.py)

HERE = os.path.dirname(os.path.abspath(__file__))
FAMILIES = ("place-break", "interact", "item-use", "craft", "tool")
# Extension families (--ext): generic from census rows and recipe rows, no per-mod lists. Output goes to
# scenarios/census-ext (not committed as JSON; the index is committed instead).
EXT_FAMILIES = ("use", "smelt", "shapeless", "armor", "bow", "tool-name")
ALL_FAMILIES = FAMILIES + EXT_FAMILIES
EXT_OUT = os.path.join("scenarios", "census-ext")

STAND = [308.5, 121, 308.5]       # player stands here (facing +z)
PB_POS = [308, 121, 311]          # place-break target, 3 blocks in front of the player
MENU_POS = [308, 121, 310]        # interact / craft target
TOOL_TAGS = ("pickaxe", "axe", "shovel", "hoe")
TECH_RE = re.compile(r"controller|liquid|_fluid$|void|moving_piston|virtual|debug|_tile$|structure_block|jigsaw|^air$")
SAFE_RE = re.compile(r"[^a-z0-9_.-]")

# Modded food, decided from the jar bytecode (NOT from the census name guess, which picked non-food such
# as create:steam_engine and missed create:sweet_roll). Evidence: create-1.21.1-6.0.10 AllItems.class. Every
# food item's registration calls Item$Properties.food(FoodProperties) inside a properties lambda
# (lambda$static$N). The item is the ldc name string that precedes that lambda's invokedynamic in <clinit>
# (static {}), with only the registrate item(...)/tag(...) calls between them. Method: javap -c -v on the
# class, bootstrap-method table for lambda targets, scan of static {} in order (scratch/censusgen2/map2.py).
# Nutrition/saturation are the FoodProperties$Builder constants of the same lambda.
# Scan coverage: only create has FoodProperties / world/food references (7 classes; the 5 food() calls
# are all in AllItems). biomesoplenty, dynamictrees and the other jars reference no world/food class and
# no DataComponents.FOOD/CONSUMABLE, so they have no food items. create:blaze_cake, create:chocolate_bucket,
# create:pulp and the dynamictrees seeds/branches are census is_food=guess but have no food() call.
MODDED_FOOD = {
    "create:bar_of_chocolate": "AllItems lambda$static$1: nutrition 6, saturation 0.3",
    "create:sweet_roll": "AllItems lambda$static$2: nutrition 6, saturation 0.8 (census said is_food=no)",
    "create:chocolate_glazed_berries": "AllItems lambda$static$3: nutrition 7, saturation 0.8",
    "create:honeyed_apple": "AllItems lambda$static$4: nutrition 8, saturation 0.8",
    "create:builders_tea": "AllItems lambda$static$6: nutrition 16, saturation 0.6, alwaysEdible, effect, stacksTo 16",
}

# Modded tools with a real tool class, from the jar bytecode. The census is_tool flag is not used: it
# misses classes such as create:cardboard_sword (census is_tool=no, is_weapon=guess).
# Evidence: CardboardSwordItem.class extends net/minecraft/world/item/SwordItem (invokespecial SwordItem.<init>
# with Tier AllToolMaterials.CARDBOARD); registered as AllItems.CARDBOARD_SWORD (ldc "cardboard_sword").
# AllToolMaterials.CARDBOARD has uses=0 (the durability constant), so the tool may not be damageable at all.
# The scan (javap of every class referencing PickaxeItem/AxeItem/ShovelItem/HoeItem/SwordItem/DiggerItem/
# TieredItem/component/Tool/DataComponents.TOOL) found no other tool classes: AxeItem/ShovelItem only in
# GlitchCore BlockHelper and Create LogStrippingFakeRecipes/LitBlazeBurnerBlock (not items), HoeItem only in
# BOP ModVanillaCompat (not an item), no digger or tool component anywhere else.
MODDED_TOOLS = {
    "create:cardboard_sword": {"kind": "sword", "evidence": "CardboardSwordItem extends SwordItem, tier CARDBOARD (uses 0)"},
}
# Vanilla block broken by each tool kind (vanilla tool-tag fit): stone for a pickaxe, log for an axe, dirt for
# a shovel, hay bale for a hoe, grass for a sword (a sword is not a digger: short grass has hardness 0).
TOOL_BREAK = {
    "pickaxe": "minecraft:stone",
    "axe": "minecraft:oak_log",
    "shovel": "minecraft:dirt",
    "hoe": "minecraft:hay_block",
    "sword": "minecraft:short_grass",
}


def safe(text):
    return SAFE_RE.sub("_", text.lower().replace("/", "_"))


def ns_name(full_id):
    ns, _, name = full_id.partition(":")
    return ns, name


# ------------------------------------------------------------------ census input

class Census(object):
    """Census rows keyed by full id ('ns:name'). Built from CSV directories, or from rows (tests)."""

    def __init__(self, blocks, items, menus, recipes, entities=None):
        self.blocks = {r["full_id"]: r for r in blocks}
        self.items = {r["full_id"]: r for r in items}
        self.menus = list(menus)
        self.recipes = list(recipes)
        self.entities = {r["full_id"]: r for r in (entities or [])}

    def registered_id(self, full_id):
        """A vanilla id (not checked against a dump), or a census item/block that is in the server registry."""
        if full_id.startswith("minecraft:"):
            return True
        for table in (self.items, self.blocks):
            row = table.get(full_id)
            if row is not None and row["in_server_registry"] == "yes":
                return True
        return False

    @classmethod
    def from_dir(cls, root):
        def rd(name):
            with io.open(os.path.join(root, name), encoding="utf-8", newline="") as f:
                return list(csv.DictReader(f))
        ents = rd("entities.csv") if os.path.isfile(os.path.join(root, "entities.csv")) else []
        return cls(rd("blocks.csv"), rd("items.csv"), rd("menus.csv"), rd("recipes.csv"), ents)

    def registered_item(self, full_id):
        """A vanilla id, or a census item that is in the server registry."""
        if full_id.startswith("minecraft:"):
            return True
        row = self.items.get(full_id)
        return row is not None and row["in_server_registry"] == "yes"


class JarRecipes(object):
    """Recipe JSON by recipe id, read from the mod jars (stdlib zipfile, nothing extracted)."""

    def __init__(self, mods_dir):
        self.index = {}
        for jar in sorted(glob.glob(os.path.join(mods_dir, "*.jar"))):
            try:
                names = zipfile.ZipFile(jar).namelist()
            except (OSError, zipfile.BadZipFile):
                continue
            for n in names:
                m = re.match(r"^data/([^/]+)/recipe/(.+)\.json$", n)
                if m:
                    self.index.setdefault("%s:%s" % (m.group(1), m.group(2)), (jar, n))

    def __call__(self, recipe_id):
        if recipe_id not in self.index:
            return None
        jar, member = self.index[recipe_id]
        with zipfile.ZipFile(jar) as z:
            return json.loads(z.read(member).decode("utf-8"))


# ------------------------------------------------------------------ family rules

def technical_reason(census, full_id):
    """Why a block item must not get a place-break scenario, or '' when it is placeable and testable."""
    item = census.items.get(full_id)
    if item is None:
        return "no item row in census"
    if item["in_server_registry"] != "yes":
        return "not in server registry (unobtainable)"
    if item["block_item"] != "yes":
        return "no block item (not placeable)"
    block = census.blocks.get(full_id)
    if block is None:
        return "no block row in census"
    if block["in_server_registry"] != "yes" or block["has_blockstate"] != "yes":
        return "block not registered or no blockstate (technical)"
    if block["category"] == "fluid":
        return "fluid block (not placeable by hand)"
    if TECH_RE.search(block["id"]):
        return "technical name (%s)" % block["id"]
    return ""


def break_tool(block):
    """(tool item or None, note). Tool from the census tool tag, tier from requires_tool."""
    tag = block["tool_tag"]
    if tag not in TOOL_TAGS:
        return None, "bare hand (tool_tag=%s)" % (tag or "-")
    tier = {"yes:iron": "iron", "yes:stone": "stone"}.get(block["requires_tool"], "wooden")
    return "minecraft:%s_%s" % (tier, tag), "tool %s_%s (requires_tool=%s)" % (tier, tag, block["requires_tool"])


def gen_place_break(census, full_id):
    block = census.blocks[full_id]
    tool, tool_note = break_tool(block)
    sid = "pb-" + safe("%s-%s" % ns_name(full_id))
    setup = ["fill 308 120 311 308 120 311 minecraft:stone",
             "setblock 308 121 311 minecraft:air",
             "give {player} %s 1" % full_id]
    steps = [{"do": "tp", "pos": list(STAND), "yaw": 0.0, "pitch": 0.0},
             {"do": "select", "item": full_id},
             {"do": "place", "pos": list(PB_POS)},
             {"observe": "block", "pos": list(PB_POS)}]
    if tool:
        setup.append("give {player} %s 1" % tool)
        steps.append({"do": "select", "item": tool})
    steps += [{"do": "break", "pos": list(PB_POS), "timeout": 20},
              {"do": "collect", "pos": list(PB_POS)},
              {"observe": "block", "pos": list(PB_POS)},
              {"observe": "inventory"}]
    notes = "census %s: loot=%s, category=%s, %s. Break from 3 blocks, then collect the drops." % (
        full_id, block["loot_drops"] or "-", block["category"], tool_note)
    if block["has_loot_table"] == "no":
        notes += " Census: no loot table (expect no drop)."
    return sid, {"id": sid, "notes": notes, "setup": setup, "steps": steps}


def menu_openers(census, menu):
    """Block opener ids for a menus.csv row. Expands '(and the other *_<color>)' notes to all matching blocks."""
    opener = menu["opener_id"]
    if "(and the other" not in menu["note"] and "(and the other" not in opener:
        return [opener.split(" ")[0]]
    base = opener.split(" ")[0]
    ns, name = ns_name(base)
    suffix = "_" + name.rsplit("_", 1)[-1]
    return sorted(k for k in census.blocks if k.startswith(ns + ":") and k.endswith(suffix))


def gen_interact(census, menu, opener):
    ns, name = ns_name(opener)
    sid = "ia-%s--%s" % (safe(menu["menu_id"]), safe("%s-%s" % (ns, name)))
    setup = ["fill 308 120 310 308 120 310 minecraft:stone",
             "setblock 308 121 310 minecraft:air",
             "give {player} %s 1" % opener]
    steps = [{"do": "tp", "pos": list(STAND), "yaw": 0.0, "pitch": 0.0},
             {"do": "select", "item": opener},
             {"do": "place", "pos": list(MENU_POS)},
             {"observe": "block", "pos": list(MENU_POS)},
             {"do": "interact", "pos": list(MENU_POS)},
             {"observe": "screen"},
             {"do": "close"}]
    notes = "menus.csv menu '%s' (confidence %s, %s). Opener block %s placed and right-clicked." % (
        menu["menu_id"], menu["confidence"] or "-", menu["source"] or "-", opener)
    return sid, {"id": sid, "notes": notes, "setup": setup, "steps": steps}


def is_food_candidate(item):
    """(ok, reason). A food is a MODDED_FOOD entry (jar bytecode) or a census is_food=yes row. A census guess
    alone is not enough: the guess picked non-food items."""
    fid = item["full_id"]
    if "/" in fid:
        return False, "path-like id (not a registry item)"
    if item["in_server_registry"] != "yes":
        return False, "not in server registry (unobtainable)"
    if fid in MODDED_FOOD:
        return True, ""
    if item["is_food"] == "yes":
        return True, ""
    return False, "census is_food=%s not confirmed by jar bytecode (no Item$Properties.food call)" % item["is_food"]


def gen_food(item):
    fid = item["full_id"]
    sid = "fu-" + safe("%s-%s" % ns_name(fid))
    flag = "food evidence: " + MODDED_FOOD[fid] if fid in MODDED_FOOD else "census is_food=yes"
    sc = {
        "id": sid,
        "notes": "%s. Health restored to 20 first (instant_health), food_to 18 (needs food >= 18 at start: "
                 "food only rises by eating, so earlier scenarios leave it at >= 18), then one bite/drink with a 2 s hold, "
                 "observe food and saturation." % flag,
        "setup": ["effect give {player} minecraft:instant_health 1 10", "give {player} %s 1" % fid],
        "steps": [{"do": "food_to", "value": 18, "max_ticks": 1200},
                  {"observe": "player"},
                  {"do": "select", "item": fid},
                  {"do": "use_item", "hold": 2.0},
                  {"do": "wait", "ticks": 40},
                  {"observe": "player"},
                  {"observe": "inventory"}],
    }
    return sid, sc


def gen_tool(census, full_id, spec):
    """-> (sid, scenario, reason). Tool kind -> vanilla block to break, the modded tool is the only breaker."""
    item = census.items.get(full_id)
    if item is None:
        return None, None, "not in census"
    if item["in_server_registry"] != "yes":
        return None, None, "not in server registry (unobtainable)"
    block = TOOL_BREAK.get(spec["kind"])
    if block is None:
        return None, None, "no vanilla block for tool kind %s" % spec["kind"]
    sid = "tl-" + safe("%s-%s" % ns_name(full_id))
    setup = ["fill 308 120 311 308 120 311 minecraft:stone",
             "setblock 308 121 311 %s" % block,
             "give {player} %s 1" % full_id]
    steps = [{"do": "tp", "pos": list(STAND), "yaw": 0.0, "pitch": 0.0},
             {"do": "select", "item": full_id},
             {"observe": "block", "pos": list(PB_POS)},
             {"observe": "inventory"},
             {"do": "break", "pos": list(PB_POS), "timeout": 20},
             {"do": "collect", "pos": list(PB_POS)},
             {"observe": "block", "pos": list(PB_POS)},
             {"observe": "inventory"}]
    notes = ("tool %s (%s, %s): breaks %s. Inventory is observed before and after the break, so the durability "
             "delta (per stack damage / max_damage in the record's durability field) is the tool's wear. "
             "Expected from vanilla rules, not verified: a sword does 2 damage only on blocks with destroy speed "
             "> 0, and short grass has destroy speed 0, so no wear is expected. The census tool flag is no. "
             "If the tool is not damageable (CARDBOARD uses 0), no damage field is expected at all." % (
                 full_id, spec["kind"], spec["evidence"], block))
    return sid, {"id": sid, "notes": notes, "setup": setup, "steps": steps}, ""


def parse_shaped(census, rec):
    """Shaped recipe JSON (1.21.1 layout) -> (ingredients, result_item, result_count, reason).
    ingredients: list of (item, [grid cell indices 0..8]) in pattern order. reason non-empty on failure."""
    if rec.get("type") != "minecraft:crafting_shaped":
        return None, None, 0, "not crafting_shaped (%s)" % rec.get("type")
    pattern = rec.get("pattern") or []
    if not pattern or len(pattern) > 3 or any(len(row) > 3 for row in pattern):
        return None, None, 0, "pattern empty or larger than 3x3"
    key = rec.get("key") or {}
    resolved = {}
    for ch, spec in key.items():
        alts = spec if isinstance(spec, list) else [spec]
        choice = None
        for alt in alts:
            if isinstance(alt, dict) and isinstance(alt.get("item"), str):
                cand = alt["item"]
                if census.registered_item(cand):
                    choice = cand
                    break
        if choice is None:
            return None, None, 0, "key %r has no registry item (tag or unknown)" % ch
        resolved[ch] = choice
    order, cells = [], {}
    for r, row in enumerate(pattern):
        for j, ch in enumerate(row):
            if ch == " ":
                continue
            if ch not in resolved:
                return None, None, 0, "pattern char %r missing from key" % ch
            item = resolved[ch]
            if item not in cells:
                order.append(item)
                cells[item] = []
            cells[item].append(r * 3 + j)
    result = rec.get("result") or {}
    result_item = result.get("item") or result.get("id")
    if not isinstance(result_item, str) or not census.registered_item(result_item):
        return None, None, 0, "result not a registry item"
    if any(i == "minecraft:crafting_table" for i in order):
        return None, None, 0, "uses crafting_table as an ingredient"
    if len(order) > 8:
        return None, None, 0, "more than 8 distinct ingredients"
    return [(i, cells[i]) for i in order], result_item, int(result.get("count", 1)), ""


def gen_craft(census, recipe, rec_json):
    rid = recipe["recipe_id"]
    ingr, result_item, count, reason = parse_shaped(census, rec_json) if rec_json else (None, None, 0, "recipe json not in mods")
    if reason:
        return None, reason
    sid = "cr-" + safe("%s-%s" % ns_name(rid))
    lines = ", ".join("%s x%d (cells %s)" % (i, len(c), c) for i, c in ingr)
    setup = ["fill 308 120 310 308 120 310 minecraft:stone",
             "setblock 308 121 310 minecraft:air"]
    for item, cells in ingr:
        setup.append("give {player} %s %d" % (item, len(cells)))
    setup.append("give {player} minecraft:crafting_table 1")
    steps = [{"observe": "inventory"},
             {"do": "tp", "pos": list(STAND), "yaw": 0.0, "pitch": 0.0},
             {"do": "place", "pos": list(MENU_POS), "item": "minecraft:crafting_table"},
             {"do": "interact", "pos": list(MENU_POS)},
             {"observe": "screen"}]
    for k, (item, cells) in enumerate(ingr):
        steps.append({"do": "click_slot", "in": "crafting", "slot": "hotbar:%d" % k, "mode": "left"})
        for c in cells:
            steps.append({"do": "click_slot", "in": "crafting", "slot": "grid:%d" % c, "mode": "right"})
    steps += [{"observe": "screen"}, {"do": "close"}]
    notes = "recipe %s (shaped, result %s x%d). Ingredients from the mod jar recipe key: %s. Give order = hotbar order " \
            "(hotbar:%s). Observe screen shows the result slot." % (
                rid, result_item, count, lines, ",".join(str(k) for k in range(len(ingr))))
    return sid, {"id": sid, "notes": notes, "setup": setup, "steps": steps}


def sample_even(items, n):
    if n <= 0 or not items:
        return []
    if len(items) <= n:
        return list(items)
    if n == 1:
        return [items[0]]
    return [items[round(i * (len(items) - 1) / float(n - 1))] for i in range(n)]


# ------------------------------------------------------------------ extension families (--ext)

SMELT_FURNACE = {  # recipe type -> (vanilla furnace block item, ticks to wait for the output)
    "minecraft:smelting": ("minecraft:furnace", 200),
    "minecraft:blasting": ("minecraft:blast_furnace", 100),
    "minecraft:smoking": ("minecraft:smoker", 100),
}
ARMOR_SUFFIX = ("helmet", "chestplate", "leggings", "boots")
TOOL_SUFFIX = ("pickaxe", "axe", "shovel", "hoe", "sword")
ID_RE = re.compile(r"(?<![A-Za-z0-9_:])([a-z0-9_.-]+):([a-z0-9_./-]+)")
# Block family by name (grouping for the coverage table, not a gate): first matching token wins, else category.
FAMILY_NAME_RULES = (
    ("trapdoor", ("_trapdoor",)), ("slab", ("_slab",)), ("stairs", ("_stairs",)), ("fence_gate", ("_fence_gate",)),
    ("fence", ("_fence",)), ("wall", ("_wall",)), ("door", ("_door",)), ("button", ("_button",)),
    ("pressure_plate", ("_pressure_plate",)), ("sapling", ("_sapling",)), ("seed", ("_seed",)),
    ("crop", ("wheat", "carrot", "potato", "beetroot", "_crop")),
    ("container", ("chest", "barrel", "shulker", "drawer", "vault", "toolbox", "crate", "_box")),
    ("log", ("_log", "_wood", "_stem", "_hyphae")), ("leaves", ("_leaves",)), ("planks", ("_planks",)),
)


def block_family(block):
    name = block["id"]
    for fam, toks in FAMILY_NAME_RULES:
        if any(t in name for t in toks):
            return fam
    return block["category"] or "other"


def norm_id(text):
    """Census ids are ns:id; a bare vanilla id (no colon) is minecraft:<id>. A #tag stays as it is (never registered)."""
    if not text or text.startswith("#") or ":" in text:
        return text
    return "minecraft:" + text


def parse_result(text):
    """recipes.csv result 'ns:id x<count>' -> (item, count)."""
    m = re.match(r"^(.+?)x(\d+)$", text or "")
    if m:
        return norm_id(m.group(1)), int(m.group(2))
    return norm_id(text or ""), 1


def id_base(full_id):
    return full_id.split("[")[0]


def strings_of(obj):
    if isinstance(obj, str):
        yield obj
    elif isinstance(obj, dict):
        for v in obj.values():
            for x in strings_of(v):
                yield x
    elif isinstance(obj, list):
        for v in obj:
            for x in strings_of(v):
                yield x


def scenario_ids(sc):
    """Namespaced ids a scenario mentions in setup and steps (not in its notes)."""
    found = set()
    for part in (sc.get("setup", []), sc.get("steps", [])):
        for s in strings_of(part):
            for m in ID_RE.finditer(s):
                found.add(m.group(1) + ":" + m.group(2))
    return found


def registry_problems(sc, census):
    """Ids the scenario gives, places, fills or selects that are neither vanilla nor in the registry dump."""
    ids = []
    for s in sc["setup"]:
        p = s.split()
        if p[0] == "give" and len(p) >= 3:
            ids.append(p[2])
        elif p[0] == "setblock" and len(p) >= 5:
            ids.append(p[4])
        elif p[0] == "fill" and len(p) >= 8:
            ids.append(p[7])
    for step in sc["steps"]:
        if isinstance(step, dict) and "item" in step:
            ids.append(step["item"])
    return sorted(set(i for i in (id_base(x) for x in ids) if not census.registered_id(i)))


def gen_use(census, full_id):
    block = census.blocks[full_id]
    sid = "us-" + safe("%s-%s" % ns_name(full_id))
    setup = ["fill 308 120 310 308 120 310 minecraft:stone",
             "setblock 308 121 310 minecraft:air",
             "give {player} %s 1" % full_id]
    steps = [{"do": "tp", "pos": list(STAND), "yaw": 0.0, "pitch": 0.0},
             {"do": "select", "item": full_id},
             {"do": "place", "pos": list(MENU_POS)},
             {"observe": "block", "pos": list(MENU_POS)},
             {"do": "interact", "pos": list(MENU_POS)},
             {"observe": "block", "pos": list(MENU_POS)},
             {"observe": "screen"},
             {"do": "close"}]
    notes = ("use on block %s (family %s by name, category %s). Placed at 308 121 310, observed, one right-click, "
             "observed again, then the screen (a container or menu opens here) and close. Expected effect not "
             "verified: a toggle (door, lever, button) changes the block state in the second observe."
             % (full_id, block_family(block), block["category"]))
    return sid, {"id": sid, "notes": notes, "setup": setup, "steps": steps}


def gen_smelt(census, rec):
    """-> (sid, scenario, reason). One-ingredient smelting/blasting/smoking recipe in its vanilla furnace block."""
    furnace, ticks = SMELT_FURNACE[rec["type"]]
    ingr_ids = [norm_id(x) for x in (rec["ingredients"] or "").split("+") if x]
    if len(ingr_ids) != 1:
        return None, None, "%d ingredients (one needed)" % len(ingr_ids)
    ingr = ingr_ids[0]
    if not census.registered_item(ingr):
        return None, None, "ingredient %s not a registry item (tag or unknown)" % ingr
    out_item, out_n = parse_result(rec["result"])
    if not census.registered_item(out_item):
        return None, None, "result %s not a registry item" % out_item
    sid = "sm-" + safe("%s-%s" % ns_name(rec["recipe_id"]))
    setup = ["fill 308 120 310 308 120 310 minecraft:stone",
             "setblock 308 121 310 minecraft:air",
             "give {player} %s 1" % ingr,
             "give {player} minecraft:coal 2",
             "give {player} %s 1" % furnace]
    steps = [{"do": "tp", "pos": list(STAND), "yaw": 0.0, "pitch": 0.0},
             {"do": "place", "pos": list(MENU_POS), "item": furnace},
             {"do": "interact", "pos": list(MENU_POS)},
             {"observe": "screen"},
             {"do": "click_slot", "in": "furnace", "slot": "hotbar:0", "mode": "left"},
             {"do": "click_slot", "in": "furnace", "slot": "input", "mode": "left"},
             {"do": "click_slot", "in": "furnace", "slot": "hotbar:1", "mode": "left"},
             {"do": "click_slot", "in": "furnace", "slot": "fuel", "mode": "left"},
             {"do": "wait", "ticks": ticks + 100},
             {"observe": "screen"},
             {"do": "close"}]
    notes = ("%s recipe %s: %s -> %s x%d in %s (wait %d ticks). Input in the input slot, 2 coal in the fuel slot. "
             "Observe screen shows the output slot. Furnace slot names and the hotbar:N pick are not verified."
             % (rec["type"], rec["recipe_id"], ingr, out_item, out_n, furnace, ticks + 100))
    return sid, {"id": sid, "notes": notes, "setup": setup, "steps": steps}, ""


def gen_grid_craft(rid, ingr, result_item, count, kind):
    """Crafting-table craft from (item, grid cells) pairs (shared by shapeless recipes)."""
    sid = "cr-" + safe("%s-%s" % ns_name(rid))
    lines = ", ".join("%s x%d (cells %s)" % (i, len(c), c) for i, c in ingr)
    setup = ["fill 308 120 310 308 120 310 minecraft:stone",
             "setblock 308 121 310 minecraft:air"]
    for item, cells in ingr:
        setup.append("give {player} %s %d" % (item, len(cells)))
    setup.append("give {player} minecraft:crafting_table 1")
    steps = [{"observe": "inventory"},
             {"do": "tp", "pos": list(STAND), "yaw": 0.0, "pitch": 0.0},
             {"do": "place", "pos": list(MENU_POS), "item": "minecraft:crafting_table"},
             {"do": "interact", "pos": list(MENU_POS)},
             {"observe": "screen"}]
    for k, (item, cells) in enumerate(ingr):
        steps.append({"do": "click_slot", "in": "crafting", "slot": "hotbar:%d" % k, "mode": "left"})
        for c in cells:
            steps.append({"do": "click_slot", "in": "crafting", "slot": "grid:%d" % c, "mode": "right"})
    steps += [{"observe": "screen"}, {"do": "close"}]
    notes = ("recipe %s (%s, result %s x%d). Ingredients from the census recipe row: %s. Give order = hotbar "
             "order. Observe screen shows the result slot." % (rid, kind, result_item, count, lines))
    return sid, {"id": sid, "notes": notes, "setup": setup, "steps": steps}


def gen_shapeless(census, rec):
    """-> (sid, scenario, reason). Shapeless recipe whose ingredients are all registry items, at most 9 cells."""
    parts = [norm_id(x) for x in (rec["ingredients"] or "").split("+") if x]
    if not parts or len(parts) > 9:
        return None, None, "%d ingredients (1..9 needed)" % len(parts)
    counts, order = {}, []
    for p in parts:
        if not census.registered_item(p):
            return None, None, "ingredient %s not a registry item (tag or unknown)" % p
        if p not in counts:
            counts[p] = 0
            order.append(p)
        counts[p] += 1
    result_item, count = parse_result(rec["result"])
    if not census.registered_item(result_item):
        return None, None, "result %s not a registry item" % result_item
    ingr, cell = [], 0
    for p in order:
        ingr.append((p, list(range(cell, cell + counts[p]))))
        cell += counts[p]
    sid, sc = gen_grid_craft(rec["recipe_id"], ingr, result_item, count, "shapeless")
    return sid, sc, ""


def gen_armor(full_id):
    sid = "ar-" + safe("%s-%s" % ns_name(full_id))
    setup = ["give {player} %s 1" % full_id]
    steps = [{"do": "tp", "pos": list(STAND), "yaw": 0.0, "pitch": 0.0},
             {"do": "select", "item": full_id},
             {"do": "use_item"},
             {"do": "wait", "ticks": 20},
             {"observe": "inventory"},
             {"observe": "player"}]
    notes = ("armor %s: right-click in the air equips it (vanilla armor rule, not verified for this item). "
             "Inventory and player observed after the equip." % full_id)
    return sid, {"id": sid, "notes": notes, "setup": setup, "steps": steps}


def gen_bow(full_id):
    sid = "bw-" + safe("%s-%s" % ns_name(full_id))
    setup = ["give {player} %s 1" % full_id, "give {player} minecraft:arrow 16"]
    steps = [{"do": "tp", "pos": list(STAND), "yaw": 0.0, "pitch": 0.0},
             {"do": "select", "item": full_id},
             {"do": "use_item", "hold": 1.0},
             {"do": "wait", "ticks": 20},
             {"observe": "inventory"}]
    notes = ("bow-type %s: draw for 1 s then release (vanilla bow rule, not verified). Arrow count in the "
             "inventory observe shows the shot." % full_id)
    return sid, {"id": sid, "notes": notes, "setup": setup, "steps": steps}


def is_armor_item(item):
    return item.get("is_armor") == "yes" or item["full_id"].endswith(tuple("_" + s for s in ARMOR_SUFFIX))


def is_bow_item(item):
    name = item["full_id"].split(":", 1)[-1]
    return name in ("bow", "crossbow") or name.endswith(("_bow", "_crossbow"))


def tool_suffix_kind(item):
    name = item["full_id"].split(":", 1)[-1]
    for kind in TOOL_SUFFIX:
        if name == kind or name.endswith("_" + kind):
            return kind
    return None


def generate_ext(census, families, out, skipped):
    """Extension families (census and recipe rows only, no jars). Fills out[fam] and skipped in place."""
    def add(fam, sid, sc):
        out[fam].append((sid, sc))

    if "use" in families:
        for full_id in sorted(census.items):
            if census.items[full_id]["block_item"] != "yes":
                continue
            why = technical_reason(census, full_id)
            if why:
                skipped.append(("use", full_id, why))
                continue
            sid, sc = gen_use(census, full_id)
            add("use", sid, sc)

    if "smelt" in families:
        for rec in sorted(census.recipes, key=lambda r: r["recipe_id"]):
            if rec["type"] not in SMELT_FURNACE:
                continue
            sid, sc, why = gen_smelt(census, rec)
            if why:
                skipped.append(("smelt", rec["recipe_id"], why))
                continue
            add("smelt", sid, sc)

    if "shapeless" in families:
        for rec in sorted(census.recipes, key=lambda r: r["recipe_id"]):
            if rec["type"] != "minecraft:crafting_shapeless":
                continue
            sid, sc, why = gen_shapeless(census, rec)
            if why:
                skipped.append(("shapeless", rec["recipe_id"], why))
                continue
            add("shapeless", sid, sc)

    if "armor" in families:
        for full_id in sorted(census.items):
            item = census.items[full_id]
            if item["in_server_registry"] != "yes" or item["block_item"] == "yes" or not is_armor_item(item):
                continue
            add("armor", *gen_armor(full_id))

    if "bow" in families:
        for full_id in sorted(census.items):
            item = census.items[full_id]
            if item["in_server_registry"] != "yes" or item["block_item"] == "yes" or not is_bow_item(item):
                continue
            add("bow", *gen_bow(full_id))

    if "tool-name" in families:
        for full_id in sorted(census.items):
            item = census.items[full_id]
            kind = tool_suffix_kind(item)
            if kind is None or full_id in MODDED_TOOLS or item["block_item"] == "yes":
                continue
            spec = {"kind": kind, "evidence": "name suffix _%s (guess, no bytecode check)" % kind}
            sid, sc, why = gen_tool(census, full_id, spec)
            if why:
                skipped.append(("tool-name", full_id, why))
                continue
            add("tool-name", sid, sc)
    return out, skipped


def scenario_files(paths):
    """Scenario JSON files: a directory is walked (names starting with _ skipped), a file is taken as is."""
    found = []
    for p in paths:
        if os.path.isdir(p):
            for root, _, files in os.walk(p):
                for f in files:
                    if f.endswith(".json") and not f.startswith("_"):
                        found.append(os.path.join(root, f))
        elif os.path.isfile(p):
            found.append(p)
    return sorted(found)


MOD_KEYWORDS = {"combat_roll": ("combat_roll", "combat roll")}  # mods with no census rows, matched in text


def coverage(census, paths):
    """Coverage of the census by the scenario files in paths.

    -> dict with 'mods' (per mod: registered and exercised counts for blocks, items, menus, entities, and the
    number of scenarios that mention the mod), 'families' (per scenario directory), 'block_families' (per block
    family, registered vs exercised). Exercised = a registry id that appears in a scenario's setup or steps."""
    files = scenario_files(paths)
    seen_ids, by_dir, scen_mods = set(), {}, {}
    census_ns = set(r["ns"] for r in list(census.blocks.values()) + list(census.items.values()))
    for f in files:
        with io.open(f, encoding="utf-8") as fh:
            sc = json.load(fh)
        ids = scenario_ids(sc)
        seen_ids |= ids
        text = " ".join(strings_of({"s": sc.get("setup", []), "t": sc.get("steps", [])})).lower()
        mods = set(i.split(":", 1)[0] for i in ids if i.split(":", 1)[0] in census_ns)
        for mod, words in MOD_KEYWORDS.items():
            if any(w in text for w in words):
                mods.add(mod)
        for mod in mods:
            scen_mods[mod] = scen_mods.get(mod, 0) + 1
        key = os.path.basename(os.path.dirname(f)) or "."
        by_dir[key] = by_dir.get(key, 0) + 1
    all_ns = sorted(census_ns | set(MOD_KEYWORDS))
    rows = {}
    for ns in all_ns:
        blocks = [k for k, r in census.blocks.items() if r["ns"] == ns and r["in_server_registry"] == "yes"]
        items = [k for k, r in census.items.items() if r["ns"] == ns and r["in_server_registry"] == "yes"]
        menus = [m["menu_id"] for m in census.menus if m["menu_full_id"].startswith(ns + ":")]
        ents = [k for k, r in census.entities.items() if r["ns"] == ns and r["in_server_registry"] == "yes"]
        menus_ex = [m["menu_id"] for m in census.menus if m["menu_full_id"].startswith(ns + ":")
                    and id_base(m["opener_id"].split(" ")[0]) in seen_ids]
        rows[ns] = {
            "blocks": len(blocks), "blocks_ex": sum(1 for k in blocks if k in seen_ids),
            "items": len(items), "items_ex": sum(1 for k in items if k in seen_ids),
            "menus": len(menus), "menus_ex": len(menus_ex),
            "entities": len(ents), "entities_ex": sum(1 for k in ents if k in seen_ids),
            "scenarios": scen_mods.get(ns, 0),
        }
    rows["minecraft"] = {"blocks": 0, "blocks_ex": 0, "items": 0, "items_ex": 0, "menus": 0, "menus_ex": 0,
                         "entities": 0, "entities_ex": 0, "scenarios": scen_mods.get("minecraft", 0)}
    fams = {}
    for ns_block in census.blocks.values():
        if ns_block["in_server_registry"] != "yes":
            continue
        fam = block_family(ns_block)
        ent = fams.setdefault(fam, [0, 0])
        ent[0] += 1
        if ns_block["full_id"] in seen_ids:
            ent[1] += 1
    return {"mods": rows, "dirs": by_dir, "block_families": fams, "files": len(files)}


def coverage_markdown(cov):
    lines = ["| mod | blocks reg | blocks exercised | items reg | items exercised | menus reg | menus exercised "
             "| entities reg | entities exercised | scenarios mentioning mod |",
             "|---|---|---|---|---|---|---|---|---|---|"]
    tot = dict.fromkeys(["blocks", "blocks_ex", "items", "items_ex", "menus", "menus_ex", "entities",
                         "entities_ex", "scenarios"], 0)
    for ns in sorted(cov["mods"]):
        r = cov["mods"][ns]
        for k in tot:
            tot[k] += r[k]
        lines.append("| %s | %d | %d | %d | %d | %d | %d | %d | %d | %d |" % (
            ns, r["blocks"], r["blocks_ex"], r["items"], r["items_ex"], r["menus"], r["menus_ex"],
            r["entities"], r["entities_ex"], r["scenarios"]))
    lines.append("| total | %d | %d | %d | %d | %d | %d | %d | %d | - |" % (
        tot["blocks"], tot["blocks_ex"], tot["items"], tot["items_ex"], tot["menus"], tot["menus_ex"],
        tot["entities"], tot["entities_ex"]))
    lines += ["", "| block family | registered | exercised |", "|---|---|---|"]
    for fam in sorted(cov["block_families"], key=lambda f: -cov["block_families"][f][0]):
        reg, ex = cov["block_families"][fam]
        lines.append("| %s | %d | %d |" % (fam, reg, ex))
    lines += ["", "| scenario directory | files |", "|---|---|"]
    for d in sorted(cov["dirs"]):
        lines.append("| %s | %d |" % (d, cov["dirs"][d]))
    return "\n".join(lines) + "\n"


# ------------------------------------------------------------------ generation

def generate(census, families, craft_per_mod, recipe_json):
    """-> (scenarios {family: [(id, sc)]}, skipped [(family, source, reason)])"""
    out = {f: [] for f in ALL_FAMILIES}
    skipped = []
    seen = {}

    def add(fam, sid, sc):
        if sid in seen:
            raise ValueError("duplicate scenario id %s (%s and %s)" % (sid, seen[sid], fam))
        seen[sid] = fam
        out[fam].append((sid, sc))

    if "place-break" in families:
        for full_id in sorted(census.items):
            if census.items[full_id]["block_item"] != "yes":
                continue
            why = technical_reason(census, full_id)
            if why:
                skipped.append(("place-break", full_id, why))
                continue
            sid, sc = gen_place_break(census, full_id)
            add("place-break", sid, sc)

    if "interact" in families:
        for menu in census.menus:
            if menu["opener_kind"] != "block":
                skipped.append(("interact", menu["menu_id"], "item opener (interact family is block openers only)"))
                continue
            openers = menu_openers(census, menu)
            if not openers:
                skipped.append(("interact", menu["menu_id"], "no opener block in census"))
                continue
            for op in openers:
                row = census.blocks.get(op)
                item = census.items.get(op)
                if row is None or item is None or item["block_item"] != "yes" or item["in_server_registry"] != "yes":
                    skipped.append(("interact", "%s/%s" % (menu["menu_id"], op),
                                    "opener %s not a placeable registry block in census" % op))
                    continue
                sid, sc = gen_interact(census, menu, op)
                add("interact", sid, sc)

    if "item-use" in families:
        for full_id in sorted(set(census.items) | set(MODDED_FOOD)):
            item = census.items.get(full_id)
            if item is None:
                if full_id in MODDED_FOOD:
                    skipped.append(("item-use", full_id, "jar-verified food not in census"))
                continue
            if item["is_food"] not in ("yes", "guess") and full_id not in MODDED_FOOD:
                continue
            ok, why = is_food_candidate(item)
            if not ok:
                skipped.append(("item-use", full_id, why))
                continue
            sid, sc = gen_food(item)
            add("item-use", sid, sc)

    if "tool" in families:
        for full_id in sorted(set(census.items) | set(MODDED_TOOLS)):
            spec = MODDED_TOOLS.get(full_id)
            if spec is None:
                item = census.items[full_id]
                if item["is_tool"] in ("yes", "guess"):
                    skipped.append(("tool", full_id,
                                    "census is_tool=%s but no digger/sword class or minecraft:tool component in "
                                    "the jars" % item["is_tool"]))
                continue
            sid, sc, why = gen_tool(census, full_id, spec)
            if why:
                skipped.append(("tool", full_id, why))
                continue
            add("tool", sid, sc)

    if "craft" in families:
        by_ns = {}
        for rec in census.recipes:
            if rec["type"] != "minecraft:crafting_shaped":
                continue
            by_ns.setdefault(rec["ns"], []).append(rec)
        for ns in sorted(by_ns):
            feasible, rows = [], []
            for rec in sorted(by_ns[ns], key=lambda r: r["recipe_id"]):
                js = recipe_json(rec["recipe_id"])
                ingr, _, _, why = parse_shaped(census, js) if js else (None, None, 0, "recipe json not in mods")
                if why:
                    rows.append(("craft", rec["recipe_id"], why))
                    continue
                feasible.append(rec)
            chosen = sample_even(feasible, craft_per_mod)
            picked = set(r["recipe_id"] for r in chosen)
            for rec in feasible:
                if rec["recipe_id"] not in picked:
                    rows.append(("craft", rec["recipe_id"], "not in the sample (%d per mod)" % craft_per_mod))
            for rec in chosen:
                sid, sc = gen_craft(census, rec, recipe_json(rec["recipe_id"]))
                add("craft", sid, sc)
            skipped.extend(rows)

    generate_ext(census, families, out, skipped)
    return out, skipped


def write_family(out_dir, family, items):
    fdir = os.path.join(out_dir, family)
    os.makedirs(fdir, exist_ok=True)
    for old in glob.glob(os.path.join(fdir, "*.json")):
        os.remove(old)
    for sid, sc in items:
        path = os.path.join(fdir, sid + ".json")
        with io.open(path, "w", encoding="utf-8") as f:
            f.write(json.dumps(sc, indent=1, ensure_ascii=False, sort_keys=False) + "\n")


def write_skipped(out_dir, skipped):
    path = os.path.join(out_dir, "_skipped.csv")
    with io.open(path, "w", encoding="utf-8", newline="") as f:
        w = csv.writer(f)
        w.writerow(["family", "source", "reason"])
        for row in skipped:
            w.writerow(row)


def scenario_mod(sc, census_ns):
    """The mod a scenario is about: the first non-vanilla census namespace it mentions, else minecraft."""
    for i in sorted(scenario_ids(sc)):
        ns = i.split(":", 1)[0]
        if ns in census_ns and ns != "minecraft":
            return ns
    return "minecraft"


COVERAGE_ROOTS = ("scenarios/*.json", "scenarios/census", "scenarios/census-ext", "scenarios/survival",
                  "scenarios/kinetics", "scenarios/hand")


def validate_all(scenarios, families, census):
    """-> list of problem strings. Every generated scenario: run.py schema (steps, verbs, keys) and registry ids."""
    do_names, obs_names = runpy_schema(os.path.join(HERE, "run.py"))
    problems = []
    for fam in families:
        for sid, sc in scenarios[fam]:
            try:
                validate_scenario(sc, do_names, obs_names, where="%s/%s" % (fam, sid))
            except ValueError as e:
                problems.append(str(e))
            unknown = registry_problems(sc, census)
            if unknown:
                problems.append("%s/%s: ids not vanilla and not in the registry dump: %s" % (fam, sid, unknown))
    return problems


def main(argv=None):
    ap = argparse.ArgumentParser()
    ap.add_argument("--census", default=os.environ.get("PARITY_CENSUS", os.path.expanduser("~/hud-work/horizon-play/census")))
    ap.add_argument("--mods", default=os.environ.get("PARITY_MODS", os.path.expanduser("~/hud-work/horizon-play/mods")))
    ap.add_argument("--out", default=None,
                    help="default scenarios/census, or scenarios/census-ext with --ext")
    ap.add_argument("--craft-per-mod", type=int, default=20)
    ap.add_argument("--families", default=None,
                    help="comma list; default %s (with --ext: %s)" % (",".join(FAMILIES), ",".join(EXT_FAMILIES)))
    ap.add_argument("--ext", action="store_true", help="the extension families into scenarios/census-ext")
    ap.add_argument("--coverage", default=None, help="write the coverage table (markdown) to this path")
    args = ap.parse_args(argv)
    default = EXT_FAMILIES if args.ext else FAMILIES
    families = [f for f in (args.families or ",".join(default)).split(",") if f]
    for f in families:
        if f not in ALL_FAMILIES:
            ap.error("unknown family %s" % f)
    census = Census.from_dir(args.census)
    recipe_json = JarRecipes(args.mods)
    scenarios, skipped = generate(census, families, args.craft_per_mod, recipe_json)
    problems = validate_all(scenarios, families, census)
    if problems:
        for p in problems[:30]:
            print("INVALID: %s" % p)
        print("validation failed: %d problem(s); nothing written" % len(problems))
        return 1
    out_dir = args.out or os.path.join(HERE, EXT_OUT if args.ext else os.path.join("scenarios", "census"))
    os.makedirs(out_dir, exist_ok=True)
    index = []
    for fam in families:
        write_family(out_dir, fam, scenarios[fam])
        index += [(fam, sid, scenario_mod(sc, census_namespaces(census))) for sid, sc in scenarios[fam]]
    write_skipped(out_dir, skipped)
    with io.open(os.path.join(out_dir, "_index.csv"), "w", encoding="utf-8", newline="") as f:
        w = csv.writer(f)
        w.writerow(["family", "id", "mod"])
        w.writerows(index)
    print("out: %s (validated %d scenarios against run.py and the registry dump)" % (out_dir, len(index)))
    for fam in families:
        print("%-12s scenarios %5d" % (fam, len(scenarios[fam])))
    reasons = {}
    for fam, _, why in skipped:
        key = (fam, re.sub(r"\(.*", "", why).strip()[:70])
        reasons[key] = reasons.get(key, 0) + 1
    print("skipped rows: %d (details in %s)" % (len(skipped), os.path.join(out_dir, "_skipped.csv")))
    for (fam, why), n in sorted(reasons.items(), key=lambda kv: (-kv[1], kv[0])):
        print("  %-12s %5d  %s" % (fam, n, why))
    if args.coverage:
        roots = []
        for p in COVERAGE_ROOTS:
            roots += sorted(glob.glob(os.path.join(HERE, p)))
        roots.append(out_dir)
        roots = list(dict.fromkeys(os.path.realpath(p) for p in roots if os.path.exists(p)))
        cov = coverage(census, roots)
        with io.open(args.coverage, "w", encoding="utf-8") as f:
            f.write(coverage_markdown(cov))
        print("coverage: %d scenario files -> %s" % (cov["files"], args.coverage))
    return 0


def census_namespaces(census):
    return set(r["ns"] for r in list(census.blocks.values()) + list(census.items.values()))


if __name__ == "__main__":
    sys.exit(main())
