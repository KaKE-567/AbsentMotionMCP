DESCRIPTION = """Compare the brief with project_info or XML. Inspect root choreography without judging taste."""
import argparse
from collections import Counter
import json
from xml.etree.ElementTree import ParseError
from analyze_xml import analyze
from generate_keyframes import load, require


def audit(project, width, height, fps, duration=None, layers=None, depth=False):
    require(min(width,height,fps,project["fps"]) > 0, "invalid brief or project")
    issues, review = [], []
    for field, expected in (("width",width),("height",height),("fps",fps),
                            ("exportWidth",width),("exportHeight",height)):
        if field in project and project[field] != expected:
            issues.append(f'{field} is {project[field]}, expected {expected}')
    if project.get("groupPath"):
        issues.append("verify root composition outside the group")
    if duration is not None and abs(project["durationMs"]-duration) >= 1000/fps:
        issues.append(f'duration is {project["durationMs"]} ms, expected {duration} ms')
    result = dict(issues=issues, review=review, visualReview="pending")
    if layers is None:
        return result
    z, arrivals, fx = set(), Counter(), Counter()
    cameras = 0
    for layer in layers:
        if layer.get("hidden") or layer.get("scene",1) != 1:
            continue
        if layer["kind"] == "camera":
            cameras += 1
            continue
        if layer["kind"] == "audio":
            continue
        for e in layer.get("effects", []):
            if e.get("enabled", True) and not e.get("hidden"):
                fx[e.get("id",e.get("name","")).split(".")[-1]] += 1
        if layer.get("parent") or layer.get("parented"):
            continue
        loc = layer.get("location")
        if loc and len(loc)==3:
            z.add(loc[2])
        if "z" in layer:
            z.add(layer["z"])
        for t in layer.get("keyframes",layer.get("tracks",[])):
            if t["property"] != "location" or t.get("effectIndex") is not None:
                continue
            points = []
            for key in t["keys"]:
                pos = key["value"]
                if not isinstance(pos,list) or len(pos)<2:
                    continue
                if len(pos)==3:
                    z.add(pos[2])
                ms = key.get("ms")
                if ms is None:
                    ms = layer["startMs"] + key["t"]*(layer["endMs"]-layer["startMs"])
                points.append((ms, tuple(round(a) for a in pos[:2])))
            points.sort()
            if len(points)>1 and points[-1][1] != points[-2][1]:
                ms, xy = points[-1]
                arrivals[round(ms*project["fps"]/1000),xy] += 1
    glow = fx["softglow"]+fx["deepglow"]
    total = sum(fx.values())
    result.update(rootCameras=cameras, sampledZValues=len(z), glow=glow, effects=total)
    if depth and (not cameras or len(z)<2):
        review.append("Check requested perspective travel. Verify near/far displacement in previews.")
    if glow>=4 and glow*3>=total:
        review.append("Compare glow against a clean pass at phone size. Check edge detail.")
    for (frame,xy), count in arrivals.most_common(8):
        if count>=4:
            review.append(f"{count} paths end together near {xy} at {round(frame*1000/project['fps'])} ms. Check repeated impacts.")
    return result


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=DESCRIPTION)
    p.add_argument("source", help="project_info JSON or scene XML")
    p.add_argument("--format", nargs=3, type=int, required=True, metavar=("WIDTH","HEIGHT","FPS"))
    p.add_argument("--duration-ms", type=int)
    p.add_argument("--layers", nargs="+", help="root layer_info JSON files for live review")
    p.add_argument("--depth", action="store_true")
    a = p.parse_args()
    try:
        if a.source.lower().endswith(".xml"):
            require(not a.layers, "use XML or live snapshots separately")
            project = analyze(a.source,True)
            layers = project["localLayers"]
        else:
            project = load(a.source)
            layers = [load(f) for f in a.layers] if a.layers else None
        report = audit(project,*a.format,a.duration_ms,layers,a.depth)
        print(json.dumps(report,indent=2))
        if report["issues"]:
            raise SystemExit(1)
    except (ValueError, TypeError, AttributeError, KeyError, OSError, ArithmeticError, ParseError) as exc:
        p.error(str(exc))
