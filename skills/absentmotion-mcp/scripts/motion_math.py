"""Sampled keyframes for motion that one cubic Bezier cannot describe.

Motion commands print a keyframes_batch dry run. Stagger prints a timing study. Nothing touches the editor.
Frames are absolute project frames. Keys are linear between samples, so the
shape lives in the values.
"""
import argparse
import json
import math
import random
import sys

from engine_ease import progress
from generate_keyframes import require

MAX_KEYS = 2048


def _frames(start, count, stride=1):
    require(type(start) is int and start >= 0, "invalid start frame")
    require(type(count) is int and 2 <= count < MAX_KEYS, "use 2 to 2047 frame intervals")
    require(type(stride) is int and 1 <= stride <= 6, "stride must be 1 to 6")
    out = list(range(0, count+1, stride))
    if out[-1] != count:
        out.append(count)
    return out


def _track(layer, prop, start, offsets, values):
    keys = [dict(frame=start+o, value=v, easing="linear") for o, v in zip(offsets, values)]
    return dict(layerId=str(layer), property=prop, mode="merge", keys=keys)


def _batch(tracks, **notes):
    require(sum(len(t["keys"]) for t in tracks) <= MAX_KEYS, "too many keys for one call")
    return dict(call="keyframes_batch", arguments=dict(tracks=tracks, dryRun=True), notes=notes)


def _numbers(values):
    require(all(math.isfinite(v) for v in values), "values must be finite")


def spring_position(t, bounce, period):
    """Unit step response of a damped spring at t frames.

    bounce is overshoot as a fraction of the travel, 0 (critically damped) to 0.5.
    period is the undamped period in frames.
    """
    w = 2*math.pi/period
    if bounce <= 0:
        return 1-math.exp(-w*t)*(1+w*t)
    z = -math.log(bounce)/math.hypot(math.pi, math.log(bounce))
    wd = w*math.sqrt(1-z*z)
    return 1-math.exp(-z*w*t)*(math.cos(wd*t)+z*w/wd*math.sin(wd*t))


def spring(layer, prop, start, frames, a, b, bounce=0.12, period=None, stride=1):
    """Spring from value a to b (matching lists, one entry per component)."""
    dims = {"scale":2, "location":3, "pivot":3, "tilt":2, "rotation":1}
    require(prop in dims and len(a) == len(b) == dims[prop], "use matching transform dimensions")
    _numbers(a+b)
    require(0 <= bounce <= 0.5, "bounce must be 0 to 0.5")
    offsets = _frames(start, frames, stride)
    period = frames*0.6 if period is None else period
    require(math.isfinite(period) and period >= 4, "period must be at least 4 frames")
    fine = [spring_position(t, bounce, period) for t in range(frames+1)]
    left = abs(1-fine[-1])
    if bounce:
        z = -math.log(bounce)/math.hypot(math.pi, math.log(bounce))
        require(math.exp(-z*2*math.pi*frames/period)/math.sqrt(1-z*z) <= .02,
                "spring envelope has not settled, add frames or shorten the period")
    require(left <= 0.02 and abs(1-fine[-2]) <= 0.04, "spring has not settled, add frames or shorten the period")
    values = []
    for o in offsets:
        s = 1.0 if o == frames else fine[o]
        v = [x+(y-x)*s for x, y in zip(a, b)]
        values.append(v[0] if len(v) == 1 else v)
    peak = max(offsets, key=lambda i: fine[i] if i < frames else 1.0)
    return _batch([_track(layer, prop, start, offsets, values)],
                  peakFrame=start+peak, overshootPercent=round(max(0, fine[peak]-1)*100, 2),
                  closingSnapPercent=round(left*100, 3))


def zoom(layer, start, frames, scale0, scale1, ease="cubicBezier 0.42 0 0.58 1",
         location=None, focus=None, stride=1):
    """Scale change with even perceived rate, optionally holding a focal point still.

    location is the layer's [x,y,z] at the first frame and focus the [x,y] screen
    point that must not move. Valid for uniform scale, constant rotation and an
    unparented layer.
    """
    require(scale0 > 0 and scale1 > 0 and scale0 != scale1, "use two different positive scales")
    _numbers([scale0, scale1])
    require((location is None) == (focus is None), "give location and focus together")
    offsets = _frames(start, frames, stride)
    shape = [progress(ease, o/frames) for o in offsets]
    require(None not in shape and abs(shape[0]) < 1e-6 and abs(shape[-1]-1) < 1e-6,
            "use an easing that travels from zero to one")
    scales = [scale0*(scale1/scale0)**e for e in shape]
    require(all(math.isfinite(s) and s > 0 for s in scales), "easing drives the scale out of range")
    tracks = [_track(layer, "scale", start, offsets, [[s, s] for s in scales])]
    if location is not None:
        require(len(location) == 3 and len(focus) == 2, "location is x y z and focus is x y")
        _numbers(location+focus)
        moved = [[focus[0]+(location[0]-focus[0])*s/scale0,
                  focus[1]+(location[1]-focus[1])*s/scale0, location[2]] for s in scales]
        tracks.append(_track(layer, "location", start, offsets, moved))
    return _batch(tracks, magnification=round(scale1/scale0, 4))


