#!/usr/bin/env python3
"""Generic port of mod core shaders onto the 26.3 item pipeline (marker branches).

inventory  list every core shader (json/vsh/fsh) in jars, nested jars and dirs, and say which
           ones the translator ports and why the others do not port.
build      write a resource pack whose core/item.vsh and core/item.fsh carry one marker branch
           per ported shader. Marker slots come from markers.json, assigned at build time.

Marker: one tint per item element, 24-bit RGB = (FAMILY_R, (slot << 4) | TAG_NIBBLE, 0).
The spin marker (tools/shader-spin) is R=0xE5 with G[7:4]=0xA. FAMILY_R must not be in
RESERVED_R. Slot 0 means unmarked. Marked elements lose their vertex colour (the tint is the
marker), so the port assumes the mod's own vertex colour is white.

Translation rules are in translate_*(). Anything not listed there is a reason to fail, and the
inventory prints that reason. Results are checked by glslangValidator when it is installed.
"""
import argparse
import io
import json
import os
import re
import shutil
import subprocess
import sys
import zipfile

FAMILY_R = 0xE8
TAG_NIBBLE = 0x5
SLOT_MAX = 15
RESERVED_R = (0xE5, 0xE6)
TRANSLUCENT_BLEND = {"func": "add", "srcrgb": "srcalpha", "dstrgb": "1-srcalpha"}

# Vertex attributes of the 26.3 item vertex format (core/item.vsh).
ITEM_ATTRS = {"Position": "vec3", "Color": "vec4", "UV0": "vec2", "UV1": "ivec2", "UV2": "ivec2", "Normal": "vec3"}
# Varyings of core/item.vsh -> core/item.fsh.
ITEM_VARYINGS = {"sphericalVertexDistance": "float", "cylindricalVertexDistance": "float",
                 "vertexColor": "vec4", "lightMapColor": "vec4", "overlayColor": "vec4", "texCoord0": "vec2"}
# 1.21.1 names that a mod may write or read, mapped onto the item varyings.
OUT_ALIAS = {"vertexDistance": "sphericalVertexDistance"}
IN_ALIAS = {"vertexDistance": "sphericalVertexDistance"}
# 1.21.1 uniform -> (status, 26.3 expression, needs globals.glsl). ok = same value,
# approx = different range, const = fixed value assumed.
UNIFORMS = {
    "ModelViewMat": ("ok", "ModelViewMat", False),
    "ProjMat": ("ok", "ProjMat", False),
    "ColorModulator": ("ok", "ColorModulator", False),
    "TextureMat": ("ok", "TextureMat", False),
    "FogColor": ("ok", "FogColor", False),
    "GameTime": ("ok", "GameTime", True),
    "Light0_Direction": ("ok", "Light0_Direction", False),
    "Light1_Direction": ("ok", "Light1_Direction", False),
    "FogStart": ("approx", "FogEnvironmentalStart", False),
    "FogEnd": ("approx", "FogEnvironmentalEnd", False),
    "FogShape": ("const", "0", False),
}
SAMPLERS = ("Sampler0", "Sampler1", "Sampler2")
FS_SAMPLERS = ("Sampler0",)  # the item fragment stage binds only Sampler0
VS_CALLS = {"fog_distance": (2, lambda a: f"fog_spherical_distance({a[0]})")}
FS_CALLS = {"linear_fog": (5, lambda a: f"apply_fog(({a[0]}), sphericalVertexDistance, "
                                       f"cylindricalVertexDistance, FogEnvironmentalStart, "
                                       f"FogEnvironmentalEnd, FogRenderDistanceStart, "
                                       f"FogRenderDistanceEnd, FogColor)")}
LEGACY_CALLS = ("linear_fog", "fog_distance")
DECL_IO = re.compile(r"^[ \t]*(?:layout\s*\([^)]*\)\s*)?(flat\s+|smooth\s+|noperspective\s+)?(in|out)\s+(\w+)\s+(\w+)\s*;[ \t]*$", re.M)
DECL_UNI = re.compile(r"^[ \t]*uniform\s+(\w+)\s+(\w+)\s*;[ \t]*$", re.M)
SHADER_PATH = re.compile(r"^assets/([a-z0-9_.-]+)/shaders/core/([^/]+)\.(json|vsh|fsh)$")
INCLUDE_PATH = re.compile(r"^assets/minecraft/shaders/include/([^/]+\.glsl)$")


