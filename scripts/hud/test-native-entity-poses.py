#!/usr/bin/env python3
"""Independent non-vacuous gates for the rigid entity factorizer."""
import importlib.util
import pathlib
import unittest
import numpy as np

spec = importlib.util.spec_from_file_location(
    "factor", pathlib.Path(__file__).with_name("factor-native-entity-poses.py"))
factor = importlib.util.module_from_spec(spec)
spec.loader.exec_module(factor)


class RigidGroups(unittest.TestCase):
    def setUp(self):
        self.base = np.array([[[0, 0, 0], [1, 0, 0], [1, 1, 0], [0, 1, 0]],
                              [[0, 0, 1], [1, 0, 1], [1, 1, 1], [0, 1, 1]]], float)
        self.moved = self.base.copy()
        self.moved[1, :, 2] += 1
        self.signature = ("one", "two")
        self.colors = [["white"], ["white"]]

    def rows(self, candidate, signature=None, colors=None):
        return [("a", (self.base, self.signature, self.colors)),
                ("b", (candidate, signature or self.signature, colors or self.colors))]

    def test_articulated_and_appearance(self):
        result = factor.factor(self.rows(self.moved, colors=[["white"], ["red"]]))
        self.assertEqual(len(result["groups"]), 2)
        self.assertLess(result["max_residual_block_units"], 1e-10)
        self.assertEqual([g["distinct_appearances"] for g in result["groups"]], [1, 2])

    def test_rotation(self):
        angle = np.pi / 4
        rotation = np.array([[np.cos(angle), -np.sin(angle), 0],
                             [np.sin(angle), np.cos(angle), 0], [0, 0, 1]])
        moved = self.base @ rotation.T + [4, 8, 2]
        result = factor.factor(self.rows(moved))
        self.assertEqual(len(result["groups"]), 1)
        self.assertLess(result["max_residual_block_units"], 1e-10)

    def test_reject_changed_topology(self):
        with self.assertRaises(ValueError):
            factor.factor(self.rows(self.moved, ("other", "two")))

    def test_reject_deformation(self):
        bad = self.moved.copy()
        bad[1, 2, 2] += 1
        with self.assertRaises(ValueError):
            factor.factor(self.rows(bad))


if __name__ == "__main__":
    unittest.main()