def dolly(layer, start, frames, position, subject_z, magnification,
          ease="cubicBezier 0.42 0 0.58 1", stride=1):
    """Camera Z keys that magnify one depth plane at an even perceived rate."""
    require(len(position) == 3, "camera position is x y z")
    _numbers(position+[subject_z, magnification])
    require(magnification > 0 and magnification != 1, "magnification must be positive and not 1")
    d0 = subject_z-position[2]
    require(d0 > 0, "subject plane must be in front of the camera (larger z)")
    offsets = _frames(start, frames, stride)
    shape = [progress(ease, o/frames) for o in offsets]
    require(None not in shape and abs(shape[0]) < 1e-6 and abs(shape[-1]-1) < 1e-6,
            "use an easing that travels from zero to one")
    distances = [d0*magnification**(-e) for e in shape]
    values = [[position[0], position[1], subject_z-d] for d in distances]
    return _batch([_track(layer, "location", start, offsets, values)],
                  startDistance=round(d0, 2), endDistance=round(distances[-1], 2),
                  warning="Planes at other depths change size by a different ratio. Check the nearest one.")


def _linear(c):
    return c/12.92 if c <= 0.04045 else ((c+0.055)/1.055)**2.4


def _encode(c):
    c = min(max(c, 0.0), 1.0)
    return 12.92*c if c <= 0.0031308 else 1.055*c**(1/2.4)-0.055


def oklab(hex_colour):
    text = hex_colour.lstrip("#")
    require(len(text) == 6 and all(c in "0123456789abcdefABCDEF" for c in text), "use #RRGGBB")
    r, g, b = [_linear(int(text[i:i+2], 16)/255) for i in (0, 2, 4)]
    l = (0.4122214708*r+0.5363325363*g+0.0514459929*b)**(1/3)
    m = (0.2119034982*r+0.6806995451*g+0.1073969566*b)**(1/3)
    s = (0.0883024619*r+0.2817188376*g+0.6299787005*b)**(1/3)
    return (0.2104542553*l+0.7936177850*m-0.0040720468*s,
            1.9779984951*l-2.4285922050*m+0.4505937099*s,
            0.0259040371*l+0.7827717662*m-0.8086757660*s)


def from_oklab(lab):
    big, a, b = lab
    l = (big+0.3963377774*a+0.2158037573*b)**3
    m = (big-0.1055613458*a-0.0638541728*b)**3
    s = (big-0.0894841775*a-1.2914855480*b)**3
    rgb = (4.0767416621*l-3.3077115913*m+0.2309699292*s,
           -1.2684380046*l+2.6097574011*m-0.3413193965*s,
           -0.0041960863*l-0.7034186147*m+1.7076147010*s)
    return "#"+"".join(f"{round(_encode(c)*255):02x}" for c in rgb)


def colour(layer, start, frames, first, last, ease="cubicBezier 0.33 0 0.67 1", stride=3):
    """fillColor keys that travel through OKLab instead of raw sRGB channels."""
    a, b = oklab(first), oklab(last)
    offsets = _frames(start, frames, stride)
    shape = [progress(ease, o/frames) for o in offsets]
    require(None not in shape and abs(shape[0]) < 1e-6 and abs(shape[-1]-1) < 1e-6,
            "use an easing that travels from zero to one")
    values = [from_oklab([x+(y-x)*min(max(e, 0), 1) for x, y in zip(a, b)]) for e in shape]
    return _batch([_track(layer, "fillColor", start, offsets, values)])


def _wobble(rng, hertz):
    """Smooth zero-centred noise in [-1,1]: three incommensurate sines."""
    parts = [(rng.uniform(0.85, 1.15)*hertz*k, rng.uniform(0, 2*math.pi), w)
             for k, w in ((1, 0.6), (2.13, 0.28), (4.37, 0.12))]
    return lambda t: sum(w*math.sin(2*math.pi*f*t+p) for f, p, w in parts)