def iter_entries(path, prefix=""):
    """Yield (relative path, bytes) for every file in a jar, nested jar, or directory."""
    if isinstance(path, str) and os.path.isdir(path):
        for root, _, files in os.walk(path):
            for f in files:
                full = os.path.join(root, f)
                rel = os.path.relpath(full, path).replace(os.sep, "/")
                if f.endswith(".jar"):
                    yield from iter_entries(full, prefix + rel + "!/")
                    continue
                with open(full, "rb") as fh:
                    yield prefix + rel, fh.read()
        return
    with zipfile.ZipFile(path) as z:
        for name in z.namelist():
            if name.endswith("/"):
                continue
            data = z.read(name)
            if name.startswith("META-INF/jarjar/") and name.endswith(".jar"):
                yield from iter_entries(io.BytesIO(data), prefix + name + "!/")
            else:
                yield prefix + name, data


def load_sources(paths):
    """Return ({id: {...}}, include names in the vanilla 26.3 include dir) from the given sources."""
    shaders, includes = {}, set()
    for p in paths:
        for rel, data in iter_entries(p):
            m = SHADER_PATH.match(rel.split("!/")[-1])
            if m:
                ns, name, kind = m.groups()
                sid = f"{ns}:{name}"
                entry = shaders.setdefault(sid, {"id": sid, "ns": ns, "name": name, "sources": {}})
                entry["sources"][kind] = data.decode("utf-8")
                entry.setdefault("source", rel)
                continue
            m = INCLUDE_PATH.match(rel)
            if m:
                includes.add(m.group(1))
    return shaders, includes


def load_client_base(client_jar):
    """Vanilla 26.3 item.vsh, item.fsh and include names from the client jar."""
    base, includes = {}, set()
    with zipfile.ZipFile(client_jar) as z:
        for name in z.namelist():
            if name in ("assets/minecraft/shaders/core/item.vsh", "assets/minecraft/shaders/core/item.fsh"):
                base[name.rsplit("/", 1)[1].split(".")[1]] = z.read(name).decode("utf-8")
            m = INCLUDE_PATH.match(name)
            if m:
                includes.add(m.group(1))
    return base, includes


def find_close(s, i):
    """Index of the bracket that closes the one at s[i] ('(' or '{')."""
    close = {"(": ")", "{": "}"}[s[i]]
    op = s[i]
    depth = 0
    for j in range(i, len(s)):
        if s[j] == op:
            depth += 1
        elif s[j] == close:
            depth -= 1
            if depth == 0:
                return j
    raise ValueError("unbalanced brackets")


def split_args(s):
    out, depth, cur = [], 0, ""
    for ch in s:
        if ch in "([":
            depth += 1
        elif ch in ")]":
            depth -= 1
        if ch == "," and depth == 0:
            out.append(cur)
            cur = ""
        else:
            cur += ch
    out.append(cur)
    return [a.strip() for a in out]


def rewrite_calls(text, table, errs):
    """Rewrite calls to 1.21.1 helpers into 26.3 calls. Arguments are rewritten first."""
    for name, (arity, fn) in table.items():
        pat = re.compile(r"(?<![\w.])" + name + r"\s*\(")
        pos = 0
        while True:
            m = pat.search(text, pos)
            if not m:
                break
            i = m.end() - 1
            j = find_close(text, i)
            args = [rewrite_calls(a, table, errs) for a in split_args(text[i + 1:j])]
            if len(args) != arity:
                errs.append(f"{name} called with {len(args)} arguments, expected {arity}")
                return text
            rep = fn(args)
            text = text[:m.start()] + rep + text[j + 1:]
            pos = m.start() + len(rep)
    return text


