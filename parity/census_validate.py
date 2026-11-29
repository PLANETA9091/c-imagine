#!/usr/bin/env python3
"""Static validation of generated census scenarios against run.py (the runner's capability list).

run.py is read with ast (no import): the `do` and `observe` names it dispatches on. REQUIRED / OBSERVE_REQUIRED
say which keys each step needs. validate_scenario() raises ValueError on the first problem. Pure stdlib,
except check_compare, which imports diff.py from this directory when a step carries a compare spec.
"""
import ast
import os
import re

HERE = os.path.dirname(os.path.abspath(__file__))

# ------------------------------------------------------------------ schema from run.py


def runpy_schema(path):
    """-> (do_names, observe_names) that run.py dispatches on, from its AST."""
    with open(path, encoding="utf-8") as f:
        tree = ast.parse(f.read())
    do_names, obs_names = set(), set()
    for node in ast.walk(tree):
        if not isinstance(node, ast.Compare) or len(node.ops) != 1 or not isinstance(node.ops[0], ast.Eq):
            continue
        left, right = node.left, node.comparators[0]
        if not (isinstance(right, ast.Constant) and isinstance(right.value, str)):
            continue
        if isinstance(left, ast.Name) and left.id == "do":
            do_names.add(right.value)
        elif isinstance(left, ast.Name) and left.id == "kind":
            obs_names.add(right.value)
    return do_names, obs_names


# keys each step needs: a tuple alternative means "one of these"
REQUIRED = {
    "select": [("item", "slot")],
    "break": [("pos",)],
    "place": [("pos",)],
    "interact": [("pos",)],
    "use_item": [],
    "use_at": [("point",)],
    "key": [("key",)],
    "click_slot": [("slot",)],
    "collect": [("pos",)],
    "open_inventory": [],
    "close": [],
    "tp": [("pos",)],
    "wait": [("ticks", "seconds")],
    "command": [("text",)],
    "food_to": [("value",)],
    "respawn": [],
}
OBSERVE_REQUIRED = {"block": [("pos",)], "be": [("pos",)], "inventory": [], "screen": [], "player": [], "motion": [],
                    "blocks": [("box",)], "entities": [("pos",), ("radius",)]}
HOLD_NAMES = ("sneak",)  # stacks.HOLD_KEYS: a do step may hold these down around its action
HOLDABLE = ("place", "interact", "break", "use_item", "use_at")
POS_KEYS = ("pos", "point")
SLOT_RE = re.compile(r"^(result|input|fuel|output|offhand|(grid|hotbar|main|container|armor):\d+)$")
SLOT_MAX = {"grid": 8, "hotbar": 8, "armor": 3}
IN_KINDS = ("inventory", "crafting", "furnace", "chest")
MODES = ("left", "right", "shift")
SETUP_WORDS = ("give", "setblock", "fill", "effect", "tp", "gamemode", "clear", "kill", "forceload")


def _is_num(x):
    return isinstance(x, (int, float)) and not isinstance(x, bool)


def _pos(x, key):
    if not (isinstance(x, list) and len(x) == 3 and all(_is_num(v) for v in x)):
        raise ValueError("%s must be [x, y, z] numbers, got %r" % (key, x))


def _box(x):
    if not (isinstance(x, list) and len(x) == 6 and all(_is_num(v) for v in x)):
        raise ValueError("box must be [x1, y1, z1, x2, y2, z2] numbers, got %r" % (x,))


def check_compare(spec):
    """A compare spec: the rule diff.py applies (compare_rule). Imported lazily so this file stays stdlib."""
    import diff  # noqa: E402  (parity/diff.py, same directory)
    diff.check_compare_spec(spec)


