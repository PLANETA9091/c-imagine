#!/usr/bin/env python3
"""Add original runtime-declared sprite regions to existing private HUD font.

Consumes the native screen receipt, reads exact original asset rectangles,
and creates ordinary HUD glyphs with recorded 8-bit opacity variants. No
static scanner dependency, screenshot crop, new global shader or vanilla
asset override. Render/layout and interaction parity are separate gates.
"""
import argparse
import collections
import hashlib
import io
import json
from pathlib import Path
import zipfile
from PIL import Image

ATLAS = "assets/cimhud/widget-atlas.tsv"
BASE, END = 0xF000, 0xF900


def read_regions(receipt):
    found = {}
    for line in receipt.read_text().splitlines():
        row = json.loads(line)
        for widget in row.get("nativeChrome", {}).get("widgets", []):
            element = widget.get("element", {})
            if "nativeEnum" not in element or "rect" not in element:
                continue
            key = element["nativeEnumClass"].replace(".", "/") + "." + element["nativeEnum"]
            source = (element["resource"], tuple(element["rect"]))
            if key not in found:
                found[key] = (source, set())
            if found[key][0] != source:
                raise ValueError(f"{key}: native asset region changes")
            alpha = max(0, min(255, int(element["alpha"] * 255 + .5)))
            if alpha:
                found[key][1].add(alpha)
    return found


def source_png(source, jars):
    ns, name = source.split(":", 1)
    path = f"assets/{ns}/{name}"
    values = set()
    for jar in jars:
        with zipfile.ZipFile(jar) as z:
            if path in z.namelist():
                values.add(z.read(path))
    if len(values) != 1:
        raise ValueError(f"source asset absent or ambiguous: {source}")
    return next(iter(values))


def box_identity(w, h, paint, alpha):
    colors = [v for k in ("background","borderTop","borderBot") for v in paint[k]]
    return "native/chrome/box/"+f"{w}x{h}/{paint['borderOffset']}/{alpha}/"+"-".join(map(str,colors))


def read_boxes(receipt):
    found={}
    for line in receipt.read_text().splitlines():
        for widget in json.loads(line).get("nativeChrome",{}).get("widgets",[]):
            paint=widget.get("box")
            if not paint or not all(k in paint for k in ("background","borderTop","borderBot","borderOffset")):
                continue
            w,h=widget["bounds"][2:];alpha=max(0,min(255,int(widget.get("element",{}).get("alpha",1)*255+.5)))
            if alpha:
                found[box_identity(w,h,paint,alpha)]=(w,h,paint,alpha)
    return found


