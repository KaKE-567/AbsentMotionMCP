import argparse
import json
import math
from evaluate_edit import evaluate
from generate_keyframes import load, require, frame_ms
from motion_math import _track, spring_position


def follow(project, layer, start, samples, period_ms=220, bounce=.06, gain=1):
    fps = project["fps"]
    require(type(fps) is int and 1 <= fps <= 240 and type(start) is int and start>=0, "invalid timing")
    require(not project.get("groupPath") and layer["kind"] in ("shape","text") and str(layer["id"]).isdigit(), "root graphic required")
    require(not layer.get("parent") and not layer.get("keyframes"), "use a fresh independent follower")
    require(2 <= len(samples) <= 600 and all(type(x) in (int,float) and math.isfinite(x) for x in samples), "provide 2 to 600 rotation samples in degrees")
    require(samples[0]==0 and any(samples), "provide unwrapped driver offsets starting at zero")
    period = period_ms*fps/1000
    require(4 <= period <= 120 and 0 <= bounce <= .4 and 0 < gain <= 2, "check period, bounce or gain")
    tail = math.ceil(6*period)
    steps = [b-a for a,b in zip(samples,samples[1:])]
    response = [spring_position(i,bounce,period) for i in range(len(samples)+tail)]
    rest = layer["rotation"]
    require(math.isfinite(rest), "invalid base angle")
    values = [rest+gain*sum(step*response[i-j-1] for j,step in enumerate(steps[:i])) for i in range(len(response))]
    goal = rest+gain*samples[-1]
    residual = max(abs(x-goal) for x in values[-3:])
    require(residual <= .03, "response has not settled")
    last = max((i for i,x in enumerate(values) if abs(x-goal)>.03),default=-1)
    require(last>=0,"motion too small")
    values = values[:max(len(samples),last+2)]
    values[-1]=goal
    require(frame_ms(start+len(values)-1,fps) <= layer["endMs"], "extend follower for the settling tail")
    args = dict(dryRun=True,tracks=[_track(layer["id"],"rotation",start,range(len(values)),values)])
    require(not evaluate(project,[layer],args)["issues"], "check follower state")
    return args


if __name__=="__main__":
    p=argparse.ArgumentParser(description="Follow sampled root rotation with a damped response")
    for field in ("project","layer","driver"):
        p.add_argument(field)
    a=p.parse_args()
    try:
        print(json.dumps(follow(load(a.project),load(a.layer),**load(a.driver)),allow_nan=False))
    except (KeyError,TypeError,ValueError,ArithmeticError,OSError) as exc:
        p.error(str(exc))
