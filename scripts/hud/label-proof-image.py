#!/usr/bin/env python3
"""Make a labeled presentation copy without altering the measured screenshot.
The original remains byte-identical; its pixels are pasted into the new canvas.
"""
import argparse
from pathlib import Path
from PIL import Image,ImageDraw,ImageFont

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=Path);p.add_argument('output',type=Path);p.add_argument('label',choices=('CIM / VANILLA','MODS / SOURCE','CSARM / ANDROID'));a=p.parse_args()
 if a.source.resolve()==a.output.resolve():raise ValueError('raw proof must never be overwritten')
 im=Image.open(a.source).convert('RGB');header=36;out=Image.new('RGB',(im.width,im.height+header),(18,22,28));out.paste(im,(0,header));draw=ImageDraw.Draw(out)
 font=ImageFont.truetype('/usr/share/fonts/TTF/DejaVuSans-Bold.ttf',18) if Path('/usr/share/fonts/TTF/DejaVuSans-Bold.ttf').exists() else ImageFont.load_default(size=18)
 color={'CIM / VANILLA':(101,214,178),'MODS / SOURCE':(237,185,99),'CSARM / ANDROID':(109,184,244)}[a.label]
 draw.rounded_rectangle((12,8,22,28),radius=3,fill=color);draw.text((31,7),a.label,font=font,fill=(240,242,245));draw.text((im.width-10,9),'ACTUAL CAPTURE',font=font,fill=(157,168,181),anchor='rt')
 assert out.crop((0,header,im.width,im.height+header)).tobytes()==im.tobytes();a.output.parent.mkdir(parents=True,exist_ok=True);out.save(a.output)
if __name__=='__main__':main()
