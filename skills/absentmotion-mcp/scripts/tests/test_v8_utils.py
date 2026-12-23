import json
from pathlib import Path
import subprocess
import sys
import unittest

ROOT = Path(__file__).resolve().parents[1]
SCRIPT = ROOT / "concept_cards.py"
sys.path.insert(0, str(ROOT))
import concept_cards as deck


class DeckTests(unittest.TestCase):
    def test_same_seed_same_deck(self):
        self.assertEqual(deck.deal("calendar", 10, 42), deck.deal("calendar", 10, 42))

    def test_different_seed(self):
        self.assertNotEqual(deck.deal("calendar", 10, 1), deck.deal("calendar", 10, 2))

    def test_brief_changes_deck(self):
        self.assertNotEqual(deck.deal("tea", 8, 7), deck.deal("music", 8, 7))

    def test_vocab(self):
        cards, keys = deck.deal("test brief", 12, 7)
        self.assertEqual(len(cards), 12)
        for card in cards:
            for k in keys:
                self.assertIn(card[k], deck.AXES[k])

    def test_no_duplicates_or_close_pairs(self):
        for seed in range(100):
            cards, keys = deck.deal("test brief", 12, seed)
            self.assertEqual(len({tuple(c[k] for k in keys) for c in cards}), 12)
            self.assertEqual(deck.flag_close(cards, keys), [])

    def test_distance_boundary(self):
        cards, keys = deck.deal("test brief", 2, 3)
        for n in (2, 3, 8):
            other = {k: cards[0][k] if i < n else "other" for i, k in enumerate(keys)}
            self.assertEqual(deck.flag_close([cards[0], other], keys), [(0, 1, n)] if n > 2 else [])

    def cli(self, *args):
        return subprocess.run([sys.executable, str(SCRIPT), *args], capture_output=True, text=True)

    def test_cli_success(self):
        r = self.cli("a spreadsheet app for chefs", "--count", "8", "--seed", "7")
        self.assertEqual(r.returncode, 0, r.stderr)
        self.assertIn("Card 01", r.stdout)
        self.assertIn("Distance check", r.stdout)
        self.assertIn("6 differences", r.stdout)

    def test_cli_flagged_pairs_exit_1(self):
        r = self.cli("brief", "--count", "8", "--seed", "7", "--raw", "--json")
        self.assertEqual(r.returncode, 1, r.stderr)
        data = json.loads(r.stdout)
        self.assertTrue(data["close_pairs"])
        for i, j, n in data["close_pairs"]:
            self.assertTrue(1 <= i < j <= 8 and n > 2)

    def test_invalid_input(self):
        for args in [(" ",), ("brief", "--count", "0"), ("brief", "--count", "25")]:
            self.assertEqual(self.cli(*args).returncode, 2)

    def test_default_seed_replays(self):
        r = json.loads(self.cli("tea", "--json").stdout)
        self.assertEqual(r["cards"], deck.deal("tea", 12, r["seed"])[0])


    def test_boards_cover_full_duration(self):
        import re
        folder = ROOT.parent / "examples" / "storyboards"
        for name, end in [("a-craft-bottle", 450), ("b-streetwear-drop", 360), ("c-devtool-launch", 450)]:
            board = (folder / f"brief-{name}.md").read_text(encoding="utf8")
            cursor = 0
            for a, b in re.findall(r"^\| (\d+)–(\d+) \|", board, re.M):
                self.assertEqual(int(a), cursor)
                self.assertGreater(int(b), cursor)
                cursor = int(b)
            self.assertEqual(cursor, end)


if __name__ == "__main__":
    unittest.main()
