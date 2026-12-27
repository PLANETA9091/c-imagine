#!/usr/bin/env python3
"""Unit falsifiers; synthetic fixtures are not real lighting evidence."""
import hashlib
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest
from PIL import Image, ImageDraw

spec=importlib.util.spec_from_file_location("report",Path(__file__).with_name("light-ruler-report.py"))
m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)

def fixture(d,stack,delta=0):
    d.mkdir()
    rows=[]
    for name,tick,level in m.capture.CONDITIONS:
        im=Image.new("RGB",(m.ruler.W,m.ruler.H),(170,200,250))
        draw=ImageDraw.Draw(im)
        for k,pos in m.ruler.MARKERS.items():
            x,y,X,Y=map(round,m.ruler.expected_box(pos))
            color=(107+delta,25,25) if k=="red" else (70,126,18)
            draw.rectangle((x,y,X-1,Y-1),fill=color)
        path=d/(name+".png");im.save(path)
        rows.append({"condition":name,"time":tick,"light":level,"file":path.name,
                     "frame_sha256":hashlib.sha256(path.read_bytes()).hexdigest()})
    (d/"light-receipt.json").write_text(json.dumps({"stack":stack,"schema":"native-light-ruler-v1","frames":rows}))

class TestReport(unittest.TestCase):
    def test_raw_measured_delta(self):
        with tempfile.TemporaryDirectory() as td:
            a,b=[Path(td)/x for x in ("a","b")]
            fixture(a,"truth");fixture(b,"ours",delta=10)
            r=m.compare(a,b)
            self.assertEqual(len(r["conditions"]),7)
            self.assertEqual(r["conditions"]["day"]["markers"]["red"]["signed_median_delta"],[10,0,0])

    def test_incomplete_receipt_fails(self):
        with tempfile.TemporaryDirectory() as td:
            a=Path(td)/"a";fixture(a,"truth")
            p=a/"light-receipt.json";r=json.loads(p.read_text());r["frames"].pop();p.write_text(json.dumps(r))
            with self.assertRaisesRegex(ValueError,"incomplete"):
                m.load_receipt(a,"truth")

    def test_frame_tampering_fails(self):
        with tempfile.TemporaryDirectory() as td:
            a=Path(td)/"a";fixture(a,"truth")
            (a/"night.png").write_bytes(b"not the recorded frame")
            with self.assertRaisesRegex(ValueError,"unverified frame"):
                m.load_receipt(a,"truth")

if __name__=="__main__":
    unittest.main()
