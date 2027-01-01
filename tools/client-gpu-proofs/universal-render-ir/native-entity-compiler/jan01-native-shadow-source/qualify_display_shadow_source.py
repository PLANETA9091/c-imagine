#!/usr/bin/env python3
"""Source raw state contract for optional stock invisible-geometry shadow display.
No source/target framebuffer drawing, no actual receiver proof. A consumer must
independently bind matching native world receiver and actor lifetime."""
import argparse,pathlib,json,math,struct,hashlib,subprocess,zipfile,io
from PIL import Image
P=pathlib.Path
F=lambda v:struct.unpack('<f',struct.pack('<I',v&0xffffffff))[0]
W=lambda v:struct.unpack('<I',struct.pack('<f',v))[0]
SHA=lambda b:hashlib.sha256(b).hexdigest()
def need(x,m):
 if not x:raise ValueError(m)
p=argparse.ArgumentParser(description=__doc__)
for n in ('source','radius','material','targetJar','nativeProbe','out'):p.add_argument(n,type=P)
a=p.parse_args()
rows=json.loads((a.source/'actual-source-entity-frames.json').read_text())
rads=json.loads(a.radius.read_text());native=json.loads(a.nativeProbe.read_text());frames=json.loads((a.source/'actual-source-presented-frame-receipts.json').read_text())
renderers={}
for row in rows:
 for c in row['sourceOriginalRendererClassResources']:
  h=c['sourceClassResourceSha256'];name=c['sourceClass']
  if h in renderers:continue
  path=a.source/'classes'/(h+'.class');need(SHA(path.read_bytes())==h,'source renderer resource changed')
  x=subprocess.check_output(['javap','-p','-c',str(path)],text=True)
  lines=x.splitlines();uses=[(lines[max(i-1,0)].strip(),l.strip())for i,l in enumerate(lines)if 'shadowStrength' in l]
  if name=='net.minecraft.client.renderer.entity.EntityRenderer':
   need(len(uses)==2 and uses[0][1]=='protected float shadowStrength;' and 'fconst_1' in uses[1][0] and 'putfield' in uses[1][1],'native source strength not exact base literal')
  else:need(not uses,'unqualified dynamic source shadow strength')
  renderers[h]=name
v=a.material.read_bytes();u=struct.unpack('<%dH'%(len(v)//2),v);offset=u[:65];run=u[65:];alpha=[]
for y in range(64):
 row=[];a0=0
 for n in run[offset[y]:offset[y+1]]:
  x=n>>8;row+=[n&255]*(x-a0);a0=x
 need(len(row)==64,'source material run');alpha+=row
with zipfile.ZipFile(a.targetJar) as z:
 png=z.read('assets/minecraft/textures/misc/shadow.png');target=Image.open(io.BytesIO(png)).convert('RGBA')
need(target.size==(64,64) and list(target.getdata())==[(0,0,0,v)for v in alpha],'stock original shadow image mismatch')
result=[]
for r in rows:
 k=(r['sourceUUID'],r['sourceFrame']);rr=next(x for x in rads['rows']if (x['sourceUUID'],x['sourceFrame'])==k)
 need('refusal' not in rr,'unknown original radius')
 orig=F(rr['rawStaticRadiusF32']);scale=F(rr['rawScaleF32']);program=rr['program'];baby=rr['rawBaby']
 radius=F(W(orig*scale))if program>=1 else orig
 if program==2:radius=F(W(radius*(.5 if baby else 1.)))
 radius=min(radius,32.);need(W(radius)==rr['sourceEffectiveRadiusPredictionF32'],'source radius')
 n=next(x for x in native['rows']if (x['sourceUUID'],x['frame'])==k);need(W(n['radius'])==W(radius) and not n['nativeBodySubState'],'native target state identity')
 current=r['sourceCurrentPosition'];previous=r['sourcePreviousPosition'];interp=r['sourceInterpolatedPosition'];cam=next(f['actualSourceCameraXYZ']for f in frames if f['sourceFrame']==k[1])
 # Informational source-vs-target exact cell loop difference on the source
 # captured camera. This does not instruct a server to compute shadow strength:
 # native target recomputes from each client's own camera.
 strength=F(W(1-sum((x-y)**2 for x,y in zip(current,cam))/256))
 sourceLo=math.floor(interp[1]-min(strength/.5,radius));targetLo=math.floor(interp[1]-min(strength/.5-1,radius))
 sourceHi=math.floor(interp[1]);targetHi=sourceHi
 # Without world receiver matching, this is only an eligible raw state, not
 # render-admitted. Positive target floor membership does not prove pixel parity.
 held=current==previous==interp
 visible=not r['sourceInvisible'];foot=r['sourceOnGround'] and not r['sourceInWater']
 elig=radius>0 and held and visible and foot and targetLo<=sourceHi
 result.append({'sourceUUID':k[0],'sourceFrame':k[1],'sourceTypeId':r['sourceTypeId'],'sourceLifetime':r['sourceLifetime'],
 'rawStaticRadiusF32Bits':rr['rawStaticRadiusF32'],'rawScaleF32Bits':rr['rawScaleF32'],'rawBaby':baby,'radiusProgram':program,'rawRendererStrengthF32Bits':W(1),
 'targetDisplayRadiusF32Bits':W(radius),'sourceRawCurrentPositionF64':current,'sourceRawPreviousPositionF64':previous,'sourceVisible':visible,'sourceOnGroundDry':foot,'sourceHeldPose':held,
 'actualSourceCameraDiagnostic':{'sourceSearchY':[sourceLo,sourceHi],'targetSearchY':[targetLo,targetHi]},
 'eligibleRawStateRequiresWorldReceiverAdmission':elig,'activeRenderAdmission':False})
report={'scope':__doc__,'sourceRendererClassResources':renderers,'sourceOriginalStrengthBaseF32Bits':W(1),'decodedTargetTextureNativeRGBAExact':4096,'targetShadowPNGSHA256':SHA(png),'sourceShadowRLEResourceSHA256':SHA(v),
 'sourceRows':len(result),'positiveHeldDryEligibleRawStateRows':sum(x['eligibleRawStateRequiresWorldReceiverAdmission']for x in result),'activeRenderAdmissionRows':0,
 'explicitTargetConditions':['native target entity shadows enabled','packet-only item_display not invisible, no body item, no collision and no interaction alias','source target full ground receiver render/collision shape and raw optimum light matching','source actor/recipient lifetime and held pose epoch verified','source original actor is visible and shadow radius positive','source vs target vertical search coverage and original depth/order remain unverified'],
 'nativeTargetAlgorithmDifference':'target vertical search radius min(strength/.5 - 1, radius); original min(strength/.5, radius). Target native OIT can differ from original ordered color-only. No full pixel claim.','rows':result}
a.out.write_text(json.dumps(report,indent=2)+'\n');print({k:v for k,v in report.items()if k not in ('rows','sourceRendererClassResources')})
