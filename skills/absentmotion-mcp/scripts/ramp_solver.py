"""Predict where a source instant lands under a speed_curve, and solve for a contact frame.

Mirrors VideoTiming.kt for the built-in cubicBezier/linear speed points: eased
segments are sampled every 50 ms of source, and project time assumes speed
changes linearly in time between samples. The clip must currently play at one
constant speed. Confirm the result with the speed_curve readback.
"""
import argparse
import json
import math

from engine_ease import progress, parse
from generate_keyframes import frame_ms, require

RAMP_EASE = "cubicBezier 0.42 0 0.58 1"


def _points(points):
    require(2 <= len(points) <= 10, "use 2 to 10 points")
    out = []
    for p in points:
        u, speed = p["u"], p["speed"]
        require(type(u) in (int,float) and type(speed) in (int,float), "use numeric points")
        ease = p.get("ease", "linear")
        require(isinstance(ease,str) and ease.strip() and parse(ease)[0] in ("linear","cubicBezier"),
                "use linear or cubicBezier")
        require(0 <= u <= 1 and 0.1 <= speed <= 10, "u must be 0..1 and speed 0.1..10")
        out.append((u, speed, p.get("ease", "linear")))
    require(out[0][0] == 0 and out[-1][0] == 1 and all(a[0] < b[0] for a, b in zip(out, out[1:])),
            "u must rise from 0 to 1")
    return out


def _samples(points, span):
    samples = [(0.0, points[0][1])]
    for (u0, v0, _), (u1, v1, ease) in zip(points, points[1:]):
        width = (u1-u0)*span
        linear = ease in (None, "", "linear")
        count = 1 if linear else min(250, max(1, math.ceil(width/50)))
        for i in range(1, count+1):
            x = i/count
            e = x if linear else progress(ease, x)
            require(e is not None, "unsupported easing")
            samples.append((u0*span+width*x, max(1e-5, min(100.0, v0+(v1-v0)*e))))
    table, item = [], 0.0
    for i, (media, speed) in enumerate(samples):
        if i:
            item += 2*(media-samples[i-1][0])/(speed+samples[i-1][1])
        table.append((media, speed, item))
    return table


def _item_at(table, media):
    for a, b in zip(table, table[1:]):
        if media <= b[0]:
            accel = (b[1]-a[1])/(b[2]-a[2])
            d = media-a[0]
            if abs(accel) < 1e-12:
                return a[2]+d/a[1]
            return a[2]+2*d/(math.sqrt(a[1]*a[1]+2*accel*d)+a[1])
    return table[-1][2]


def locate(points, source_ms, in_ms, duration_ms, speed=1.0, keep=True):
    """Return (milliseconds from clip start, new clip length) for one source instant."""
    require(duration_ms > 0 and 0.05 <= speed <= 100, "check duration and current speed")
    span = duration_ms*speed
    require(in_ms <= source_ms <= in_ms+span, "source instant is outside the trimmed range")
    table = _samples(_points(points), span)
    total = table[-1][2]
    length = duration_ms if keep else total
    return _item_at(table, source_ms-in_ms)*length/total, length


def solve(points, index, source_ms, target_ms, in_ms, duration_ms, speed=1.0, keep=True):
    """Change the speed of points[index] so the source instant lands target_ms after clip start."""
    require(0 <= index < len(points), "no such point")

    def trial(v):
        changed = [dict(p) for p in points]
        changed[index]["speed"] = v
        return locate(changed, source_ms, in_ms, duration_ms, speed, keep)[0]-target_ms

    _points(points)
    current = points[index]["speed"]
    if abs(trial(current)) < 1e-7:
        return [dict(p) for p in points]
    grid = sorted(set([0.1*100**(i/80) for i in range(81)] + [current]))
    errors = [trial(v) for v in grid]
    roots = [v for v, error in zip(grid, errors) if abs(error) < 1e-7]
    for (a, fa), (b, fb) in zip(zip(grid, errors), zip(grid[1:], errors[1:])):
        if fa*fb < 0:
            lo, hi, flo = a, b, fa
            for _ in range(50):
                mid = (lo+hi)/2
                fm = trial(mid)
                if flo*fm <= 0:
                    hi = mid
                else:
                    lo, flo = mid, fm
            roots.append((lo+hi)/2)
    best = min(range(len(grid)), key=lambda i: abs(errors[i]))
    require(roots, f"no root bracketed, closest sample is {errors[best]+target_ms:.0f} ms at speed {grid[best]:.2f}")
    chosen = min(roots, key=lambda v: abs(math.log(v/current)))
    changed = [dict(p) for p in points]
    changed[index]["speed"] = round(chosen, 4)
    return changed


def plan(spec):
    fps, start = spec["fps"], spec["startFrame"]
    require(type(fps) is int and 1 <= fps <= 240 and type(start) is int and start >= 0, "invalid fps or start")
    duration = spec["durationMs"]
    in_ms, speed, keep = spec.get("inMs", 0), spec.get("speed", 1.0), spec.get("keepDuration", True)
    points = spec.get("points") or [dict(u=0, speed=1), dict(u=1, speed=1)]
    require(type(keep) is bool, "keepDuration must be boolean")
    start_ms = spec.get("startMs", start*1000/fps)
    require(math.isfinite(start_ms) and start_ms >= 0, "invalid startMs")
    if "solve" in spec:
        want = spec["solve"]
        require(type(want["point"]) is int and type(want["targetFrame"]) is int and want["targetFrame"] >= 0, "invalid solve target")
        require(in_ms <= want["sourceMs"] < in_ms+duration*speed, "contact outside visible source")
        target = frame_ms(want["targetFrame"], fps)-start_ms
        points = solve(points, want["point"], want["sourceMs"], target, in_ms, duration, speed, keep)
    landings = []
    sources = list(spec.get("sourceMs", [spec.get("solve", {}).get("sourceMs", in_ms)]))
    if "solve" in spec and want["sourceMs"] not in sources:
        sources.append(want["sourceMs"])
    require(sources, "supply a source instant")
    for source in sources:
        at, length = locate(points, source, in_ms, duration, speed, keep)
        landings.append(dict(sourceMs=source, projectMs=round(start_ms+at, 2),
                             frame=int((start_ms+at)*fps//1000), clipMs=round(length, 1)))
    if "solve" in spec:
        hit = next(r for r in landings if r["sourceMs"] == want["sourceMs"])
        require(hit["frame"] == want["targetFrame"], "rounded solution misses contact")
    return dict(speedCurve=dict(points=points, keepDuration=keep), landings=landings,
                verify="Apply speed_curve, read back timings, inspect the contact frame and both neighbours.")


def ramp(u_in, u_out, fast, slow):
    """A fast - slow - fast ramp in the speed_curve point format."""
    require(0 < u_in < u_out < 1, "need 0 < u_in < u_out < 1")
    return [dict(u=0, speed=fast), dict(u=u_in, speed=slow, ease=RAMP_EASE),
            dict(u=u_out, speed=slow, ease="linear"), dict(u=1, speed=fast, ease=RAMP_EASE)]


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("spec", help="JSON file, see examples/ramp-contact.json")
    a = p.parse_args()
    try:
        with open(a.spec, encoding="utf8") as f:
            print(json.dumps(plan(json.load(f)), indent=2, allow_nan=False))
    except (OSError, KeyError, TypeError, ValueError, ArithmeticError) as e:
        p.error(str(e))
