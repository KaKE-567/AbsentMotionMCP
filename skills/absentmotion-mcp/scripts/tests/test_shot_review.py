import json,sys,unittest
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
from shot_review import INDEX,lookup,holds

class Review(unittest.TestCase):
    def test_catalogue(self):
        data=json.loads(INDEX.read_text())
        self.assertEqual(len(data),253)
        self.assertEqual(len({x['category'] for x in data.values()}),12)
        for key in data:
            self.assertTrue(lookup(key).startswith('absent.'+key+' '))
    def test_parameters(self):
        self.assertIn('sweep',lookup('absent.radialrepeat',['sweep']))
        self.assertIn('fracture3d',lookup('3d'))
        with self.assertRaises(ValueError):
            lookup('box',['fake'])
    def test_split(self):
        self.assertEqual(list(holds(iter([b'a']*7+[b'z']*8))),[(0,.6),(.7,1.4)])
    def test_short(self):
        self.assertEqual(list(holds(iter([b'a']*6))),[])
    def test_empty(self):
        with self.assertRaises(ValueError):
            list(holds(iter([])))
