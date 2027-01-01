#!/usr/bin/env python3
"""Actual source widget/slot hit-test from original raw logical pointer + bounds.
Widget hover is not click routing; unknown native widget bounds remain refused.
No per-screen implementation; no stock OS cursor polling claim."""
import pathlib,json,sys,collections,hashlib
P=pathlib.Path; E=P(sys.argv[1]);out=P(sys.argv[2]);f=E/'source-api.jsonl';rows=[json.loads(l)for l in f.open()];beg={r['frame']:r for r in rows if r['type']=='SOURCE_FRAME_BEGIN'};m=collections.Counter()
for r in rows:
 if r['type']!='SOURCE_FRAME_END':continue
 start=beg[r['frame']];x,y=start['mouseLogical'];screen=r['nativeScreenState']
 for w in screen['nativeWidgets']:
  if 'bounds'not in w:m['sourceWidgetBoundsUnknown']+=1;continue
  x0,y0,wi,he=w['bounds'];want=w['active'] and w['visible'] and x0<=x<x0+wi and y0<=y<y0+he
  assert want==w['hovered'];m['actualNativeWidgetHoverExact']+=1
 if 'slots'in screen:
  ox,oy=screen['guiOrigin'];hits=[s['index']for s in screen['slots']if s['active']and s['x']-1<=x-ox<s['x']+17 and s['y']-1<=y-oy<s['y']+17]
  assert (hits[0]if hits else -1)==screen['nativeHoveredSlot'];m['actualNativeSlotHoverExact']+=1
m['actualNativeInputEvents']=sum(r['type']=='NATIVE_INPUT'for r in rows)
res=dict(scope='Source native logical pointer/layout operands only; native hover, not arbitrary event provider authority or target stock OS pointer',counts=dict(m),sourceCaptureSHA256=hashlib.sha256(f.read_bytes()).hexdigest(),targetNativeInputExecuted=False)
out.write_text(json.dumps(res,indent=2));print(res)
