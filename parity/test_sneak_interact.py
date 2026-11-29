"""OURS sneak interact/place: shift is released after a failed click, the view is turned onto the face
before an interact with a face, and a connection failure is retried only for read-only ctl commands."""
import subprocess
import unittest
from unittest import mock

import stacks


class FakeOurs(stacks.OursStack):
    def __init__(self, fail_interact=False):
        self.calls = []
        self.fail_interact = fail_interact
        self._settle = lambda n: None
        self._screen_reply = lambda: {"kind": "playing"}
        self._server_block_id = lambda pos: None
        self._p = lambda pos: [str(int(v)) for v in pos]

    def ctl(self, *args, timeout=300):
        self.calls.append(list(args))
        if args[0] == "interact" and self.fail_interact:
            raise RuntimeError("horizon-ctl interact rc=1: no face visible")
        if args[0] == "place":
            return {"block": "minecraft:air"}
        return {}

    def wait(self, ticks):
        self.calls.append(["wait-holding", ticks])


class SneakInteractTests(unittest.TestCase):
    def test_failed_sneak_interact_still_releases_shift(self):
        st = FakeOurs(fail_interact=True)
        with self.assertRaises(RuntimeError):
            st.interact([308, 121, 310], face="up", holds=("sneak",))
        self.assertIn(["key", "shift", "up"], st.calls)
        self.assertIn(["key", "shift", "down"], st.calls)

    def test_interact_turns_view_onto_face_centre_before_click(self):
        st = FakeOurs()
        st.interact([308, 121, 310], face="up")
        names = [c[0] for c in st.calls]
        self.assertLess(names.index("look-at"), names.index("interact"))
        look = [c for c in st.calls if c[0] == "look-at"][0]
        self.assertEqual([float(v) for v in look[1:]], [308.5, 122.0, 310.5])

    def test_sneak_release_failure_does_not_mask_action_error(self):
        st = FakeOurs(fail_interact=True)
        orig = st.ctl

        def ctl(*args, timeout=300):
            if args[:2] == ("key", "shift") and args[2] == "up":
                raise RuntimeError("release refused")
            return orig(*args, timeout=timeout)
        st.ctl = ctl
        with self.assertRaisesRegex(RuntimeError, "no face visible"):
            st.interact([308, 121, 310], face="up", holds=("sneak",))


class CtlRetryTests(unittest.TestCase):
    def _run(self, results, cmd="state"):
        st = stacks.OursStack.__new__(stacks.OursStack)
        st.hz_n = 9
        outs = iter(results)

        def fake_run(argv, **kw):
            rc, out, err = next(outs)
            return subprocess.CompletedProcess(argv, rc, out, err)
        with mock.patch.object(stacks.subprocess, "run", side_effect=fake_run) as run, \
                mock.patch.object(stacks.time, "sleep"):
            try:
                return st.ctl(cmd), run.call_count
            except RuntimeError as e:
                return str(e), run.call_count

    def test_read_only_retries_once_on_connection_failure(self):
        conn = (3, b"", b'{"error":"Broken pipe (os error 32)","kind":"connection"}')
        ok = (0, b'{"x": 1}', b"")
        out, n = self._run([conn, ok])
        self.assertEqual(n, 2)
        self.assertEqual(out, {"x": 1})

    def test_state_changing_command_is_not_retried(self):
        conn = (3, b"", b'{"error":"Broken pipe (os error 32)","kind":"connection"}')
        out, n = self._run([conn, (0, b"{}", b"")], cmd="interact")
        self.assertEqual(n, 1)
        self.assertIn("rc=3", out)

    def test_other_failures_are_not_retried(self):
        out, n = self._run([(1, b"", b'{"error":"no face"}'), (0, b"{}", b"")])
        self.assertEqual(n, 1)
        self.assertIn("rc=1", out)


if __name__ == "__main__":
    unittest.main()
