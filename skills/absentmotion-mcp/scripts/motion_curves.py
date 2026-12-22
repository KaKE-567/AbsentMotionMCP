"""Curve selection for native destination keys. No editor access."""
import argparse
import json
import math

# Limit launch speed on short UI moves. Leave explicit holds and constant-rate data alone.
def curve(role, frames):
    if not math.isfinite(frames) or frames<=0:
        raise ValueError("positive duration required")
    if role=="clock":
        return "linear"
    if role in ("fade","settle","camera"):
        return {"fade":"cubicBezier 0.33 0 0.67 1",
                "settle":"cubicBezier 0.32 0 0.58 1",
                "camera":"cubicBezier 0.38 0 0.62 1"}[role]
    if role not in ("enter","exit","pop"):
        raise ValueError("unknown curve role")
    if frames<6:
        return "linear"
    if role=="pop":
        return "cubicBezier 0.24 0.42 0.35 1" if frames>=12 else "cubicBezier 0.32 0.24 0.55 1"
    # Mirror time and distance for an exit. Keep both end tangents finite.
    x,y,z=(.30,.18,.55) if frames<12 else ((.26,.46,.32) if frames<24 else (.22,.58,.28))
    points=(x,y,z,1) if role=="enter" else (1-z,0,1-x,1-y)
    return "cubicBezier "+" ".join(f"{v:.3g}" for v in points)


def through(frames, values):
    """Monotone scalar Hermite interpolation for unevenly timed native Bézier keys."""
    if len(frames)!=len(values) or len(frames)<2 or not all(math.isfinite(v) for v in values):
        raise ValueError("need matching frames and finite scalar values")
    if any(type(f) is not int or f<0 for f in frames) or any(b<=a for a,b in zip(frames,frames[1:])):
        raise ValueError("use increasing nonnegative integer frames")
    h=[b-a for a,b in zip(frames,frames[1:])]
    slopes=[(b-a)/dt for a,b,dt in zip(values,values[1:],h)]
    speed=[0.]
    for a,b,u,v in zip(slopes,slopes[1:],h,h[1:]):
        m,n=2*v+u,2*u+v
        speed.append(0. if a*b<=0 else (m+n)/(m/a+n/b))
    speed.append(0.)
    keys=[dict(frame=frames[0],value=values[0],easing="linear")]
    for i,d in enumerate(slopes):
        ease="linear"
        if d:
            y1=speed[i]/(3*d)
            y2=1-speed[i+1]/(3*d)
            ease=f"cubicBezier 0.33333333 {y1:.8f} 0.66666667 {y2:.8f}"
        keys.append(dict(frame=frames[i+1],value=values[i+1],easing=ease))
    return keys


if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--frames",type=int,nargs="+",required=True)
    p.add_argument("--values",type=float,nargs="+",required=True)
    a=p.parse_args()
    try:
        print(json.dumps(through(a.frames,a.values),allow_nan=False,indent=2))
    except (ValueError,ArithmeticError) as e:
        p.error(str(e))
