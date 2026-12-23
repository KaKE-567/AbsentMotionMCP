DESCRIPTION = "Check a generated frame plan against snapshots. Never writes to a project."
import argparse
import json
import math
import re
from generate_keyframes import frame_ms, load, require


def numbers(v):
    vals = v if isinstance(v, list) else [v]
    require(vals and all(type(x) in (float, int) and math.isfinite(x) for x in vals),
            "expected finite numbers")
    return vals


def colour_value(value):
    require(isinstance(value,str) and re.fullmatch(r"#[0-9A-Fa-f]{6}(?:[0-9A-Fa-f]{2})?", value),
            "expected #RRGGBB or #AARRGGBB")
    return ("ff" if len(value)==7 else "") + value[1:].lower()


def evaluate(project, layers, plan, verify=False, beats=None, contact=None):
    fps = project["fps"]
    require(type(fps) is int and 1 <= fps <= 240, "invalid fps")
    by_id = {str(l["id"]): l for l in layers}
    require(len(by_id) == len(layers), "duplicate layer snapshots")
    tracks = plan["tracks"]
    require(1 <= len(tracks) <= 128 and sum(len(t["keys"]) for t in tracks) <= 2048,
            "batch exceeds capacity or is empty")
    require(plan.get("dryRun") is True, "keep the original dry-run plan for verification")
    issues, warnings, seen, samples = [], [], set(), set()
    for t in tracks:
        lid, prop, idx = t["layerId"], t["property"], t.get("effectIndex")
        target = (lid, prop, idx)
        require(target not in seen and t["keys"] and t.get("mode","merge") == "merge",
                "duplicate, empty or non-merge track")
        seen.add(target)
        l = by_id[lid]
        require(not l.get("hidden") and not l.get("locked"), "hidden or locked target")
        if idx is not None:
            query = {"stops":"exposure","tune":"motionblur"}[prop]
            require(type(idx) is int and idx >= 0 and any(e["index"] == idx and not e.get("hidden")
                    and e["id"].split(".")[-1] == query for e in l.get("effects", [])), "effect mismatch")
        else:
            require(prop in ("scale","rotation","location","tilt","opacity","fov","fillColor","pivot"), "unsupported generated property")
            require(prop != "fov" or l["kind"] == "camera", "fov needs a camera")
        prior = [k for a in l.get("keyframes", []) if a["property"] == prop and a.get("effectIndex") == idx
                 for k in a["keys"]]
        if prior and not verify:
            issues.append(f"{target} now has animation, refresh snapshots")
        prev = -1
        for k in t["keys"]:
            f = k["frame"]
            require(type(f) is int and f > prev and "ms" not in k, "use increasing frame numbers")
            prev = f
            ms = frame_ms(f, fps)
            require(l["startMs"] <= ms <= min(l["endMs"], project["durationMs"]), "outside layer or project")
            samples.add(f)
            if prop == "fillColor":
                v = colour_value(k["value"])
                if verify:
                    actual = [a for a in prior if a["ms"] == ms]
                    if (len(actual) != 1 or colour_value(actual[0]["value"]) != v
                            or actual[0].get("easing","linear") != k.get("easing","linear")):
                        issues.append(f"{target} frame {f} missing or changed")
                continue
            v = numbers(k["value"])
            require(len(v) == {"scale":2, "tilt":2, "location":3, "pivot":3}.get(prop,1), "wrong vector size")
            if prop in ("stops","tune","fov","opacity"):
                a,b = {"opacity":(0,1),"stops":(-4,4),"tune":(0,4),"fov":(0.1,179.9)}[prop]
                require(a <= v[0] <= b, "parameter outside range")
            if prop == "scale" and min(map(abs,v)) < 1:
                warnings.append(f"frame {f}: check edges if this layer must cover the canvas")
            if verify:
                actual = [a for a in prior if a["ms"] == ms]
                ok = len(actual) == 1
                if ok:
                    got = numbers(actual[0]["value"])
                    ok = len(got)==len(v) and all(math.isclose(x,y,abs_tol=0.001,rel_tol=1e-5)
                                                  for x,y in zip(got,v))
                    ok = ok and actual[0].get("easing","linear") == k.get("easing","linear")
                if not ok:
                    issues.append(f"{target} frame {f} missing or changed")
    report = dict(stage="readback" if verify else "preflight", issues=issues, warnings=warnings,
                  visualReview="pending", targets=len(seen))
    if beats is not None or contact is not None:
        require(beats is not None and type(contact) is int and contact >= 0 and beats["beatFrames"],
                "supply both a visible contact frame and nonempty beat data")
        hit = min(beats["beatFrames"], key=lambda x:abs(x-contact))
        report.update(nearestBeatFrame=hit, lateByFrames=contact-hit)
        samples.update((contact-1,contact,contact+1))
    times = sorted({frame_ms(f, fps) for f in samples if f>=0 and frame_ms(f,fps)<=project["durationMs"]})
    report["previewRequests"] = [dict(timesMs=times[i:i+8]) for i in range(0,len(times),8)]
    return report


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=DESCRIPTION)
    p.add_argument("project")
    p.add_argument("plan")
    p.add_argument("layers", nargs="+")
    p.add_argument("--verify", action="store_true")
    p.add_argument("--beats")
    p.add_argument("--contact", type=int)
    a = p.parse_args()
    try:
        result = evaluate(load(a.project), [load(x) for x in a.layers], load(a.plan),
                          a.verify, load(a.beats) if a.beats else None, a.contact)
        print(json.dumps(result, indent=2))
        if result["issues"]:
            raise SystemExit(1)
    except (TypeError, KeyError, ValueError, AttributeError, OSError, OverflowError) as exc:
        p.error(str(exc))
