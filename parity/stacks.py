"""Two stack adapters with one interface: TruthStack (real NeoForge client via truth-ctl)
and OursStack (Horizon client via horizon-ctl, through hz.sh 3 ctl).

Every observation method returns a NORMALIZED dict (see norm_* helpers), so run.py and
diff.py never see stack-specific key names. Stdlib only, run with python3 -I.

Normalized shapes:
  block:      {"state": "ns:id[k=v,...]" | "unloaded", "id": "ns:id"}
  inventory:  {"counts": {id: n}, "carried": id|None, "selected": id|None}
  screen:     {"kind": "playing"|canonical, "menu_type": str|None, "slots": [[index, id, count], ...]}
  break:      {"block_after": state, "drops": {id: n}, "picked_up": {id: n}}
  place:      {"block_after": state, "inventory_change": {id: delta}}
  interact:   {"screen": kind, "block_after": state|None}
  use_item:   {"inventory_change": {id: delta}}
  click_slot: {"carried": id|None, "changed": [[index, id, count], ...]}
  select:     {"item": id}
  player:     {"health": f, "food": i, "saturation": f}
"""
import contextlib
import json
import math
import os
import re
import shutil
import socket
import subprocess
import sys
import time
import glob

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import keyboard_layout  # noqa: E402  (the /keyboard HUD geometry, see keyboard_layout.py)
import view_ray  # noqa: E402  (the aim ray of use_at, see view_ray.py)

HOME = os.path.expanduser("~")
# Paths and ports come from the environment; the defaults are the current stand layout.
#   PARITY_TRUTH_PORT   truth-ctl TCP port on 127.0.0.1 (default 25599, -Dtruthctl.port)
#   PARITY_HZ           path to the horizon-ctl wrapper hz.sh (default ~/hud-work/horizon-play/hz.sh)
#   PARITY_HZ_N         horizon client number passed to hz.sh (default 3)
#   PARITY_OURS_LOG_DIR OURS server directory holding boot-*.log (default ~/hud-work/horizon-play/srv)
TRUTH_CTL_PORT = int(os.environ.get("PARITY_TRUTH_PORT", "25599"))
TRUTH_PLAYER = "TruthA"
OURS_PLAYER = "Lane_B"
# The client refuses a command with this chat line while the command reply still says ok (Easton r4).
CHAT_REFUSAL = "Chat disabled in client options"
TRUTH_SHOT_DIR = os.environ.get("PARITY_TRUTH_SHOT_DIR", os.path.join(HOME, "hud-work/truth/shots"))
HZ_SH = os.environ.get("PARITY_HZ", os.path.join(HOME, "hud-work/horizon-play/hz.sh"))
HZ_N = os.environ.get("PARITY_HZ_N", "3")
OURS_SRV_DIR = os.environ.get("PARITY_OURS_LOG_DIR", os.path.join(HOME, "hud-work/horizon-play/srv"))
OURS_INSPECT_PREFIX = "CIM-INSPECT "
#   PARITY_INSPECT_LOCK flock file that serializes '/cim inspect' across lane processes on this host
INSPECT_LOCK = os.environ.get("PARITY_INSPECT_LOCK",
                              os.path.join(HOME, "hud-work/horizon-play/scratch/parity-inspect.lock"))


class inspect_lock(object):
    """Context manager: exclusive flock on INSPECT_LOCK. No-op when fcntl is unavailable."""

    def __enter__(self):
        self.f = None
        try:
            import fcntl
        except ImportError:
            return self
        os.makedirs(os.path.dirname(INSPECT_LOCK), exist_ok=True)
        self.f = open(INSPECT_LOCK, "a+")
        fcntl.flock(self.f.fileno(), fcntl.LOCK_EX)
        return self

    def __exit__(self, *exc):
        if self.f is not None:
            self.f.close()  # closing the file releases the flock
        return False

# Canonical screen kinds. Keys are lower-cased raw names from either stack.
SCREEN_KIND = {
    "playing": "playing", "none": "playing", "": "playing", "null": "playing",
    "inventory": "inventory", "inventoryscreen": "inventory",
    "creative": "inventory", "creativemodeinventoryscreen": "inventory",
    "crafting": "crafting", "crafting_table": "crafting", "craftingtable": "crafting",
    "craftingscreen": "crafting", "crafting_table_screen": "crafting",
    "furnace": "furnace", "furnacescreen": "furnace", "furnacemenu": "furnace",
    "chest": "chest", "generic_9x3": "chest", "containerscreen": "chest",
    "chestmenu": "chest",
}


def canon_kind(raw):
    if raw is None:
        return "playing"
    key = str(raw).strip().lower()
    if key in SCREEN_KIND:
        return SCREEN_KIND[key]
    return key



# ------------------------------------------------------------------ abstract slots
# Scenarios name slots semantically: result, grid:N, input, fuel, output, container:N,
# main:M (0-based in the player's main inventory), hotbar:H (0-8), armor:K (0 head .. 3 feet), offhand.
# Each adapter maps those to its own menu indices per screen kind. Screen observations
# map indices back to the same names, so the diff compares semantics, not index numbering.
# A table entry is either an int (fixed index) or (fn, count): fn(n) for n in range(count).
# Every entry was checked against live replies (see runner/results/TRIAGE.md, "slot maps"):
#   truth: vanilla menu.slots order (crafting 0 result, 1-9 grid, 10-36 main, 37-45 hotbar;
#          furnace 0 input, 1 fuel, 2 output, 3-29 main, 30-38 hotbar; generic_9x3 0-26 container,
#          27-53 main, 54-62 hotbar; inventory 0 result, 1-4 grid, 5-8 armor, 9-35 main, 36-44 hotbar, 45 offhand)
#   ours (horizon-ctl): hotbar h = 0-8, main m = 9-35, grid 100+n, result 200, armor 500+k, offhand 504,
#          furnace = container 300/301/302 + player hotbar 0-8, main 9-35 (raw dump, not vanilla order),
#          chest container 300+n (27 slots), inventory grid 100+n (2x2), crafting grid 100+n (3x3)
_TRUTH_SLOTS = {
    "inventory": {"result": 0, "grid": (lambda n: 1 + n, 4), "armor": (lambda k: 5 + k, 4),
                  "main": (lambda m: 9 + m, 27), "hotbar": (lambda h: 36 + h, 9), "offhand": 45},
    "crafting": {"result": 0, "grid": (lambda n: 1 + n, 9), "main": (lambda m: 10 + m, 27),
                 "hotbar": (lambda h: 37 + h, 9)},
    "furnace": {"input": 0, "fuel": 1, "output": 2, "main": (lambda m: 3 + m, 27),
                "hotbar": (lambda h: 30 + h, 9)},
    "chest": {"container": (lambda n: n, 27), "main": (lambda m: 27 + m, 27),
              "hotbar": (lambda h: 54 + h, 9)},
    # ToolboxMenu: addSlots() adds the 8 compartment slots first, then MenuBase's player slots (main, hotbar).
    "toolbox": {"container": (lambda n: n, 8), "main": (lambda m: 8 + m, 27),
                "hotbar": (lambda h: 35 + h, 9)},
}
_TRUTH_SLOTS["create:toolbox"] = _TRUTH_SLOTS["toolbox"]  # the screen kind of a modded menu is its registry id
_OURS_SLOTS = {
    "inventory": {"result": 200, "grid": (lambda n: 100 + n, 4), "armor": (lambda k: 500 + k, 4),
                  "main": (lambda m: 9 + m, 27), "hotbar": (lambda h: h, 9), "offhand": 504},
    "crafting": {"result": 200, "grid": (lambda n: 100 + n, 9), "main": (lambda m: 9 + m, 27),
                 "hotbar": (lambda h: h, 9)},
    # raw dump (scratch/triage/probe_menu.py ours furnace): hotbar 0-8, main 9-35, furnace input/fuel/output 300-302
    "furnace": {"input": 300, "fuel": 301, "output": 302, "main": (lambda m: 9 + m, 27),
                "hotbar": (lambda h: h, 9)},
    "chest": {"container": (lambda n: 300 + n, 27), "main": (lambda m: 9 + m, 27),
              "hotbar": (lambda h: h, 9)},
    # UNVERIFIED (fix/menu-look scenario 56): toolbox compartments assumed 300+n like the chest; check the live
    # screen dump. Ported from the live runner copy (hk-menu-look2); the truth table above is from ToolboxMenu.
    "toolbox": {"container": (lambda n: 300 + n, 8), "main": (lambda m: 9 + m, 27),
                "hotbar": (lambda h: h, 9)},
}
_OURS_SLOTS["create:toolbox"] = _OURS_SLOTS["toolbox"]
_MAPS = {"truth": _TRUTH_SLOTS, "ours": _OURS_SLOTS}


def _entry_fn(v):
    return v[0] if isinstance(v, tuple) else None


def slot_index(stack_name, kind, spec):
    """Abstract slot spec -> this stack's index for screen kind."""
    table = _MAPS[stack_name].get(kind)
    if table is None:
        raise ValueError("no slot table for screen %r on %s" % (kind, stack_name))
    if ":" in spec:
        name, arg = spec.split(":", 1)
        v = table.get(name)
        if not isinstance(v, tuple):
            raise ValueError("slot %r not in %s/%s" % (spec, stack_name, kind))
        return v[0](int(arg))
    v = table.get(spec)
    if v is None or isinstance(v, tuple):
        raise ValueError("slot %r not in %s/%s" % (spec, stack_name, kind))
    return v


def slot_name(stack_name, kind, index):
    """This stack's index for screen kind -> abstract name (or 'raw:<index>' if unmapped).
    Inverse is exact: a tuple entry only claims indices fn(0..count-1)."""
    if index is None:
        return None
    table = _MAPS[stack_name].get(kind, {})
    for name, v in table.items():
        if isinstance(v, tuple):
            for n in range(v[1]):
                if v[0](n) == index:
                    return "%s:%d" % (name, n)
        elif v == index:
            return name
    return "raw:%s" % index