def rename_idents(text, mapping):
    if not mapping:
        return text
    keys = sorted(mapping, key=len, reverse=True)
    pat = re.compile(r"(?<![\w.])(" + "|".join(re.escape(k) for k in keys) + r")\b")
    return pat.sub(lambda m: mapping[m.group(1)], text)


def uses(text, name):
    return re.search(r"(?<![\w.])" + re.escape(name) + r"\b", text) is not None


def parse_stage(text, stage, inc_names, errs):
    """Split a 1.21.1 stage into prelude (helpers), main body and declarations."""
    text = re.sub(r"^[ \t]*#version[^\n]*\n", "", text, flags=re.M)
    text = re.sub(r"^[ \t]*#extension[^\n]*\n", "", text, flags=re.M)

    def moj(m):
        name = m.group(1)
        if name not in inc_names:
            errs.append(f"#moj_import <{name}> has no 26.3 include")
            return m.group(0)
        return f"#include <minecraft:{name}>"
    text = re.sub(r"^[ \t]*#moj_import\s*<([^>]+)>", moj, text, flags=re.M)
    decls = {"in": [], "out": [], "uniform": []}
    for m in DECL_IO.finditer(text):
        flat, direction, typ, name = m.groups()
        if flat:
            errs.append(f"{stage}: flat qualifier on {name} (not ported)")
        decls[direction].append((typ, name))
    for m in DECL_UNI.finditer(text):
        decls["uniform"].append((m.group(1), m.group(2)))
    text = DECL_IO.sub("", text)
    text = DECL_UNI.sub("", text)
    if re.search(r"^[ \t]*(layout\s*\([^)]*\)\s*)?(in|out|uniform)\s", text, re.M):
        errs.append(f"{stage}: I/O or uniform declaration not understood by the parser")
    m = re.search(r"void\s+main\s*\(\s*\)\s*\{", text)
    if not m:
        errs.append(f"{stage}: no void main()")
        return None
    j = find_close(text, m.end() - 1)
    body = text[m.end():j]
    prelude = text[:m.start()] + text[j + 1:]
    return {"prelude": prelude, "body": body, "decls": decls}


def helper_names(prelude):
    return set(re.findall(r"^[ \t]*(?:const\s+)?\w[\w\s]*?\s+(\w+)\s*\([^;{]*\)\s*\{", prelude, re.M)) - {"main"}


def uniform_map(decls, errs, notes, stage, globals_needed):
    ren = {}
    for typ, name in decls["uniform"]:
        if name in SAMPLERS:
            if typ != "sampler2D":
                errs.append(f"{stage}: {name} is not sampler2D")
            if stage == "fsh" and name not in FS_SAMPLERS:
                errs.append(f"fsh: {name} is not bound in the item fragment stage")
            continue
        if name not in UNIFORMS:
            errs.append(f"{stage}: uniform {name} ({typ}) has no 26.3 mapping")
            continue
        status, expr, needs_globals = UNIFORMS[name]
        if needs_globals:
            globals_needed.add(True)
        if status == "approx":
            notes.append(f"{stage}: uniform {name} approximated by {expr}")
        if status in ("approx", "const") or expr != name:
            ren[name] = expr
    return ren


