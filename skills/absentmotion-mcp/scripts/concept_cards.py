import argparse
import hashlib
import itertools
import json
import random

AXES = {
    "metaphor": ["material", "verb", "scale", "system", "none"],
    "viewpoint": ["macro", "aerial", "intimate", "inside", "product-pov"],
    "structure": ["chain", "loop", "contrast", "accumulation", "split"],
    "type": ["editorial", "technical", "monumental", "handmade", "vernacular"],
    "palette": ["product", "place", "photography", "print-history", "monochrome"],
    "temperament": ["precise", "organic", "elastic", "staccato"],
    "camera": ["locked", "observational", "attached", "orbiting"],
    "finishing": ["grain", "print-texture", "matte", "glow-discipline", "none"],
}

QUESTIONS = dict(zip(AXES, [
    "What physical action makes the promise visible?", "Whose eyes are we borrowing?",
    "What changes between the first and last pose?", "Whose voice does the type carry?",
    "Where do these colours come from?", "What moves like this product?",
    "What does the viewpoint reveal?", "What detail survives at phone size?"
]))
MAX_SHARED = 2


def shared(a, b, keys):
    return sum(a[k] == b[k] for k in keys)


def flag_close(cards, keys):
    flags = []
    for i, j in itertools.combinations(range(len(cards)), 2):
        overlap = shared(cards[i], cards[j], keys)
        if overlap > MAX_SHARED:
            flags.append((i, j, overlap))
    return flags


def deal(brief, count=12, seed=None, raw=False):
    if not brief.strip() or not 1 <= count <= 24:
        raise ValueError("Supply a brief and 1 to 24 cards")
    rng = random.Random(json.dumps([brief.strip(), seed], ensure_ascii=False))
    keys = list(AXES)
    cards = []
    for _ in range(count * 500):
        card = {k: rng.choice(v) for k, v in AXES.items()}
        if card in cards or (not raw and any(shared(card, c, keys) > MAX_SHARED for c in cards)):
            continue
        cards.append(card)
        if len(cards) == count:
            return cards, keys
    raise ValueError("No complete deck within search budget. Reduce the count.")


def logline(brief, card):
    return (f"{brief} — From a {card['viewpoint']} viewpoint, stage a {card['structure']} "
            f"with {card['temperament']} timing. Describe what changes while the camera "
            f"is {card['camera']}. Remove the headline and test again.")


def main(argv=None):
    ap = argparse.ArgumentParser(description="Kimi V8 concept prompts for a creative brief")
    ap.add_argument("brief")
    ap.add_argument("--count", type=int, default=12)
    ap.add_argument("--seed", type=int)
    ap.add_argument("--raw", action="store_true", help="Audit unconstrained draws. Exit 1 on close pairs.")
    ap.add_argument("--json", action="store_true", help="Print only JSON, with one-based card numbers")
    args = ap.parse_args(argv)
    seed = args.seed
    if seed is None:
        seed = int(hashlib.sha256(args.brief.strip().encode()).hexdigest(), 16) % (10 ** 8)
    try:
        cards, keys = deal(args.brief, args.count, seed, args.raw)
    except ValueError as exc:
        ap.error(str(exc))
    flags = [(i+1, j+1, n) for i, j, n in flag_close(cards, keys)]
    if args.json:
        print(json.dumps(dict(seed=seed, brief=args.brief, cards=cards, close_pairs=flags), indent=2))
    else:
        print(f"# Concept deck — {args.brief}\nSeed {seed}")
        for n, card in enumerate(cards, 1):
            print(f"\n## Card {n:02d}")
            for key in keys:
                print(f"- **{key}** {card[key]} — {QUESTIONS[key]}")
            print("\n> " + logline(args.brief, card))
        print(f"\n## Distance check — require {len(keys)-MAX_SHARED} differences across {len(keys)} axes")
        for i, j, n in flags:
            print(f"- Cards {i:02d} and {j:02d} share {n} axes")
        if not flags:
            print("OK")
    return int(bool(flags))


if __name__ == "__main__":
    raise SystemExit(main())
