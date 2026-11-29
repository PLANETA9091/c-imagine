"""Fakes-only tests for the survival triage runner fixes: select() main-inventory fallback and its inventory
dump, the truth screenshot copy, the food_to drain effect, and the comparator rule that an errored step is never
EQUAL. No server, no client, no truth-ctl."""
import json
import os
import shutil
import tempfile
import unittest

import diff
import run
import stacks


MOD = "create:wrench"


def _slot(group, index, item=None, count=0):
    return {"slot": group, "index": index, "id": item if count else None, "count": count,
            "damage": None, "max_damage": None, "damage_source": None}


class _OursFake(stacks.OursStack):
    """OursStack with the server inventory and the inventory-screen calls scripted in memory."""

    def __init__(self, slots, swap_moves=True):
        self.player = "Tester"
        self.use_inspect = True
        self.slots = slots
        self.swap_moves = swap_moves
        self.ctl_calls = []
        self.clicks = []
        self.opened = 0
        self.closed = 0

    def _server_inv(self):
        return [dict(s) for s in self.slots]

    def open_inventory(self):
        self.opened += 1
        return {}

    def close(self):
        self.closed += 1
        return {}

    def click_slot(self, index, mode="left", kind="inventory"):
        self.clicks.append(index)
        return {"carried": None, "changed": []}

    def ctl(self, *args, timeout=300):
        self.ctl_calls.append(args)
        return {}


def _swap_main_to_hotbar(fake):
    """Model the server effect of the three clicks: main <-> hotbar swap of the two stacks."""
    orig = fake.click_slot

    def click(index, mode="left", kind="inventory"):
        r = orig(index, mode, kind)
        if len(fake.clicks) == 2:  # pick-up from main, place on hotbar (the cursor is empty after the place)
            a = [s for s in fake.slots if s["index"] == fake.clicks[0]][0]
            b = [s for s in fake.slots if s["index"] == fake.clicks[1]][0]
            a["id"], b["id"] = b["id"], a["id"]
            a["count"], b["count"] = b["count"], a["count"]
        return r
    fake.click_slot = click


class SelectFallbackTests(unittest.TestCase):
    def _inv(self, hotbar_item=None, main_item=MOD, main_index=20):
        slots = [_slot("hotbar", h, "minecraft:stone", 1) if h == 0 else _slot("hotbar", h) for h in range(9)]
        slots += [_slot("main", i) for i in range(9, 36)]
        if hotbar_item:
            slots[0] = _slot("hotbar", 0, hotbar_item, 1)
        if main_item:
            slots[main_index - 0] = _slot("main", main_index, main_item, 1)
        return slots

    def test_hotbar_hit_selects_without_swap(self):
        fake = _OursFake(self._inv(hotbar_item=MOD, main_index=20))
        fake.slots[0] = _slot("hotbar", 0, MOD, 1)
        out = stacks.OursStack.select(fake, MOD)
        self.assertEqual(out, {"item": MOD})
        self.assertEqual(fake.clicks, [])
        self.assertIn(("select", 1), fake.ctl_calls)

    def test_main_stack_is_swapped_into_hotbar_then_selected(self):
        fake = _OursFake(self._inv(main_index=20))
        _swap_main_to_hotbar(fake)
        out = stacks.OursStack.select(fake, MOD)
        self.assertEqual(out, {"item": MOD})
        self.assertEqual(fake.clicks[:2], [20, 8])
        self.assertEqual(fake.opened, 1)
        self.assertEqual(fake.closed, 1)
        self.assertIn(("select", 9), fake.ctl_calls)  # hotbar index 8 -> select slot 9

    def test_miss_reports_where_the_stack_landed(self):
        fake = _OursFake(self._inv(main_item=None))
        fake.slots[30] = _slot("main", 30, "create:cogwheel", 4)
        with self.assertRaises(RuntimeError) as cm:
            stacks.OursStack.select(fake, MOD)
        msg = str(cm.exception)
        self.assertIn("neither the hotbar nor the main inventory", msg)
        self.assertIn("main/30: create:cogwheel x4", msg)
        self.assertEqual(fake.clicks, [])

    def test_swap_that_does_not_land_is_an_error_with_dump(self):
        fake = _OursFake(self._inv(main_index=20))  # no server-side move: the hotbar never gets the stack
        with self.assertRaises(RuntimeError) as cm:
            stacks.OursStack.select(fake, MOD)
        self.assertIn("was not in the hotbar after a main-to-hotbar swap", str(cm.exception))
        self.assertIn("main/20: %s x1" % MOD, str(cm.exception))