def gen_vs(slot, p, inc_names, notes, errs, globals_needed):
    """Vertex stage: returns (prelude text, function text, produced item varyings)."""
    fn = f"cimPort_vs_{slot}"
    ren, decl, copies, produced, dropped = {}, [], [], set(), set()
    for typ, name in p["decls"]["in"]:
        if name not in ITEM_ATTRS:
            errs.append(f"vsh: attribute {name} is not in the item vertex format")
            continue
        if name == "Color":
            # The marked element's Color is the marker tint, not the mod's colour: the mod sees white.
            ren[name] = "cimIn_Color"
            decl.append(f"{typ} cimIn_Color = {typ}(1.0);")
            continue
        if typ == ITEM_ATTRS[name]:
            continue
        ren[name] = f"cimIn_{name}"
        decl.append(f"{typ} cimIn_{name} = {typ}({name});")
    for typ, name in p["decls"]["out"]:
        ren[name] = f"cimOut_{name}"
        decl.append(f"{typ} cimOut_{name};")
        target = name if name in ITEM_VARYINGS else OUT_ALIAS.get(name)
        if target is None:
            dropped.add(name)
            continue
        if ITEM_VARYINGS[target] != typ:
            errs.append(f"vsh: output {name} is {typ}, item varying {target} is {ITEM_VARYINGS[target]}")
            continue
        copies.append(f"{target} = cimOut_{name};")
        produced.add(target)
    ren.update(uniform_map(p["decls"], errs, notes, "vsh", globals_needed))
    helpers = helper_names(p["prelude"])
    ren.update({h: f"cimPort{slot}_{h}" for h in helpers})
    body = p["body"]
    if re.search(r"\breturn\b", body):
        errs.append("vsh: return inside main is not ported")
    body = rewrite_calls(body, VS_CALLS, errs)
    body = rename_idents(body, ren)
    prelude = rename_idents(rewrite_calls(p["prelude"], VS_CALLS, errs), ren)
    for name in LEGACY_CALLS:
        if re.search(r"(?<![\w.])" + name + r"\s*\(", body + prelude):
            errs.append(f"vsh: {name}() has no 26.3 equivalent in this stage")
    # Stage I/O that the helpers would need: a helper cannot read the stage inputs.
    for typ, name in p["decls"]["in"] + p["decls"]["out"]:
        if uses(p["prelude"], name):
            errs.append(f"vsh: helper code uses stage I/O {name}")
    defaults = []
    if "overlayColor" not in produced:
        defaults.append("overlayColor = vec4(0.0);")
    if "lightMapColor" not in produced:
        defaults.append("lightMapColor = sample_lightmap(Sampler2, UV2);")
    if "texCoord0" not in produced:
        defaults.append("texCoord0 = UV0;")
    lines = ["sphericalVertexDistance = fog_spherical_distance(Position);",
             "cylindricalVertexDistance = fog_cylindrical_distance(Position);"]
    func = (f"void {fn}() {{\n    " + "\n    ".join(decl + lines) + "\n    " + body.strip("\n")
            + "\n    " + "\n    ".join(copies + defaults) + "\n}\n")
    return prelude, func, produced, dropped


def gen_fs(slot, p, inc_names, notes, errs, globals_needed, vs_produced):
    fn = f"cimPort_fs_{slot}"
    ren, decl = {}, []
    for typ, name in p["decls"]["in"]:
        item = name if name in ITEM_VARYINGS else IN_ALIAS.get(name)
        if item is None:
            if uses(p["body"], name) or uses(p["prelude"], name):
                errs.append(f"fsh: input {name} has no item varying")
            continue
        if ITEM_VARYINGS[item] != typ:
            errs.append(f"fsh: input {name} is {typ}, item varying {item} is {ITEM_VARYINGS[item]}")
            continue
        if item != name:
            ren[name] = item
    outs = p["decls"]["out"]
    if len(outs) != 1 or outs[0][0] != "vec4":
        errs.append(f"fsh: expected one vec4 output, found {outs}")
        return None, None
    ren[outs[0][1]] = "cimFragOut"
    decl.append("vec4 cimFragOut;")
    ren.update(uniform_map(p["decls"], errs, notes, "fsh", globals_needed))
    helpers = helper_names(p["prelude"])
    ren.update({h: f"cimPort{slot}_{h}" for h in helpers})
    body = p["body"]
    if re.search(r"\breturn\b", body):
        errs.append("fsh: return inside main is not ported")
    body = rewrite_calls(body, FS_CALLS, errs)
    body = rename_idents(body, ren)
    prelude = rename_idents(rewrite_calls(p["prelude"], FS_CALLS, errs), ren)
    for name in LEGACY_CALLS:
        if re.search(r"(?<![\w.])" + name + r"\s*\(", body + prelude):
            errs.append(f"fsh: {name}() left untranslated")
    func = (f"vec4 {fn}() {{\n    " + "\n    ".join(decl) + "\n    " + body.strip("\n")
            + "\n    return cimFragOut;\n}\n")
    return prelude, func


