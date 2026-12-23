DESCRIPTION = """Compare the spacing of straight screen-space moves using equal time samples."""
import argparse
import json
import math
from review_graphs import progress


def sample(distance, frames, handles):
    if type(frames) is not int or not 1 <= frames <= 1200 or not math.isfinite(distance):
        raise ValueError("Use a finite displacement and 1 to 1200 frame intervals")
    if len(handles) != 4 or not all(math.isfinite(v) for v in handles):
        raise ValueError("Expected four finite control coordinates")
    x, y, u, v = handles
    if not (0 <= x <= 1 and 0 <= u <= 1):
        raise ValueError("Time handles must be within 0 to 1")
    curve = "cubicBezier " + " ".join(map(str, handles))
    pos = [distance * progress(curve, i / frames) for i in range(frames+1)]
    steps = [b-a for a,b in zip(pos, pos[1:])]
    if not all(map(math.isfinite, pos+steps)):
        raise ValueError("Curve exceeds numeric range")
    return dict(easing=curve, positionPx=[round(p,3) for p in pos],
                stepPx=[round(s,3) for s in steps],
                peakIntervalEnd=1+max(range(frames), key=lambda i:abs(steps[i])))


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=DESCRIPTION)
    p.add_argument("distance", type=float)
    p.add_argument("frames", type=int)
    p.add_argument("handles", nargs=4, type=float)
    a = p.parse_args()
    try:
        print(json.dumps(sample(a.distance,a.frames,a.handles)))
    except ValueError as e:
        p.error(str(e))
