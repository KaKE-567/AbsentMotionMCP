"""Plan an editable assembly or a curved particle convergence on fresh layers."""
import argparse
import json
import math
from generate_keyframes import load, require, frame_ms
from evaluate_edit import evaluate
from motion_curves import curve


def plan(mode, project, layers, start, contact, depth=0, mirror=False):
    fps = project["fps"]
    w, h = project["width"], project["height"]
    require(mode in ("gather", "assemble"), "unknown move")
    require(not project.get("groupPath") and w > 0 and h > 0, "use the root canvas")
    require(type(fps) is int and 1 <= fps <= 240, "invalid fps")
    require(2 <= len(layers) <= 32, "supply 2 to 32 fresh layers in reveal order")
    require(type(start) is int and type(contact) is int and start >= 0 and contact-start >= 16,
            "allow at least 16 frames between start and last landing")
    require(0 <= depth <= min(w,h)/2, "depth in canvas units up to half the short side")
    gather = mode == "gather"
    span = contact-start
    sign = -1 if mirror else 1
    tracks = []
    for i, layer in enumerate(layers):
        lid = str(layer["id"])
        require(lid.isdigit() and layer["kind"] in ("text","shape"), "use text or shape IDs")
        require(not layer.get("parent") and not layer.get("locked") and not layer.get("hidden"),
                "use unlocked visible root layers")
        require("sampleMs" in layer and not layer.get("mediaUri"), "use fresh layer_info for a graphic")
        require(not any(t["keys"] for t in layer.get("keyframes", [])), "use fresh layers")
        require(layer["startMs"] <= frame_ms(start, fps) and
                layer["endMs"] >= frame_ms(contact, fps), "layers must span the full move")
        x,y,z = layer["x"], layer["y"], layer["z"]
        sx,sy = layer["scaleX"], layer["scaleY"]
        opacity = layer.get("opacity", 1)
        require(0 < opacity <= 1 and sx*sy != 0, "check opacity and scale")
        phase = i/(len(layers)-1)
        delay = (i*0.61803398875)%1 if gather else phase
        first = start + round(span * 0.32 * delay)
        last = contact - round(span * (0.12*delay if gather else 0.22*(1-phase)))
        dz = depth * (1 if i%2 else -1) * (0.5+phase/2)
        def track(prop, entries):
            keys = [dict(frame=f, value=v, easing=e) for f,v,e in entries]
            for prev,key in zip(keys,keys[1:]):
                dt=key["frame"]-prev["frame"]
                if prop=="opacity" and prev["value"]!=key["value"]:
                    key["easing"]=curve("fade",dt)
                elif key["easing"]==out:
                    key["easing"]=curve("pop" if prop=="scale" else "enter",dt)
                elif key["easing"]=="cubicBezier 0.6 0 1 0.4":
                    key["easing"]=curve("exit",dt)
            tracks.append(dict(layerId=lid, property=prop, mode="merge", keys=keys))
        out = "cubicBezier 0.18 0.78 0.28 1"
        settle = "cubicBezier 0.32 0 0.25 1"
        if gather:
            # Sample an accelerating spiral. Linear interpolation avoids a stop at each sample.
            n = min(last-first, 32)
            points = []
            for j in range(n+1):
                f = first + round((last-first)*j/n)
                u = (f-first)/(last-first)
                t = 0.27*u + 0.73*u*u
                theta = i*2.39996323 + sign*(1.3+0.7*delay)*t
                r = (1-t)*(0.32+0.21*phase)
                points.append((f,[x+w*r*math.cos(theta),y+h*r*math.sin(theta),z+dz*(1-t)],"linear"))
            track("location",points)
            track("scale",[(first,[sx*.2,sy*.2],"linear"),
                           (first+(last-first)//2,[sx,sy],out),
                           (last,[sx*.08,sy*.08],"cubicBezier 0.6 0 1 0.4")])
            track("opacity",[(first,0,"linear"),(first+3,opacity,out),(last-2,opacity,"linear"),(last,0,"linear")])
        else:
            hit = last - max(3,round((last-first)*.32))
            side = sign * (-1 if i%2 else 1)
            dx,dy = sign*w*(phase-.5)*.42, side*h*(.10+.12*phase)
            angle = layer["rotation"]
            track("location",[(first,[x+dx,y+dy,z+dz],"linear"),
                              (hit,[x-.035*dx,y-.035*dy,z],out),(last,[x,y,z],settle)])
            track("rotation",[(first,angle+side*16,"linear"),(hit,angle-side*1.2,out),(last,angle,settle)])
            track("scale",[(first,[sx*.72,sy*1.18],"linear"),(hit,[sx*1.04,sy*.96],out),(last,[sx,sy],settle)])
            track("opacity",[(first,0,"linear"),(first+3,opacity,out)])
    result = dict(dryRun=True, tracks=tracks)
    report = evaluate(project, layers, result)
    require(not report["issues"], "refresh layer snapshots")
    return result


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("mode", choices=["gather","assemble"])
    p.add_argument("project")
    p.add_argument("layers", nargs="+")
    p.add_argument("--start", type=int, required=True)
    p.add_argument("--contact", type=int, required=True)
    p.add_argument("--depth", type=float, default=0)
    p.add_argument("--mirror", action="store_true")
    a = p.parse_args()
    try:
        print(json.dumps(plan(a.mode, load(a.project), [load(f) for f in a.layers],
                              a.start, a.contact, a.depth, a.mirror), allow_nan=False))
    except (ValueError, KeyError, OSError, TypeError, ArithmeticError) as error:
        p.error(str(error))