def translate(sh, inc_names, slot):
    """Return a port record: status, reasons, notes, and the generated pieces."""
    rec = {"id": sh["id"], "slot": slot, "status": "ok", "reasons": [], "notes": [], "pipeline": None}
    errs, notes = [], []
    src = sh["sources"]
    if sh["ns"] == "minecraft":
        rec.update(status="skip", reasons=["vanilla core override; not a mod shader"])
        return rec
    if not {"json", "vsh", "fsh"} <= set(src):
        rec.update(status="fail", reasons=[f"missing {sorted({'json', 'vsh', 'fsh'} - set(src))}"])
        return rec
    try:
        js = json.loads(src["json"])
    except ValueError as e:
        rec.update(status="fail", reasons=[f"json: {e}"])
        return rec
    blend = js.get("blend")
    if blend is None:
        rec["pipeline"] = "item_cutout"
    elif blend == TRANSLUCENT_BLEND or {k: blend.get(k) for k in TRANSLUCENT_BLEND} == TRANSLUCENT_BLEND:
        rec["pipeline"] = "item_translucent (BlendFunction.TRANSLUCENT, RGB identical)"
    else:
        errs.append(f"blend {json.dumps(blend)} is not an item pipeline blend (only none or TRANSLUCENT)")
    for a in js.get("attributes", []):
        if a not in ITEM_ATTRS:
            errs.append(f"attribute {a} is not in the item vertex format")
    for s in js.get("samplers", []):
        if s["name"] not in SAMPLERS:
            errs.append(f"sampler {s['name']} is not bound by the item pipeline")
    globals_needed = set()
    vp = parse_stage(src["vsh"], "vsh", inc_names, errs)
    fp = parse_stage(src["fsh"], "fsh", inc_names, errs)
    if vp is None or fp is None:
        rec.update(status="fail", reasons=errs)
        return rec
    vprelude, vfunc, produced, _ = gen_vs(slot, vp, inc_names, notes, errs, globals_needed)
    fprelude, ffunc = gen_fs(slot, fp, inc_names, notes, errs, globals_needed, produced)
    rec["notes"] = notes
    if errs:
        rec.update(status="fail", reasons=errs)
        return rec
    rec["_pieces"] = {"vs_prelude": vprelude, "vs_func": vfunc, "fs_prelude": fprelude,
                      "fs_func": ffunc, "globals": bool(globals_needed)}
    return rec


def assemble(base_vsh, base_fsh, recs):
    """Insert the marker branches into the vanilla 26.3 item shaders."""
    marked = [r for r in recs if r["status"] == "ok"]
    if not marked:
        return base_vsh, base_fsh
    need_globals = any(r["_pieces"]["globals"] for r in marked)
    inc = "#include <minecraft:globals.glsl>\n" if need_globals else ""
    vs_pre = "".join(r["_pieces"]["vs_prelude"] + "\n" + r["_pieces"]["vs_func"] for r in marked)
    fs_pre = "".join(r["_pieces"]["fs_prelude"] + "\n" + r["_pieces"]["fs_func"] for r in marked)
    vs_sel = "".join(
        f"            if ((cimPortMG >> 4) == {r['slot']}) {{ cimPortSlot = {r['slot']}; cimPort_vs_{r['slot']}(); return; }}\n"
        for r in marked)
    fs_sel = "".join(f"    if (cimPortSlot == {r['slot']}) {{ fragColor = cimPort_fs_{r['slot']}(); return; }}\n"
                     for r in marked)
    vsh_head = ("#ifndef OIT_ALPHA_ONLY\n" + inc + "layout(location = 7) flat out int cimPortSlot;\n"
                + vs_pre + "#endif\n\n")
    vsh_main = ("void main() {\n#ifndef OIT_ALPHA_ONLY\n    cimPortSlot = 0;\n    {\n"
                "        int cimPortMR = int(Color.r * 255.0 + 0.5);\n"
                "        int cimPortMG = int(Color.g * 255.0 + 0.5);\n"
                f"        if (cimPortMR == 0x{FAMILY_R:02X} && (cimPortMG & 15) == {TAG_NIBBLE}) {{\n"
                + vs_sel + "        }\n    }\n#endif\n")
    fsh_head = ("#ifndef OIT_ALPHA_ONLY\n" + inc + "layout(location = 7) flat in int cimPortSlot;\n"
                + fs_pre + "#endif\n\n")
    fsh_main = "void main() {\n#ifndef OIT_ALPHA_ONLY\n" + fs_sel + "#endif\n"
    vsh = base_vsh.replace("void main() {\n", vsh_head + vsh_main, 1)
    fsh = base_fsh.replace("void main() {\n", fsh_head + fsh_main, 1)
    return vsh, fsh