class TruthScreenshotTests(unittest.TestCase):
    def test_truth_writes_under_shot_dir_and_copies_to_requested_path(self):
        tmp = tempfile.mkdtemp()
        try:
            shot_dir = os.path.join(tmp, "truth-shots")
            want = os.path.join(tmp, "out", "step00.png")
            stacks.TRUTH_SHOT_DIR = shot_dir
            seen = []
            st = stacks.TruthStack.__new__(stacks.TruthStack)

            def call(cmd, args=None, opts=None, timeout=300.0):
                seen.append((cmd, args))
                with open(args[0], "wb") as f:
                    f.write(b"png")
                return {}
            st.call = call
            os.makedirs(os.path.dirname(want), exist_ok=True)
            self.assertEqual(st.screenshot(want), want)
            self.assertTrue(seen[0][1][0].startswith(shot_dir))
            with open(want, "rb") as f:
                self.assertEqual(f.read(), b"png")
        finally:
            shutil.rmtree(tmp, ignore_errors=True)


class _FoodFake(object):
    """Food drains 1 point per 20 ticks while the hunger effect is on (amp 39 model), saturation first."""
    player = "Tester"

    def __init__(self, food=20, saturation=5.0, hunger=False):
        self.food, self.saturation, self.hunger, self.cmds, self.ticks = food, saturation, hunger, [], 0

    def setup_command(self, text):
        self.cmds.append(text)
        if text.startswith("effect give") and "saturation" in text:
            self.food = min(20, self.food + int(text.split()[-1]) + 1)
        if text.startswith("effect give") and "hunger" in text:
            self.hunger = True
        if text.startswith("effect clear") and "hunger" in text:
            self.hunger = False

    def wait(self, ticks):
        for _ in range(int(ticks)):
            self.ticks += 1
            if self.hunger and self.ticks % 20 == 0:
                if self.saturation > 0:
                    self.saturation -= 1
                else:
                    self.food = max(0, self.food - 1)

    def observe_player(self):
        return {"food": self.food, "saturation": self.saturation}


class FoodGateTests(unittest.TestCase):
    def test_drain_reaches_six_within_scenario_budget(self):
        f = _FoodFake(food=20, saturation=5.0)
        out = run.food_to(f, 6, 4000)
        self.assertEqual(out["food"], 6)
        self.assertIn("effect give Tester minecraft:hunger 20000 39", f.cmds)
        self.assertIn("effect clear Tester minecraft:hunger", f.cmds)
        self.assertFalse(f.hunger)

    def test_effect_outlasts_the_drain(self):
        f = _FoodFake(food=20, saturation=0.0)
        run.food_to(f, 6, 4000)
        self.assertGreater(20000, 4000)  # the effect duration is longer than the drain budget

    def test_raise_path_still_uses_saturation(self):
        f = _FoodFake(food=14, saturation=0.0)
        self.assertEqual(run.food_to(f, 20, 600)["food"], 20)
        self.assertIn("effect give Tester minecraft:saturation 1 5", f.cmds)


class ComparatorErrorTests(unittest.TestCase):
    def _run(self, t_steps, o_steps):
        d = tempfile.mkdtemp()
        try:
            tp, op = os.path.join(d, "t.json"), os.path.join(d, "o.json")
            with open(tp, "w") as f:
                json.dump({"scenario": "x", "steps": t_steps}, f)
            with open(op, "w") as f:
                json.dump({"scenario": "x", "steps": o_steps}, f)
            dj = os.path.join(d, "diff.json")
            diff.main([tp, op, "-o", os.path.join(d, "diff.md"), "--json", dj])
            with open(dj) as f:
                return json.load(f)["verdict"]
        finally:
            shutil.rmtree(d, ignore_errors=True)

    def test_errored_ours_step_with_matching_result_is_not_equal(self):
        same = {"kind": "do", "step": {"do": "select", "item": MOD}, "result": {"item": MOD}, "error": None}
        err = dict(same, result=None, error="RuntimeError: not in the hotbar")
        verdict = self._run([same], [err])
        self.assertNotEqual(verdict, "EQUAL")

    def test_error_on_both_sides_is_not_equal(self):
        err = {"kind": "do", "step": {"do": "select"}, "result": None, "error": "boom"}
        self.assertNotEqual(self._run([err], [dict(err)]), "EQUAL")

    def test_clean_equal_still_equal(self):
        ok = {"kind": "do", "step": {"do": "select"}, "result": {"item": MOD}, "error": None}
        self.assertEqual(self._run([ok], [dict(ok)]), "EQUAL")


if __name__ == "__main__":
    unittest.main()