# ------------------------------------------------------------------ normalizers
def norm_id(s):
    """'minecraft:stone' / 'stone' -> 'minecraft:stone'; air/empty -> None."""
    if not s or s in ("minecraft:air", "air", "minecraft:void_air"):
        return None
    s = str(s).split("[", 1)[0].split("{", 1)[0].strip()
    if ":" not in s:
        s = "minecraft:" + s
    return s


def norm_state(s):
    """Block state string (or a {'state'|'block': ...} dict) -> 'ns:id[k=v,...]', or 'unloaded'."""
    if s is None:
        return None
    if isinstance(s, dict):
        if s.get("loaded") is False:
            return "unloaded"
        s = s.get("state") or s.get("block")
        if s is None:
            return None
    s = str(s).strip()
    if s in ("minecraft:void_air", "unloaded", "not_loaded"):
        return "unloaded"
    if "[" not in s:
        return norm_id(s) or "minecraft:air"
    base, rest = s.split("[", 1)
    rest = rest.rstrip("]")
    props = []
    for part in rest.split(","):
        if "=" in part:
            k, v = part.split("=", 1)
            props.append((k.strip(), v.strip()))
    base = base if ":" in base else "minecraft:" + base
    if not props:
        return base
    return base + "[" + ",".join("%s=%s" % kv for kv in sorted(props)) + "]"


def block_id(x):
    """Block reply -> id only (the state is not compared for place/interact/break replies)."""
    s = norm_state(x)
    if s in (None, "unloaded"):
        return s
    return s.split("[", 1)[0]


def norm_counts(d):
    out = {}
    for k, v in (d or {}).items():
        nid = norm_id(k)
        if nid is None or not v:
            continue
        out[nid] = out.get(nid, 0) + int(v)
    return out


def norm_delta(d):
    out = {}
    for k, v in (d or {}).items():
        nid = norm_id(k)
        if nid is None or not v:
            continue
        out[nid] = out.get(nid, 0) + int(v)
    return {k: v for k, v in out.items() if v}


def _slot_list(lst, stack_name, kind):
    out = []
    for s in lst or []:
        item = norm_id(s.get("item"))
        if item is None:
            continue
        idx = s.get("index", s.get("slot"))
        out.append([slot_name(stack_name, kind, idx), item, int(s.get("count", 0))])
    return sorted(out, key=lambda x: str(x[0]))


def ours_kind(reply):
    """horizon-ctl screen -> canonical kind. Horizon reports 'inventory' for the 3x3 crafting table
    (craft_size 3, title Crafting) and 'container' for both furnace and chest; the title tells them apart."""
    raw = str(reply.get("screen") or "").strip().lower()
    if raw in ("", "playing", "none", "null"):
        return "playing"
    title = reply.get("title")
    if isinstance(title, list):
        title = "".join(str(t.get("text", "")) for t in title if isinstance(t, dict))
    t = str(title or "").lower()
    if "furnace" in t:
        return "furnace"
    if "chest" in t:
        return "chest"
    if reply.get("craft_size") == 3:
        return "crafting"
    if raw == "inventory":
        return "inventory"
    return canon_kind(raw)


def menu_kind(reply):
    """The modded menu registry id a screen reply names (e.g. 'create:toolbox'), else None.
    Vanilla ids ('minecraft:*') and no id give None, so vanilla menus keep their screen-name kind.
    A modded menu is drawn by the client as its own Screen class on truth (toolboxscreen) but as a
    HUD screen on OURS (playing), so the menu's registry id is the name both sides can agree on."""
    mt = reply.get("menu_type") if isinstance(reply, dict) else None
    if not mt:
        return None
    mt = str(mt).strip().lower()
    if ":" not in mt or mt.startswith("minecraft:"):
        return None
    return mt


def norm_screen(reply, stack_name):
    """Kind + slots only. A modded menu's kind is its registry id (menu_kind); vanilla menu_type is not
    compared (truth 'minecraft:crafting' vs ours None)."""
    kind = ours_kind(reply) if stack_name == "ours" else canon_kind(reply.get("screen"))
    mk = menu_kind(reply)
    if mk and kind != "playing":
        kind = mk
    slots = reply.get("slots") or (reply.get("menu") or {}).get("slots") or []
    if kind == "playing":
        # no menu open: a slot list here is stale menu data, not an observable player state
        return {"kind": kind, "slots": []}
    return {"kind": kind, "slots": _slot_list(slots, stack_name, kind)}


def _server_slot_name(s):
    """Canonical slot name of a /cim inspect inv slot ({slot: hotbar|main|armor.<name>|offhand|cursor, index})."""
    group = s.get("slot") or ""
    if group == "hotbar":
        return "hotbar:%d" % int(s.get("index") or 0)
    if group == "main":
        return "main:%d" % int(s.get("index") or 0)
    return group  # armor.<name>, offhand, cursor


def _in_radius(pos, center, r=3.0):
    """Euclidean distance from block centre (pos + 0.5) <= r."""
    return sum((float(a) - (float(b) + 0.5)) ** 2 for a, b in zip(pos, center)) <= r * r


def _changed(stack_name, kind, before, after):
    changed = []
    for idx in sorted(set(before) | set(after)):
        if before.get(idx) != after.get(idx):
            cid, cnt = after.get(idx, (None, 0))
            changed.append([slot_name(stack_name, kind, idx), cid, cnt])
    return sorted(changed, key=lambda x: str(x[0]))


def _map_from_screen(reply):
    slots = {}
    for s in reply.get("slots") or []:
        idx = s.get("index", s.get("slot"))
        cnt = int(s.get("count") or 0)
        slots[idx] = (norm_id(s.get("item")) if cnt else None, cnt)
    carried = reply.get("carried")
    cid = norm_id(carried.get("item")) if isinstance(carried, dict) and carried.get("count") else None
    return slots, cid


def norm_inventory(reply):  # player inventory: names by item only
    counts = {}
    for key in ("hotbar", "main", "armor", "offhand"):
        slots = reply.get(key) or []
        if isinstance(slots, dict):  # Horizon: offhand is ONE slot object, not a list
            slots = [slots]
        for s in slots:
            if not isinstance(s, dict):
                continue
            nid = norm_id(s.get("item"))
            if nid:
                counts[nid] = counts.get(nid, 0) + int(s.get("count", 0))
    carried = reply.get("carried")
    cid = norm_id(carried.get("item")) if isinstance(carried, dict) else None
    if cid:
        counts[cid] = counts.get(cid, 0) + int(carried.get("count", 0))
    return {"counts": {k: v for k, v in counts.items() if v}, "carried": cid, "selected": None}


DUR_KEYS = ("damage", "max_damage")


def norm_durability(reply):
    """Per-stack durability from a raw inventory reply (kept OUT of the compared result, see run.py).
    status "reported" when some stack carries a damage or max_damage key, else "not_reported" (this
    includes a reply with no durability fields at all, and a damageable stack whose field is omitted at 0:
    the two cannot be told apart from the reply). stacks: [{group, slot, item, count, damage, max_damage}]
    for every stack with a durability key; fields: the durability keys seen."""
    out, seen = [], set()
    for group in ("hotbar", "main", "armor", "offhand"):
        entries = reply.get(group) if isinstance(reply, dict) else None
        if isinstance(entries, dict):
            entries = [entries]
        for s in entries or []:
            if not isinstance(s, dict):
                continue
            keys = [k for k in DUR_KEYS if k in s]
            if not keys:
                continue
            seen.update(keys)
            out.append({"group": group, "slot": s.get("slot"), "item": norm_id(s.get("item")),
                        "count": int(s.get("count") or 0),
                        "damage": s.get("damage"), "max_damage": s.get("max_damage")})
    return {"status": "reported" if out else "not_reported", "source": "client",
            "fields": sorted(seen), "stacks": out}


DUR_FIELDS = ("damage", "max_damage")
ARMOR_NAMES = ("boots", "leggings", "chestplate", "helmet")  # armor index 0..3 (feet first), both stacks
INSPECT_BLOCKS_CAP = 4096  # the plugin's cap for '/cim inspect blocks' (one bulk line per box)


def norm_durability_fields(fields):
    """A step's "fields" list: None (not asked) or the durability keys it compares, in DUR_FIELDS order."""
    if fields is None:
        return None
    bad = [f for f in fields if f not in DUR_FIELDS]
    if bad or not fields:
        raise ValueError("observe inventory fields must be a non-empty subset of %s, got %r" % (DUR_FIELDS, fields))
    return [f for f in DUR_FIELDS if f in fields]


def durability_slots(entries, fields):
    """Compared durability of the non-empty stacks. entries: (slot name, item id, count, damage, max_damage),
    slot names canonical ("hotbar:N", "main:N", "armor.<name>", "offhand"). Output sorted by slot name; a key
    is present only when the step asked for it (fields), so a step that does not ask compares no durability."""
    out = []
    for name, item, count, damage, max_damage in entries:
        if not count or item is None:
            continue
        row = {"slot": name, "item": item, "damage": int(damage or 0)}
        if "max_damage" in fields:
            row["max_damage"] = None if max_damage is None else int(max_damage)
        out.append(row)
    return sorted(out, key=lambda r: r["slot"])


def truth_dur_entries(reply):
    """(slot, item, count, damage, max_damage) for a truth-ctl inventory reply (client stacks)."""
    out = []
    if not isinstance(reply, dict):
        return out
    for group in ("hotbar", "main", "armor", "offhand"):
        entries = reply.get(group)
        if isinstance(entries, dict):
            entries = [entries]
        for s in entries or []:
            if not isinstance(s, dict):
                continue
            idx = int(s.get("slot") or 0)
            if group == "hotbar":
                name = "hotbar:%d" % idx
            elif group == "main":
                name = "main:%d" % idx
            elif group == "armor":
                name = "armor." + ARMOR_NAMES[idx]
            else:
                name = "offhand"
            out.append((name, norm_id(s.get("item")), int(s.get("count") or 0), s.get("damage"), s.get("max_damage")))
    return out


