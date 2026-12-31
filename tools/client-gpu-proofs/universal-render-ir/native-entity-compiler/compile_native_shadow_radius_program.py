#!/usr/bin/env python3
"""Actual loaded source renderer hierarchy -> raw shadow radius program.
Qualifies exact observed native class bytecode, not arbitrary future subclasses.
"""
import argparse,json,pathlib,subprocess,re,hashlib,struct,collections
from compile_native_affine_identity_program import method_code,ops,member,require,sha
F=lambda x:struct.unpack('<f',struct.pack('<I',x&0xffffffff))[0]
W=lambda x:struct.unpack('<I',struct.pack('<f',x))[0]
BASE='net.minecraft.client.renderer.entity.EntityRenderer';LIVING='net.minecraft.client.renderer.entity.LivingEntityRenderer';MOB='net.minecraft.client.renderer.entity.MobRenderer'
def definitions(j,sig):
 return [l.strip().rstrip(';') for l in j.splitlines() if l.startswith('  ') and not l.startswith('   ') and sig in l and l.strip().endswith(';')]
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);a=p.parse_args()
 rows=json.loads((a.source/'actual-source-entity-frames.json').read_text());cache={}
 def source(row):
  name=row['sourceClass'];digest=row['sourceClassResourceSha256']
  if digest not in cache:
   f=a.source/'classes'/(digest+'.class');require(sha(f.read_bytes())==digest,'actual source class resource changed')
   cache[digest]=subprocess.check_output(['javap','-p','-c',str(f)],text=True)
  return cache[digest]
 report=[];programs={}
 for r in rows:
  hierarchy=r['sourceOriginalRendererClassResources'];names=[h['sourceClass'] for h in hierarchy]
  owner=names[0];ids=[h['sourceClassResourceSha256'] for h in hierarchy];key=tuple(ids)
  try:
   if key not in programs:
    js=[source(h) for h in hierarchy];require(names[-1]==BASE,'unknown source renderer ancestry')
    for n,j in zip(names,js):
     d=definitions(j,'getShadowRadius(')
     if n==BASE:
      code=method_code(j,'protected float getShadowRadius(T)')
      require(ops(code)==['aload_0','getfield','freturn'] and member(code,'Field shadowRadius:F')==1,'unknown source base radius')
     elif n in (LIVING,MOB):
      code=method_code(j,'protected float getShadowRadius(T)')
      require(ops(code)==['aload_0','aload_1','invokespecial','aload_1','invokevirtual','fmul','freturn'],'unknown radius scale op')
      require(member(code,'Method getShadowRadius:')==0,'unexpected dynamic base dispatch')
      require(member(code,'LivingEntity.getScale:()F')==1 if n==LIVING else member(code,'Mob.getAgeScale:()F')==1,'unknown source scale accessor')
     else:require(not d,'unknown override of effective source shadow radius')
    # Exact original source leaf constructor constant: direct base renderer field,
    # or native living/mob parent constructor float. Refuse nonliteral values.
    lines=js[0].splitlines();vals=[]
    for i,line in enumerate(lines):
     if ('Field shadowRadius:F' in line and 'putfield' in line) or ('Renderer."<init>"' in line and 'EntityModel;F)V' in line and 'invokespecial' in line):
      p=lines[i-1];match=re.search(r'// float (-?[\d.]+)f',p)
      if match:vals.append(float(match.group(1)))
      elif 'fconst_0' in p:vals.append(0.)
      elif 'fconst_1' in p:vals.append(1.)
      else:raise ValueError('nonliteral original radius setter')
    require(len(vals)==1,'ambiguous original renderer base radius literal')
    program=2 if MOB in names else 1 if LIVING in names else 0
    programs[key]={'sourceRendererClass':owner,'originalRendererClassSHA256':ids[0],'sourceRendererAncestryClassSHA256':ids,'rawStaticRadiusF32':W(vals[0]),'program':program,'rawInput':'native actor scale and original raw baby flag if program requires, no final source radius packet'}
   pr=programs[key];scale=1.;baby=False
   if pr['program']>=1:
    require('sourceNativeLivingRendererBranchInputs'in r,'source raw living scale absent')
    scale=F(r['sourceNativeLivingRendererBranchInputs']['sourceScaleF32Bits'])
    require('sourceLivingInputs'in r and 'sourceBaby'in r['sourceLivingInputs'],'source native baby input absent')
    baby=r['sourceLivingInputs']['sourceBaby']
   if pr['program']==2:
    # Verify original dynamic receiver hierarchy contains exact inherited
    # native LivingEntity.getAgeScale, not mod actor override.
    ent=r['sourceOriginalEntityClassResources'];found=False
    for cl in ent:
     j=source(cl);d=definitions(j,'float getAgeScale(')
     if not d:continue
     require(cl['sourceClass']=='net.minecraft.world.entity.LivingEntity' and not found,'unknown custom native age scale')
     q=method_code(j,'float getAgeScale()')
     require(ops(q)==['aload_0','invokevirtual','ifeq','ldc_w','goto','fconst_1','freturn'] and member(q,'Method isBaby:()Z')==1 and member(q,'float 0.5f')==1,'original native age-scale source program changed')
     found=True
    require(found,'source native age scale body not observed')
   value=F(pr['rawStaticRadiusF32'])
   if pr['program']>=1:value=F(W(value*scale))
   if pr['program']==2:value=F(W(value*(.5 if baby else 1.)))
   report.append({'sourceFrame':r['sourceFrame'],'sourceUUID':r['sourceUUID'],'sourceTypeId':r['sourceTypeId'],'sourceRendererClass':owner,'rawStaticRadiusF32':pr['rawStaticRadiusF32'],'sourceEffectiveRadiusPredictionF32':W(min(value,32.)),'rawScaleF32':W(scale),'rawBaby':baby,'program':pr['program'],'actualNativeShadowDrawWitness':False})
  except (ValueError,KeyError) as e:
   report.append({'sourceFrame':r['sourceFrame'],'sourceUUID':r['sourceUUID'],'sourceTypeId':r['sourceTypeId'],'sourceRendererClass':owner,'refusal':str(e)})
 output={'scope':'Actual original loaded source class resources and actual source v4 raw actor state. Source radius predicted via verified source native getter bytecode. Actual separate native original shadow draw not captured here.','sourceClassPrograms':list(programs.values()),'actualSourceRawRows':len(rows),'sourceRawRowsQualified':sum('refusal' not in x for x in report),'rows':report}
 a.out.write_text(json.dumps(output,indent=2)+'\n');print({k:v for k,v in output.items() if k not in ('rows','sourceClassPrograms')});print(collections.Counter(x.get('refusal')for x in report))
if __name__=='__main__':main()