def strip_pieces(rec):
    rec = dict(rec)
    rec.pop("_pieces", None)
    return rec


def load_registry(path):
    if os.path.exists(path):
        with open(path, encoding="utf-8") as fh:
            reg = json.load(fh)
    else:
        reg = {}
    reg.setdefault("family_r", FAMILY_R)
    reg.setdefault("tag_nibble", TAG_NIBBLE)
    reg.setdefault("reserved_r", [f"0x{v:02X}" for v in RESERVED_R])
    reg.setdefault("slots", {})
    return reg


def assign_slots(reg, ids):
    """Keep existing slot numbers. Give new ids the lowest free slot."""
    used = set(reg["slots"].values())
    for sid in sorted(ids):
        if sid in reg["slots"]:
            continue
        free = [s for s in range(1, SLOT_MAX + 1) if s not in used]
        if not free:
            return False
        reg["slots"][sid] = free[0]
        used.add(free[0])
    return True


def tint_for(slot, marked=True):
    if not marked:
        return 0xFFFFFF
    return (FAMILY_R << 16) | (((slot << 4) | TAG_NIBBLE) << 8)


def safe(sid):
    return re.sub(r"[^a-z0-9_]", "_", sid.lower())


def write_test_items(out_dir, recs):
    """One cube per ported shader, marked and unmarked (control), same model, stone texture."""
    mdir = os.path.join(out_dir, "assets", "cimport", "models", "item")
    idir = os.path.join(out_dir, "assets", "cimport", "items")
    os.makedirs(mdir, exist_ok=True)
    os.makedirs(idir, exist_ok=True)
    model = {"textures": {"all": "minecraft:block/stone", "particle": "minecraft:block/stone"},
             "elements": [{"from": [2, 2, 2], "to": [14, 14, 14], "faces": {
                 d: {"texture": "#all", "tintindex": 0} for d in ("down", "up", "north", "south", "west", "east")}}]}
    names = []
    for r in recs:
        if r["status"] != "ok":
            continue
        base = f"port_{safe(r['id'])}"
        for variant, marked in (("marked", True), ("control", False)):
            name = f"{base}_{variant}"
            with open(os.path.join(mdir, name + ".json"), "w", encoding="utf-8") as fh:
                json.dump(model, fh, indent=1)
            item = {"model": {"type": "minecraft:model", "model": f"cimport:item/{name}",
                              "tints": [{"type": "minecraft:constant", "value": tint_for(r["slot"], marked)}]}}
            with open(os.path.join(idir, name + ".json"), "w", encoding="utf-8") as fh:
                json.dump(item, fh, indent=1)
            names.append((r["id"], variant, f"cimport:{name}", tint_for(r["slot"], marked)))
    return names


def glslang_check(text, stage, workdir):
    exe = shutil.which("glslangValidator")
    if not exe:
        return "glslangValidator not installed"
    path = os.path.join(workdir, f"check.{stage}")
    with open(path, "w", encoding="utf-8") as fh:
        fh.write(text)
    r = subprocess.run([exe, "-S", stage, path], capture_output=True, text=True)
    return "" if r.returncode == 0 else (r.stdout + r.stderr).strip()[:600]


