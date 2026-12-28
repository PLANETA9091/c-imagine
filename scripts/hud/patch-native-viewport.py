#!/usr/bin/env python3
"""Add normalized native cursor and explicit stock Auto/manual GUI-scale profiles.

The vanilla ClientInformation record has no GUI-scale or screen-size field.
Never infer a manual value from the player's view distance. This adapter does
not change regular HUD or gameplay crosshair art. Only Ponder frame effects
have alternate final pass profiles; normal GUI anchoring is byte-preserved.
"""
import argparse
import copy
import json
from pathlib import Path
import re
import zipfile


def patch(base, emitted, output, report):
    with zipfile.ZipFile(base) as z, zipfile.ZipFile(emitted) as e:
        entries={i.filename:z.read(i) for i in z.infolist() if not i.is_dir()}
        font='assets/cimhud/font/l577.json'
        shader='assets/minecraft/shaders/core/text.vsh'
        if font in entries:raise ValueError('normalized cursor already present')
        src=entries[shader].decode();reference=e.read(shader).decode()
        old='''                        pos.x += float((c.r << 4) | (c.g >> 4)) - 2048.0;
                        pos.y += 0.5 * ui.y + float(((c.g & 15) << 8) | c.b) - 2048.0 + 2.0;'''
        # Java text blocks strip leading whitespace; match by complete lines.
        prev=[s.strip() for s in old.splitlines()]
        start=reference.index('if (anchor == 9 && row == 1) {')
        stop=reference.index('float shade =',start)
        fragment=reference[start:stop].strip()
        if len(re.findall(r'pos\.x \+= float\(\(c\.r << 4\) \| \(c\.g >> 4\)\) - 2048\.0;',src))!=1:
            raise ValueError('unexpected original HUD shader position lane')
        lines=src.splitlines();matches=[i for i,line in enumerate(lines) if line.strip()==prev[0]]
        if len(matches)!=1 or lines[matches[0]+1].strip()!=prev[1]:raise ValueError('original position lane changed')
        i=matches[0];indent=lines[i][:len(lines[i])-len(lines[i].lstrip())]
        # Match only the real old position lane; preserve the active wash table
        # and all non-cursor shader branches exactly.
        lines[i:i+2]=[indent+fragment]
        entries[shader]=('\n'.join(lines)+'\n').encode();entries[font]=e.read(font)
        old_cross='assets/c-imagine/shaders/post/ponder_crosshair_auto.fsh'
        f=entries[old_cross].decode();needle='int nativeScale=max(1,min(size.x/320,size.y/240));'
        if f.count(needle)!=1:raise ValueError('unexpected current native crosshair calculation')
        f=f.replace('layout(location=0) in vec2 texCoord;','layout(std140) uniform CrosshairProfile { float GuiScale; };\nlayout(location=0) in vec2 texCoord;')
        f=f.replace(needle,'int largest=max(1,min(size.x/320,size.y/240));\n    int nativeScale=GuiScale<0.5?largest:max(1,min(largest,int(GuiScale)));')
        entries['assets/c-imagine/shaders/post/ponder_crosshair_profile.fsh']=f.encode()
        n=0
        for key,data in list(entries.items()):
            if not re.fullmatch(r'assets/c-imagine/post_effect/ponder_ui/frame_[0-9]{4}\.json',key):continue
            v=json.loads(data);last=v['passes'][-1]
            if last['fragment_shader']!='c-imagine:post/ponder_crosshair_auto':raise ValueError('unexpected final Ponder pass')
            for scale in range(1,9):
                chain=copy.deepcopy(v);last=chain['passes'][-1];last['fragment_shader']='c-imagine:post/ponder_crosshair_profile'
                last['uniforms']={'CrosshairProfile':[{'name':'GuiScale','type':'float','value':float(scale)}]}
                entries[key[:-5]+f'_g{scale}.json']=json.dumps(chain,separators=(',',':')).encode();n+=1
        if not n:raise ValueError('no verified Ponder source frames')
        allowed={shader,font,'assets/c-imagine/shaders/post/ponder_crosshair_profile.fsh'}
        for k in z.namelist():
            if not k.endswith('/') and k not in allowed and z.read(k)!=entries[k]:raise ValueError('unscoped pack change '+k)
        with zipfile.ZipFile(output,'w',zipfile.ZIP_DEFLATED)as dst:
            for k,v in sorted(entries.items()):dst.writestr(k,v)
    report.write_text(json.dumps({'manual_frame_variants':n,'source_frames':n//8,'auto_preserved':True,'normalized_cursor_font':font,'normal_hud_shader_paths_unchanged':True,'actual_target_verified':False},indent=2))

if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    for arg in ('base','emitted','output','report'):p.add_argument(arg,type=Path)
    a=p.parse_args();patch(a.base,a.emitted,a.output,a.report)
