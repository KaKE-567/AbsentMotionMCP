DESCRIPTION = "Create a keyframes_batch dry run using project_info and layer_info JSON results."
import argparse
import json
import math
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PRESETS = {}
for source in sorted((ROOT / "presets").glob("*.json")):
    PRESETS.update(json.loads(source.read_text(encoding="utf8")))

CURVES = {"out": "0.01 0.76 0.16 1", "in": "0.84 0 0.99 0.24",
          "push": "0 0.48 0.38 1", "return": "0.62 0 1 0.52",
          "settle": "0.42 0 0.58 1"}


def frame_ms(f, fps):
    return (2*f+1)*500//fps


def require(condition, message):
    if not condition:
        raise ValueError(message)


def load(path):
    data = json.loads(Path(path).read_text(encoding="utf8"))
    require(isinstance(data, dict), "supply decoded tool result objects")
    return data


def generate(name, project, layer, start, frames=None, amount=1.0, mirror=False):
    spec = PRESETS[name]
    fps = project["fps"]
    require(type(fps) is int and 1 <= fps <= 240, "invalid fps")
    require(type(start) is int and start >= 0, "invalid start frame")
    n = frames if frames is not None else round(spec["ms"] * fps / 1000)
    require(type(n) is int and n >= 2, "need at least two frames")
    require(0 < amount <= 2 and math.isfinite(amount), "amount must be in (0,2]")
    require(not layer.get("hidden") and not layer.get("locked"), "hidden or locked layer")
    require(str(layer["id"]).isdigit(), "use a numeric layer id")
    require(layer.get("kind") != "audio", "choose a visual layer")
    require((layer["kind"] == "camera") == bool(spec.get("camera")), "wrong layer kind")
    require(not layer.get("parent") or "location" not in spec, "location offsets require an unparented layer")
    lo, hi = frame_ms(start, fps), frame_ms(start+n-1, fps)
    require(layer["startMs"] <= lo and hi <= min(layer["endMs"], project["durationMs"]),
            "window falls outside layer or project")
    sign = -1 if mirror else 1
    requests = [(p, spec[p], None) for p in ("location","scale","rotation","fov") if p in spec]
    for fx in spec.get("effects", []):
        found = [e for e in layer.get("effects", []) if e["id"].split(".")[-1] == fx["query"]]
        require(len(found) == 1, "need exactly one matching effect: " + fx["query"])
        require(not found[0].get("hidden"), "hidden effect")
        require(float(found[0].get("params", {}).get(fx["property"], "nan")) == 0,
                "use a neutral effect with " + fx["property"] + " set to zero")
        idx = found[0]["index"]
        require(type(idx) is int and idx >= 0, "invalid effect index")
        requests.append((fx["property"], fx["points"], idx))
    tracks = []
    for prop, points, idx in requests:
        require(not any(t["property"] == prop and t.get("effectIndex") == idx and t["keys"]
                        for t in layer.get("keyframes", [])), "already animated: " + prop)
        track = dict(layerId=str(layer["id"]), property=prop, mode="merge", keys=[])
        if idx is not None:
            track["effectIndex"] = idx
        for point in points:
            phase, v = point[:2]
            f = start + math.floor(phase*(n-1)+0.5)
            require(not track["keys"] or f > track["keys"][-1]["frame"], "keys collide, increase --frames")
            if prop == "location":
                value = [layer["x"]+sign*v[0]*project["width"]*amount,
                         layer["y"]+v[1]*project["height"]*amount, layer["z"]]
            elif prop == "scale":
                factors = v if isinstance(v, list) else [v,v]
                value = [layer[k]*(1+(s-1)*amount) for k,s in zip(("scaleX","scaleY"), factors)]
            elif prop == "rotation":
                value = layer[prop]+sign*v*amount
            elif prop == "fov":
                value = layer[prop]+v*amount
                require(0.1 <= value <= 179.9, "invalid field of view")
            else:
                value = v*amount
            easing = "cubicBezier "+CURVES[point[2]] if len(point)>2 else "linear"
            track["keys"].append(dict(frame=f, value=value, easing=easing))
        if prop == "location":
            base = [layer[k] for k in ("x", "y", "z")]
        elif prop == "scale":
            base = [layer["scaleX"], layer["scaleY"]]
        else:
            base = layer[prop] if idx is None else 0
        keys = track["keys"]
        if keys[0]["value"] != base and start > 0 and frame_ms(start-1, fps) >= layer["startMs"]:
            keys.insert(0, dict(frame=start-1, value=base, easing="linear"))
        if not spec.get("camera") and keys[-1]["value"] != base and frame_ms(start+n, fps) <= min(layer["endMs"], project["durationMs"]):
            keys.append(dict(frame=start+n, value=base, easing="linear"))
        tracks.append(track)
    return dict(dryRun=True, tracks=tracks)


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=DESCRIPTION)
    p.add_argument("name", choices=sorted(PRESETS))
    p.add_argument("project")
    p.add_argument("layer")
    p.add_argument("--start", type=int, required=True)
    p.add_argument("--frames", type=int)
    p.add_argument("--amount", type=float, default=1.0)
    p.add_argument("--mirror", action="store_true")
    a = p.parse_args()
    try:
        plan = generate(a.name, load(a.project), load(a.layer), a.start, a.frames, a.amount, a.mirror)
        print(json.dumps(plan, indent=2, allow_nan=False))
    except (ValueError, KeyError, OSError, TypeError, OverflowError) as exc:
        p.error(str(exc))
