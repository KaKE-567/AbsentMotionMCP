import argparse
import json
import math
from engine_ease import progress
from evaluate_edit import numbers
from generate_keyframes import frame_ms, load, require


def trace(track, fps):
    keys = track["keys"]
    require(type(fps) is int and 1 <= fps <= 240 and len(keys) >= 2, "provide a track and fps")
    frames = [k["frame"] for k in keys]
    require(all(type(f) is int and f >= 0 for f in frames) and frames == sorted(set(frames)) and frames[-1]-frames[0] <= 14400, "use increasing frame keys spanning at most 14400 intervals")
    points = [numbers(keys[0]["value"])]
    for left,right in zip(keys,keys[1:]):
        a,b = points[-1],numbers(right["value"])
        require(len(a)==len(b), "mismatched values")
        start,end = left["frame"],right["frame"]
        t0,t1 = frame_ms(start,fps),frame_ms(end,fps)
        for f in range(start+1,end):
            u = progress(right.get("easing","linear"),(frame_ms(f,fps)-t0)/(t1-t0))
            require(u is not None,"sample this curve in the editor")
            points.append([x+u*(y-x) for x,y in zip(a,b)])
        points.append(b)
    def diff(values):
        return [[y-x for x,y in zip(a,b)] for a,b in zip(values,values[1:])]
    v = diff(points)
    speed = [math.hypot(*row) for row in v]
    peak = max(speed)
    changes = [math.hypot(*row) for row in diff(v)]
    events = []
    for i,delta in enumerate(changes,1):
        before,after = speed[i-1:i+1]
        dot = sum(x*y for x,y in zip(v[i-1],v[i]))
        if min(before,after) > peak*.1 and dot < 0:
            reason = "direction reversal"
        elif max(before,after) > peak*.25 and min(before,after) < peak*.02:
            reason = "stop or launch"
        elif delta > peak*.55:
            reason = "large velocity change"
        else:
            continue
        events.append(dict(frame=frames[0]+i,reason=reason))
    return dict(layerId=track["layerId"],property=track["property"],peakStep=peak,
                peakArrival=frames[0]+1+speed.index(peak),peakVelocityChange=max(changes,default=0),
                peakJerkStep=max((math.hypot(*row) for row in diff(diff(v))),default=0),
                poseGap=math.dist(points[0],points[-1]),velocityGap=math.dist(v[0],v[-1]),
                review=events)


def report(plan, fps):
    result = []
    for t in plan["tracks"]:
        if t["property"] == "fillColor" or len(t["keys"])<2:
            result.append(dict(layerId=t["layerId"],property=t["property"],skipped="colour or single key"))
        else:
            result.append(trace(t,fps))
    return result


if __name__=="__main__":
    p=argparse.ArgumentParser(description="Sample numeric frame tracks for review, in property units per frame")
    p.add_argument("plan")
    p.add_argument("--fps",type=int,required=True)
    a=p.parse_args()
    try:
        print(json.dumps(report(load(a.plan),a.fps),allow_nan=False,indent=2))
    except (KeyError,TypeError,ValueError,OSError,ArithmeticError) as exc:
        p.error(str(exc))
