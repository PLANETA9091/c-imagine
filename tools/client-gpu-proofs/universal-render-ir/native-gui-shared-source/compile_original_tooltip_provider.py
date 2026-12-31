#!/usr/bin/env python3
"""Actual native original source tooltip provider qualification, source translated raw semantic lines + original source font/position/background.
No target tooltip frame or glyph mesh generated."""
import argparse,pathlib,json,hashlib,zipfile,subprocess
P=argparse.ArgumentParser();P.add_argument('--out',type=pathlib.Path,required=True);P.add_argument('--source-archive',type=pathlib.Path,required=True);P.add_argument('--font-proof',type=pathlib.Path,required=True);P.add_argument('--source-mod-jar',type=pathlib.Path,required=True);P.add_argument('--source-guide-jar',type=pathlib.Path,required=True);P.add_argument('--source-neoforge-jar',type=pathlib.Path,required=True);P.add_argument('--source-srg-jar',type=pathlib.Path,required=True);a=P.parse_args();D=a.out;D.mkdir(parents=True,exist_ok=True);J=zipfile.ZipFile(a.source_mod_jar);G=zipfile.ZipFile(a.source_guide_jar);S=zipfile.ZipFile(a.source_srg_jar);NEO=zipfile.ZipFile(a.source_neoforge_jar);F=json.loads(a.font_proof.read_text());gm={x['codepoint']:x for x in F['originalGlyphMetrics']};sha=lambda b:hashlib.sha256(b).hexdigest()
rawLang=J.read('assets/ae2/lang/en_us.json');rawGuide=G.read('assets/guideme/lang/en_us.json');L=json.loads(rawLang);K=json.loads(rawGuide)
expectedLines=[L['item.ae2.item_storage_cell_1k'],K['guideme.guidebook.HoldToShow']%'G',L['gui.ae2.BytesUsed']%f"0 {L['gui.ae2.Of']} 1024",f"0 {L['gui.ae2.Of']} 63 {L['gui.ae2.Types']}"]
assert expectedLines==['1k ME Item Storage Cell','Hold [G] to open guide','0 of 1024 Bytes Used','0 of 63 Types']
classes=['appeng.items.storage.BasicStorageCell','appeng.api.storage.cells.IBasicCellItem','appeng.me.cells.BasicCellHandler','appeng.core.localization.Tooltips'];C={x:subprocess.check_output(['javap','-p','-c','-classpath',str(a.source_mod_jar),x],text=True)for x in classes};assert 'addCellInformationToTooltip' in C[classes[0]]and 'BasicCellHandler.addCellInformationToTooltip' in C[classes[1]]and all(x in C[classes[2]]for x in ['getUsedBytes','getTotalBytes','getStoredItemTypes','getTotalItemTypes','Tooltips.bytesUsed','Tooltips.typesUsed'])
nativePos='net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner';nativeBg='net.minecraft.client.gui.screens.inventory.tooltip.TooltipRenderUtil'
B=subprocess.check_output(['javap','-p','-c','-classpath',str(a.source_neoforge_jar),nativeBg],text=True);assert 'int -267386864'in B and 'int 1347420415'in B and'int 1344798847'in B
Q=subprocess.check_output(['javap','-p','-c','-classpath',str(a.source_srg_jar),nativePos],text=True);assert all(x in Q for x in ['bipush        12','bipush        -12','bipush        24','java/lang/Math.max:(II)I'])
def pos(W,H,x,y,w,h):
 x+=12;y-=12
 if x+w>W:x=max(x-24-w,4)
 if y+h+3>H:y=H-h-3
 return x,y
def bg(x,y,w,h):
 a,b=x-3,y-3;W,H=w+6,h+6
 c=(16,0,16,240);top=(80,0,255,80);bot=(40,0,127,80)
 return [(a,b-1,a+W,b,c,c),(a,b+H,a+W,b+H+1,c,c),(a,b,a+W,b+H,c,c),(a-1,b,a,b+H,c,c),(a+W,b,a+W+1,b+H,c,c),(a,b+1,a+1,b+H-1,top,bot),(a+W-1,b+1,a+W,b+H-1,top,bot),(a,b,a+W,b+1,top,top),(a,b+H-1,a+W,b+H,bot,bot)]
