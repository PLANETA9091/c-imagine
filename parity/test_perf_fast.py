#!/usr/bin/env python3
"""Unit tests for the runner speed-ups: concurrent truth/ours (all.py), conditional pickup wait
(stacks.py break_) and the skipped duplicate wait-ready (run.py). Fakes only, no stand, no network.
Run: python3 -I test_perf_fast.py   (or python3 -I -m unittest test_perf_fast from this directory)
"""
import io
import json
import os
import sys
import tempfile
import threading
import time
import unittest
from unittest import mock

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

import all as runall  # noqa: E402
import run  # noqa: E402
import stacks  # noqa: E402


class ConcurrencyProbe:
    """Stands in for run_stack. Records the peak number of calls in flight at once."""

    def __init__(self, barrier=None, fail=None):
        self.lock = threading.Lock()
        self.inflight = 0
        self.peak = 0
        self.barrier = barrier
        self.fail = fail or {}
        self.calls = []

    def __call__(self, path, sid, d, st, shots_dir, lane=None, lanes_file=None):
        with self.lock:
            self.inflight += 1
            self.peak = max(self.peak, self.inflight)
            self.calls.append(st)
        try:
            if self.barrier is not None:
                self.barrier.wait()  # only passes when both stacks are in flight together
            why = self.fail.get(st, "")
            return (None, why) if why else (os.path.join(d, st + ".json"), "")
        finally:
            with self.lock:
                self.inflight -= 1


class ScenarioRowTests(unittest.TestCase):
    def test_truth_and_ours_overlap_by_default(self):
        probe = ConcurrencyProbe(barrier=threading.Barrier(2, timeout=5))
        with mock.patch.object(runall, "run_stack", probe), mock.patch.dict(os.environ, {}, clear=False):
            os.environ.pop("PARITY_SERIAL", None)
            ran = runall.run_stacks("p", "s", "/x", ["truth", "ours"], None)
        self.assertEqual(probe.peak, 2)
        self.assertEqual(set(ran), {"truth", "ours"})

    def test_parity_serial_runs_one_at_a_time(self):
        probe = ConcurrencyProbe()
        with mock.patch.object(runall, "run_stack", probe), mock.patch.dict(os.environ, {"PARITY_SERIAL": "1"}):
            runall.run_stacks("p", "s", "/x", ["truth", "ours"], None)
        self.assertEqual(probe.peak, 1)
        self.assertEqual(probe.calls, ["truth", "ours"])

    def test_first_failing_stack_in_order_decides_reason(self):
        probe = ConcurrencyProbe(fail={"truth": "run.py failed on truth (rc=1): boom",
                                       "ours": "run.py failed on ours (rc=1): other"})
        with tempfile.TemporaryDirectory() as d, mock.patch.object(runall, "run_stack", probe):
            row = runall.scenario_row("p", "01-x", d, ["truth", "ours"], None)
        self.assertEqual(row["verdict"], "ERROR")
        self.assertIn("on truth", row["reason"])

    def test_row_matches_serial_for_same_outputs(self):
        # identical result files on both paths -> identical verdict row
        def fake_diff(d, truth, ours):
            return "EQUAL", "EQUAL: fake", "", ""

        def fake_infra(js):
            return ""

        def write_run(path, sid, d, st, shots_dir, lane=None, lanes_file=None):
            out = os.path.join(d, st + ".json")
            with io.open(out, "w", encoding="utf-8") as f:
                json.dump({"steps": []}, f)
            return out, ""

        rows = []
        for serial in ("1", None):
            env = {"PARITY_SERIAL": serial} if serial else {}
            with tempfile.TemporaryDirectory() as d, \
                    mock.patch.object(runall, "run_stack", write_run), \
                    mock.patch.object(runall, "diff_pair", fake_diff), \
                    mock.patch.object(runall, "infra_reason", fake_infra), \
                    mock.patch.dict(os.environ, env):
                if serial is None:
                    os.environ.pop("PARITY_SERIAL", None)
                rows.append(runall.scenario_row("p", "01-x", d, ["truth", "ours"], None))
        self.assertEqual(rows[0], rows[1])


class BreakPickupWaitTests(unittest.TestCase):
    def _stack(self, drops_n):
        s = stacks.OursStack(use_inspect=False)
        s.ctl = mock.Mock(return_value={})
        s._counts = mock.Mock(return_value={})
        s._settle = mock.Mock()
        s._drops_near = mock.Mock(return_value=({}, drops_n))
        s._server_block_id = mock.Mock(return_value="minecraft:air")
        s.holding = mock.MagicMock()
        s.holding.return_value.__enter__ = mock.Mock(return_value=None)
        s.holding.return_value.__exit__ = mock.Mock(return_value=False)
        return s

    def _waits(self, s):
        return [c for c in s.ctl.call_args_list if c.args and c.args[0] == "wait" and c.args[1] == 20]

    def test_no_item_entities_skips_pickup_window(self):
        s = self._stack(0)
        res = s.break_((1, 2, 3))
        self.assertEqual(self._waits(s), [])
        self.assertEqual(res["item_entities"], 0)

    def test_item_entities_keep_pickup_window(self):
        s = self._stack(2)
        s.break_((1, 2, 3))
        self.assertEqual(len(self._waits(s)), 1)


class DuplicateWaitReadyTests(unittest.TestCase):
    """run.main: heal() already waited for the world, so the reset does not call wait_ready again."""

    def _run(self, heal_result):
        class Fake:
            name = "ours"
            player = "P"

            def __init__(self):
                self.ready_calls = 0

            def wait_ready(self, seconds=60):
                self.ready_calls += 1
                return {}

            def setup_command(self, text):
                return None

            def tp(self, *a, **k):
                return None

            def wait(self, ticks):
                return None

            def observe_inventory(self, fields=None):
                return {"counts": {}}

            def last_durability(self):
                return None

            def heal_probe(self):
                return {"kind": "playing"}

        fake = Fake()
        with tempfile.TemporaryDirectory() as d:
            sc = os.path.join(d, "sc.json")
            with io.open(sc, "w", encoding="utf-8") as f:
                json.dump({"id": "t-01", "steps": []}, f)
            outp = os.path.join(d, "out.json")
            with mock.patch.object(run.stacks, "make_stack", return_value=fake), \
                    mock.patch.object(run.heal, "heal", return_value=heal_result), \
                    mock.patch.object(run, "clear_inventory", lambda stack, out: None):
                run.main(["--stack", "ours", sc, "-o", outp])
            with io.open(outp, encoding="utf-8") as f:
                out = json.load(f)
        return fake, out

    def test_skips_second_wait_ready_after_heal_waited(self):
        healed = {"ok": True, "actions": ["wait-ready"], "error": None, "screen": "playing"}
        fake, out = self._run(healed)
        # one wait_ready is left: the one after the teleport in the reset (not the duplicate removed here)
        self.assertEqual(fake.ready_calls, 1)
        self.assertEqual([s for s in out["setup"] if s["cmd"] == "wait-ready"], [])

    def test_keeps_wait_ready_when_heal_did_not_wait(self):
        healed = {"ok": True, "actions": [], "error": None, "screen": "playing"}
        fake, _ = self._run(healed)
        self.assertEqual(fake.ready_calls, 2)  # the reset's wait-ready plus the one after the teleport


if __name__ == "__main__":
    unittest.main()
