import argparse
import json
import math
from evaluate_edit import evaluate
from generate_keyframes import load, require
from motion_math import _batch
from motion_curves import curve


def plan(project, layers, beats, lead_ms=240, distance=.055, accent=None):
    fps = project["fps"]
    require(type(fps) is int and 1 <= fps <= 240, "invalid fps")
    require(not project.get("groupPath") and 1 <= len(layers) <= 24, "use 1 to 24 root text layers")
    require(len(beats) == len(layers) and all(type(f) is int and f >= 0 for f in beats) and beats == sorted(set(beats)), "choose one increasing contact frame per phrase")
    require(0 < lead_ms <= 2000 and 0 < abs(distance) <= .5, "check lead time and signed height fraction")
    require(accent is None or type(accent) is int and accent in beats, "accent must be a chosen contact frame")
    lead = round(lead_ms*fps/1000)
    require(lead >= 4 and beats[0] >= lead, "allow four or more frames of lead inside the shot")
    tracks = []
    for layer, hit in zip(layers, beats):
        lid = str(layer["id"])
        require(lid.isdigit() and layer["kind"] == "text" and not layer.get("parent") and not layer.get("keyframes"), "use fresh root text layers in reading order")
        x,y,z,alpha = [layer[k] for k in ("x","y","z","opacity")]
        require(all(math.isfinite(v) for v in (x,y,z,alpha)) and 0 < alpha <= 1, "invalid text pose")
        start = hit-lead
        rise = project["height"]*distance*(1.5 if hit == accent else 1)
        fade = max(2,round(lead*.55))
        for prop, n, a, b, shape in [
            ("location",lead,[x,y+rise,z],[x,y,z],"enter"),
            ("opacity",fade,0,alpha,"fade")]:
            tracks.append(dict(layerId=lid,property=prop,mode="merge",keys=[
                dict(frame=start,value=a,easing="linear"),
                dict(frame=start+n,value=b,easing=curve(shape,n))]))
    result = _batch(tracks, contacts=beats)
    require(not evaluate(project,layers,result["arguments"])["issues"],"refresh snapshots")
    return result["arguments"]


if __name__ == "__main__":
    p = argparse.ArgumentParser(description="Land shaped phrases at explicit project frames")
    p.add_argument("project")
    p.add_argument("layers", nargs="+")
    p.add_argument("--contacts",type=int,nargs="+",required=True)
    p.add_argument("--accent",type=int)
    p.add_argument("--lead-ms",type=float,default=240)
    p.add_argument("--distance",type=float,default=.055)
    a=p.parse_args()
    try:
        print(json.dumps(plan(load(a.project),[load(f) for f in a.layers],a.contacts,a.lead_ms,a.distance,a.accent),allow_nan=False))
    except (KeyError,TypeError,ValueError,OSError,ArithmeticError) as exc:
        p.error(str(exc))
