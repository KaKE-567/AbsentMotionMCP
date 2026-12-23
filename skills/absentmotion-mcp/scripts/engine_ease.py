"""Sample AbsentMotion easing strings the way shared/cpp/easing.cpp evaluates them.

Covers linear, cubicBezier, bounce, elastic, step, elasticStep and the
reverse/local prefixes. cyclic and random are not ported and return None.
"""
import argparse
import json
import math

# Parameter counts the port needs. The engine reads at most eight numbers.
NEEDED = {"cubicBezier": 4, "bounce": 2, "elastic": 4, "step": 2, "elasticStep": 2}


def parse(text):
    """Return (kind, params, reversed). Reject malformed curves before they reach MCP."""
    words = str(text or "").split()
    reverses, i = 0, 0
    while i < len(words) and words[i] in ("reverse", "local"):
        reverses += words[i] == "reverse"
        i += 1
    if i and i == len(words):
        raise ValueError("missing curve after prefix")
    kind = words[i] if i < len(words) else "linear"
    if kind not in NEEDED and kind not in ("cyclic", "random"):
        if kind != "linear" or len(words) > i+1:
            raise ValueError("unknown curve or extra arguments")
        return "linear", [], bool(reverses & 1)
    if kind in ("cyclic", "random"):
        return kind, [], bool(reverses & 1)
    params = [float(word) for word in words[i+1:]]
    if len(params) != NEEDED[kind] or not all(map(math.isfinite, params)):
        raise ValueError("check curve parameter count and finite values")
    if kind == "cubicBezier" and not (0 <= params[0] <= 1 and 0 <= params[2] <= 1):
        raise ValueError("time handles must be within 0..1")
    params += [0.0] * (8 - len(params))
    return kind, params, bool(reverses & 1)


def _bezier(x1, y1, x2, y2, u):
    x1, x2 = min(max(x1, 0.0), 1.0), min(max(x2, 0.0), 1.0)
    if u <= 0:
        return u * (y1/x1 if x1 > 0 else (y2/x2 if y1 == 0 and x2 > 0 else 0))
    if u >= 1:
        slope = (y2-1)/(x2-1) if x2 < 1 else ((y1-1)/(x1-1) if y2 == 1 and x1 < 1 else 0)
        return 1 + (u-1)*slope

    def at(a, b, s):
        return 3*s*(1-s)*((1-s)*a + s*b) + s**3

    lo, hi = 0.0, 1.0
    for _ in range(50):
        s = (lo+hi)/2
        if at(x1, x2, s) < u:
            lo = s
        else:
            hi = s
    return at(y1, y2, (lo+hi)/2)


def _bounce(length, decay, u):
    if not length > 0:
        return u
    drop = length/2
    if u < drop:
        return (u/drop)**2
    start, size, height = drop, length*decay, decay
    for _ in range(10000):
        fits = start+size <= 1+1e-6 or (u < 1 and size >= 0.1 and 3*(1-start) >= size)
        if not (height >= 0.0055 and fits):
            break
        if u < start+size:
            return 1 - 4*height*(u-start)*(start+size-u)/(size*size)
        start += size
        size *= decay
        height *= decay
    return 1.0


def _elastic(period, stiffness, damping, u):
    if not period > 0:
        return u
    power = 1 + 15*stiffness*stiffness

    def ring(t):
        return 1 - damping*abs(1-t)**power*math.cos(math.pi*t/period)

    x = u/period
    if x >= 1:
        return ring(u)
    fade = x**3
    return fade*ring(u) + (1-fade)*ring(period)*(1-math.cos(math.pi*x))/2


def _step(length, smoothing, u):
    if not length > 0:
        return u
    stair = math.floor(u/length)
    rise = smoothing*length
    into = u - stair*length - (length-rise)
    up = 0.0
    if rise > 0 and into > 0:
        x = into/rise
        up = x*x*(3-2*x)
    return length*(stair+up)


def progress(ease, u):
    """Eased progress at time fraction u, or None for a curve this port lacks."""
    kind, p, back = parse(ease)
    if kind in ("cyclic", "random"):
        return None
    if back:
        u = 1-u
    if kind == "cubicBezier":
        v = _bezier(p[0], p[1], p[2], p[3], u)
    elif kind == "bounce":
        v = _bounce(p[0], p[1], u)
    elif kind == "elastic":
        v = _elastic(p[0], p[2], p[3], u)   # second number is unused by the engine
    elif kind == "step":
        v = _step(p[0], p[1], u)
    elif kind == "elasticStep":
        if not p[0] > 0:
            v = u
        else:
            stair = math.floor(u/p[0])
            spring = 1-p[1]/2
            v = 0.0 if stair < 1 else p[0]*(stair-1+_elastic(0.5-0.45*p[1], spring, spring, u/p[0]-stair))
    else:
        v = u
    return 1-v if back else v


def study(ease, frames, distance=1.0, settle=0.02):
    """Per-frame positions of one A-to-B move and the landmarks an editor checks."""
    if type(frames) is not int or not 2 <= frames <= 2400:
        raise ValueError("use 2 to 2400 frame intervals")
    if not math.isfinite(distance) or not 0 < settle < 1:
        raise ValueError("finite distance and a settle band between 0 and 1")
    values = [progress(ease, i/frames) for i in range(frames+1)]
    if values[0] is None:
        raise ValueError("cyclic and random curves need the editor to sample them")
    first = next((i for i, v in enumerate(values) if v >= 1-1e-6), None)
    outside = [i for i, v in enumerate(values) if abs(v-1) > settle]
    steps = [(b-a)*distance for a, b in zip(values, values[1:])]
    return dict(easing=ease, position=[round(v*distance, 3) for v in values],
                step=[round(s, 3) for s in steps],
                firstArrivalFrame=first,
                settledFrame=(None if outside[-1] == frames else outside[-1]+1) if outside else 0,
                overshootPercent=round(max(0.0, max(values)-1)*100, 2),
                largestStepFrame=1+max(range(frames), key=lambda i: abs(steps[i])))


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("easing", help='for example "bounce 0.3 0.6"')
    p.add_argument("frames", type=int)
    p.add_argument("--distance", type=float, default=1.0)
    a = p.parse_args()
    try:
        print(json.dumps(study(a.easing, a.frames, a.distance), allow_nan=False))
    except (ValueError, OverflowError, ZeroDivisionError) as e:
        p.error(str(e))
