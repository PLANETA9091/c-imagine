#!/usr/bin/env python3
"""Verify authenticated same-frame original source LightTexture recipe against
actual original 16x16 native palette. Only raw recipe inputs are returned for
client-side synthesis; palette pixels are independently compared and never
packed in a renderer payload. Existing source fixtures without receipts refuse."""
import argparse,pathlib,json,sys,struct,hashlib,collections
from PIL import Image
P=pathlib.Path
F=lambda x:struct.unpack('<f',struct.pack('<I',int(x)&0xffffffff))[0]
sha=lambda b:hashlib.sha256(b).hexdigest()
ENV=['skyDarken','skyFlashTicks','dimensionAmbient','forceBrightMap','blockFlicker','darknessOption','darknessGammaRaw','darknessPulseBeforeOption','hasNightVision','nightVisionScale','waterVision','conduitPower','worldDarken','gamma','nativeJomlFma','nativeDimensionHookNoop']
BOOL={3,8,11,14,15}
def require(cond,m):
 if not cond:raise ValueError(m)
def verify(path,recipe,*,cohort=True):
 j=json.loads(path.read_bytes());e=j.get('sourceLightmapRecipeInput')
 require(e is not None,'No actual source native LightTexture recipe observation: retain target native fallback')
 if cohort:
  require(j['sourceSameRenderFrame'] and j['sourceEpoch']==j['tick']==e['sourceEpoch'],'Source native recipe not bound to exact source frame')
 else:
  require(j['sourceWorldGameTime']==e['sourceEpoch'],'Source native recipe not bound to source frame')
 require(e['sourceNativeUpdateRecipeReadOnly'] and e['sourceNativeUpdatePaletteRGBAHash']==e['sourceNativeFramePaletteRGBAHash'],'Source frame differs from original native method return')
 pal=path.parent/e['sourcePaletteFile'];require(sha(pal.read_bytes())==e['sourcePaletteSha256'],'Authenticated source palette image digest mismatch')
 with Image.open(pal) as im:require(im.size==(16,16),'Original source native lightmap size');native=im.convert('RGBA').tobytes()
 require(sha(native)==e['sourceNativeFramePaletteRGBAHash'],'Source actual native palette RGBA bytes digest mismatch')
 words=[int(e[k])&0xffffffff for k in ENV];require(all(words[i] in (0,1) for i in BOOL) and words[14]==0 and words[15]==1,'Source native custom or unsupported light arithmetic')
 vals=[bool(w)if i in BOOL else int(w)if i==1 else F(w)for i,w in enumerate(words)]
 env=recipe.LightmapInput(*vals);pred=recipe.native_lightmap(env)
 exact=sum(pred[i:i+4]==native[i:i+4]for i in range(0,1024,4))
 require(exact==256,'Original source raw LightTexture recipe differs from actual native palette')
 return dict(sourceFrame=path.name,sourceContextSHA256=sha(path.read_bytes()),sourceNativeUpdateSerial=e['sourceNativeLightUpdateSerial'],sourceEpoch=e['sourceEpoch'],sourcePaletteRGBAHash=sha(native),sourceComputedPaletteRGBAHash=sha(pred),sourceNativePaletteTexelsExact=exact,rawRecipeWords=words,sourcePalettePixelsTransported=False)
def main():
 a=argparse.ArgumentParser(description=__doc__);a.add_argument('source_run',type=P);a.add_argument('recipe_dir',type=P);a.add_argument('out',type=P);a.add_argument('--actor-authority-control',action='store_true');p=a.parse_args()
 sys.path.insert(0,str(p.recipe_dir));import source_lightmap_recipe as recipe
 rows=[];refused=[]
 for f in sorted(p.source_run.glob('frame-*.json'if p.actor_authority_control else '*-native-context.json')):
  try:rows.append(verify(f,recipe,cohort=not p.actor_authority_control))
  except ValueError as ex:refused.append({'sourceFrame':f.name,'reason':str(ex)})
 receipt=dict(sourceRecipeFrames=len(rows),actualOriginalSourceNativeLightTextureTexels=sum(x['sourceNativePaletteTexelsExact']for x in rows),refused=refused,sourcePalettePixelsTransported=False,targetActualShaderOrGameplayClaim=False,rawRecipeRows=rows)
 p.out.write_text(json.dumps(receipt,indent=2));print({k:v for k,v in receipt.items()if k!='rawRecipeRows'})
 if refused and not p.actor_authority_control:sys.exit(1)
if __name__=='__main__':main()
