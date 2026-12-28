#!/usr/bin/env python3
import hashlib
import importlib.util
import json
import tempfile
import unittest
from pathlib import Path

spec = importlib.util.spec_from_file_location('report', Path(__file__).with_name('native-particle-catalog-report.py'))
report = importlib.util.module_from_spec(spec); spec.loader.exec_module(report)

class CatalogTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.path = Path(self.temp.name) / 'receipt.jsonl'
        self.raw = bytes(range(16)); self.digest = hashlib.sha256(self.raw).hexdigest()
        d = self.path.parent / 'native-item-sprites'; d.mkdir()
        self.sprite = d / (self.digest + '.rgba'); self.sprite.write_bytes(self.raw)
        self.rows = [dict(type='open', states=3, proof='native_baked_model_particle_sprite'),
                     dict(type='state',state='fixture:a',spawns=True,sprite=dict(resource='a',atlas='b',width=2,height=2,sha256=self.digest,encoding='GL_RGBA_UNSIGNED_BYTE')),
                     dict(type='state',state='fixture:b',spawns=False),
                     dict(type='state',state='fixture:c',gap='unsupported'),dict(type='end',states=3,gaps=1)]
    def check(self):
        self.path.write_text('\n'.join(map(json.dumps,self.rows)))
        return report.verify(self.path)
    def test_receipt_not_visual_parity(self):
        result = self.check()
        self.assertEqual(result['native_sprite_states'],1)
        self.assertEqual(result['nonspawning_states'],1)
        self.assertEqual(result['gap_states'],{'fixture:c':'unsupported'})
        self.assertFalse(result['target_visual_parity'])
    def test_truncated(self):
        self.rows.pop()
        with self.assertRaises(ValueError): self.check()
    def test_corrupted_sprite(self):
        self.sprite.write_bytes(bytes(16))
        with self.assertRaises(ValueError): self.check()
    def test_duplicate_state(self):
        self.rows[2]['state'] = self.rows[1]['state']
        with self.assertRaises(ValueError): self.check()
    def test_wrong_counter(self):
        self.rows[-1]['gaps'] = 0
        with self.assertRaises(ValueError): self.check()
    def test_nonspawn_has_sprite(self):
        self.rows[2]['sprite'] = self.rows[1]['sprite']
        with self.assertRaises(ValueError): self.check()
    def test_traversal_hash(self):
        self.rows[1]['sprite']['sha256'] = '../other'
        with self.assertRaises(ValueError): self.check()

if __name__ == '__main__': unittest.main()
