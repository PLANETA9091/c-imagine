#!/usr/bin/env python3
"""Synthetic instrument tests; zero native parity credit."""
import importlib.util
from pathlib import Path
import unittest

spec=importlib.util.spec_from_file_location("capture",Path(__file__).with_name("native-layer-shaft-motion-capture.py"))
c=importlib.util.module_from_spec(spec);spec.loader.exec_module(c)


class Tests(unittest.TestCase):
    def test_native_state_telemetry(self):
        r=c.status("[c-imagine] kinetic layer layer-running=true rpm=16.0 samples=42 changes=2 motor=true ticked=2 incomplete=1 failure=")
        self.assertEqual(r,{"rpm":16.,"samples":42,"changes":2,"motor":True,"ticked":2,"incomplete_ticks":1})

    def test_no_faked_success_on_missing_or_failed_driver(self):
        for response in ("error", "layer-running=false rpm=0.0 samples=1 changes=1 motor=false ticked=0 incomplete=4 failure=",
                         "layer-running=true rpm=16.0 samples=42 changes=2 motor=true ticked=2 incomplete=4 failure=missing native state"):
            with self.assertRaises(RuntimeError):c.status(response)

    def test_prior_receipt_does_not_invent_tick_count(self):
        r=c.status("layer-running=true rpm=0.0 samples=42 changes=1 motor=false failure=")
        self.assertIsNone(r["ticked"]);self.assertIsNone(r["incomplete_ticks"])

    def test_full_fixture_requires_all_real_speeds_and_display_parts(self):
        actual=c.fixture_status("full-fixture=true clock=45 center=16.0 neighbor=16.0 motor-speed=16.0 visible-parts=4",True)
        self.assertEqual(actual["motor"],16.)
        self.assertEqual(actual["visible_parts"],4)
        self.assertEqual(c.fixture_status("full-fixture=true clock=46 center=0.0 neighbor=0.0 motor-speed=absent visible-parts=2",False)["motor"],None)
        for bad in ("full-fixture=true clock=45 center=16.0 neighbor=0.0 motor-speed=16.0 visible-parts=4",
                    "full-fixture=true clock=45 center=16.0 neighbor=16.0 motor-speed=16.0 visible-parts=3",
                    "full-fixture=true clock=45 center=16.0 neighbor=16.0 motor-speed=absent visible-parts=4"):
            with self.assertRaises(RuntimeError):c.fixture_status(bad,True)

if __name__=="__main__":unittest.main()
