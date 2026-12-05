#!/usr/bin/env python3
"""Generic port of mod shader programs onto the 26.3 item pipeline (marker branches).

inventory  index every shader file in the given jars (nested jars included), translate every
           program JSON that is not a vanilla override, and report each program as ok, adapter
           (needs something the item pipeline cannot give: framebuffers, post passes, compute,
           tessellation, geometry, additive blend, Veil buffers) or fail (translator rule missing).
build      write a resource pack whose core/item.vsh and core/item.fsh carry one marker branch
           per selected program. Selection is by catalog usage: only programs that a catalog
           RenderType names (and that translate ok) get a branch. Marker slots come from
           markers.json and are assigned at build time.

Marker: one tint per item element, 24-bit RGB = (FAMILY_R, (slot << 4) | TAG_NIBBLE, 0).
The spin marker (tools/shader-spin) is R=0xE5 with G[7:4]=0xA. FAMILY_R must not be in
RESERVED_R. Slot 0 means unmarked. A marked element loses its vertex colour (the tint is the
marker), so the translated mod sees white.

Rules are listed in the functions below. Each rule is tested in tools/shader-port/test_shaderport.py
against golden files in tools/shader-port/golden/.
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
# 1.21.1 names that a mod writes or reads, mapped onto item varyings (same type).
OUT_ALIAS = {"vertexDistance": "sphericalVertexDistance"}
IN_ALIAS = {"vertexDistance": "sphericalVertexDistance"}
# 1.21.1 uniform -> (status, 26.3 expression, needs globals.glsl).
# ok: same value, different place. approx: different range. const: fixed value assumed.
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
# Helper calls of 1.21.1 that have a 26.3 equivalent. (arity, rewrite)
# name -> {arity: rewrite}. fog_distance(pos, shape) uses pos as is (the item convention);
# fog_distance(modelViewMat, pos, shape) transforms pos first, as 1.21.1 does.
VS_CALLS = {"fog_distance": {2: lambda a: f"fog_spherical_distance({a[0]})",
                             3: lambda a: f"fog_spherical_distance(({a[0]} * vec4({a[1]}, 1.0)).xyz)"}}
FS_CALLS = {"linear_fog": {5: lambda a: f"apply_fog(({a[0]}), sphericalVertexDistance, "
                                       f"cylindricalVertexDistance, FogEnvironmentalStart, "
                                       f"FogEnvironmentalEnd, FogRenderDistanceStart, "
                                       f"FogRenderDistanceEnd, FogColor)"}}
LEGACY_CALLS = ("linear_fog", "fog_distance")
# Declarations at top level of a stage.
DECL_IO = re.compile(r"^[ \t]*(?:layout\s*\([^)]*\)\s*)?(flat\s+|smooth\s+|noperspective\s+)?(in|out)\s+(\w+)\s+(\w+)\s*;[ \t]*$", re.M)
DECL_UNI = re.compile(r"^[ \t]*uniform\s+(\w+)(?:\[\d*\])?\s+(\w+)(?:\[\d*\])?\s*;[ \t]*$", re.M)
# assets/<ns>/<root>/shaders/<kind>/<rest>. Veil roots its shaders under pinwheel/.
SHADER_FILE = re.compile(r"^assets/([^/]+)/(?:[^/]+/)*?shaders/(?:([^/]+)/)?(.+)$")
PROGRAM_EXT = (".vsh", ".fsh", ".comp", ".tesh", ".tcsh", ".gsh")
# Messages with this prefix mean "an adapter is needed" (the item pipeline or a pack cannot supply it).
# Other messages are translator gaps (a rule is missing) and make the program fail.
ADAPT = "adapter: "
EXTRA_LOCATIONS = range(8, 16)  # item stages use 0..5 (6 with GLINT) and 7 (the marker slot)


def iter_entries(path, prefix=""):
    """Yield (path, bytes) for every file in a jar, a nested jar (META-INF/jarjar), or a directory."""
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


def index_sources(paths):
    """{(ns, kind, rest): (source path, text)} for every shader file (kind '' for files at shaders/ root)."""
    index = {}
    for p in paths:
        for rel, data in iter_entries(p):
            inner = rel.split("!/")[-1]
            m = SHADER_FILE.match(inner)
            if not m:
                continue
            ns, kind, rest = m.group(1), m.group(2) or "", m.group(3)
            index[(ns, kind, rest)] = (rel, data.decode("utf-8", errors="replace"))
    return index


def load_client_base(client_jar):
    """Vanilla 26.3 item.vsh, item.fsh and the 26.3 include names from the client jar."""
    base, includes = {}, set()
    with zipfile.ZipFile(client_jar) as z:
        for name in z.namelist():
            if name == "assets/minecraft/shaders/core/item.vsh":
                base["vsh"] = z.read(name).decode("utf-8")
            elif name == "assets/minecraft/shaders/core/item.fsh":
                base["fsh"] = z.read(name).decode("utf-8")
            m = re.match(r"^assets/minecraft/shaders/include/([^/]+\.glsl)$", name)
            if m:
                includes.add(m.group(1))
    return base, includes


def find_close(s, i):
    """Index of the bracket that closes the one at s[i] ('(' or '{')."""
    op = s[i]
    close = {"(": ")", "{": "}"}[op]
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
    for name, by_arity in table.items():
        pat = re.compile(r"(?<![\w.])" + name + r"\s*\(")
        pos = 0
        while True:
            m = pat.search(text, pos)
            if not m:
                break
            i = m.end() - 1
            j = find_close(text, i)
            args = [rewrite_calls(a, table, errs) for a in split_args(text[i + 1:j])]
            fn = by_arity.get(len(args))
            if fn is None:
                errs.append(f"{name} called with {len(args)} arguments, no 26.3 rule for that arity")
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


def expand_mod_includes(text, index, errs, depth=0):
    """Inline mod includes (#include ns:path, Veil style). 26.3 includes (minecraft:) stay as they are.

    A mod's includes live in its own namespace (assets/<ns>/.../shaders/include/<path>.glsl), so the
    lookup is (ns, 'include', path + '.glsl'). A missing file is an error, never a silent drop.
    """
    if depth > 8:
        errs.append("include depth over 8")
        return text

    def rep(m):
        ref_ns, ref_path = m.group(1), m.group(2)
        if ref_ns == "minecraft":
            return m.group(0)
        name = ref_path if ref_path.endswith(".glsl") else ref_path + ".glsl"
        hit = index.get((ref_ns, "include", name))
        if hit is None:
            errs.append(f"include {ref_ns}:{ref_path} not found in the jars")
            return m.group(0)
        return expand_mod_includes(hit[1], index, errs, depth + 1)
    return re.sub(r"^[ \t]*#include\s*<?([a-z0-9_.-]+):([^>\s]+)>?[ \t]*$", rep, text, flags=re.M)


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
    decls = {"in": [], "out": [], "uniform": [], "flat": set()}
    for m in DECL_IO.finditer(text):
        flat, direction, typ, name = m.groups()
        if flat:
            decls["flat"].add(name)
        decls[direction].append((typ, name))
    if re.search(r"layout\s*\(\s*std140\s*\)\s*uniform", text):
        errs.append(ADAPT + "mod uniform block (std140): its fields need per-instance data, not a 26.3 Globals mapping")
    for m in DECL_UNI.finditer(text):
        decls["uniform"].append((m.group(1), m.group(2)))
    text = DECL_IO.sub("", text)
    text = DECL_UNI.sub("", text)
    stray = re.search(r"^[ \t]*(layout\s*\([^)]*\)\s*)?(in|out|uniform)\s.*$", text, re.M)
    if stray:
        errs.append(f"{stage}: I/O or uniform declaration not understood by the parser: {stray.group(0).strip()[:90]}")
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
                errs.append(f"fsh: sampler {name} is not bound in the item fragment stage")
            continue
        if typ.startswith("sampler"):
            errs.append(ADAPT + f"{stage}: sampler {name} ({typ}) is bound by a post chain or Veil buffer, not by the item pipeline")
            continue
        if name not in UNIFORMS:
            errs.append(ADAPT + f"{stage}: uniform {name} ({typ}) is set by mod code or another pipeline; it needs per-instance vertex data")
            continue
        status, expr, needs_globals = UNIFORMS[name]
        if needs_globals:
            globals_needed.add(True)
        if status == "approx":
            notes.append(f"{stage}: uniform {name} approximated by {expr}")
        if status in ("approx", "const") or expr != name:
            ren[name] = expr
    return ren


def gen_vs(slot, p, notes, errs, globals_needed, fs_names):
    """Vertex stage: returns (prelude text, function text, item varyings produced, extra varyings)."""
    fn = f"cimPort_vs_{slot}"
    ren, decl, copies, produced, extras = {}, [], [], set(), []
    for typ, name in p["decls"]["in"]:
        if name not in ITEM_ATTRS:
            errs.append(ADAPT + f"vsh: vertex attribute {name} is not in the item vertex format (needs another vertex format)")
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
            if name in fs_names:
                # Not an item varying, but the fragment stage reads it: a extra varying (own location).
                extras.append((name, typ, name in p["decls"]["flat"]))
                copies.append(f"cimV{slot}_{name} = cimOut_{name};")
            continue  # otherwise dropped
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
    body = rename_idents(rewrite_calls(body, VS_CALLS, errs), ren)
    prelude = rename_idents(rewrite_calls(p["prelude"], VS_CALLS, errs), ren)
    for name in LEGACY_CALLS:
        if re.search(r"(?<![\w.])" + name + r"\s*\(", body + prelude):
            errs.append(f"vsh: {name}() has no 26.3 equivalent in this stage")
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
    return prelude, func, produced, extras


def gen_fs(slot, p, notes, errs, globals_needed, vs_extras):
    fn = f"cimPort_fs_{slot}"
    ren, decl = {}, []
    for typ, name in p["decls"]["in"]:
        item = name if name in ITEM_VARYINGS else IN_ALIAS.get(name)
        if item is None:
            if name in vs_extras:
                if vs_extras[name] != typ:
                    errs.append(f"fsh: extra varying {name} is {typ}, the vertex stage writes {vs_extras[name]}")
                ren[name] = f"cimV{slot}_{name}"
                continue
            if uses(p["body"], name) or uses(p["prelude"], name):
                errs.append(f"fsh: input {name} has no producer in the vertex stage")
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
    body = rename_idents(rewrite_calls(body, FS_CALLS, errs), ren)
    prelude = rename_idents(rewrite_calls(p["prelude"], FS_CALLS, errs), ren)
    for name in LEGACY_CALLS:
        if re.search(r"(?<![\w.])" + name + r"\s*\(", body + prelude):
            errs.append(f"fsh: {name}() left untranslated")
    func = (f"vec4 {fn}() {{\n    " + "\n    ".join(decl) + "\n    " + body.strip("\n")
            + "\n    return cimFragOut;\n}\n")
    return prelude, func


def program_siblings(index, ns, kind, base):
    """Stage files that sit next to a program JSON, keyed by extension."""
    return {ext: index[(ns, kind, base + ext)] for ext in PROGRAM_EXT if (ns, kind, base + ext) in index}


def resolve_ref(index, ref, kind):
    """A program JSON names its stages as ns:path. Try the program's kind, then core and program."""
    ns, path = ref.split(":", 1) if ":" in ref else ("minecraft", ref)
    for k in (kind, "core", "program"):
        if (ns, k, path + ".vsh") in index or (ns, k, path + ".fsh") in index:
            return ns, k, path
    return ns, kind, path


def adapter_reasons(js, siblings):
    """Reasons a program needs more than the item pipeline can give. Empty list = none found."""
    reasons = []
    labels = {".comp": "compute stage", ".tesh": "tessellation stage", ".tcsh": "tessellation stage",
              ".gsh": "geometry stage"}
    for ext in siblings:
        if ext in labels:
            reasons.append(f"{labels[ext]} ({ext}): needs an adapter")
    if "passes" in js:
        reasons.append("post pass chain (passes): needs a post effect")
    for key, val in (js.get("textures") or {}).items():
        if isinstance(val, dict) and val.get("type") == "framebuffer":
            reasons.append(f"framebuffer input {key} ({val.get('name')}): screen read needs a post effect")
        elif isinstance(val, str) and val.startswith("veil:"):
            reasons.append(f"Veil buffer input {key} ({val}): needs the Veil buffer, not in the item pipeline")
    blend = js.get("blend")
    if isinstance(blend, dict) and blend.get("dstrgb") == "one" and blend.get("func", "add") == "add":
        reasons.append("additive blend: no item pipeline has it (BlendFunction.ADDITIVE is not used by item pipelines)")
    return reasons


def translate(prog, index, inc_names, slot):
    """Port record for one program JSON. prog = {'ns', 'kind', 'name', 'json'}."""
    rec = {"id": f"{prog['ns']}:{prog['kind']}/{prog['name']}", "slot": slot, "status": "ok", "reasons": [],
           "notes": [], "pipeline": None}
    if prog["ns"] == "minecraft":
        rec.update(status="skip", reasons=["vanilla core override; not a mod shader"])
        return rec
    try:
        js = json.loads(prog["json"])
    except ValueError as e:
        rec.update(status="fail", reasons=[f"json: {e}"])
        return rec
    if not isinstance(js, dict) or "vertex" not in js or "fragment" not in js:
        rec.update(status="skip", reasons=["no vertex/fragment in JSON: not a program"])
        return rec
    sib = program_siblings(index, prog["ns"], prog["kind"], prog["name"])
    reasons = adapter_reasons(js, sib)
    if reasons:
        rec.update(status="adapter", reasons=reasons)
        return rec
    errs, notes = [], []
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
    vns, vkind, vpath = resolve_ref(index, js["vertex"], prog["kind"])
    fns, fkind, fpath = resolve_ref(index, js["fragment"], prog["kind"])
    vsrc = index.get((vns, vkind, vpath + ".vsh"))
    fsrc = index.get((fns, fkind, fpath + ".fsh"))
    if vsrc is None or fsrc is None:
        rec.update(status="fail", reasons=[f"vertex/fragment source not found for {js['vertex']} / {js['fragment']}"])
        return rec
    vtext = expand_mod_includes(vsrc[1], index, errs)
    ftext = expand_mod_includes(fsrc[1], index, errs)
    globals_needed = set()
    vp = parse_stage(vtext, "vsh", inc_names, errs)
    fp = parse_stage(ftext, "fsh", inc_names, errs)
    if vp is None or fp is None:
        rec.update(status="fail", reasons=errs)
        return rec
    # Only inputs the fragment body or helpers read need a varying from the vertex stage.
    fs_names = {n for _, n in fp["decls"]["in"] if uses(fp["body"], n) or uses(fp["prelude"], n)}
    vprelude, vfunc, _, extras = gen_vs(slot, vp, notes, errs, globals_needed, fs_names)
    fprelude, ffunc = gen_fs(slot, fp, notes, errs, globals_needed, {n: t for n, t, _ in extras})
    rec["notes"] = notes
    if errs or ffunc is None:
        rec.update(status="adapter" if any(e.startswith(ADAPT) for e in errs) else "fail",
                   reasons=[e[len(ADAPT):] if e.startswith(ADAPT) else e for e in errs] or ["fragment stage not translated"])
        return rec
    rec["_pieces"] = {"vs_prelude": vprelude, "vs_func": vfunc, "fs_prelude": fprelude,
                      "fs_func": ffunc, "globals": bool(globals_needed), "extras": extras, "slot": slot}
    return rec


def assemble(base_vsh, base_fsh, recs):
    """Insert the marker branches into the vanilla 26.3 item shaders."""
    marked = [r for r in recs if r["status"] == "ok"]
    if not marked:
        return base_vsh, base_fsh
    need_globals = any(r["_pieces"]["globals"] for r in marked)
    inc = "#include <minecraft:globals.glsl>\n" if need_globals else ""
    vs_extra_decl, fs_extra_decl = "", ""
    locs = iter(EXTRA_LOCATIONS)
    for r in marked:
        for name, typ, flat in r["_pieces"]["extras"]:
            loc = next(locs, None)
            if loc is None:
                raise ValueError(f"more than {len(EXTRA_LOCATIONS)} extra varyings: {r['id']} {name}")
            q = "flat " if flat else ""
            vs_extra_decl += f"layout(location = {loc}) {q}out {typ} cimV{r['slot']}_{name};\n"
            fs_extra_decl += f"layout(location = {loc}) {q}in {typ} cimV{r['slot']}_{name};\n"
    vs_pre = "".join(r["_pieces"]["vs_prelude"] + "\n" + r["_pieces"]["vs_func"] for r in marked)
    fs_pre = "".join(r["_pieces"]["fs_prelude"] + "\n" + r["_pieces"]["fs_func"] for r in marked)
    vs_sel = "".join(
        f"            if ((cimPortMG >> 4) == {r['slot']}) {{ cimPortSlot = {r['slot']}; cimPort_vs_{r['slot']}(); return; }}\n"
        for r in marked)
    fs_sel = "".join(f"    if (cimPortSlot == {r['slot']}) {{ fragColor = cimPort_fs_{r['slot']}(); return; }}\n"
                     for r in marked)
    vsh_head = ("#ifndef OIT_ALPHA_ONLY\n" + inc + "layout(location = 7) flat out int cimPortSlot;\n"
                + vs_extra_decl + vs_pre + "#endif\n\n")
    vsh_main = ("void main() {\n#ifndef OIT_ALPHA_ONLY\n    cimPortSlot = 0;\n    {\n"
                "        int cimPortMR = int(Color.r * 255.0 + 0.5);\n"
                "        int cimPortMG = int(Color.g * 255.0 + 0.5);\n"
                f"        if (cimPortMR == 0x{FAMILY_R:02X} && (cimPortMG & 15) == {TAG_NIBBLE}) {{\n"
                + vs_sel + "        }\n    }\n#endif\n")
    fsh_head = ("#ifndef OIT_ALPHA_ONLY\n" + inc + "layout(location = 7) flat in int cimPortSlot;\n"
                + fs_extra_decl + fs_pre + "#endif\n\n")
    fsh_main = "void main() {\n#ifndef OIT_ALPHA_ONLY\n" + fs_sel + "#endif\n"
    vsh = base_vsh.replace("void main() {\n", vsh_head + vsh_main, 1)
    fsh = base_fsh.replace("void main() {\n", fsh_head + fsh_main, 1)
    return vsh, fsh


def load_registry(path):
    reg = {}
    if os.path.exists(path):
        with open(path, encoding="utf-8") as fh:
            reg = json.load(fh)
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
    """One cube per selected program, marked and unmarked (control), same model, stone texture."""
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


def expand_26_includes(text, inc_dir, depth=0):
    def rep(m):
        with open(os.path.join(inc_dir, m.group(1)), encoding="utf-8") as fh:
            return expand_26_includes(fh.read(), inc_dir, depth + 1)
    return re.sub(r"#include\s*<minecraft:([^>]+)>", rep, text) if depth < 8 else text


def programs_of(index):
    """Every shader JSON in kind core or program, as {ns, kind, name, json}."""
    progs = []
    for (ns, kind, rest), (_, text) in sorted(index.items()):
        if kind in ("core", "program") and rest.endswith(".json"):
            progs.append({"ns": ns, "kind": kind, "name": rest[:-5], "json": text})
    return progs


def library_files(index):
    """Non-program shader files (includes, Veil modifiers, Flywheel libraries): counted, not translated."""
    counts = {}
    for (ns, kind, _rest) in index:
        if kind in ("core", "program"):
            continue
        key = f"{ns}/{kind or '(root)'}"
        counts[key] = counts.get(key, 0) + 1
    return counts


def catalog_usage(catalog_dir):
    """{shader id: [mods]} for every catalog RenderType shader name."""
    use = {}
    if not catalog_dir or not os.path.isdir(catalog_dir):
        return use
    for mod in sorted(os.listdir(catalog_dir)):
        path = os.path.join(catalog_dir, mod, "shaders.json")
        if not os.path.isfile(path):
            continue
        with open(path, encoding="utf-8") as fh:
            data = json.load(fh)
        for rt in data.get("render_types", []):
            sid = rt.get("shader")
            if sid:
                use.setdefault(sid, set()).add(mod)
    return {k: sorted(v) for k, v in use.items()}


def write_table(path, recs, libs):
    lines = ["| program | status | catalog mods | reasons / notes |", "|---|---|---|---|"]
    for r in sorted(recs, key=lambda x: (x["status"], x["id"])):
        why = "; ".join(r["reasons"] or r["notes"]) or ("item_translucent" if r["status"] == "ok" else "")
        lines.append(f"| {r['id']} | {r['status']} | {', '.join(r.get('catalog_mods', [])) or '-'} | {why[:260]} |")
    counts = {}
    for r in recs:
        counts[r["status"]] = counts.get(r["status"], 0) + 1
    lines.append("")
    lines.append("Counts: " + ", ".join(f"{k} {v}" for k, v in sorted(counts.items())))
    lines.append("Non-program files: " + ", ".join(f"{k} {v}" for k, v in sorted(libs.items())))
    with open(path, "w", encoding="utf-8") as fh:
        fh.write("\n".join(lines) + "\n")


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)
    for name in ("inventory", "build"):
        p = sub.add_parser(name)
        p.add_argument("--source", nargs="+", required=True)
        p.add_argument("--client-jar", required=True)
        p.add_argument("--catalog", help="catalog dir (capture-client/catalog) for render-type usage")
        p.add_argument("--json")
        p.add_argument("--table", help="markdown table output")
        if name == "build":
            p.add_argument("--registry", required=True)
            p.add_argument("--out", required=True)
            p.add_argument("--port", nargs="*", help="program ids to port (default: catalog-used ok programs)")
            p.add_argument("--check", action="store_true")
    args = ap.parse_args(argv)

    index = index_sources(args.source)
    client_base, inc_names = load_client_base(args.client_jar)
    usage = catalog_usage(args.catalog)
    progs = programs_of(index)
    recs = []
    for prog in progs:
        rec = translate(prog, index, inc_names, 1)
        rec["catalog_mods"] = usage.get(f"{prog['ns']}:{prog['name']}", [])
        recs.append(rec)
    libs = library_files(index)
    report = {"programs": [{k: v for k, v in r.items() if k != "_pieces"} for r in recs], "library_files": libs}
    if args.table:
        write_table(args.table, recs, libs)
    for r in sorted(recs, key=lambda x: (x["status"], x["id"])):
        print(f"{r['status']:8} {r['id']:44} {'; '.join(r['reasons'] or r['notes'])[:200]}")
    if args.cmd == "inventory":
        if args.json:
            with open(args.json, "w", encoding="utf-8") as fh:
                json.dump(report, fh, indent=1)
        return 0

    reg = load_registry(args.registry)
    ok_ids = {r["id"] for r in recs if r["status"] == "ok"}
    wanted = set(args.port) if args.port else {r["id"] for r in recs if r["status"] == "ok" and r["catalog_mods"]}
    if wanted - ok_ids:
        sys.exit(f"not ported (status not ok): {sorted(wanted - ok_ids)}")
    if not assign_slots(reg, wanted):
        sys.exit("no free marker slot")
    # Translate again with the real slot numbers (the slot is baked into the generated names).
    ok = [translate(p, index, inc_names, reg["slots"][f"{p['ns']}:{p['kind']}/{p['name']}"])
          for p in progs if f"{p['ns']}:{p['kind']}/{p['name']}" in wanted]
    try:
        vsh, fsh = assemble(client_base["vsh"], client_base["fsh"], ok)
    except ValueError as e:
        sys.exit(str(e))
    core = os.path.join(args.out, "assets", "minecraft", "shaders", "core")
    os.makedirs(core, exist_ok=True)
    with open(os.path.join(core, "item.vsh"), "w", encoding="utf-8") as fh:
        fh.write(vsh)
    with open(os.path.join(core, "item.fsh"), "w", encoding="utf-8") as fh:
        fh.write(fsh)
    with open(os.path.join(args.out, "pack.mcmeta"), "w", encoding="utf-8") as fh:
        json.dump({"pack": {"description": "cimport: shader port test pack (test only)",
                            "min_format": 97, "max_format": 97}}, fh, indent=1)
    names = write_test_items(args.out, ok)
    report["tints"] = [{"id": i, "variant": v, "item": n, "tint": t} for i, v, n, t in names]
    with open(args.registry, "w", encoding="utf-8") as fh:
        json.dump(reg, fh, indent=1, sort_keys=True)
    if args.check:
        tmp = os.path.join(args.out, ".check")
        incdir = os.path.join(tmp, "include")
        os.makedirs(incdir, exist_ok=True)
        with zipfile.ZipFile(args.client_jar) as z:
            for n in z.namelist():
                m = re.match(r"^assets/minecraft/shaders/include/([^/]+\.glsl)$", n)
                if m:
                    with open(os.path.join(incdir, m.group(1)), "wb") as fh:
                        fh.write(z.read(n))
        for stage, text in (("vert", vsh), ("frag", fsh)):
            err = glslang_check(expand_26_includes(text, incdir), stage, tmp)
            print(f"glslang {stage}: {'ok' if not err else err}")
            report.setdefault("glslang", {})[stage] = err or "ok"
        shutil.rmtree(tmp, ignore_errors=True)
    if args.json:
        with open(args.json, "w", encoding="utf-8") as fh:
            json.dump(report, fh, indent=1)
    return 0


if __name__ == "__main__":
    sys.exit(main())
