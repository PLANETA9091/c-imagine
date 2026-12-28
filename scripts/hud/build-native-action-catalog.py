#!/usr/bin/env python3
"""Compile actual source-client input transition receipts, not guessed callback names.
A catalog records observed source behavior only. Vanilla must separately prove the
matching source identity/context and destination renderer before serving an action.
"""
import argparse,hashlib,json
from pathlib import Path

def build(path:Path):
    raw=path.read_bytes();rows=[json.loads(line)for line in raw.splitlines()]
    if any(r['type'] in ('error','rejected')for r in rows):raise ValueError('incomplete native action run')
    enumerated=[r for r in rows if r['type']=='bindings']
    if len(enumerated)!=1:raise ValueError('missing or ambiguous native registration census')
    keys={r['id']:r for r in enumerated[0]['bindings']}
    if len(keys)!=len(enumerated[0]['bindings']):raise ValueError('ambiguous registered key ID')
    actions=[];used=set()
    for i,r in enumerate(rows):
        kind=r['type']
        if kind not in ('press','widget_press','scroll','pointer_click'):continue
        seq=r['sequence']
        if seq in used:raise ValueError('duplicate native action sequence')
        used.add(seq)
        if kind=='press':
            reg=r['registration'];k=keys.get(reg['id'])
            if k is None or any(k[field]!=reg[field]for field in ('id','code','type','modifier','context')) or not reg['active'] or reg['unbound']:
                raise ValueError('native registered key mismatch')
            stop=next((x for x in rows[i+1:] if x['type']=='release' and x['id']==reg['id']),None)
            if not stop or not 1<=stop['heldTicks']<=r['holdTicks']:raise ValueError('native hold incomplete')
            # The original client must have observed a screen-state transition;
            # a key callback alone is never evidence that a guide opened.
            changes=[x for x in rows[i+1:]if x['type']=='screen' and r['tick']<=x['tick']<=stop['tick']]
            if not changes or changes[0]['before']!=r['screen']:raise ValueError('observed native destination absent')
            actions.append({'sequence':seq,'kind':'binding','origin':r['screen'],'binding':reg['id'],'context':r.get('context',{}),'actualHoldTicks':stop['heldTicks'],'nativePolls':stop.get('nativePolls',0),'destination':changes[-1].get('state',{'screen':changes[-1]['after']})})
        elif kind=='widget_press':
            descriptor=r['widget'];source=next((x for x in reversed(rows[:i])if x['type']=='widgets' and x['screen']==r['screen']),None)
            fields=('ordinal','class','bounds');identity={f:descriptor[f]for f in fields}
            if not source or not any(all(w.get(f)==identity[f]for f in fields) and w.get('visible') and w.get('active')for w in source['tree']['widgets']):raise ValueError('unobserved native widget identity')
            stop=next((x for x in rows[i+1:]if x['type']=='widget_release' and x['sequence']==seq),None)
            if not stop or not stop.get('state'):raise ValueError('native widget destination absent')
            actions.append({'sequence':seq,'kind':'widget','origin':r['screen'],'widget':identity,'roles':descriptor.get('roles',[]),'context':r.get('context',{}),'destination':stop['state']})
        else:
            if 'before' not in r or 'after' not in r:raise ValueError('native document action receipt incomplete')
            actions.append({'sequence':seq,'kind':kind,'origin':r['before'],'destination':r['after'],'xy':r['xy'],'wheel':r.get('wheel',0)})
    if not actions:raise ValueError('no executed native action')
    return {'version':1,'proofType':'actual_native_source_transitions','sourceSha256':hashlib.sha256(raw).hexdigest(),'registeredBindings':len(keys),'actions':actions,'vanillaDispatchVerified':False}

def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('source',type=Path);p.add_argument('output',type=Path);a=p.parse_args();catalog=build(a.source);a.output.write_text(json.dumps(catalog,indent=2)+'\n');print(json.dumps(catalog,indent=2))
if __name__=='__main__':main()