def box_paint(w,h,paint,alpha):
    # Independent rectangular gradient primitive using the observed native
    # paint and border thickness. Its geometry is a visual candidate; only
    # the sprite crops have exact source pixel provenance.
    if not (1<=w<=220 and 1<=h<=220 and 0<=paint["borderOffset"]<=8):
        raise ValueError("unsupported observed box dimensions")
    margin=paint["borderOffset"]+2
    image=Image.new("RGBA",(w+2*margin,h+2*margin))
    bg=tuple(paint["background"])
    top=paint["borderTop"];bottom=paint["borderBot"]
    for y in range(image.height):
        t=y/max(1,image.height-1)
        edge=tuple(round(a+(b-a)*t) for a,b in zip(top,bottom))
        for x in range(image.width):
            inset=min(x,y,image.width-1-x,image.height-1-y)
            # One quiet outer edge, one native gradient edge, then the
            # observed background fill. All channels retain native paint.
            c=edge if inset==1 else bg
            if (x in (0,image.width-1)) and (y in (0,image.height-1)):continue
            image.putpixel((x,y),tuple(c[:3])+((c[3]*alpha+127)//255,))
    return image


def bake(receipt, base, output, report, jars):
    regions = read_regions(receipt)
    if not regions:
        raise ValueError("no actual native sprite declarations")
    with zipfile.ZipFile(base) as z:
        entries = {n: z.read(n) for n in z.namelist() if not n.endswith("/")}
    baseline = dict(entries)
    rows = entries[ATLAS].decode().splitlines()
    used = {int(row.split("\t")[1]) for row in rows}
    keys = {row.split("\t", 1)[0] for row in rows}
    # Locate the actual existing private free-position font by its native-art
    # glyph, not a hard-coded numeric font index or a private scanner.
    first = chr(min(used))
    fonts = []
    for path, data in entries.items():
        if not path.startswith("assets/cimhud/font/") or not path.endswith(".json"):
            continue
        font = json.loads(data)
        for provider in font.get("providers", []):
            if provider.get("type") == "bitmap" and any(first in s for s in provider.get("chars", [])):
                fonts.append((path, font, provider["ascent"]))
                break
    if len(fonts) != 1:
        raise ValueError("actual free-position widget font not uniquely identified")
    path, font, ascent = fonts[0]
    new_rows = []
    exact_opaque = 0
    variants = []
    code = max(used, default=BASE-1) + 1
    for key, ((asset, rect), alphas) in sorted(regions.items()):
        data = source_png(asset, jars)
        source = Image.open(io.BytesIO(data)).convert("RGBA")
        x, y, w, h = rect
        if w < 1 or h < 1 or w > 240 or h > 240 or x < 0 or y < 0 or x+w > source.width or y+h > source.height:
            raise ValueError(f"{key}: invalid actual source rectangle {rect}")
        crop = source.crop((x,y,x+w,y+h))
        alphas.add(255)
        for alpha in sorted(alphas):
            identity = key+"@alpha:"+str(alpha)
            if identity in keys or code >= END:
                raise ValueError("private HUD glyph collision or exhausted capacity")
            image = crop.copy()
            image.putalpha(image.getchannel("A").point(lambda v: (v*alpha+127)//255))
            # Font measurement needs the full declared rectangle; same tiny
            # transparent pen pin as the existing HUD asset contract.
            pin = image.getpixel((w-1,h-1))[3] == 0
            if pin:
                image.putpixel((w-1,h-1),(0,0,0,1))
            payload=io.BytesIO()
            image.save(payload,format="PNG")
            name="nativechrome/"+str(code)+".png"
            entries["assets/cimhud/textures/font/"+name]=payload.getvalue()
            font["providers"].append({"type":"bitmap","file":"cimhud:font/"+name,
                "height":h,"ascent":ascent,"chars":[chr(code)]})
            new_rows.append(f"{identity}\t{code}\t0\t0\t{w}\t{h}")
            if alpha==255:
                diff=sum(a!=b for a,b in zip(crop.getdata(),image.getdata()))
                if diff>int(pin):
                    raise AssertionError("opaque native sprite changed")
                exact_opaque+=1
            variants.append({"key":identity,"asset":asset,"rect":rect,"source_sha256":hashlib.sha256(data).hexdigest(),
                             "glyph":code,"alpha":alpha,"pin":pin})
            code += 1
    boxes=read_boxes(receipt)
    for identity,(w,h,paint,alpha) in sorted(boxes.items()):
        if code>=END or identity in keys:raise ValueError("private box glyph capacity/collision")
        image=box_paint(w,h,paint,alpha)
        image.putpixel((image.width-1,image.height-1),(0,0,0,1))
        payload=io.BytesIO();image.save(payload,format="PNG")
        name="nativechrome/"+str(code)+".png"
        entries["assets/cimhud/textures/font/"+name]=payload.getvalue()
        font["providers"].append({"type":"bitmap","file":"cimhud:font/"+name,
                "height":image.height,"ascent":ascent,"chars":[chr(code)]})
        new_rows.append(f"{identity}\t{code}\t0\t0\t{image.width}\t{image.height}")
        code+=1
    # Generic progress primitives: these source-positioned candidates use
    # the observed Catnip family palette, not a screenshot or a full panel.
    # The exact native progress paint remains a visual acceptance gate.
    bars={}
    for width in (1,2,4,8,16,32,64,128):
        for kind,rgba in (("track",(8,8,13,230)),("fill",(170,170,221,224))):
            img=Image.new("RGBA",(width,4),rgba)
            bars[f"native/chrome/bar/{kind}/{width}"]=img
    bars["native/chrome/bar/keyframe"]=Image.new("RGBA",(1,6),(226,226,240,214))
    for identity,image in bars.items():
        if code>=END or identity in keys:raise ValueError("private progress glyph capacity/collision")
        payload=io.BytesIO();image.save(payload,format="PNG")
        name="nativechrome/"+str(code)+".png"
        entries["assets/cimhud/textures/font/"+name]=payload.getvalue()
        font["providers"].append({"type":"bitmap","file":"cimhud:font/"+name,
                "height":image.height,"ascent":ascent,"chars":[chr(code)]})
        new_rows.append(f"{identity}\t{code}\t0\t0\t{image.width}\t{image.height}")
        code+=1
    entries[ATLAS]=("\n".join(rows+new_rows)+"\n").encode()
    entries[path]=json.dumps(font,separators=(",",":"),ensure_ascii=False).encode()
    changed=[key for key,v in baseline.items() if v != entries[key]]
    if set(changed)!={ATLAS,path}:
        raise AssertionError("unexpected base change")
    output.parent.mkdir(parents=True,exist_ok=True)
    with zipfile.ZipFile(output,"w",compression=zipfile.ZIP_DEFLATED) as z:
        for name,value in sorted(entries.items()):
            z.writestr(zipfile.ZipInfo(name,date_time=(1980,1,1,0,0,0)),value,compress_type=zipfile.ZIP_DEFLATED)
    result={"actual_regions":len(regions),"actual_opaque_crops":exact_opaque,
            "opacity_variants":len(variants),"native_paint_box_candidates":len(boxes),"changed_private_files":changed,
            "target_render_measured":False,"variants":variants}
    report.write_text(json.dumps(result,indent=2))
    print(json.dumps({k:v for k,v in result.items() if k!="variants"},indent=2))


if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("receipt",type=Path);p.add_argument("base",type=Path);p.add_argument("output",type=Path)
    p.add_argument("report",type=Path);p.add_argument("jars",nargs="+",type=Path)
    a=p.parse_args()
    bake(a.receipt,a.base,a.output,a.report,a.jars)
