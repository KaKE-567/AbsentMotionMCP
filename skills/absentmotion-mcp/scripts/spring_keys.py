import argparse
import json
import math
import sys
from motion_math import spring


def plan(layer,prop,start,frames,a,b,zeta,period):
    if not 0 < zeta <= 1:
        raise ValueError("choose a damping ratio in (0,1]")
    overshoot = 0 if zeta == 1 else math.exp(-math.pi*zeta/math.sqrt(1-zeta*zeta))
    result = spring(layer,prop,start,frames,a,b,bounce=overshoot,period=period)
    result["notes"]["analyticOvershootPercent"] = round(overshoot*100,5)
    return result


if __name__ == "__main__":
    p=argparse.ArgumentParser(description="A damped transform dry run using the existing sampled spring generator")
    p.add_argument("layer")
    p.add_argument("property")
    p.add_argument("start",type=int)
    p.add_argument("frames",type=int)
    p.add_argument("--from",dest="a",nargs="+",type=float,required=True)
    p.add_argument("--to",dest="b",nargs="+",type=float,required=True)
    p.add_argument("--zeta",type=float,default=.7)
    p.add_argument("--period",type=float,required=True)
    a=p.parse_args()
    try:
        out=plan(a.layer,a.property,a.start,a.frames,a.a,a.b,a.zeta,a.period)
        print(json.dumps(out["notes"],allow_nan=False),file=sys.stderr)
        print(json.dumps(out["arguments"],allow_nan=False))
    except (ValueError,ArithmeticError) as e:
        p.error(str(e))
