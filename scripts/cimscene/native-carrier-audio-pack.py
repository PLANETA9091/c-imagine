#!/usr/bin/env python3
"""Opt-in carrier-local hit event demultiplexing. Requires a certified server
audio bridge that restores genuine stock and explicit sound packets. Never
offer this pack standalone: the stock hit event needs the server alias."""
import argparse,hashlib,json,uuid,zipfile
from pathlib import Path
RAW='block.sculk_vein.hit'
ALIAS='cim-audio:block.sculk_vein.hit'
MARKER='assets/cimhud/native-carrier-audio.json'
MC='assets/minecraft/sounds.json'
CIM='assets/cim-audio/sounds.json'

def main():
 p=argparse.ArgumentParser()
 p.add_argument('source_sounds',type=Path);p.add_argument('base',type=Path);p.add_argument('out',type=Path)
 a=p.parse_args()
 if a.base.resolve()==a.out.resolve():raise ValueError('different output required')
 data=a.source_sounds.read_bytes();source=json.loads(data);original=source[RAW]
 # Preserve original sample paths, weights, subtitle and stream properties.
 # Default-namespaced names are explicitly qualified for the alias namespace.
 alias=json.loads(json.dumps(original))
 for i,x in enumerate(alias['sounds']):
  if isinstance(x,str):alias['sounds'][i]=x if ':' in x else 'minecraft:'+x
  else:
   if ':' not in x['name']:x['name']='minecraft:'+x['name']
 alias['replace']=True
 with zipfile.ZipFile(a.base) as z:
  names=set(z.namelist())
  if MARKER in names or CIM in names:raise ValueError('audio already reserved')
  mc=json.loads(z.read(MC)) if MC in names else {}
  if RAW in mc:raise ValueError('original sound already overridden')
  if json.loads(z.read('assets/cimhud/native-partial-input.json')).get('version')!=2:raise ValueError('requires corrected partial input model')
  # Noise suppression ONLY paired with the server restoration transport.
  mc[RAW]={'replace':True,'sounds':[]}
  marker={'version':1,'raw':'minecraft:'+RAW,'alias':ALIAS,'originalSha256':hashlib.sha256(data).hexdigest(),
          'original':original,'requiresServerBridge':True}
  with zipfile.ZipFile(a.out,'w',compression=zipfile.ZIP_DEFLATED) as out:
   for info in z.infolist():
    if info.filename!=MC:out.writestr(info,z.read(info))
   for name,value in ((MC,mc),(CIM,{RAW:alias}),(MARKER,marker)):
    out.writestr(name,json.dumps(value,separators=(',',':')))
 print('Original hit samples preserved under alias, source and all other pack assets retained; REQUIRES server restoration bridge')
if __name__=='__main__':main()
