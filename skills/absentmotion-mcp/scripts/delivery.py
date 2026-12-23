DESCRIPTION = """Inspect XML or a decoded layer list for unfinished art and visible production notes."""
import argparse
import json
import re
from xml.etree.ElementTree import ParseError
from analyze_xml import read_scene
from generate_keyframes import load, require

NOTE = re.compile(r"\b(logo slot|placeholder|replace (?:me|with)|insert (?:image|logo|text)|"
                  r"lorem ipsum|your (?:logo|text) here|todo|tbd)\b", re.I)


def inspect(layers):
    issues, review = [], []
    require(isinstance(layers,list) and layers, "supply a nonempty list of layers")
    for i,layer in enumerate(layers,1):
        if layer.get("hidden"):
            continue
        label = " ".join(layer.get("label","").split())
        if layer.get("kind")=="text":
            if "text" not in layer:
                review.append(f"layer {i} missing text, inspect layer_info")
            elif NOTE.search(" ".join(layer["text"].split())):
                issues.append(f"layer {i} possible visible production note")
        if NOTE.search(label):
            review.append(f"layer {i} inspect unresolved asset label")
    return dict(issues=issues,review=review,visualReview="pending")


def scan(path):
    if path.lower().endswith(".xml"):
        root = read_scene(path)
        layers = [dict(kind=x.tag,label=x.get("label",""),hidden=x.get("hidden")=="true",
                       text=x.findtext("content","")) for x in root.iter() if "startTime" in x.attrib]
    else:
        layers = load(path)["layers"]
    return inspect(layers)


if __name__=="__main__":
    p=argparse.ArgumentParser(description=DESCRIPTION)
    p.add_argument("source")
    a=p.parse_args()
    try:
        report=scan(a.source)
        print(json.dumps(report,indent=2))
        if report["issues"]:
            raise SystemExit(1)
    except (ValueError,TypeError,KeyError,AttributeError,OSError,ParseError) as e:
        p.error(str(e))