def norm_held(reply):
    held = reply.get("held")
    if isinstance(held, dict):
        return norm_id(held.get("item"))
    return None


def _f3(v):
    """Vector as [x, y, z] rounded to 1 decimal, from a list or an {x, y, z} dict; None when absent."""
    if isinstance(v, dict):
        v = [v.get("x"), v.get("y"), v.get("z")]
    if not isinstance(v, (list, tuple)) or len(v) != 3 or any(not isinstance(c, (int, float)) for c in v):
        return None
    return [round(float(c), 1) for c in v]



def _reply_dict(r):
    """A ctl reply as a dict: a JSON string is parsed (horizon-ctl can answer with the JSON text as a str);
    anything that is still not an object becomes {} so callers can read keys without crashing."""
    if isinstance(r, str):
        try:
            r = json.loads(r)
        except json.JSONDecodeError:
            return {"raw": r}
    return r if isinstance(r, dict) else {}



def _motion_changed(before, after, eps=0.05):
    """True when position or velocity moved between two motion() readings (None entries count as unchanged)."""
    for k in ("position", "velocity"):
        a, b = (before or {}).get(k), (after or {}).get(k)
        if a and b and any(abs(x - y) > eps for x, y in zip(a, b)):
            return True
    return False


def _target_pos_face(t):
    """Block [x, y, z] and lower-case face name from a state 'target' dict; (None, None) when absent."""
    if not isinstance(t, dict):
        return None, None
    pos = t.get("pos", t.get("block_pos"))
    if isinstance(pos, dict):
        pos = [pos.get("x"), pos.get("y"), pos.get("z")]
    if not isinstance(pos, list) or len(pos) != 3:
        return None, None
    try:
        pos = [int(v) for v in pos]
    except (TypeError, ValueError):
        return None, None
    face = t.get("face")
    return pos, (face.lower() if isinstance(face, str) else None)


def _vec3(v):
    """[x, y, z] floats from a list or {x, y, z} dict; None when absent or malformed."""
    if isinstance(v, dict):
        v = [v.get("x"), v.get("y"), v.get("z")]
    if not isinstance(v, (list, tuple)) or len(v) != 3:
        return None
    try:
        return [float(c) for c in v]
    except (TypeError, ValueError):
        return None


# horizon-ctl commands that only read the client: a connection failure on them is safe to retry once.
IDEMPOTENT_CTL = frozenset(["wait-ready", "state", "screen", "chat-log"])


def is_connection_failure(rc, text):
    """True for the mux/ssh connection failure (horizon-ctl rc=3 with kind "connection", e.g. a broken pipe)."""
    return rc == 3 and ('"connection"' in text or "Broken pipe" in text or "Connection refused" in text)


_FACE_DIRS = {"down": (0, -1, 0), "up": (0, 1, 0), "north": (0, 0, -1), "south": (0, 0, 1),
              "west": (-1, 0, 0), "east": (1, 0, 0)}


def pinned_point(support, face, hit):
    """World point on the clicked FACE of the supporting block: support is [x, y, z] of that block,
    hit is a fraction [fx, fy, fz] inside it (None = centre). The coordinate along the face normal is
    snapped to the face plane, as truth-ctl pinnedHit does."""
    f = list(hit) if hit else [0.5, 0.5, 0.5]
    d = _FACE_DIRS[face]
    for a in range(3):
        if d[a] > 0:
            f[a] = 1.0
        elif d[a] < 0:
            f[a] = 0.0
    return [float(support[a]) + float(f[a]) for a in range(3)]


def support_of(pos, face):
    """The supporting block of a placement at pos clicked on FACE: pos minus the face direction."""
    d = _FACE_DIRS[face]
    return [int(pos[a]) - d[a] for a in range(3)]