def validate_step(step, do_names, obs_names):
    """Raise ValueError when run.py would reject or mis-read the step."""
    if not isinstance(step, dict):
        raise ValueError("step is not an object")
    has_obs, has_do = "observe" in step, "do" in step
    if has_obs == has_do:
        raise ValueError("step needs exactly one of observe/do: %r" % step)
    if "compare" in step:
        check_compare(step["compare"])
    if has_obs:
        name = step["observe"]
        if name not in obs_names:
            raise ValueError("unknown observe %r (run.py: %s)" % (name, sorted(obs_names)))
        for alts in OBSERVE_REQUIRED.get(name, [("__unknown__",)]):
            if not any(k in step for k in alts):
                raise ValueError("observe %s needs %s" % (name, alts))
        if name in ("block", "be"):
            _pos(step["pos"], "observe %s pos" % name)
        if name == "inventory" and "fields" in step:
            # the durability fields an inventory observe compares (run.py); other observes keep their own fields
            if not (isinstance(step["fields"], list) and step["fields"] and all(
                    f in ("damage", "max_damage") for f in step["fields"])):
                raise ValueError("observe inventory: fields must be a non-empty list of damage/max_damage")
        if name == "blocks":
            _box(step["box"])
        if name == "entities":
            _pos(step["pos"], "observe entities pos")
            if not _is_num(step["radius"]) or step["radius"] < 0:
                raise ValueError("observe entities radius must be a number >= 0")
        return
    name = step["do"]
    if name not in do_names:
        raise ValueError("unknown do %r (run.py: %s)" % (name, sorted(do_names)))
    if "sneak" in step and not isinstance(step["sneak"], bool):
        raise ValueError("sneak must be true or false")
    if isinstance(step.get("hold"), list):  # hold modifiers; a number is use_item's duration (checked below)
        if not all(h in HOLD_NAMES for h in step["hold"]):
            raise ValueError("hold modifiers must be among %s" % (HOLD_NAMES,))
        if name not in HOLDABLE:
            raise ValueError("hold modifiers are for %s only, not do %s" % (HOLDABLE, name))
    if step.get("sneak") and name not in HOLDABLE:
        raise ValueError("sneak is for %s only, not do %s" % (HOLDABLE, name))
    for alts in REQUIRED.get(name, [("__unknown__",)]):
        if not any(k in step for k in alts):
            raise ValueError("do %s needs %s" % (name, " or ".join(alts)))
    for key in POS_KEYS:
        if key in step:
            _pos(step[key], key)
    if "slot" in step and name == "click_slot":
        slot = step["slot"]
        if not isinstance(slot, str) or not SLOT_RE.match(slot):
            raise ValueError("bad slot %r" % (slot,))
        m = re.match(r"^(grid|hotbar|main|container|armor):(\d+)$", slot)
        if m and m.group(1) in SLOT_MAX and int(m.group(2)) > SLOT_MAX[m.group(1)]:
            raise ValueError("slot %s out of range" % slot)
        if "in" in step and step["in"] not in IN_KINDS:
            raise ValueError("bad in %r" % (step["in"],))
        if step.get("mode", "left") not in MODES:
            raise ValueError("bad mode %r" % (step.get("mode"),))
    if name == "food_to" and not isinstance(step["value"], int):
        raise ValueError("food_to value must be an int")
    if name == "use_item" and "hold" in step and not _is_num(step["hold"]):
        raise ValueError("use_item hold must be a number")
    if name == "break" and "timeout" in step and not _is_num(step["timeout"]):
        raise ValueError("break timeout must be a number")


def validate_scenario(sc, do_names, obs_names, where="scenario"):
    if not isinstance(sc, dict):
        raise ValueError("%s is not an object" % where)
    for key in ("id", "setup", "steps"):
        if key not in sc:
            raise ValueError("%s: missing %s" % (where, key))
    if not isinstance(sc["id"], str) or not sc["id"]:
        raise ValueError("%s: bad id" % where)
    if not isinstance(sc["setup"], list) or not all(isinstance(s, str) and s for s in sc["setup"]):
        raise ValueError("%s: setup must be a list of non-empty strings" % where)
    for s in sc["setup"]:
        if s.split(" ", 1)[0] not in SETUP_WORDS:
            raise ValueError("%s: setup command %r is not one the runner's reset uses" % (where, s))
    if not isinstance(sc["steps"], list) or not sc["steps"]:
        raise ValueError("%s: steps must be a non-empty list" % where)
    for i, step in enumerate(sc["steps"]):
        try:
            validate_step(step, do_names, obs_names)
        except ValueError as e:
            raise ValueError("%s step %d: %s" % (where, i, e))
