#!/usr/bin/env python3
"""Independent offline checks for the exact material partitioning contract."""
import hashlib
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest

spec=importlib.util.spec_from_file_location("stage",Path(__file__).with_name("stage-native-section-meshes.py"))
stage=importlib.util.module_from_spec(spec);spec.loader.exec_module(stage)


def face(material, offset):
    values=["fixture:block/sprite","1","-1"]
    for x,y,z,u,v in [(0,0,offset,0,0),(1,0,offset,16,0),(1,1,offset,16,16),(0,1,offset,0,16)]:
        values.extend(map(str,(x,y,z,u,v)))
    values+=["1"]*16+[material,"0","0"]
    return "\t".join(values)+"\n"


class NativeSectionContract(unittest.TestCase):
    def stage_sample(self, lines, bad_hash=False):
        root=Path(tempfile.mkdtemp())
        self.addCleanup(__import__("shutil").rmtree,root)
        raw="".join(lines).encode()
        key=hashlib.sha256(raw).hexdigest()
        if bad_hash:key="a"*64
        source=root/"source";source.mkdir()
        (source/(key+".tsv")).write_bytes(raw)
        receipt=root/"receipt.jsonl"
        receipt.write_text(json.dumps({"elements":[{"nativeSectionMesh":{
            "status":"captured","mesh":key,"quads":len(lines),"unresolved":0},
            "nativeMeshOrigin":[0,0,0]}]})+"\n")
        report=root/"result.json"
        stage.stage(receipt,source,root/"out",report)
        return root,json.loads(report.read_text()),key

    def test_exact_material_partition(self):
        lines=[face("solid",0),face("cutout",1),face("solid",2),face("translucent",3)]
        root,result,key=self.stage_sample(lines)
        parts=result["sections"][key]["parts"]
        self.assertEqual(len(parts),3)
        self.assertEqual(sum(p["faces"] for p in parts),4)
        actual=[]
        for p in parts:
            raw=(root/"out"/(p["mesh"]+".tsv")).read_bytes()
            self.assertEqual(hashlib.sha256(raw).hexdigest(),p["mesh"])
            actual.extend(raw.decode().splitlines(keepends=True))
        self.assertCountEqual(lines,actual)

    def test_invalid_material_refused(self):
        with self.assertRaises(ValueError):self.stage_sample([face("invented",0)])

    def test_digest_mismatch_refused(self):
        with self.assertRaises(ValueError):self.stage_sample([face("solid",0)],bad_hash=True)

    def test_native_post_shade_pair(self):
        root=Path(tempfile.mkdtemp())
        self.addCleanup(__import__("shutil").rmtree,root)
        actual=root/"source";actual.mkdir()
        def persist(raw):
            data=raw.encode();key=hashlib.sha256(data).hexdigest()
            (actual/(key+".tsv")).write_bytes(data)
            return {"status":"captured","mesh":key,"quads":1,"unresolved":0}
        before=face("solid",0)
        f=before.rstrip("\n").split("\t")
        f[1]="0";f[23:35]=["0.7"]*12
        after="\t".join(f)+"\n"
        row={"nativeSectionMesh":persist(before),"nativeShadedSectionMesh":persist(after),
             "nativeMeshOrigin":[0,0,0]}
        receipt=root/"receipt.jsonl";report=root/"report.json"
        receipt.write_text(json.dumps({"elements":[row]})+"\n")
        stage.stage(receipt,actual,root/"out",report,True)
        self.assertEqual(json.loads(report.read_text())["validated_geometry_pairs"],1)
        # A reversed winding is not equivalent to a cyclic vertex start.
        f[3:23]=sum([f[3+i*5:8+i*5] for i in [0,3,2,1]],[])
        row["nativeShadedSectionMesh"]=persist("\t".join(f)+"\n")
        receipt.write_text(json.dumps({"elements":[row]})+"\n")
        with self.assertRaisesRegex(ValueError,"winding"):
            stage.stage(receipt,actual,root/"out",report,True)

if __name__=="__main__":
    unittest.main()