def face_from_point(point, eye):
    """Block [x, y, z] and face name of the solid surface a view from eye through point hits, when
    the point lies on a block boundary (the fallback when Horizon reports no crosshair target).
    The axis with a boundary coordinate and the largest eye offset decides; (None, None) otherwise."""
    best = None
    for a in range(3):
        c = point[a]
        if abs(c - round(c)) > 1e-6:
            continue
        off = abs(eye[a] - c) if eye else 0.0
        if best is None or off > best[0]:
            best = (off, a)
    if best is None:
        return None, None
    a = best[1]
    names = [("west", "east"), ("down", "up"), ("north", "south")][a]
    blk = [int(v // 1) for v in point]
    if eye and eye[a] > point[a]:
        blk[a] = int(round(point[a])) - 1
        face = names[1]
    else:
        blk[a] = int(round(point[a]))
        face = names[0]
    return blk, face


# Vanilla KeyMapping translation key -> (horizon-ctl command, key or button name).
OURS_KEYS = {
    "key.forward": ("key", "w"), "key.back": ("key", "s"), "key.left": ("key", "a"),
    "key.right": ("key", "d"), "key.jump": ("key", "space"), "key.sneak": ("key", "shift"),
    "key.sprint": ("key", "ctrl"), "key.inventory": ("key", "e"), "key.drop": ("key", "q"),
    "key.swapOffhand": ("key", "f"), "key.attack": ("mouse", "left"), "key.use": ("mouse", "right"),
}
for _n in range(1, 10):
    OURS_KEYS["key.hotbar.%d" % _n] = ("key", str(_n))


def ours_key_of(name):
    """horizon-ctl (command, name) for a vanilla KeyMapping. Mod KeyMappings fail here by design."""
    if name in OURS_KEYS:
        return OURS_KEYS[name]
    raise ValueError(
        "OURS cannot press %s: not a vanilla KeyMapping and not in MOD_KEY_CODES (the /keyboard HUD path)"
        % name)


def norm_player(reply):
    p = reply.get("player") or reply
    return {"health": p.get("health"), "food": p.get("food"), "saturation": p.get("saturation")}


# ------------------------------------------------------------------ base
def parse_reply(out):
    """horizon-ctl stdout -> one JSON object. Bare text or a JSON string/list/number becomes {"raw": ...}."""
    out = (out or "").strip()
    if not out:
        return {}
    try:
        obj = json.loads(out)
    except ValueError:
        return {"raw": out}
    if isinstance(obj, dict):
        return obj
    return {"raw": obj if isinstance(obj, str) else out}


def _hotbar_hit(slots, nid):
    for s in slots:
        if s["slot"] == "hotbar" and s["id"] == nid and s["count"]:
            return s
    return None


def _main_hit(slots, nid):
    for s in slots:
        if s["slot"] == "main" and s["id"] == nid and s["count"]:
            return s
    return None


def _inv_dump(slots):
    """Non-empty server slots as 'group/index: id xN', so a miss shows where /give actually put the stack."""
    parts = ["%s/%s: %s x%d" % (s.get("slot"), s.get("index"), s["id"], s["count"]) for s in slots if s.get("id")]
    return "; ".join(parts) if parts else "(server inventory empty)"


class Stack:
    _inv_raw = None

    def last_durability(self):
        """Durability of the most recent observe_inventory (raw reply kept by the stack)."""
        return norm_durability(self._inv_raw or {})

    name = "?"
    player = "?"

    def setup_command(self, text):
        raise NotImplementedError

    def heal_setup(self):
        """Per-scenario setup, both stacks (heal.py): peaceful, so no hostile mob spawns or hits a lane mid-scenario."""
        self.setup_command("difficulty peaceful")

    def select(self, item):
        raise NotImplementedError

    def break_(self, pos, timeout=20):
        raise NotImplementedError

    def place(self, pos, item=None, face=None, hit=None, holds=()):
        raise NotImplementedError

    def interact(self, pos, face=None, holds=()):
        raise NotImplementedError

    def use_item(self, hold=None, holds=()):
        raise NotImplementedError

    def use_at(self, point, holds=()):
        raise NotImplementedError

    def key(self, name, ticks=1):
        raise NotImplementedError

    def respawn(self):
        raise NotImplementedError

    def observe_blocks(self, box):
        raise NotImplementedError

    def observe_entities(self, center, radius, type_=None):
        raise NotImplementedError

    # hold modifiers: a key held down around one action (vanilla sneak for wrench, pickup and place rules)
    def hold_down(self, name):
        raise NotImplementedError

    def hold_up(self, name):
        raise NotImplementedError

    @contextlib.contextmanager
    def holding(self, holds):
        """Holds the named modifiers down for the block, then releases them in reverse order. Two ticks after
        the press, so the input state is set before the action; every release is attempted."""
        pressed = []
        try:
            for name in tuple(holds or ()):
                self.hold_down(name)
                pressed.append(name)
            if pressed:
                self.wait(2)
            yield
        except BaseException:
            # The action's own error is the one that matters: release quietly and let it propagate.
            self._release_holds(pressed, quiet=True)
            raise
        self._release_holds(pressed, quiet=False)

    def _release_holds(self, pressed, quiet):
        errors = []
        for name in reversed(pressed):
            try:
                self.hold_up(name)
            except Exception as e:  # keep releasing the rest
                errors.append("%s: %s" % (name, e))
        if errors and not quiet:
            raise RuntimeError("hold release failed: " + "; ".join(errors))

    def motion(self):
        raise NotImplementedError

    def click_slot(self, index, mode="left", kind="inventory"):
        raise NotImplementedError

    def open_inventory(self):
        raise NotImplementedError

    def close(self):
        raise NotImplementedError

    def observe_block(self, pos):
        raise NotImplementedError

    def observe_inventory(self, fields=None):
        raise NotImplementedError

    def observe_screen(self):
        raise NotImplementedError

    def observe_player(self):
        raise NotImplementedError

    def screenshot(self, path):
        raise NotImplementedError

    def wait(self, ticks):
        raise NotImplementedError

    def tp(self, x, y, z, yaw=0.0, pitch=0.0):
        raise NotImplementedError

    def wait_ready(self, seconds=60):
        return None

    # heal hooks (heal.py): probe the screen, respawn, close, click a button, pause
    def heal_probe(self):
        raise NotImplementedError

    def heal_respawn(self):
        raise NotImplementedError

    def heal_close(self):
        raise NotImplementedError

    def heal_click(self, label):
        raise NotImplementedError

    def heal_sleep(self, seconds):
        time.sleep(seconds)

    # sources for observations: "client" = what the client renders/holds,
    # "server" = the server's truth (OURS /cim inspect). Stored per record, never diffed.
    def source_of(self, kind):
        return "client"


# ------------------------------------------------------------------ TRUTH
class TruthStack(Stack):
    name = "truth"
    player = TRUTH_PLAYER

    def __init__(self, port=TRUTH_CTL_PORT, host="127.0.0.1", player=TRUTH_PLAYER):
        self.port = port
        self.host = host
        self.player = player  # per lane: the truth player name (see lanes.py)

    def call(self, cmd, args=None, opts=None, timeout=300.0):
        req = {"cmd": cmd, "args": [str(a) for a in (args or [])], "opts": opts or {}}
        line = json.dumps(req) + "\n"
        with socket.create_connection((self.host, self.port), timeout=timeout) as s:
            s.sendall(line.encode("utf-8"))
            buf = b""
            while b"\n" not in buf:
                chunk = s.recv(65536)
                if not chunk:
                    break
                buf += chunk
        text = buf.split(b"\n", 1)[0].decode("utf-8", "replace")
        if not text:
            raise RuntimeError("truth-ctl: no reply to %s" % cmd)
        reply = json.loads(text)
        if isinstance(reply, dict) and "error" in reply:
            raise RuntimeError("truth-ctl %s: %s (%s)" % (cmd, reply.get("error"), reply.get("kind")))
        return reply

    @staticmethod
    def _p(pos):
        return [str(int(v)) if float(v).is_integer() else str(v) for v in pos]

    def setup_command(self, text):
        self.call("command", text.split())
        return None

    def wait_ready(self, seconds=60):
        return self.call("wait-ready", [seconds], timeout=seconds + 30)

    def heal_probe(self):
        # truth-ctl state: "screen" is "playing", "title" or the screen class simple name (DeathScreen).
        # truth-ctl has no button listing, so no resource-pack prompt is ever detected here.
        st = self.call("state")
        if not isinstance(st, dict):
            raise RuntimeError("truth-ctl state returned %r" % (st,))
        return {"kind": st.get("screen") or "playing", "buttons": [], "enabled": []}

    def heal_respawn(self):
        return self.call("respawn")

    def heal_close(self):
        return self.call("close")

    def heal_click(self, label):
        raise RuntimeError("truth-ctl cannot click buttons (no click-button command): %s" % label)

    def select(self, item):
        r = self.call("select", [item])
        return {"item": norm_id(r.get("item"))}

    def break_(self, pos, timeout=20, holds=()):
        with self.holding(holds):
            r = self.call("break", self._p(pos), {"timeout": str(timeout)}, timeout=timeout + 60)
        self.wait(10)  # same sampling point as OURS: 10 ticks after the break
        n = self.item_entities(pos)
        return {
            "block_after": block_id(r.get("block")),
            # truth-ctl 'entities' carries no item id, so the id comes from the break reply's drops
            "drops": norm_counts(r.get("drops")) if n else {},
            "item_entities": n,
            "picked_up": norm_delta(r.get("picked_up")),
        }

    def item_entities(self, pos):
        """Count of dropped item entities within 3 blocks of the block centre, 10 ticks after the break.
        truth-ctl 'entities' radius is measured from the PLAYER, so ask for 5 and filter to the block."""
        r = self.call("entities", ["5"])
        return sum(1 for e in r.get("entities") or []
                   if e.get("type") == "minecraft:item" and _in_radius(e.get("pos") or [0, 0, 0], pos))

    def hold_down(self, name):
        self.call("key", [HOLD_KEYS[name][0], "press"])

    def hold_up(self, name):
        self.call("key", [HOLD_KEYS[name][0], "release"])

    def respawn(self):
        r = self.call("respawn")
        return {"respawned": r.get("respawned") is True}

    def observe_blocks(self, box):
        lo, hi = box_bounds(box)
        r = self.call("blocks", lo + hi)
        return norm_counts(r.get("counts") or {})

    def observe_entities(self, center, radius, type_=None):
        """truth-ctl 'entities' measures its box from the PLAYER: ask for the player-to-centre distance plus the
        radius (a box that holds the sphere), then keep the entities within the sphere."""
        st = self.call("state")
        p = _f3((st.get("player") or {}).get("position")) or [float(v) for v in center]
        dist = math.sqrt(sum((a - (c + 0.5)) ** 2 for a, c in zip(p, center)))
        r = self.call("entities", [str(round(dist + float(radius) + 1.0, 2))])
        out = []
        for e in r.get("entities") or []:
            pos = e.get("pos") or [0, 0, 0]
            if not _in_radius(pos, center, float(radius)):
                continue
            if type_ and norm_id(type_) != norm_id(e.get("type")):
                continue
            out.append(norm_entity(e.get("type"), pos, e.get("item"), e.get("count")))
        return {"entities": sorted(out, key=_entity_key)}

    def place(self, pos, item=None, face=None, hit=None, holds=()):
        args = self._p(pos) + ([item] if item else [])
        if face:
            args += ["--face", face]
        if hit:
            args += ["--hit"] + [str(float(v)) for v in hit]
        with self.holding(holds):
            r = self.call("place", args)
        return {
            "block_after": block_id(r.get("block")),
            "inventory_change": norm_delta(r.get("inventory_change")),
        }

    def interact(self, pos, face=None, holds=()):
        args = self._p(pos) + ([face] if face else [])
        with self.holding(holds):
            r = self.call("interact", args)
        kind = canon_kind(r.get("screen"))
        if kind != "playing":
            mk = menu_kind(self.call("screen"))
            if mk:
                kind = mk
        return {"screen": kind, "block_after": block_id(r.get("block"))}

    def use_item(self, hold=None, holds=()):
        # hold is in SECONDS (horizon-ctl --hold SECONDS); truth-ctl --hold takes TICKS (20 per second)
        with self.holding(holds):
            if hold:
                r = self.call("use-item", ["--hold", max(1, int(round(float(hold) * 20)))])
            else:
                r = self.call("use-item")
        return {"inventory_change": norm_delta(r.get("inventory_change"))}

    def use_at(self, point, holds=()):
        with self.holding(holds):
            r = self.call("use-at", [str(float(v)) for v in point])
        hit = r.get("hit") or {}
        pos = hit.get("pos")
        face = hit.get("face")
        return {
            "hit_pos": [int(v) for v in pos] if pos else None,
            "hit_face": face.lower() if isinstance(face, str) else None,
            "block_after": block_id(r.get("block")),
            "inventory_change": norm_delta(r.get("inventory_change")),
        }

    def key(self, name, ticks=1):
        ticks = int(ticks)
        self.call("key", [name, "tap", "--ticks", str(ticks)], timeout=max(60, ticks / 20.0 + 30))
        return {"pressed": True, "ticks": ticks}

    def motion(self):
        p = self.call("state").get("player") or {}
        return {"position": _f3(p.get("position")), "velocity": _f3(p.get("velocity"))}

    def click_slot(self, index, mode="left", kind="inventory"):
        before, _ = _map_from_screen(self.call("screen"))
        self.call("click-slot", [index, mode])
        self.wait(5)  # results (crafting output) update on the next ticks; read after 5
        after, carried = _map_from_screen(self.call("screen"))
        return {"carried": carried, "changed": _changed(self.name, kind, before, after)}

    def clear_screen_map(self):
        return _map_from_screen(self.call("screen"))

    def open_inventory(self):
        r = self.call("open-inventory")
        return {"screen": canon_kind(r.get("screen"))}

    def close(self):
        r = self.call("close")
        return {"screen": canon_kind(r.get("screen"))}

    def observe_block(self, pos):
        r = self.call("block", self._p(pos))
        if not r.get("loaded", True):
            return {"state": "unloaded", "id": None}
        st = norm_state(r.get("state") or r.get("block"))
        return {"state": st, "id": st.split("[", 1)[0]}

    def observe_inventory(self, fields=None):
        raw = self.call("inventory")
        self._inv_raw = raw
        out = norm_inventory(raw)
        asked = norm_durability_fields(fields)
        if asked is not None:
            out["durability"] = durability_slots(truth_dur_entries(raw), asked)
        return out

    def observe_screen(self):
        return norm_screen(self.call("screen"), self.name)

    def observe_player(self):
        return norm_player(self.call("state"))

    def held(self):
        return norm_held(self.call("state"))

    def screenshot(self, path):
        # truth-ctl writes under TRUTH_SHOT_DIR (it gets AccessDenied on /home/btw paths), then the file is copied
        os.makedirs(TRUTH_SHOT_DIR, exist_ok=True)
        tmp = os.path.join(TRUTH_SHOT_DIR, "%d-%s" % (os.getpid(), os.path.basename(path)))
        self.call("screenshot", [tmp], timeout=60)
        shutil.copyfile(tmp, path)
        return path

    def wait(self, ticks):
        self.call("wait", [int(ticks)], timeout=max(60, ticks / 20.0 + 30))
        return None

    def tp(self, x, y, z, yaw=0.0, pitch=0.0):
        self.call("command", ["tp", self.player, str(x), str(y), str(z)])
        self.call("look", [str(yaw), str(pitch)])
        return None


# ------------------------------------------------------------------ OURS
# 1.21.1 data components wrap the map in 'levels'; Paper 26.3 takes the bare id->level map.
_ENCH_LEVELS_RE = re.compile(r"(stored_enchantments|enchantments)=\{levels:\{([^{}]*)\}\}")
MODDED_NS_RE = re.compile(r"^(create|biomesoplenty|dynamictrees|combat_roll|cimtest):")

# Hold modifiers a do step may carry: "sneak": true or "hold": ["sneak"]. truth-ctl key name, horizon key.
HOLD_KEYS = {"sneak": ("key.sneak", "shift")}
# Mod KeyMapping (translation key) -> its default GLFW key code on the /keyboard HUD (census defaultKey).
MOD_KEY_CODES = {"keybinds.combat_roll.roll": 82}  # R
BOX_CELL_CAP = 512  # OURS reads a box cell by cell (inspect) only when it holds carriers
CARRIER_IDS = frozenset(["minecraft:note_block", "minecraft:barrier"])  # what a vanilla client draws for mods
DISPLAY_TYPES = frozenset(["minecraft:item_display", "minecraft:block_display", "minecraft:text_display",
                           "minecraft:interaction"])  # carriers and helpers, not entities on the truth side


def holds_of(step):
    """Hold modifiers of a do step as a sorted tuple: "sneak": true and/or "hold": [...]. Unknown names raise."""
    h = step.get("hold")  # a number is use_item's hold duration (seconds), not a modifier list
    names = set(h) if isinstance(h, list) else set()
    if step.get("sneak"):
        names.add("sneak")
    unknown = sorted(names - set(HOLD_KEYS))
    if unknown:
        raise ValueError("unknown hold modifier(s) %s (known: %s)" % (unknown, sorted(HOLD_KEYS)))
    return tuple(sorted(names))


def box_bounds(box):
    """[x1, y1, z1, x2, y2, z2] (any corner order) -> (lo, hi) integer corners."""
    if not (isinstance(box, list) and len(box) == 6 and all(
            isinstance(v, (int, float)) and not isinstance(v, bool) for v in box)):
        raise ValueError("box must be [x1, y1, z1, x2, y2, z2] numbers, got %r" % (box,))
    a = [int(v) for v in box[:3]]
    b = [int(v) for v in box[3:]]
    return [min(a[i], b[i]) for i in range(3)], [max(a[i], b[i]) for i in range(3)]


def box_cells(lo, hi):
    for x in range(lo[0], hi[0] + 1):
        for y in range(lo[1], hi[1] + 1):
            for z in range(lo[2], hi[2] + 1):
                yield [x, y, z]


def norm_entity(type_, pos, item=None, count=None):
    """One entity of an 'observe entities' reply: {type, pos (block-floored), item?, count?}. The item id is
    normalised like every other id; count defaults to 1 when an item is given without one."""
    out = {"type": norm_id(type_) or str(type_), "pos": [int(math.floor(float(v))) for v in pos]}
    iid = norm_id(item)
    if iid:
        out["item"] = iid
        out["count"] = int(count or 1)
    return out


def _entity_key(e):
    return (e["type"], e.get("item") or "", e["pos"])


class OursStack(Stack):
    """Horizon client (hz.sh 3 ctl) on the OURS server. Mod give/setblock become /cim commands.

    Client-visible facts are not enough for modded ids: a vanilla client sees mod items as paper and
    mod blocks as carriers. So for mod ids the adapter takes the SERVER truth from '/cim inspect':
      block after place/break/interact  -> inspect block (real state, id only is compared)
      inventory (counts, deltas, drops)  -> inspect inv (slot -> modded id)
      screen player slots                -> inspect inv ids substituted where the client shows a carrier
      select modded id                   -> inspect inv finds the hotbar slot, horizon select SLOT+1
    """
    name = "ours"
    player = OURS_PLAYER

    def __init__(self, use_inspect=True, srv_dir=OURS_SRV_DIR, hz_n=None, player=None):
        self.use_inspect = use_inspect
        self.srv_dir = srv_dir
        self.hz_n = str(hz_n if hz_n is not None else HZ_N)  # horizon client slot (hz.sh N), per lane
        self.player = player or OURS_PLAYER
        self.inspect_hits = 0
        self.inspect_misses = 0

    def ctl(self, *args, timeout=300):
        """One horizon-ctl call. A read-only command (IDEMPOTENT_CTL) that fails on the mux connection (rc=3,
        "connection" kind: a broken pipe in the ssh mux) is retried once after a pause; a state-changing command
        is never retried, its error goes up."""
        attempts = 2 if args and args[0] in IDEMPOTENT_CTL else 1
        for attempt in range(attempts):
            cmd = [HZ_SH, self.hz_n, "ctl"] + [str(a) for a in args]
            p = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                               timeout=timeout, stdin=subprocess.DEVNULL)
            out = p.stdout.decode("utf-8", "replace").strip()
            if p.returncode == 0:
                return parse_reply(out)
            text = (p.stderr or p.stdout).decode("utf-8", "replace")
            if attempt + 1 < attempts and is_connection_failure(p.returncode, text):
                time.sleep(3)
                continue
            raise RuntimeError("horizon-ctl %s rc=%d: %s" % (args[0], p.returncode, text[-400:]))

    def _refusals(self):
        """Count of the client's 'Chat disabled in client options' lines among its newest 50 chat messages."""
        return json.dumps(self.ctl("chat-log", 50)).lower().count(CHAT_REFUSAL.lower())

    def heal_setup(self):
        """Per-scenario setup: peaceful (no mob deaths mid-scenario). A client that refuses the command raises."""
        self.setup_command("difficulty peaceful")

    def heal_chat_recover(self):
        """A client refusing commands: toggle chat visibility in options, then report whether the lane needs a
        relaunch (the caller re-runs the heal from the top after one). Returns {"ok", "actions", "relaunch"}."""
        actions = []
        try:
            self.ctl("options-set", "chatVisibility", "2")
            self.ctl("options-set", "chatVisibility", "0")
            actions.append("options chatVisibility 2 then 0")
            self.heal_setup()
            return {"ok": True, "actions": actions, "relaunch": False}
        except RuntimeError:
            actions.append("chat still refused after the options toggle")
        server = os.environ.get("PARITY_HZ_SERVER", "127.0.0.1:25665")
        devnull = subprocess.DEVNULL
        subprocess.run([HZ_SH, self.hz_n, "stop"], stdin=devnull, stdout=subprocess.PIPE,
                       stderr=subprocess.PIPE, timeout=180)
        p = subprocess.run([HZ_SH, self.hz_n, "start", "--server", server, "--name", self.player],
                           stdin=devnull, stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=600)
        if p.returncode != 0:
            actions.append("relaunch of lane %s failed rc=%d" % (self.hz_n, p.returncode))
            return {"ok": False, "actions": actions, "relaunch": False}
        actions.append("relaunch lane %s client" % self.hz_n)
        return {"ok": True, "actions": actions, "relaunch": True}

    @staticmethod
    def _p(pos):
        return [str(int(v)) if float(v).is_integer() else str(v) for v in pos]

    # ---- /cim translation (mod ids only). Vanilla commands pass through unchanged.
    def translate(self, text):
        # Scenarios are written in 1.21.1 data-component syntax (enchantments={levels:{...}} and
        # stored_enchantments={levels:{...}}). Paper 26.3 rejects the 'levels' wrapper ("Malformed
        # minecraft:stored_enchantments ... levels") and takes the bare id->level map. Only the map's
        # wrapper changes, not the intent.
        text = _ENCH_LEVELS_RE.sub(r"\1={\2}", text)
        parts = text.split()
        if not parts:
            return text
        head = parts[0].lstrip("/")
        if head == "give" and len(parts) >= 3 and MODDED_NS_RE.match(parts[2]):
            count = parts[3] if len(parts) > 3 else "1"
            return "cim give %s %s %s" % (parts[1].replace("{player}", self.player), parts[2], count)
        if head == "setblock" and len(parts) >= 5 and MODDED_NS_RE.match(parts[4]):
            # /cim placeblock is viewer-relative (no x y z), so modded blocks are placed with real
            # 'place' steps on both stacks instead of setblock
            raise ValueError("modded setblock is not supported: place it with a place step")
        return text

    def setup_command(self, text):
        # A refusal is a chat line from the client, not an error in the command reply (Easton r4): a new
        # refusal line, or one in the reply itself, is an error so the step is not reported ok.
        text_out = self.translate(text)
        before = self._refusals()
        reply = self.ctl("command", text_out)
        if CHAT_REFUSAL.lower() in json.dumps(reply).lower() or self._refusals() > before:
            raise RuntimeError("client refused command (%s): %s" % (CHAT_REFUSAL, text))
        return None

    def wait_ready(self, seconds=60):
        return self.ctl("wait-ready", seconds, timeout=seconds + 30)

    def heal_probe(self):
        # horizon-ctl screen: "screen" kind, "buttons" (label, enabled). The pack prompt shows as buttons
        # while 'state' still says playing, so the buttons matter, not only the kind.
        r = self.ctl("screen")
        if not isinstance(r, dict):
            raise RuntimeError("horizon-ctl screen returned %r, not an object" % (r,))
        btns = [b for b in (r.get("buttons") or []) if isinstance(b, dict)]
        kind = ours_kind(r)
        if kind == "playing":
            insp = self._hud_menu()
            if insp is not None:
                kind = menu_kind(insp) or canon_kind(insp.get("screen") or "menu")
        return {"kind": kind,
                "buttons": [str(b.get("label")) for b in btns],
                "enabled": [str(b.get("label")) for b in btns if b.get("enabled")]}

    def heal_respawn(self):
        return self.ctl("respawn")

    def heal_close(self):
        # A real client screen (container, inventory) closes on the client; only when the client
        # shows the world can an open menu be one ScreenHud draws on the HUD (closed by sneak).
        if ours_kind(self.ctl("screen")) != "playing":
            return self.ctl("close")
        if self._hud_menu() is None:
            return self.ctl("close")
        # The client shows the world but the server still has a menu open: a ghost container (the client
        # dropped its screen, the server kept it). horizon-ctl close sends the close packet for it; ScreenHud's
        # sneak closes only its own HUD sessions (a vanilla furnace or chest has none), so it is the fallback.
        try:
            horizon = self.ctl("close")
        except RuntimeError as e:  # no client screen to close: a HUD menu, closed by sneak below
            horizon = {"error": str(e)[-200:]}
        if self._hud_menu() is None:
            return {"closed": "server-ghost", "horizon": horizon}
        self.key("key.sneak", 1)
        return {"closed": "sneak", "horizon": horizon}

    def heal_click(self, label):
        return self.ctl("click-button", label)

    # ---- server truth via /cim inspect (CIM-INSPECT JSON line in the newest boot log)
    def _newest_log(self):
        # boot-*.log: the local OURS dir. latest.log: the Easton OURS dir (crussty), mirrored locally.
        logs = glob.glob(os.path.join(self.srv_dir, "boot-*.log")) + glob.glob(os.path.join(self.srv_dir, "latest.log"))
        return max(logs, key=os.path.getmtime) if logs else None

    def inspect(self, *args, wait=8.0):
        """Run '/cim inspect ARGS' and return the decoded CIM-INSPECT object, or None.
        Serialized across lanes (one inspect in flight at a time, see INSPECT_LOCK): every lane reads the
        same server log, so an unlocked reply could be another lane's CIM-INSPECT line."""
        if not self.use_inspect:
            return None
        with inspect_lock():
            return self._inspect(*args, wait=wait)

    def _inspect(self, *args, wait=8.0):
        if not self.use_inspect:
            return None
        log = self._newest_log()
        if not log:
            # r7: a silent None here read as 0 drops and block_after null (break-drop finding). Fail loudly.
            raise RuntimeError("OURS inspect is blind: no boot-*.log/latest.log in %s (PARITY_OURS_LOG_DIR)" % self.srv_dir)
        start = os.path.getsize(log)
        self.ctl("command", "cim inspect " + " ".join(str(a) for a in args))
        decoder = json.JSONDecoder()
        deadline = time.time() + wait
        while time.time() < deadline:
            time.sleep(0.05)  # r8: was 0.25; the reply lands in the log within one server tick
            with open(log, "rb") as f:
                f.seek(start)
                tail = f.read().decode("utf-8", "replace")
            for line in tail.splitlines():
                i = line.find(OURS_INSPECT_PREFIX)
                if i >= 0:
                    try:
                        obj, _ = decoder.raw_decode(line[i + len(OURS_INSPECT_PREFIX):])
                    except ValueError:
                        continue
                    if not isinstance(obj, dict):
                        # the contract is one JSON object per line; a bare JSON string/number/list
                        # (or a stray CIM-INSPECT mention in the log) is not a reply: keep reading
                        continue
                    self.inspect_hits += 1
                    return obj
        self.inspect_misses += 1
        return None

    def source_of(self, kind):
        return "server" if kind in ("block", "inventory") and self.use_inspect else "client"

    # ---- server-truth helpers
    def _settle(self, ticks=6):
        """Let the server apply the last action (block change, inventory update, drops)."""
        self.ctl("wait", ticks, timeout=120)

    def _server_inv(self):
        """Server inventory: list of {slot, index, id|None, count} from /cim inspect inv, or None."""
        insp = self.inspect("inv", self.player)
        if not isinstance(insp, dict) or "slots" not in insp:
            return None
        out = []
        for sl in insp["slots"]:
            cnt = int(sl.get("count") or 0)
            out.append({"slot": sl.get("slot"), "index": sl.get("index"),
                        "id": norm_id(sl.get("id")) if cnt else None, "count": cnt,
                        "damage": sl.get("damage"), "max_damage": sl.get("max_damage"),
                        "damage_source": sl.get("damage_source")})
        return out

    def _server_counts(self):
        slots = self._server_inv()
        if slots is None:
            return None
        counts = {}
        for s in slots:
            if s["id"]:
                counts[s["id"]] = counts.get(s["id"], 0) + s["count"]
        return counts

    def _counts(self):
        srv = self._server_counts()
        if srv is not None:
            return srv
        return norm_inventory(self.ctl("inventory"))["counts"]

    @staticmethod
    def _delta(before, after):
        keys = set(before) | set(after)
        out = {k: after.get(k, 0) - before.get(k, 0) for k in keys}
        return {k: v for k, v in out.items() if v}

    def _server_block_id(self, pos):
        insp = self.inspect("block", *self._p(pos))
        if insp is not None and "state" in insp:
            return norm_state(insp["state"]).split("[", 1)[0]
        return None

    @staticmethod
    def _player_name(slot, index):
        """/cim inspect slot (hotbar|main, index) -> abstract name used by the slot tables."""
        if slot == "hotbar":
            return "hotbar:%d" % index
        if slot == "main":
            return "main:%d" % (index - 9)
        return None

    @staticmethod
    def _stand_in_ok(client_item, count, vanilla_stacks):
        """Identity guard for a remap: the client slot must show a vanilla stand-in (a carrier such as paper),
        and that exact (id, count) must not be a real vanilla stack the server holds elsewhere. Without this a
        count-only match writes a modded id into a slot that really holds a different vanilla item."""
        if not client_item or not str(client_item).startswith("minecraft:"):
            return False
        return (client_item, count) not in vanilla_stacks

    def _apply_server_ids(self, scr):
        """Replace carrier ids (paper, note_block...) in player slots with the server's modded id.
        Slot identity is the abstract slot name (hotbar:H, main:M), mapped to this stack's index. Applied only
        when the counts agree and the client slot is a stand-in (see _stand_in_ok)."""
        self._apply_container_ids(scr)
        srv = self._server_inv()
        if not srv:
            return scr
        kind = ours_kind(scr)
        if kind not in _OURS_SLOTS:
            kind = "inventory"  # playing: hotbar/main use the same ours numbering as the inventory screen
        by_index = {s.get("slot", s.get("index")): s for s in scr.get("slots") or []}
        vanilla = {(s["id"], s["count"]) for s in srv if s["id"] and not MODDED_NS_RE.match(s["id"])}
        for s in srv:
            if not s["id"] or not MODDED_NS_RE.match(s["id"]):
                continue
            name = self._player_name(s["slot"], s["index"])
            if name is None:
                continue
            try:
                sidx = slot_index("ours", kind, name)
            except ValueError:
                continue
            entry = by_index.get(sidx)
            if entry is None or int(entry.get("count") or 0) != s["count"]:
                continue
            if self._stand_in_ok(entry.get("item"), s["count"], vanilla):
                entry["item"] = s["id"]
        return scr

    def _apply_container_ids(self, scr):
        """Modded ids for a menu/container (furnace, crafting grid, toolbox, chest). /cim inspect screen lists the
        server menu's slots by vanilla menu index (truth numbering). Each one is mapped to its abstract name
        (grid:N, input, container:N ...) and then to this stack's own index for the screen kind, so the client's
        numbering (ours: grid 100+n, furnace 300+) is not assumed to equal the server's."""
        insp = self.inspect("screen", self.player)
        if not insp or not insp.get("open") or not insp.get("slots"):
            return scr
        kind = ours_kind(scr)
        if kind not in _TRUTH_SLOTS or kind not in _OURS_SLOTS:
            return scr
        by_index = {s.get("slot", s.get("index")): s for s in scr.get("slots") or []}
        vanilla = set()
        for s in insp["slots"]:
            nid = norm_id(s.get("item"))
            if nid and not MODDED_NS_RE.match(nid):
                vanilla.add((nid, int(s.get("count") or 0)))
        for s in insp["slots"]:
            try:
                midx = int(s.get("index"))
            except (TypeError, ValueError):
                continue
            nid = norm_id(s.get("item"))
            if not nid or not MODDED_NS_RE.match(nid):
                continue
            name = slot_name("truth", kind, midx)
            if name is None or name.startswith("raw:"):
                continue
            try:
                sidx = slot_index("ours", kind, name)
            except ValueError:
                continue
            entry = by_index.get(sidx)
            if entry is None:
                continue
            cnt = int(s.get("count") or 0)
            if int(entry.get("count") or 0) == cnt and self._stand_in_ok(entry.get("item"), cnt, vanilla):
                entry["item"] = nid
        return scr

    # ---- actions
    def select(self, item):
        nid = norm_id(item)
        if MODDED_NS_RE.match(nid or ""):
            slots = self._server_inv()
            if slots is None:
                raise RuntimeError("select %s needs /cim inspect (use_inspect)" % nid)
            hit = _hotbar_hit(slots, nid)
            if hit is None:
                src = _main_hit(slots, nid)
                if src is None:
                    raise RuntimeError("%s is in neither the hotbar nor the main inventory (server inventory): %s"
                                       % (nid, _inv_dump(slots)))
                # move the stack from main into hotbar slot 8 with a swap (ours menu: hotbar 0-8, main 9-35)
                self._swap_into_hotbar(src["index"], 8)
                slots = self._server_inv()
                hit = _hotbar_hit(slots or [], nid)
                if hit is None:
                    raise RuntimeError("%s was not in the hotbar after a main-to-hotbar swap from slot %s: %s"
                                       % (nid, src["index"], _inv_dump(slots or [])))
            self.ctl("select", hit["index"] + 1)  # horizon-ctl select takes hotbar slot 1-9
            return {"item": nid}
        r = self.ctl("select", item)
        held = r.get("held")
        return {"item": norm_id(held.get("item")) if isinstance(held, dict) else norm_id(r.get("item"))}

    def _swap_into_hotbar(self, main_index, hotbar_index):
        """Swap an inventory-screen stack (main 9-35) with a hotbar slot (0-8) through click_slot: pick up the
        main stack, place it on the hotbar (the old hotbar stack goes to the cursor), put the cursor back in
        the main slot if one is carried. Closes the screen afterwards."""
        self.open_inventory()
        try:
            self.click_slot(int(main_index), "left", "inventory")
            r = self.click_slot(int(hotbar_index), "left", "inventory")
            if r.get("carried"):
                self.click_slot(int(main_index), "left", "inventory")
        finally:
            self.close()

    def break_(self, pos, timeout=20, holds=()):
        before = self._counts()
        with self.holding(holds):
            r = self.ctl("break", *self._p(pos), "--timeout", timeout, timeout=timeout + 120)
        self._settle(10)  # same sampling point as TRUTH: 10 ticks after the break
        drops, n = self._drops_near(pos)
        if n:  # the pickup window only matters when an item entity exists to be picked up
            self.ctl("wait", 20, timeout=120)  # pickup window; the player stands 2 blocks away, so nothing is taken
        after = self._counts()
        bid = self._server_block_id(pos)
        if bid is None:
            bid = norm_id((r.get("block") or {}).get("block") if isinstance(r.get("block"), dict) else r.get("block"))
        return {
            "block_after": bid,
            "drops": drops,
            "item_entities": n,
            "picked_up": self._delta(before, after),
        }

    def _drops_near(self, pos):
        """Dropped item entities within 3 blocks of the block centre (server truth).
        Returns ({id: count}, entity_count). Placed-block carriers (item_display) are not drops."""
        insp = self.inspect("entities", *self._p(pos), "3")
        if not insp:
            return {}, 0
        out, n = {}, 0
        for e in insp.get("entities") or []:
            if e.get("type") != "minecraft:item" and e.get("vanilla") != "minecraft:item":
                continue
            if not _in_radius(e.get("pos") or [0, 0, 0], pos):
                continue
            n += 1
            it = e.get("item") if isinstance(e.get("item"), dict) else {}
            nid = norm_id(it.get("id"))
            if nid:
                out[nid] = out.get(nid, 0) + int(it.get("count", 1) or 1)
        return out, n

    def hold_down(self, name):
        self.ctl("key", HOLD_KEYS[name][1], "down")

    def hold_up(self, name):
        self.ctl("key", HOLD_KEYS[name][1], "up")

    def respawn(self):
        r = self.ctl("respawn")
        return {"respawned": r.get("respawned") is True}

    def observe_entities(self, center, radius, type_=None):
        """/cim inspect entities (server truth, item stacks with modded ids). Carrier displays are not entities."""
        insp = self.inspect("entities", *self._p(center), "%g" % (float(radius) + 1.0))
        if insp is None:
            raise RuntimeError("inspect entities returned nothing (server log)")
        out = []
        for e in insp.get("entities") or []:
            t, v = norm_id(e.get("type")), norm_id(e.get("vanilla"))
            if t in DISPLAY_TYPES or v in DISPLAY_TYPES:
                continue
            etype = "minecraft:item" if "minecraft:item" in (t, v) else (t or v)
            pos = e.get("pos") or [0, 0, 0]
            if not _in_radius(pos, center, float(radius)):
                continue
            if type_ and norm_id(type_) != etype:
                continue
            it = e.get("item") if isinstance(e.get("item"), dict) else {}
            out.append(norm_entity(etype, pos, it.get("id"), it.get("count")))
        return {"entities": sorted(out, key=_entity_key)}

    def observe_blocks(self, box):
        """Block counts of a box. The client's counts are right for vanilla blocks; carriers (note blocks,
        barriers) are read per cell with /cim inspect block for the modded id (cap BOX_CELL_CAP cells)."""
        lo, hi = box_bounds(box)
        volume = (hi[0] - lo[0] + 1) * (hi[1] - lo[1] + 1) * (hi[2] - lo[2] + 1)
        # one bulk line from the server (/cim inspect blocks: carriers already as modded ids, air omitted)
        if volume <= INSPECT_BLOCKS_CAP:
            bulk = self.inspect("blocks", *lo, *hi)
            if bulk is not None and isinstance(bulk.get("counts"), dict):
                return norm_counts(bulk["counts"])
        r = self.ctl("blocks", *lo, *hi)
        raw = r.get("counts") if isinstance(r.get("counts"), dict) else r
        counts = norm_counts({k: v for k, v in raw.items() if isinstance(v, int)})
        if not any(k in CARRIER_IDS for k in counts):
            return counts
        if volume > BOX_CELL_CAP:
            raise ValueError("box holds carriers and %d cells; per-cell inspect is capped at %d (split the box)"
                             % (volume, BOX_CELL_CAP))
        out = {}
        for cell in box_cells(lo, hi):
            c = self.ctl("block", *cell)
            nid = norm_id(norm_state(c.get("state") or c.get("block")).split("[", 1)[0])
            if nid is None:
                continue
            if nid in CARRIER_IDS:
                server = self._server_block_id(cell)
                if server is None:
                    raise RuntimeError("inspect block missed at %s (carrier %s)" % (cell, nid))
                nid = server
            out[nid] = out.get(nid, 0) + 1
        return out

    def place(self, pos, item=None, face=None, hit=None, holds=()):
        if face:
            return self._place_pinned(pos, item, face, hit, holds=holds)
        before = self._counts()
        args = ["place", *self._p(pos)]
        if item:
            nid = norm_id(item)
            if MODDED_NS_RE.match(nid):
                raise ValueError("select a modded item first; place takes no ITEM for mod ids")
            args += ["--item", nid]
        native = "sneak" in holds  # horizon-ctl place --sneak; other holds are key presses
        if native:
            args.append("--sneak")
        # The shift key is held too (see interact): the server's sneak comes from the input packet.
        try:
            with self.holding(tuple(holds)):
                r = self.ctl(*args)
        except BaseException:
            if native:
                self._release_sneak()
            raise
        self._settle(6)
        bid = self._server_block_id(pos)
        if bid is None:
            blk = r.get("block")
            bid = norm_id(blk.get("block") if isinstance(blk, dict) else blk)
        after = self._counts()
        return {"block_after": bid, "inventory_change": self._delta(before, after)}

    def _look_at_face(self, pos, face):
        """Turn the view onto the centre of FACE of the block at pos, as truth-ctl does before its click: the
        click hits the crosshair's block, so a view along the horizon misses a block below the eye."""
        point = pinned_point(pos, face, None)
        self.ctl("look-at", *[str(v) for v in point])
        self.ctl("wait", 1)

    def _release_sneak(self):
        """Best-effort release of the shift key after a sneak action (never masks the action's own error)."""
        try:
            self.ctl("key", HOLD_KEYS["sneak"][1], "up")
        except Exception:
            pass

    def _place_pinned(self, pos, item, face, hit, holds=()):
        """horizon-ctl place has no face or hit point: look at the point on the clicked face of the
        supporting block, then right-click (the held item lands on the crosshair's face)."""
        before = self._counts()
        if item:
            self.select(item)
        support = support_of(pos, face)
        point = pinned_point(support, face, hit)
        self.ctl("look-at", *[str(v) for v in point])
        self.ctl("wait", 1)
        with self.holding(holds):
            self.ctl("mouse", "right", "down")
            self.ctl("mouse", "right", "up")
        self._settle(6)
        bid = self._server_block_id(pos)
        return {"block_after": bid, "inventory_change": self._delta(before, self._counts())}

    def interact(self, pos, face=None, holds=()):
        args = ["interact", *self._p(pos)] + ([face] if face else [])
        if "sneak" in holds:
            args.append("--sneak")  # horizon-ctl interact --sneak: the client flag for the packet
        # The server reads sneak from the client's input packet (player.isSneaking() in the plugin), which the
        # flag alone never sends: the key is also held down around the click so the server sees shift.
        try:
            with self.holding(tuple(holds)):
                if face:
                    self._look_at_face(pos, face)
                self.ctl(*args)
        except BaseException:
            # A failed click must not leave shift down for the next step (it would make later clicks sneak).
            if "sneak" in holds:
                self._release_sneak()
            raise
        self._settle(5)  # truth-ctl reports the screen after 5 ticks; Horizon opens it late
        scr = self._screen_reply()
        return {"screen": norm_screen(scr, self.name)["kind"], "block_after": self._server_block_id(pos)}

    def use_item(self, hold=None, holds=()):
        before = self._counts()
        args = ["use-item"] + (["--hold", hold] if hold else [])
        with self.holding(holds):
            self.ctl(*args)
        self._settle(6)
        return {"inventory_change": self._delta(before, self._counts())}

    def use_at(self, point, holds=()):
        """look-at the point, then a right press and release. The hit is the crosshair target after the
        turn when Horizon reports one (what the click uses); otherwise the first solid cell of the view ray
        from the player's eye along the reported yaw and pitch (view_ray.py). Block and inventory are then read
        like place."""
        before = self._counts()
        self.ctl("look-at", *[str(float(v)) for v in point])
        # The crosshair target refreshes on the client tick; Horizon's target is None for a few ticks
        # after look-at (TRIAGE-3 32/33), so retry it, then trace the view ray from the reported look.
        t_pos, t_face, st = None, None, {}
        for _ in range(6):
            self.ctl("wait", 1)
            st = self.ctl("state")
            t_pos, t_face = _target_pos_face(st.get("target"))
            if t_pos is not None:
                break
        if t_pos is not None:
            hit_pos, hit_face, hit_src = t_pos, t_face, "target"
        else:
            ray = self._view_ray_hit(st)
            hit_pos, hit_face = (ray["pos"], ray["face"]) if ray else (None, None)
            hit_src = "ray" if ray else "none"
        self.last_hit_source = hit_src  # diagnostics only: not part of the observed result
        with self.holding(holds):
            self.ctl("mouse", "right", "down")
            self.ctl("mouse", "right", "up")
        self._settle(5)  # same reply point as truth-ctl use-at: 5 ticks
        return {
            "hit_pos": hit_pos,
            "hit_face": hit_face,
            "block_after": self._server_block_id(hit_pos) if hit_pos else None,
            "inventory_change": self._delta(before, self._counts()),
        }

    def _view_ray_hit(self, st):
        """The first solid cell the player's view ray reaches (view_ray.first_solid_cell), read from the client
        with block queries. None when the player's pose is not in the state reply or nothing solid is in reach
        (or a cell on the way is not loaded: no hit is better than a wrong one)."""
        player = st.get("player") if isinstance(st.get("player"), dict) else {}
        feet = _vec3(player.get("position")) or _vec3(st.get("position"))
        yaw, pitch = st.get("yaw", player.get("yaw")), st.get("pitch", player.get("pitch"))
        if feet is None or yaw is None or pitch is None:
            return None
        eye = _vec3(st.get("eye"))
        cache = {}

        def solid(cell):
            if cell not in cache:
                r = self.ctl("block", *[str(v) for v in cell])
                if r.get("loaded") is False or not (r.get("block") or r.get("state")):
                    cache[cell] = None
                else:
                    cache[cell] = not view_ray.is_air_id(r.get("block") or r.get("state"))
            return cache[cell]

        if eye is not None:
            direction = view_ray.view_direction(float(yaw), float(pitch))
            return view_ray.first_solid_cell(tuple(eye), direction, solid)
        return view_ray.aim_hit(feet, float(yaw), float(pitch), solid)

    def key(self, name, ticks=1):
        if name in MOD_KEY_CODES:
            return self._keyboard_tap(MOD_KEY_CODES[name], int(ticks), name)
        cmd, code = ours_key_of(name)
        ticks = int(ticks)
        self.ctl(cmd, code, "down")
        try:
            self.ctl("wait", ticks, timeout=max(60, ticks / 20.0 + 30))
        finally:
            self.ctl(cmd, code, "up")
        return {"pressed": True, "ticks": ticks}

    def _keyboard_tap(self, code, ticks, name):
        """A mod key on OURS, the way a player presses it: /keyboard opens the HUD keyboard (keys page, pointer
        at the centre of the view at that moment), the view is turned so the pointer lands on the keycap (see
        keyboard_layout.py), a left click is a swing that VirtualKeyboard turns into the key press, and /keyboard
        again closes it. Needs the server build with VirtualKeyboard and the mod key bridge (feat/mod-key-bridge)."""
        if ticks != 1:
            raise ValueError("%s: a /keyboard press is one click (ticks must be 1)" % name)
        state = self.ctl("state")
        view = state.get("player") if isinstance(state.get("player"), dict) else state
        yaw0, pitch0 = float(view["yaw"]), float(view["pitch"])
        dyaw, dpitch = keyboard_layout.aim_deltas(*keyboard_layout.cap_aim_point(code))
        before = self.motion()
        after = before
        self.ctl("command", "keyboard")
        try:
            self.ctl("wait", 4)  # the HUD and the camera lock come up
            self.ctl("look", "%.4f" % (yaw0 + dyaw), "%.4f" % (pitch0 + dpitch))
            self.ctl("wait", 3)  # the pointer follows the look on each HUD frame
            self.ctl("mouse", "left", "click")
            self.ctl("wait", 5)  # the key press reaches the server as a VirtualKeyEvent
            after = self.motion()  # the effect of a movement key (a roll) shows in position or velocity
        finally:
            self.ctl("command", "keyboard")  # /keyboard toggles: closes the open keyboard and releases the view
            self.ctl("wait", 3)
            self.ctl("look", "%.4f" % yaw0, "%.4f" % pitch0)
        moved = _motion_changed(before, after)
        out = {"pressed": moved, "ticks": 1, "effect": {"before": before, "after": after}}
        if not moved:
            out["reason"] = ("no position or velocity change within 5 ticks of the click: the keycap was not "
                             "hit, the key was not delivered, or the mod refused the action (see the server's "
                             "[cim-key] lines)")
        return out

    def motion(self):
        r = self.ctl("state")
        p = r.get("player") if isinstance(r.get("player"), dict) else r
        return {"position": _f3(p.get("position")), "velocity": _f3(p.get("velocity"))}

    def _screen_map(self):
        scr = self._apply_server_ids(self.ctl("screen"))
        slots = {}
        for s in scr.get("slots") or []:
            idx = s.get("slot", s.get("index"))
            cnt = int(s.get("count") or 0)
            slots[idx] = (norm_id(s.get("item")) if cnt else None, cnt)
        carried = scr.get("carried")
        cid = norm_id(carried.get("item")) if isinstance(carried, dict) and carried.get("count") else None
        if cid and not MODDED_NS_RE.match(cid):
            # The cursor stack is a carrier on the client (paper) but the server holds the modded id:
            # take it from /cim inspect inv 'cursor' when the counts agree (same rule as the slots).
            for s in self._server_inv() or []:
                if s["slot"] == "cursor" and s["id"] and MODDED_NS_RE.match(s["id"]) \
                        and s["count"] == int(carried.get("count") or 0):
                    cid = s["id"]
        return slots, cid

    def click_slot(self, index, mode="left", kind="inventory"):
        # horizon-ctl click-slot replies only with ok; changed/carried come from the screen before/after
        before, _ = self._screen_map()
        args = ["click-slot", index] + ([] if mode == "left" else [mode])
        self.ctl(*args)
        self._settle(5)  # same 5-tick read point as TRUTH
        after, carried = self._screen_map()
        return {"carried": carried, "changed": _changed(self.name, kind, before, after)}

    def clear_screen_map(self):
        return self._screen_map()

    def open_inventory(self):
        return {"screen": ours_kind(self.ctl("open-inventory"))}

    def close(self):
        return {"screen": ours_kind(self.ctl("close"))}

    def observe_block(self, pos):
        insp = self.inspect("block", *self._p(pos))
        if insp is not None and "state" in insp:
            st = norm_state(insp["state"])
            return {"state": st, "id": st.split("[", 1)[0]}
        r = self.ctl("block", *self._p(pos))
        st = norm_state(r.get("state") or r.get("block"))
        return {"state": st, "id": st.split("[", 1)[0]}

    def observe_inventory(self, fields=None):
        asked = norm_durability_fields(fields)
        raw = _reply_dict(self.ctl("inventory"))  # horizon-ctl may print a JSON string: parse it, else guard
        self._inv_raw = raw  # client-side reply: the only place durability is reported (see norm_durability)
        slots = self._server_inv()
        carried = raw.get("carried")
        cid = norm_id(carried.get("item")) if isinstance(carried, dict) and carried.get("count") else None
        if slots is not None:
            counts = {}
            for s in slots:
                if s["id"]:
                    counts[s["id"]] = counts.get(s["id"], 0) + s["count"]
            if cid:
                counts[cid] = counts.get(cid, 0) + int(carried.get("count", 0))
            out = {"counts": {k: v for k, v in counts.items() if v}, "carried": cid, "selected": None}
        else:
            out = norm_inventory(raw)
        if asked is not None:
            # the server's own stacks (inspect inv): the layer's damage for a modded stack, the carrier's otherwise
            entries = []
            for s in slots or []:
                if s.get("slot") == "cursor":
                    continue  # the client reply's "carried" is the truth side's cursor; truth lists no cursor slot
                entries.append((_server_slot_name(s), s["id"], s["count"], s.get("damage"), s.get("max_damage")))
            out["durability"] = durability_slots(entries, asked)
        return out

    def _hud_menu(self):
        """'/cim inspect screen' for the player when a menu is open on the server (drawn on the HUD by
        ScreenHud, which horizon-ctl reports as 'playing'), else None."""
        insp = self.inspect("screen", self.player)
        if not isinstance(insp, dict):
            return None  # no reply (inspect has no screen kind on this server build, or a non-object line)
        return insp if insp.get("open") else None

    def _screen_reply(self):
        """horizon-ctl screen; when Horizon says 'playing' and the server has a menu open, that menu
        (menu_type, screen name, slots) in the same shape as a truth-ctl screen reply."""
        r = self.ctl("screen")
        if ours_kind(r) != "playing":
            return r
        insp = self._hud_menu()
        if insp is None:
            return r
        return {"screen": insp.get("screen"), "menu_type": insp.get("menu_type"),
                "title": insp.get("title"), "slots": insp.get("slots") or [], "source": "server"}

    def observe_screen(self):
        return norm_screen(self._apply_server_ids(self._screen_reply()), self.name)

    def observe_player(self):
        return norm_player(self.ctl("state"))

    def screenshot(self, path):
        self.ctl("screenshot", path, timeout=60)
        return path

    def wait(self, ticks):
        self.ctl("wait", int(ticks), timeout=max(60, ticks / 20.0 + 30))
        return None

    def tp(self, x, y, z, yaw=0.0, pitch=0.0):
        self.ctl("tp", x, y, z)
        self.ctl("look", yaw, pitch)
        return None


def make_stack(name, lane=None):
    """lane: None (the single-client stand: TruthA / Lane_B / hz slot 3 / port 25599) or a lane dict from
    lanes.py with truth_player, truth_port, ours_player, hz_slot."""
    if name == "truth":
        if lane is None:
            return TruthStack()
        return TruthStack(port=int(lane["truth_port"]), player=lane["truth_player"])
    if name == "ours":
        if lane is None:
            return OursStack()
        return OursStack(hz_n=lane["hz_slot"], player=lane["ours_player"])
    raise SystemExit("unknown stack: %s" % name)
