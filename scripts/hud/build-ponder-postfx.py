#!/usr/bin/env python3
"""Build a privately namespaced, player-scoped native post chain.
The actual tutorial model stays in the vanilla 3D pass. The post chain reads
its narrow depth slab, preserves foreground pixels and blurs the distant
world, before native screen HUD rendering. No core shader overrides.
"""
import argparse
import json
from pathlib import Path
import zipfile


def uniform(name,kind,value):
    return {"name":name,"type":kind,"value":value}


def chain(distance,diagnostic=False,backdrop_alpha=None):
    # Native 26.3 projection uses reversed perspective depth (.05 near).
    # All source scene depth is compressed proportionally to distance.
    # This candidate band is explicitly measured on the live fixture.
    near=.05/distance
    low,high=near*.96,near*1.04
    gain,bias=.52,0.
    if backdrop_alpha is not None:
        # A regular translated HUD has no virtual 3D foreground slab.
        # Its whole world is the background, and its original color wash
        # comes from the same existing alpha/tint as the shared HUD.
        low,high=2.,3.
        alpha=backdrop_alpha/255.
        gain,bias=1-alpha,(16/255.)*alpha
    def target(sampler,name,depth=False):
        result={"sampler_name":sampler,"target":name}
        if depth:result["use_depth_buffer"]=True
        return result
    def blur(axis,source,destination):
        return {"vertex_shader":"minecraft:core/screenquad",
                "fragment_shader":"c-imagine:post/menu_blur",
                "inputs":[target("In",source),target("Depth","minecraft:main",True)],
                "output":destination,
                "uniforms":{"PonderBlurConfig":[uniform("Axis","vec2",axis),
                    uniform("DepthLow","float",low),uniform("DepthHigh","float",high)]}}
    return {"targets":{"background_x":{},"background_xy":{},"composed":{}},"passes":[
        blur([1.0,0.0],"minecraft:main","background_x"),
        blur([0.0,1.0],"background_x","background_xy"),
        {"vertex_shader":"minecraft:core/screenquad","fragment_shader":"c-imagine:post/menu_compose",
         "inputs":[target("Raw","minecraft:main"),target("Blurred","background_xy"),
                   target("Depth","minecraft:main",True)],"output":"composed",
         "uniforms":{"PonderComposeConfig":[uniform("DepthLow","float",low),
            uniform("DepthHigh","float",high),uniform("BackgroundGain","float",gain),
            uniform("Diagnostic","float",1.0 if diagnostic else 0.0),
            uniform("BackgroundBias","float",bias)]}},
        {"vertex_shader":"minecraft:core/screenquad","fragment_shader":"minecraft:post/blit",
         "inputs":[target("In","composed")],"output":"minecraft:main",
         "uniforms":{"BlitConfig":[uniform("ColorModulate","vec4",[1.,1.,1.,1.])]}}]}


def build(base,output,distance):
    if base.resolve()==output.resolve() or not .2<=distance<=1:
        raise ValueError("isolated near-plane candidate required")
    with zipfile.ZipFile(base) as z:
        entries={i.filename:z.read(i) for i in z.infolist() if not i.is_dir()}
    old=dict(entries)
    p=Path(__file__).with_name("ponder-postfx")
    additions={f"assets/c-imagine/shaders/post/{name}":(p/name).read_bytes()
               for name in ["menu_blur.fsh","menu_compose.fsh"]}
    for name,diagnostic in [("ponder_menu",False),("ponder_menu_depth_probe",True)]:
        additions[f"assets/c-imagine/post_effect/{name}.json"]=json.dumps(chain(distance,diagnostic),separators=(",",":")).encode()
    for name,alpha in [("menu_native_soft",80),("menu_native_heavy",192)]:
        additions[f"assets/c-imagine/post_effect/{name}.json"]=json.dumps(chain(distance,backdrop_alpha=alpha),separators=(",",":")).encode()
    for path,data in additions.items():
        if path in entries:raise ValueError("private post-effect identity collision")
        entries[path]=data
    assert all(entries[k]==v for k,v in old.items())
    with zipfile.ZipFile(output,"w",compression=zipfile.ZIP_DEFLATED) as z:
        for path,data in sorted(entries.items()):z.writestr(path,data)
    print(json.dumps({"new_private_effect_files":len(additions),"base_assets_preserved":len(old),
                      "distance":distance,"depth_band":[.05/distance*.96,.05/distance*1.04],
                      "target_render_measured":False}))


if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("base",type=Path);p.add_argument("output",type=Path)
    p.add_argument("--distance",type=float,default=.35)
    a=p.parse_args();build(a.base,a.output,a.distance)
