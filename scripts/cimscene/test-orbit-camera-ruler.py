#!/usr/bin/env python3
"""Synthetic falsifiers for the ruler; actual client screenshots are separate."""
import importlib.util
import pathlib
import tempfile
import unittest

from PIL import Image, ImageDraw

spec = importlib.util.spec_from_file_location(
    "ruler", pathlib.Path(__file__).with_name("orbit-camera-ruler.py"))
ruler = importlib.util.module_from_spec(spec)
spec.loader.exec_module(ruler)


def paint(path, shift=0, drop=None, red=(107, 25, 25)):
    im = Image.new("RGB", (ruler.W, ruler.H), (170, 200, 250))
    d = ImageDraw.Draw(im)
    for name, pos in ruler.MARKERS.items():
        if name == drop:
            continue
        x0, y0, x1, y1 = map(round, ruler.expected_box(pos))
        d.rectangle((x0+shift,y0,x1-1+shift,y1-1),
                    fill=red if name == "red" else (70,126,18))
    im.save(path)


class CalibrationTest(unittest.TestCase):
    def test_exact_projection(self):
        with tempfile.TemporaryDirectory() as td:
            a = pathlib.Path(td)/"a.png"
            paint(a)
            self.assertTrue(ruler.compare(a,a)["projection_ok"])

    def test_shift_cannot_be_aligned_away(self):
        with tempfile.TemporaryDirectory() as td:
            a,b = [pathlib.Path(td)/n for n in ("a.png","b.png")]
            paint(a); paint(b,shift=5)
            self.assertFalse(ruler.compare(a,b)["projection_ok"])

    def test_missing_marker(self):
        with tempfile.TemporaryDirectory() as td:
            a,b = [pathlib.Path(td)/n for n in ("a.png","b.png")]
            paint(a); paint(b,drop="lime")
            self.assertFalse(ruler.compare(a,b)["projection_ok"])

    def test_rgb_not_silently_normalized(self):
        with tempfile.TemporaryDirectory() as td:
            a,b = [pathlib.Path(td)/n for n in ("a.png","b.png")]
            paint(a); paint(b,red=(117,25,25))
            r = ruler.compare(a,b)
            self.assertTrue(r["projection_ok"])
            self.assertEqual(r["pairs"]["red"]["front_median_rgb_abs_delta"],[10,0,0])


if __name__ == "__main__":
    unittest.main()
