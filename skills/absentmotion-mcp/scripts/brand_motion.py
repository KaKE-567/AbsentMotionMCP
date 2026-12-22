"""Produce dry-run tracks for a dimensional image reveal or a parallel workflow demonstration."""
import argparse
import json
from generate_keyframes import load, require, frame_ms
from evaluate_edit import evaluate
from motion_curves import curve


def build(mode, project, layers, start, end):
    fps = project["fps"]
    require(type(fps) is int and 1 <= fps <= 240, "invalid fps")
    require(not project.get("groupPath"), "work at the root")
    require(type(start) is int and type(end) is int and start >= 0 and end-start >= 24,
            "allow at least 24 frames between start and end")
    w,h = project["width"],project["height"]
    require(w>0 and h>0 and frame_ms(end,fps)<=project["durationMs"], "check size and duration")
    logo = mode == "mark"
    require((logo and len(layers)==1) or (mode in ("parallel","progress") and 2<=len(layers)<=5),
            "supply one imported mark or 2 to 5 independent task layers")
    tracks = []
    for i,l in enumerate(layers):
        require("sampleMs" in l and str(l["id"]).isdigit(), "use fresh layer_info")
        require(not any(l.get(k) for k in ("hidden","locked","parent","clippingMask")),
                "choose visible unlocked independent layers")
        require(l["startMs"]<=frame_ms(start,fps) and l["endMs"]>=frame_ms(end,fps),
                "each layer must cover the move")
        require(l["kind"] in ("shape","text") and not l.get("keyframes"), "use fresh graphic layers")
        require(not logo or (l.get("mediaUri") and "inTime" not in l), "use an imported still logo")
        require(l.get("tilt",[0,0])==[0,0] and l["rotation"]==0 and l["opacity"]>0,
                "start from a visible front pose")
        x,y,z = l["x"],l["y"],l["z"]
        sx,sy = l["scaleX"],l["scaleY"]
        require(min(sx,sy)>0, "check base scale")
        def add(prop, rows):
            keys = [dict(frame=start+round(t*(end-start)),value=v,easing=e) for t,v,e in rows]
            for prev,key in zip(keys,keys[1:]):
                dt=key["frame"]-prev["frame"]
                if prop=="opacity" and prev["value"]!=key["value"]:
                    key["easing"]=curve("fade",dt)
                elif key["easing"]==out:
                    key["easing"]=curve("enter",dt)
            tracks.append(dict(layerId=str(l["id"]),property=prop,mode="merge",keys=keys))
        out = "cubicBezier 0.18 0.8 0.24 1"
        soft = "cubicBezier 0.42 0 0.58 1"
        if mode=="progress":
            require(l["kind"]=="shape" and l.get("shape") in (".rect",".roundrect")
                    and not l.get("mediaUri") and not any(l.get("pivot",[])),
                    "use centred plain rectangles with default pivots")
            width = l["size"]["width"]*sx
            require(width>0,"check bar width")
            # Match the hold of the corresponding parallel card. Preserve its left edge.
            t = .035*i
            a,b = .30+t,.68+t
            add("location",[(a,[x-.495*width,y,z],"linear"),(b,[x,y,z],soft)])
            add("scale",[(a,[.01*sx,sy],"linear"),(b,[sx,sy],soft)])
            add("opacity",[(a-.05,0,"linear"),(a,l["opacity"],out),
                           (b,l["opacity"],"linear"),(b+.05,0,soft)])
        elif logo:
            add("tilt",[(0,[12,-32],"linear"),(.54,[-2,4],out),(.78,[0,0],soft)])
            add("location",[(0,[x-.09*w,y+.06*h,z+.17*min(w,h)],"linear"),
                            (.54,[x+.008*w,y,z-.018*min(w,h)],out),(.78,[x,y,z],soft)])
            add("scale",[(0,[.8*sx,.8*sy],"linear"),(.54,[1.02*sx,1.02*sy],out),(.78,[sx,sy],soft)])
        else:
            # Each final resting point comes from the user's layout. Assemble from one input,
            # then return to one output so the next shot can pick up its position.
            t = .035*i
            add("location",[(t,[w*.5,h*.29,z],"linear"),(.30+t,[x,y,z],out),
                            (.68+t,[x,y,z],"linear"),(.96,[w*.5,h*.72,z],soft)])
            add("opacity",[(t,0,"linear"),(.10+t,l["opacity"],out),(.84,l["opacity"],"linear"),(.96,0,soft)])
            add("scale",[(t,[.4*sx,.4*sy],"linear"),(.30+t,[sx,sy],out),
                         (.68+t,[sx,sy],"linear"),(.96,[.28*sx,.28*sy],soft)])
    result = dict(dryRun=True,tracks=tracks)
    require(not evaluate(project,layers,result)["issues"],"check layer snapshots")
    return result


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("mode",choices=["mark","parallel","progress"])
    p.add_argument("project")
    p.add_argument("layers",nargs="+")
    p.add_argument("--start",type=int,required=True)
    p.add_argument("--end",type=int,required=True)
    a=p.parse_args()
    try:
        print(json.dumps(build(a.mode,load(a.project),[load(f) for f in a.layers],a.start,a.end),allow_nan=False))
    except (ValueError,KeyError,TypeError,OSError,ArithmeticError) as e:
        p.error(str(e))
