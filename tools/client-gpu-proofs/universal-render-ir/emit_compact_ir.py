#!/usr/bin/env python3
"""Compact immutable 24-bit dictionary planning for one texelFetch per word.

This packs the source RESOURCE graph, not executable renderer programs.
Every program slot is explicitly unbound (0xffffff). PNG uses RGB data
and no alpha, but actual native atlas + stock shader readback remain gates.
"""
import argparse,json,pathlib,math,hashlib,struct
from PIL import Image
from compile_resource_ir import load,write,slot_lock,digest
ABI=1;MAGIC=0xc14952;UNBOUND=0xffffff;W=256
GATES={'resource_dependency_resolved':0,'runtime_special_lowering_required':1,'runtime_capture_required':2,'unresolved_dependency':3,'unresolved_source_issue':4}
ROLES={'surface_faces':1,'item_layers':2,'particle':4}
def encode(words):
    assert all(type(v) is int and 0<=v<=UNBOUND for v in words),'u24 overflow'
    return b''.join(v.to_bytes(3,'little') for v in words)
def decode(raw):
    assert len(raw)%3==0
    return [int.from_bytes(raw[i:i+3],'little') for i in range(0,len(raw),3)]
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('ir',type=pathlib.Path);p.add_argument('out',type=pathlib.Path);p.add_argument('--previous-resource-lock',type=pathlib.Path);a=p.parse_args()
 ir=load(a.ir/'resource-ir.json');lock=load(a.ir/'slot-lock.json');tex=ir['textures'];models=ir['models']
 previous=load(a.previous_resource_lock) if a.previous_resource_lock else {}
 slots=slot_lock(tex,previous.get('texture_resources'))
 model_slots=lock['models'];payload_slots=lock['textures']
 resource_rows=[[UNBOUND,0,0,0] for _ in slots];model_rows=[[UNBOUND,0,0,0,UNBOUND,0] for _ in model_slots];deps=[]
 for rid,t in tex.items():
    resource_rows[slots[rid]]=[payload_slots[t['content']],int(t['animated']),t['source']['width'],t['source']['height']]
 for rid,m in sorted(models.items(),key=lambda kv:model_slots[kv[0]]):
    role_mask={}
    for role,rs in m['roles'].items():
      for r in rs:
       if r in tex:role_mask[slots[r]]=role_mask.get(slots[r],0)|ROLES[role]
    start=len(deps)
    for r,mask in sorted(role_mask.items()):deps.append([r,mask])
    model_rows[model_slots[rid]]=[start,len(deps)-start,GATES[m['resource_gate']],int(m['time_dependent_texture']),UNBOUND,len(m['unresolved_textures'])]
 header_size=12;rs=header_size;ms=rs+len(resource_rows)*4;ds=ms+len(model_rows)*6;end=ds+len(deps)*2
 header=[MAGIC,ABI,len(resource_rows),len(model_rows),len(deps),rs,ms,ds,end,4,6,2]
 words=header+[x for row in resource_rows for x in row]+[x for row in model_rows for x in row]+[x for row in deps for x in row]
 assert len(words)==end and all(row[4]==UNBOUND for row in model_rows)
 raw=encode(words);assert decode(raw)==words
 h=math.ceil(len(words)/W);padding=W*h-len(words)
 image=Image.frombytes('RGB',(W,h),raw+b'\0'*(padding*3))
 a.out.mkdir(parents=True,exist_ok=False);(a.out/'dictionary.u24').write_bytes(raw);image.save(a.out/'dictionary.png',compress_level=6)
 back=Image.open(a.out/'dictionary.png');assert back.mode=='RGB' and decode(back.tobytes())[:len(words)]==words
 write(a.out/'resource-slots.json',{'schema':'cim.render-ir.resource-slots.v1','texture_resources':slots})
 report={'scope':'Compact immutable RESOURCE dictionary, not drawing programs. All programs unbound, PNG bytes round-trip on CPU; native stock atlas/GPU upload not yet proven.',
 'generation':ir['generation'],'table_sha256':hashlib.sha256(raw).hexdigest(),'models':len(model_rows),'resource_slots':len(resource_rows),'immutable_payload_slots':len(payload_slots),'dependency_pairs':len(deps),'u24_words':len(words),'binary_bytes':len(raw),'png_dimensions':[W,h],'rgba8_gpu_upper_bound_bytes':W*h*4,'binding_lock_sha256':digest(slots),'unbound_programs':len(model_rows),'header_words':header}
 write(a.out/'compact-receipt.json',report);print(json.dumps(report,indent=2))
if __name__=='__main__':main()
