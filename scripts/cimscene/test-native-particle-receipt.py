#!/usr/bin/env python3
"""Synthetic parser guard; a passing test isn't native parity."""
import importlib.util
import unittest
from pathlib import Path
import json

spec=importlib.util.spec_from_file_location("report",Path(__file__).with_name("native-particle-receipt-report.py"))
r=importlib.util.module_from_spec(spec);spec.loader.exec_module(r)

def fixture():
    options=dict(type="create:rotation_indicator",axis="x",color=2293538,
                 life_span=10,speed=10.0,radius1=.75,radius2=.65)
    log="[INFO] "+r.MARKER+"particle\t*\tfalse\t31.5\t-56.5\t9.5\t20\t0.0\t0.0\t0.0\t1.0\t"+json.dumps(options)
    clips=[]
    for condition,rpm,ticked in zip(("unpowered","powered","stopped"),(0,16,0),(2,3,2)):
        a=dict(rpm=rpm,ticked=ticked,incomplete_ticks=0,samples=1)
        b=dict(a,samples=2)
        clips.append(dict(condition=condition,before_native=a,after_native=b))
    return log,dict(clips=clips)

class Tests(unittest.TestCase):
    def test_receipt_not_visual_credit(self):
        log,motion=fixture()
        p=r.verify(log,motion)
        self.assertEqual(p["requested_rotation_particles"],20)
        self.assertFalse(p["visual_parity"])
    def test_missing_failed_or_malformed_events_refused(self):
        log,motion=fixture()
        for bad in ("",log+"\ntick failed",log.replace("\t20\t","\t19\t"),
                    log.replace("0.65","0.6"),log.replace("\t31.5\t","\tnan\t")):
            with self.assertRaises(ValueError):r.verify(bad,motion)
    def test_native_incomplete_ticks_refused(self):
        log,motion=fixture()
        motion["clips"][1]["after_native"]["incomplete_ticks"]=1
        with self.assertRaises(ValueError):r.verify(log,motion)

if __name__=="__main__":unittest.main()