def expand_includes(text, inc_dir, depth=0):
    def rep(m):
        with open(os.path.join(inc_dir, m.group(1)), encoding="utf-8") as fh:
            return expand_includes(fh.read(), inc_dir, depth + 1)
    return re.sub(r"#include\s*<minecraft:([^>]+)>", rep, text) if depth < 8 else text


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    inv = sub.add_parser("inventory")
    inv.add_argument("--source", nargs="+", required=True)
    inv.add_argument("--client-jar", required=True)
    inv.add_argument("--json")
    b = sub.add_parser("build")
    b.add_argument("--source", nargs="+", required=True)
    b.add_argument("--client-jar", required=True)
    b.add_argument("--registry", required=True)
    b.add_argument("--out", required=True)
    b.add_argument("--json")
    b.add_argument("--check", action="store_true")
    args = ap.parse_args(argv)

    shaders, _ = load_sources(args.source)
    base, inc_names = load_client_base(args.client_jar)
    mods = {sid: sh for sid, sh in shaders.items() if sh["ns"] != "minecraft"}
    reg = load_registry(args.registry) if args.cmd == "build" else {"slots": {}}
    if args.cmd == "build" and not assign_slots(reg, sorted(mods)):
        sys.exit("no free marker slot")
    recs = []
    for sid in sorted(shaders):
        slot = reg["slots"].get(sid, 0)
        recs.append(translate(shaders[sid], inc_names, slot if slot else 1))
    report = {"shaders": [strip_pieces(r) for r in recs], "markers": reg, "tints": {}}
    for r in recs:
        print(f"{r['status']:5} {r['id']:40} {'; '.join(r['reasons'] or r['notes'])[:220]}")
    if args.cmd == "inventory":
        if args.json:
            with open(args.json, "w", encoding="utf-8") as fh:
                json.dump(report, fh, indent=1)
        return 0

    ok = [r for r in recs if r["status"] == "ok"]
    for r in ok:
        r["slot"] = reg["slots"][r["id"]]
    vsh, fsh = assemble(base["vsh"], base["fsh"], ok)
    os.makedirs(os.path.join(args.out, "assets", "minecraft", "shaders", "core"), exist_ok=True)
    with open(os.path.join(args.out, "assets", "minecraft", "shaders", "core", "item.vsh"), "w", encoding="utf-8") as fh:
        fh.write(vsh)
    with open(os.path.join(args.out, "assets", "minecraft", "shaders", "core", "item.fsh"), "w", encoding="utf-8") as fh:
        fh.write(fsh)
    with open(os.path.join(args.out, "pack.mcmeta"), "w", encoding="utf-8") as fh:
        json.dump({"pack": {"description": "cimport: shader port test pack (test only)",
                            "min_format": 97, "max_format": 97}}, fh, indent=1)
    names = write_test_items(args.out, ok)
    report["tints"] = [{"id": i, "variant": v, "item": n, "tint": t} for i, v, n, t in names]
    with open(args.registry, "w", encoding="utf-8") as fh:
        json.dump(reg, fh, indent=1, sort_keys=True)
    if args.check:
        tmp = args.out + "/.check"
        os.makedirs(tmp, exist_ok=True)
        with zipfile.ZipFile(args.client_jar) as z:
            incdir = os.path.join(tmp, "include")
            os.makedirs(incdir, exist_ok=True)
            for n in z.namelist():
                m = INCLUDE_PATH.match(n)
                if m:
                    with open(os.path.join(incdir, m.group(1)), "wb") as fh:
                        fh.write(z.read(n))
        for stage, text in (("vert", vsh), ("frag", fsh)):
            full = expand_includes(text, incdir)
            err = glslang_check(full, stage, tmp)
            print(f"glslang {stage}: {'ok' if not err else err}")
            report.setdefault("glslang", {})[stage] = err or "ok"
        shutil.rmtree(tmp, ignore_errors=True)
    if args.json:
        with open(args.json, "w", encoding="utf-8") as fh:
            json.dump(report, fh, indent=1)
    return 0


if __name__ == "__main__":
    sys.exit(main())
