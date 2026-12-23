import argparse
import json
import math
from viewer_checks import reading


def scale(body, ratio, text, fps, cps=17):
    if not all(math.isfinite(n) and n>0 for n in (body,ratio,fps,cps)) or not 1 < ratio <= 3:
        raise ValueError("check positive body size, fps, cps and ratio in (1,3]")
    sizes = {role:round(body*ratio**i,3) for role,i in (("body",0),("support",1),("headline",3))}
    estimate = reading(text,0,fps,cps)
    return dict(editorSize=sizes, approximateFontPx={k:round(v*3,2) for k,v in sizes.items()},
                suggestedSettledFrames=estimate["neededFrames"],characters=estimate["characters"])


if __name__ == "__main__":
    p = argparse.ArgumentParser(description="Suggest type sizes and a reading window for an actual phrase")
    p.add_argument("body",type=float)
    p.add_argument("text")
    p.add_argument("--ratio",type=float,default=1.25)
    p.add_argument("--fps",type=int,default=60)
    p.add_argument("--cps",type=float,default=17)
    a = p.parse_args()
    try:
        print(json.dumps(scale(a.body,a.ratio,a.text,a.fps,a.cps),allow_nan=False))
    except ValueError as e:
        p.error(str(e))
