"""Rule tests for shaderport.py. Run: python3 -m unittest -v tools/shader-port/test_shaderport.py

Golden files in golden/ hold the translated Create glowing_shader stages (from the real jar in
local-server/mods). Set CIM_MODS and CIM_CLIENT_JAR to run the golden test; otherwise it is skipped.
Regenerate with: UPDATE_GOLDEN=1 CIM_MODS=... CIM_CLIENT_JAR=... python3 -m unittest tools/shader-port/test_shaderport.py
"""
import os
import re
import sys
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import shaderport as sp  # noqa: E402

GOLDEN = os.path.join(HERE, "golden")


def fake_index(files):
    idx = {}
    for (ns, kind, rest), text in files.items():
        idx[(ns, kind, rest)] = ("synthetic", text)
    return idx


VSH = """#version 150
#moj_import <fog.glsl>
in vec3 Position;
in vec4 Color;
in ivec2 UV2;
in vec2 UV0;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform float FogStart;
uniform float FogEnd;
uniform int FogShape;
out float vertexDistance;
out vec4 vertexColor;
out vec2 texCoord;
out vec4 lightMapColor;
void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vertexDistance = fog_distance(ModelViewMat, Position, FogShape);
    vertexColor = Color;
    texCoord = UV0;
    lightMapColor = texelFetch(Sampler2, UV2 / 16, 0);
}
"""
FSH = """#version 150
#moj_import <fog.glsl>
uniform sampler2D Sampler0;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;
in float vertexDistance;
in vec4 vertexColor;
in vec4 lightMapColor;
in vec2 texCoord;
out vec4 fragColor;
void main() {
    vec4 color = texture(Sampler0, texCoord) * vertexColor * ColorModulator;
    color *= lightMapColor;
    fragColor = linear_fog(color, vertexDistance, FogStart, FogEnd, FogColor);
}
"""


def prog(ns, kind, name, vert, frag, extra=None):
    js = {"vertex": f"{ns}:{name}", "fragment": f"{ns}:{name}"}
    js.update(extra or {})
    import json
    return {"ns": ns, "kind": kind, "name": name, "json": json.dumps(js)}


