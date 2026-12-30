import sys,pathlib,zipfile,json,hashlib,copy
w,s,b,atlas=map(pathlib.Path,sys.argv[1:]);base=b/'pack.zip';old=json.loads((b/'catalog.json').read_text());source=json.loads((w/'native-static-lane/native-baked-cube-particle-census.json').read_text());full=json.loads((w/'native-static-lane/native-baked-standard-cube-census.json').read_text());sprites=full['sprites']
assert len(old['models'])==79 and len(source['stateless'])==136 and len(source['candidates'])==319
assert hashlib.sha1(base.read_bytes()).hexdigest()==old['packSha1']=='a24a56b8c23c27e53bcc56dba718d9fa2e11afdc'
models=copy.deepcopy(old['models']);new={};note_path='assets/minecraft/blockstates/note_block.json'
with zipfile.ZipFile(base) as z:
 note=json.loads(z.read(note_path));v=note['variants'];names=set(z.namelist());stock={'model':'minecraft:block/note_block'}
 instrument_order=['harp','bass','basedrum','snare','hat','flute','bell','guitar','chime','xylophone']
 occupied={(x['instrument'],x['note']) for x in models.values()}
 slots=[(i,n) for i in instrument_order for n in range(25) if (i,n) not in occupied]
 def sprite(id,sha=None):
  sha=sha or sprites[id];data=(atlas/(sha+'.png')).read_bytes();assert hashlib.sha256(data).hexdigest()==sha
  path='assets/cim-native-placed/textures/block/native_cube/'+sha+'.png'
  if path in names:assert z.read(path)==data
  elif path in new:assert new[path]==data
  else:new[path]=data
  return 'cim-native-placed:block/native_cube/'+sha
 for state in source['stateless']:
  if state in models:continue
  r=source['candidates'][state];i,n=slots.pop(0)
  textures={k:sprite(v) for k,v in r['faces'].items()};textures['particle']=sprite(r['particle'],r['particleSheetSha256'])
  model={'parent':'cim-native-placed:minecraft/block/cube','ambientocclusion':True,'textures':textures}
  payload=json.dumps(model,sort_keys=True,separators=(',',':')).encode();h=hashlib.sha256(payload).hexdigest()
  path='assets/cim-native-placed/models/native_cube/'+h+'.json';assert path not in names
  if path in new:assert new[path]==payload
  else:new[path]=payload
  ref='cim-native-placed:native_cube/'+h
  key=f'instrument={i},note={n},powered=true';assert v[key]==stock
  v[key]={'model':ref};models[state]={'instrument':i,'note':n,'model':ref,'wire':r['wire']}
 assert len(models)==136 and len({(r['instrument'],r['note']) for r in models.values()})==136
 assert sum(x!=stock for x in v.values())==136 and len(v)==1350
 dst=s/'pack.zip'
 with zipfile.ZipFile(dst,'w') as o:
  for inf in z.infolist():o.writestr(copy.copy(inf),json.dumps(note,separators=(',',':')).encode() if inf.filename==note_path else z.read(inf.filename))
  for path,data in sorted(new.items()):
   info=zipfile.ZipInfo(path,date_time=(2026,12,30,19,10,0));info.compress_type=zipfile.ZIP_DEFLATED;info.create_system=3;info.external_attr=25165824;o.writestr(info,data)
with zipfile.ZipFile(base) as z,zipfile.ZipFile(dst) as o:
 assert set(o.namelist())-names==set(new)
 assert {x for x in names if z.read(x)!=o.read(x)}=={note_path}
sha=hashlib.sha1(dst.read_bytes()).hexdigest()
(s/'catalog.json').write_text(json.dumps({'baseSha1':old['packSha1'],'packSha1':sha,'count':136,'models':models,'sourceProof':source['sourceProof'],'newEntries':sorted(new)},indent=2))
code='''package dev.cim.f2v;
import java.util.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
/** Exact original stateless six-face source geometry/particle census. Private only. */
final class NativeStaticCatalog {
 static Map<String,BlockState> create(){var m=new LinkedHashMap<String,BlockState>();
'''
for state,r in models.items():code+=f'  m.put("{state}", state(NoteBlockInstrument.{r["instrument"].upper()},{r["note"]}));\n'
code+='''  if(m.size()!=136||new HashSet<>(m.values()).size()!=136)throw new IllegalStateException("reserved visual states not unique");return Map.copyOf(m);
 }
 private static BlockState state(NoteBlockInstrument i,int n){return Blocks.NOTE_BLOCK.defaultBlockState().setValue(NoteBlock.INSTRUMENT,i).setValue(NoteBlock.NOTE,n).setValue(NoteBlock.POWERED,true);}
}
'''
(s/'dev/cim/f2v/NativeStaticCatalog.java').write_text(code)
ledger=(b/'dev/cim/f2v/NativePackSingleLedger.java').read_text().replace(old['packSha1'],sha);(s/'dev/cim/f2v/NativePackSingleLedger.java').write_text(ledger)
p=b/'dev/cim/f2v/NativeRawTrialConsole.java';t=p.read_text()
needle='"cim give cimviewer ae2:flawless_budding_quartz 2"'
assert needle in t
additional=','.join(f'"cim give cimviewer {x} 2"' for x in models if x not in old['models'])
t=t.replace(needle,additional+','+needle)
(s/'dev/cim/f2v/NativeRawTrialConsole.java').write_text(t)
print(sha,'136 states',len(new),'new model/sprite entries',len(set(models)-set(old['models'])),'new states')