rows=[];nativeCalls=[];provider=None;glyphN=0;rectN=0
for l in (a.source_archive/'native-runtime.jsonl').open():
 s=json.loads(l)
 if s.get('type')!='frame':continue
 h=s['hoveredSlot']
 if h<0 or s['slots'][h]['item']!='ae2:item_storage_cell_1k' or not s['slots'][h]['count'] or s['slots'][h]['components']!={}:continue
 t=s['nativeGuiDraws']['textDraws'];runs=[x for x in t if x['x']>=0 and x['shadow'] and ''.join(chr(g['codepoint'])for g in x['glyphs']) in expectedLines]
 if len(runs)!=4:continue
 assert [''.join(chr(g['codepoint'])for g in r['glyphs'])for r in runs]==expectedLines
 lineProgram=[];widths=[]
 for r in runs:
  glyph=r['glyphs'];assert all(g['font']=='minecraft:default'and g['codepoint']in gm and not any(g.get(k,False)for k in ['bold','italic','underlined','strike','obfuscated'])for g in glyph);lineProgram.append([(g['codepoint'],g.get('color',16777215))for g in glyph]);widths.append(sum(gm[g['codepoint']]['advance']for g in glyph))
 W,H=s['guiWidth'],s['guiHeight'];mx,my=s['nativeGuiDraws']['mouse'];w=max(widths);hh=40;x,y=pos(W,H,mx,my,w,hh);assert w==117 and [(r['x'],r['y'])for r in runs]==[(x,y+j)for j in [0,12,22,32]]
 expected=bg(x,y,w,hh);matches=[z for z in s['nativeGuiDraws']['primitives']if len(z['vertices'])==36];assert len(matches)==1
 for j,e in enumerate(expected):
  v=matches[0]['vertices'][j*4:j*4+4];lo=min(t[1]for t in v);hi=max(t[1]for t in v);actual=(min(t[0]for t in v),lo,max(t[0]for t in v),hi,tuple(next(t[3:7]for t in v if t[1]==lo)),tuple(next(t[3:7]for t in v if t[1]==hi)));assert actual==e,(actual,e);rectN+=1
 # Actual native original tooltip multi-line glyph batch, exact original source font advances plus shadow offsets.
 quads=[]
 for line,dy in zip(lineProgram,[0,12,22,32]):
  for shadow in [True,False]:
   xx=x+int(shadow);yy=y+dy+int(shadow)
   for cp,color in line:
    g=gm[cp]
    if g['render']:
     c=tuple(int(((color>>shift)&255)*(.25 if shadow else 1.))for shift in [16,8,0])+(255,);quads.append((xx,yy,xx+8,yy+8,c))
    xx+=g['advance']
 bats=[z for z in s['nativeGuiDraws']['textMeshReceipt']['batches']if len(z['vertices'])==4*len(quads)];assert len(bats)==1
 for j,e in enumerate(quads):
  v=bats[0]['vertices'][j*4:j*4+4];actual=(min(t[0]for t in v),min(t[1]for t in v),max(t[0]for t in v),max(t[1]for t in v),tuple(v[0][3:7]));assert all(t[9:11]==[240,240] and t[11:15]==[252,252,252,255] for t in v);assert actual==e,(actual,e,s['sample']);glyphN+=1
 if provider is None:provider=lineProgram
 else:assert lineProgram==provider
 rows.append({'sourceActualSample':s['sample'],'sourceRawPointer':[mx,my],'sourceLogicalViewport':[W,H],'sourceRawHoveredSlot':h,'nativeTooltipOrigin':[x,y],'nativeTooltipW/H':[w,hh],'originalGlyphQuads':len(quads),'originalPrimitiveRects':9});nativeCalls.append([W,H,mx,my,w,hh,x,y])
assert len(rows)>=18 and provider and glyphN>1000
for W,H,mx,my in [(320,240,310,230),(320,240,10,5),(854,480,840,470),(320,240,160,20),(200,140,130,135),(640,360,600,345)]:
 x,y=pos(W,H,mx,my,117,40);nativeCalls.append([W,H,mx,my,117,40,x,y])
(D/'position-cases.csv').write_text('\n'.join(','.join(map(str,v))for v in nativeCalls)+'\n')
out={'scope':'Actual source AE2 empty-cell original native tooltip text raw formatted codepoints/styles; original translation resources, installed source native item tooltip provider and default original native positioner/body rectangle bytecode. Actual native original tooltip layout/glyph shadow/gradient controls. Raw source empty component state only, exact original observed en_US and G key, no arbitrary component/guide key/tooltip image claim. No source framebuffer or string glyph mesh sent.','sourceLocale':'en_us','sourceOriginalGuideObservedKey':'G','originalAe2LangSHA256':sha(rawLang),'originalGuideLangSHA256':sha(rawGuide),'originalProviderClasses':{x:sha(J.read(x.replace('.','/')+'.class'))for x in classes},'originalVanillaPositionerClassSHA256':sha(S.read(nativePos.replace('.','/')+'.class')),'originalVanillaTooltipBackgroundClassSHA256':sha(NEO.read(nativeBg.replace('.','/')+'.class')),'originalSourceProviderLineCodepointsAndRGB':provider,'sameFrameActualSourceNativeTextLightTextureRGBA':[252,252,252,255],'originalSourceTooltipWidthComputed':117,'originalSourceTooltipHeightComputed':40,'originalSourceTooltipLineOffsets':[0,12,22,32],'originalSourceRawEmptyCellUsedBytes':0,'originalSourceRawEmptyCellUsedTypes':0,'originalSourceProviderCapacityBytes':1024,'originalSourceProviderCapacityTypes':63,'actualSourceTooltipFrames':len(rows),'actualSourceNativeGlyphQuadsExact':glyphN,'actualSourceNativeBackgroundRectanglesExact':rectN,'actualSourceOriginalCases':rows,'nativePositionerHeldOutCases':6}
(D/'actual-original-tooltip-provider-proof.json').write_text(json.dumps(out,indent=2));print('PASS original native tooltip frames',len(rows),'glyphs',glyphN,'rectangles',rectN)