class RuleTests(unittest.TestCase):
    def index(self, vsh=VSH, fsh=FSH, extra_files=None):
        files = {("t", "core", "p.vsh"): vsh, ("t", "core", "p.fsh"): fsh}
        files.update(extra_files or {})
        return fake_index(files)

    def test_fog_distance_arity_and_extra_varying(self):
        # texCoord is a vertex output the fragment stage reads: an extra varying at location 8.
        idx = self.index()
        rec = sp.translate(prog("t", "core", "p", VSH, FSH), idx, {"fog.glsl"}, 3)
        self.assertEqual(rec["status"], "ok", rec.get("reasons"))
        self.assertIn("cimV3_texCoord = cimOut_texCoord;", rec["_pieces"]["vs_func"])
        self.assertIn("fog_spherical_distance((ModelViewMat * vec4(Position, 1.0)).xyz)", rec["_pieces"]["vs_func"])
        self.assertEqual(rec["_pieces"]["extras"], [("texCoord", "vec2", False)])

    def test_marker_slots_and_locations(self):
        idx = self.index()
        rec = sp.translate(prog("t", "core", "p", VSH, FSH), idx, {"fog.glsl"}, 3)
        vsh, fsh = sp.assemble("void main() {\n}\n", "void main() {\n}\n", [rec])
        self.assertIn("layout(location = 8) out vec2 cimV3_texCoord;", vsh)
        self.assertIn("layout(location = 8) in vec2 cimV3_texCoord;", fsh)
        self.assertIn("(cimPortMG >> 4) == 3", vsh)
        self.assertIn("cimPortSlot == 3", fsh)

    def test_tint_encoding(self):
        self.assertEqual(sp.tint_for(1), 0xE81500)
        self.assertEqual(sp.tint_for(15), 0xE8F500)
        self.assertEqual(sp.tint_for(1, marked=False), 0xFFFFFF)
        # Never the spin marker family.
        self.assertNotIn(sp.FAMILY_R, sp.RESERVED_R)

    def test_registry_keeps_slots_and_fills_gaps(self):
        reg = {"slots": {"a:core/x": 2}}
        self.assertTrue(sp.assign_slots(reg, ["a:core/x", "b:core/y", "c:core/z"]))
        self.assertEqual(reg["slots"], {"a:core/x": 2, "b:core/y": 1, "c:core/z": 3})
        full = {"slots": {f"m{i}:core/s": i for i in range(1, 16)}}
        self.assertFalse(sp.assign_slots(full, ["new:core/s"]))

    def test_sampler_and_array_uniform_are_adapters(self):
        fsh = FSH.replace("uniform vec4 FogColor;", "uniform vec4 FogColor;\nuniform sampler2D DiffuseSampler;\n"
                          "uniform float Scroll[4];").replace("color *= lightMapColor;", "color *= lightMapColor * texture(DiffuseSampler, texCoord);")
        rec = sp.translate(prog("t", "core", "p", VSH, fsh), self.index(fsh=fsh), {"fog.glsl"}, 1)
        self.assertEqual(rec["status"], "adapter")
        joined = " ".join(rec["reasons"])
        self.assertIn("DiffuseSampler", joined)
        self.assertIn("Scroll", joined)

    def test_additive_blend_is_adapter(self):
        rec = sp.translate(prog("t", "core", "p", VSH, FSH, {"blend": {"func": "add", "srcrgb": "srcalpha", "dstrgb": "one"}}),
                           self.index(), {"fog.glsl"}, 1)
        self.assertEqual(rec["status"], "adapter")
        self.assertIn("additive", " ".join(rec["reasons"]))

    def test_framebuffer_and_passes_are_adapters(self):
        rec = sp.translate(prog("t", "program", "p", VSH, FSH, {"passes": []}), self.index(), {"fog.glsl"}, 1)
        self.assertEqual(rec["status"], "adapter")
        rec = sp.translate(prog("t", "program", "p", VSH, FSH,
                                {"textures": {"D": {"type": "framebuffer", "name": "minecraft:main:depth"}}}),
                           self.index(), {"fog.glsl"}, 1)
        self.assertEqual(rec["status"], "adapter")

    def test_unknown_include_is_a_translator_gap(self):
        vsh = VSH.replace("#moj_import <fog.glsl>", "#include t:missing")
        rec = sp.translate(prog("t", "core", "p", VSH, FSH), self.index(vsh=vsh), {"fog.glsl"}, 1)
        self.assertEqual(rec["status"], "fail")
        self.assertIn("not found", " ".join(rec["reasons"]))

    def test_mod_include_is_inlined(self):
        helper = "float twice(float x) { return 2.0 * x; }\n"
        fsh = FSH.replace("#moj_import <fog.glsl>", "#include t:helpers").replace(
            "color *= lightMapColor;", "color *= lightMapColor * twice(0.5);")
        extra = {("t", "include", "helpers.glsl"): helper}
        rec = sp.translate(prog("t", "core", "p", VSH, fsh), self.index(fsh=fsh, extra_files=extra), {"fog.glsl"}, 1)
        self.assertEqual(rec["status"], "ok", rec.get("reasons"))
        self.assertIn("float cimPort1_twice(", rec["_pieces"]["fs_prelude"])

    def test_vanilla_override_is_skipped(self):
        rec = sp.translate(prog("minecraft", "core", "rendertype_solid", VSH, FSH), self.index(), {"fog.glsl"}, 1)
        self.assertEqual(rec["status"], "skip")


class GoldenCreate(unittest.TestCase):
    def test_create_glowing_shader_golden(self):
        mods = os.environ.get("CIM_MODS")
        client = os.environ.get("CIM_CLIENT_JAR")
        if not mods or not client or not os.path.isdir(mods) or not os.path.isfile(client):
            self.skipTest("set CIM_MODS and CIM_CLIENT_JAR")
        index = sp.index_sources([mods])
        base, inc = sp.load_client_base(client)
        progs = [p for p in sp.programs_of(index) if p["ns"] == "create" and p["name"] == "glowing_shader"]
        self.assertEqual(len(progs), 1)
        rec = sp.translate(progs[0], index, inc, 1)
        self.assertEqual(rec["status"], "ok", rec.get("reasons"))
        vs_text = rec["_pieces"]["vs_prelude"] + rec["_pieces"]["vs_func"]
        fs_text = rec["_pieces"]["fs_prelude"] + rec["_pieces"]["fs_func"]
        for name, text in (("create_glowing_vs.glsl", vs_text), ("create_glowing_fs.glsl", fs_text)):
            path = os.path.join(GOLDEN, name)
            if os.environ.get("UPDATE_GOLDEN") or not os.path.exists(path):
                with open(path, "w", encoding="utf-8") as fh:
                    fh.write(text)
            with open(path, encoding="utf-8") as fh:
                self.assertEqual(fh.read(), text, f"golden {name} differs")


if __name__ == "__main__":
    unittest.main()
