"""Measure one uninterrupted shot from paired rendered landmark samples."""
import argparse
import csv
import json
import math


def measure(rows, fps):
    if not math.isfinite(fps) or fps <= 0:
        raise ValueError("positive fps required")
    result = []
    previous = None
    for row in rows:
        frame, *points = map(float, row)
        if (len(points) != 8 or not frame.is_integer() or frame < 0
                or not all(map(math.isfinite, points))):
            raise ValueError("expected a frame and four finite pixel pairs")
        if previous is not None:
            gap = int(frame - previous[0])
            if gap <= 0:
                raise ValueError("frames must increase")
            delta = [x-y for x, y in zip(points, previous[1])]
            def relative(i, j):
                return [round((delta[i+k]-delta[j+k])/gap, 4) for k in (0, 1)]
            velocity = relative(2, 4)
            result.append(dict(start=int(previous[0]), end=int(frame), gap=gap,
                               near_minus_far=relative(0, 4),
                               hero_minus_far=velocity, detail_minus_hero=relative(6, 2),
                               hero_screen_px_s=round(math.hypot(*delta[2:4])*fps/gap, 3)))
        previous = frame, points
    if not result:
        raise ValueError("need at least two samples")
    return result


def read(path, fps):
    with open(path, encoding="utf-8-sig", newline="") as source:
        rows = csv.reader(source)
        if next(rows, []) != "frame,nx,ny,hx,hy,fx,fy,dx,dy".split(","):
            raise ValueError("use the example header and column order")
        return measure(rows, fps)


def compare(a, b):
    if [(r["start"], r["end"]) for r in a] != [(r["start"], r["end"]) for r in b]:
        raise ValueError("sample identical frames")
    return [dict(before=x, after=y) for x, y in zip(a, b)]


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("before")
    parser.add_argument("after", nargs="?")
    parser.add_argument("--fps", type=float, required=True)
    args = parser.parse_args()
    try:
        data = read(args.before, args.fps)
        if args.after:
            data = compare(data, read(args.after, args.fps))
        print(json.dumps(data, indent=2, allow_nan=False))
    except (ValueError, OSError, csv.Error) as error:
        parser.error(str(error))
