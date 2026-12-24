from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from rendered_motion import measure, compare, read


class RenderedMotion(unittest.TestCase):
    def setUp(self):
        self.rows = [[0]+[0]*8, [2]+[4, 6]*4]

    def test_common_pan(self):
        row = measure(self.rows, 60)[0]
        self.assertEqual(row['near_minus_far'], [0, 0])
        self.assertEqual(row['hero_screen_px_s'], 216.333)

    def test_relative(self):
        self.rows[1][1] = -2
        self.rows[1][-1] = 10
        row = measure(self.rows, 30)[0]
        self.assertEqual(row['near_minus_far'], [-3, 0])
        self.assertEqual(row['detail_minus_hero'], [0, 2])

    def test_invalid(self):
        for rows in ([], self.rows[:1], self.rows[::-1], self.rows*2,
                     [[1.5]+[0]*8], [[0]+[float('nan')]*8], [[0, 1]]):
            with self.assertRaises(ValueError):
                measure(rows, 60)
        for fps in (0, -1, float('inf')):
            with self.assertRaises(ValueError):
                measure(self.rows, fps)

    def test_mismatch(self):
        with self.assertRaises(ValueError):
            compare(measure(self.rows, 60), [])

    def test_lesson(self):
        base = Path(__file__).resolve().parents[2] / 'examples'
        pair = compare(*(read(base / ('reveal-'+s+'.csv'), 60) for s in ('before','after')))
        self.assertEqual(pair[1]['after']['hero_screen_px_s'], 0)
        self.assertEqual(pair[1]['after']['detail_minus_hero'], [-3, 0])
