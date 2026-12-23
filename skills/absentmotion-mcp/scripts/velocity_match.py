import argparse
import json
import math


def match(d1,t1,d2,t2,x2,y2,x1=.3):
    if not all(map(math.isfinite,(d1,t1,d2,t2,x2,y2,x1))) or min(t1,t2)<=0 or not d2:
        raise ValueError("provide finite signed travel, nonzero second travel and positive durations")
    if not 0 <= x2 < 1 or not 0 < x1 <= 1:
        raise ValueError("use nondegenerate time handles")
    speed = (1-y2)/(1-x2)*d1/t1
    slope = speed*t2/d2
    return dict(exitPixelsPerFrame=speed,entrySlope=slope,firstHandle=[x1,slope*x1],
                review=("direction reversal, brake or cut" if slope<0 else
                        "reduce x1 to avoid overshoot" if slope*x1>1 else "check adjacent rendered intervals"))


if __name__ == "__main__":
    p = argparse.ArgumentParser(description="Match velocity at a scalar join on the same timebase")
    for name in ("d1","t1","d2","t2","x2","y2"):
        p.add_argument(name,type=float)
    p.add_argument("--x1",type=float,default=.3)
    a=p.parse_args()
    try:
        print(json.dumps(match(a.d1,a.t1,a.d2,a.t2,a.x2,a.y2,a.x1),allow_nan=False))
    except ValueError as e:
        p.error(str(e))
