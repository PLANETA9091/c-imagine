#!/usr/bin/env python3
"""Actual unaltered framebuffer comparison with labels outside the captures."""
import argparse,pathlib,json
from PIL import Image,ImageDraw,ImageFont
p=argparse.ArgumentParser();p.add_argument('source',type=pathlib.Path);p.add_argument('target',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);p.add_argument('--lit',action='store_true');a=p.parse_args()
bg=(19,24,30);text=(239,243,247);muted=(160,178,194);accent=(82,224,201)
W,H=1440,930;im=Image.new('RGB',(W,H),bg);d=ImageDraw.Draw(im)
fontpath='/usr/share/fonts/TTF/DejaVuSans.ttf'
try:title=ImageFont.truetype(fontpath,22);small=ImageFont.truetype(fontpath,15)
except OSError:title=ImageFont.load_default();small=title
d.text((20,12),'CIM  |  ACTUAL SOURCE → VANILLA CLIENT',font=title,fill=accent)
d.text((20,43),'Original modded renderer',font=small,fill=text)
d.text((740,43),'Stock 26.3 native client • '+('source light' if a.lit else 'material-only'),font=small,fill=text)
for i,n in enumerate((0,5)):
 y=68+i*420
 s=Image.open(a.source/f'render-frames/source-frame-{n:02}.png').convert('RGB');t=Image.open(a.target/f'frame-{n:02}-settled.png').convert('RGB')
 assert s.size==t.size==(720,405)
 im.paste(s,(0,y));im.paste(t,(720,y))
 d.text((12,y+407),f'Native original frame {n:02}',font=small,fill=muted)
 d.text((732,y+407),'Actual raw-source packet cohort',font=small,fill=muted)
im.save(a.out,compress_level=4)