def handheld(layer, start, frames, fps, position, rotation=0.0, pixels=6.0,
             degrees=0.25, hertz=1.1, seed=1, fade=None, stride=None):
    """Continuous camera or layer drift that eases in from, and back to, the base pose."""
    require(len(position) == 3, "position is x y z")
    _numbers(position+[rotation, pixels, degrees, hertz])
    require(type(fps) is int and 1 <= fps <= 240, "invalid fps")
    require(0 <= pixels and 0 <= degrees and 0 < hertz <= 6, "check amplitude and frequency")
    if stride is None:
        stride = 2 if fps/2 >= hertz*4.37*1.15*4 else 1
    offsets = _frames(start, frames, stride)
    require(fps/stride >= hertz*4.37*1.15*4, "stride is too coarse for this frequency")
    require(fade is None or (type(fade) is int and fade > 0), "invalid fade")
    rng = random.Random(seed)
    x, y, r = (_wobble(rng, hertz) for _ in range(3))
    ramp = fade if fade is not None else max(1, min(frames//3, fps//3))

    def gain(o):
        u = min(1.0, min(o, frames-o)/ramp) if ramp else 1.0
        return u*u*(3-2*u)

    places = [[position[0]+pixels*gain(o)*x(o/fps), position[1]+pixels*gain(o)*y(o/fps), position[2]]
              for o in offsets]
    turns = [rotation+degrees*gain(o)*r(o/fps) for o in offsets]
    return _batch([_track(layer, "location", start, offsets, places),
                   _track(layer, "rotation", start, offsets, turns)], seed=seed)


def stagger(units, step, duration, method="textprogress"):
    """Native per-unit text timing from 'frames between units' and 'frames per unit'."""
    require(type(units) is int and 1 <= units <= 10000, "use 1 to 10000 units")
    _numbers([step, duration])
    require(step > 0 and duration > 0, "step and duration must be positive")
    ratio = duration/step
    if method == "textprogress":
        require(1 <= ratio <= 51, "duration must be 1 to 51 steps (softness 0..50)")
        soft = ratio-1
        total = step*(units+soft)
        params = dict(start=0, progress="0 to 1, linear", softness=round(soft, 4), style=0)
    else:
        require(method == "texttransform", "unknown method")
        require(0 <= ratio-1 <= 10, "duration must be 1 to 11 steps (overlap 0..10)")
        soft = ratio-1
        total = step*(units+1+2*soft)
        params = dict(version=1, offset=0, start="0 to 1, linear", end=1, overlap=round(soft, 4), curve=0,
                      alpha=-1, position=[0, 60], style=1)
    windows = [[round(k*step, 3), round(k*step+duration, 3)] for k in range(units)]
    return dict(method=method, params=params, trackFrames=round(total, 3),
                unitWindows=windows, lastUnitDoneAt=windows[-1][1],
                note="Set the two animated keys trackFrames apart. Read back param ids with effects_list.")


def _cli():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = p.add_subparsers(dest="cmd", required=True)

    def timed(name):
        s = sub.add_parser(name)
        s.add_argument("layer")
        s.add_argument("start", type=int)
        s.add_argument("frames", type=int)
        return s

    s = timed("spring")
    s.add_argument("property")
    s.add_argument("--from", dest="a", type=float, nargs="+", required=True)
    s.add_argument("--to", dest="b", type=float, nargs="+", required=True)
    s.add_argument("--bounce", type=float, default=0.12)
    s.add_argument("--period", type=float)
    s = timed("zoom")
    s.add_argument("scale0", type=float)
    s.add_argument("scale1", type=float)
    s.add_argument("--location", type=float, nargs=3)
    s.add_argument("--focus", type=float, nargs=2)
    s.add_argument("--ease", default="cubicBezier 0.42 0 0.58 1")
    s = timed("dolly")
    s.add_argument("--position", type=float, nargs=3, required=True)
    s.add_argument("--subject-z", type=float, default=0.0)
    s.add_argument("--magnification", type=float, required=True)
    s.add_argument("--ease", default="cubicBezier 0.42 0 0.58 1")
    s = timed("colour")
    s.add_argument("first")
    s.add_argument("last")
    s = timed("handheld")
    s.add_argument("--fps", type=int, required=True)
    s.add_argument("--position", type=float, nargs=3, required=True)
    s.add_argument("--rotation", type=float, default=0.0)
    s.add_argument("--pixels", type=float, default=6.0)
    s.add_argument("--degrees", type=float, default=0.25)
    s.add_argument("--hertz", type=float, default=1.1)
    s.add_argument("--seed", type=int, default=1)
    s = sub.add_parser("stagger")
    s.add_argument("units", type=int)
    s.add_argument("step", type=float)
    s.add_argument("duration", type=float)
    s.add_argument("--method", choices=("textprogress", "texttransform"), default="textprogress")
    a = p.parse_args()
    try:
        if a.cmd == "spring":
            out = spring(a.layer, a.property, a.start, a.frames, a.a, a.b, a.bounce, a.period)
        elif a.cmd == "zoom":
            out = zoom(a.layer, a.start, a.frames, a.scale0, a.scale1, a.ease, a.location, a.focus)
        elif a.cmd == "dolly":
            out = dolly(a.layer, a.start, a.frames, a.position, a.subject_z, a.magnification, a.ease)
        elif a.cmd == "colour":
            out = colour(a.layer, a.start, a.frames, a.first, a.last)
        elif a.cmd == "handheld":
            out = handheld(a.layer, a.start, a.frames, a.fps, a.position, a.rotation,
                           a.pixels, a.degrees, a.hertz, a.seed)
        else:
            out = stagger(a.units, a.step, a.duration, a.method)
        if "arguments" in out:
            print(json.dumps(out["notes"], allow_nan=False), file=sys.stderr)
            out = out["arguments"]
        print(json.dumps(out, indent=1, allow_nan=False))
    except (ValueError, OverflowError, ZeroDivisionError) as e:
        p.error(str(e))


if __name__ == "__main__":
    _cli()
