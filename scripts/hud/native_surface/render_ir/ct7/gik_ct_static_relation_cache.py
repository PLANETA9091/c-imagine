"""Authenticated static original source relation row cache. No dynamic scene selection."""
import json,pathlib
from compile_gik_ct_source_banks import sha,need
from compile_gik_ct_static_relation_catalog import signature
class StaticRelationCache:
    def __init__(self, path, sourceGeneration, rootProfileSHA):
        p=pathlib.Path(path);proof=json.loads((p/'proof.json').read_text())
        self.bank=(p/'source-static-ct-relation-rows.u8').read_bytes()
        need(proof['sourceGeneration']==sourceGeneration and proof['sourceRawRootProfileSHA256']==rootProfileSHA and sha(self.bank)==proof['sourceStaticRelationBankSHA256'],'original static source relation generation mismatch')
        self.rows={}
        for r in json.loads((p/'source-static-ct-relation-directory.json').read_text()):
            self.rows[r['sourceRawCenter']]=(r['sourceMode'],{tuple(k):index for k,index,_ in r['sourceRawRegistryClasses']})
        need(len(self.rows)==proof['sourceActualOriginalRoots'],'source static root coverage')
    def row(self,root,a,b):
        mode,rows=self.rows[root[2]];need(mode==root[3],'source relation cached mode mismatch')
        key=signature(mode,a,b);need(key in rows,'source raw registry property signature unknown')
        i=rows[key];need(0<=i<len(self.bank)//73,'source immutable relation row range')
        return self.bank[i*73:(i+1)*73]
