DESCRIPTION = "Read a local XML project without loading its media or emitting its text."
import argparse
from collections import Counter
import json
import math
from pathlib import Path
import re
import xml.etree.ElementTree as ET


def numeric(s):
    try:
        n = float(s)
    except (TypeError, ValueError):
        raise ValueError("expected numeric XML timing") from None
    if not math.isfinite(n):
        raise ValueError("nonfinite value")
    return n


def token(s):
    return s if re.fullmatch(r"[A-Za-z0-9_.-]{1,90}", s or "") else "other"


def vector(s):
    try:
        return [numeric(x) for x in s.split(",")] if len(s) <= 100 else None
    except ValueError:
        return None


def read_scene(path):
    with Path(path).open("rb") as src:
        data = src.read(32 * 1024 * 1024 + 1)
    if len(data) > 32 * 1024 * 1024 or b"\x00" in data or re.search(b"<!DOCTYPE|<!ENTITY", data, re.I):
        raise ValueError("use plain UTF-8 project XML under 32 MiB without DTDs")
    root = ET.fromstring(data.decode("utf-8-sig"))
    if root.tag != "scene":
        raise ValueError("expected a scene root")
    return root


def analyze(path, detail=False):
    root = read_scene(path)
    kinds, effects, curves, props = (Counter() for _ in range(4))
    summary = dict(width=int(root.get("width")), height=int(root.get("height")),
                   fps=int(root.get("fps")), durationMs=int(root.get("totalTime", 0)),
                   scenes=0, parented=0, tracks=0, keys=0, unsorted=0, outsideUnit=0)
    records = []

    def visit(node, scene=None, layer=None, effect=None, depth=0):
        if depth > 150:
            raise ValueError("excessive XML nesting")
        if node.tag == "scene":
            summary["scenes"] += 1
            scene, layer, effect = summary["scenes"], None, None
        if "startTime" in node.attrib and "endTime" in node.attrib:
            kinds[token(node.tag)] += 1
            summary["parented"] += int("parent" in node.attrib)
            layer = dict(scene=scene, number=len(records)+1, kind=token(node.tag),
                         startMs=int(node.get("startTime")), endMs=int(node.get("endTime")),
                         parented="parent" in node.attrib, effects=[], tracks=[])
            if detail:
                layer["location"] = None
                loc = node.find("transform/location")
                if loc is not None:
                    layer["location"] = vector(loc.get("value", ""))
                layer["hidden"] = node.get("hidden") == "true"
            records.append(layer)
            effect = None
        if node.tag == "effect" and layer:
            name = token(node.get("id"))
            effects[name] += 1
            effect = len(layer["effects"])
            layer["effects"].append(dict(name=name, enabled=node.get("enabled", "true") != "false" and node.get("hidden") != "true"))
        keys = node.findall("kf")
        if keys:
            prop = token(node.get("name", node.tag))
            props[prop] += 1
            times = [numeric(k.get("t", "0")) for k in keys]
            summary["tracks"] += 1
            summary["keys"] += len(times)
            summary["unsorted"] += int(times != sorted(times))
            summary["outsideUnit"] += sum(not 0 <= t <= 1 for t in times)
            series = []
            for t, k in sorted(zip(times, keys), key=lambda pair: pair[0]):
                ease = k.get("e") or "linear"
                if not re.fullmatch(r"[a-zA-Z0-9. +_-]{1,128}", ease):
                    ease = "other"
                curves[ease] += 1
                if detail:
                    series.append(dict(t=t, value=vector(k.get("v", "")), easing=ease))
            if detail and layer:
                layer["tracks"].append(dict(property=prop, effectIndex=effect, keys=series))
        for child in node:
            if child.tag != "kf":
                visit(child, scene, layer, effect, depth+1)

    visit(root)
    summary.update(layers=kinds, effects=effects, properties=props, easing=dict(curves.most_common(10)))
    if detail:
        summary["localLayers"] = records
        summary["exportWidth"] = int(root.get("exportWidth", summary["width"]))
        summary["exportHeight"] = int(root.get("exportHeight", summary["height"]))
    return summary


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=DESCRIPTION)
    parser.add_argument("files", nargs="+")
    parser.add_argument("--tracks", action="store_true", help="include numeric local tracks in time order")
    args = parser.parse_args()
    try:
        print(json.dumps([analyze(path, args.tracks) for path in args.files], indent=2, allow_nan=False))
    except (ET.ParseError, ValueError, TypeError, OSError) as exc:
        parser.error(str(exc))
