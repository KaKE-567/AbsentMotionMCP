"""Plan a camera translation along a cubic spatial Bezier, with a separate timing curve."""
import argparse
import json
import math
from generate_keyframes import frame_ms, load, require

# Spatial controls relative to the camera, in canvas widths and heights.
PATHS = {
    "truck": [[.24, 0], [.48, 0], [.72, 0]],
    "pedestal": [[0, -.12], [0, -.24], [0, -.36]],
    "arc": [[.08, -.24], [.46, -.24], [.56, 0]],
    "follow": [[.25, .02], [.27, -.25], [.61, -.25]],
    "wipe": [[.15, 0], [.85, 0], [1, 0]],
}
TIMING = {"land": "0.42 0 0.58 1", "catch": "0.16 0.72 0.28 1",
          "launch": "0.72 0 0.84 0.28", "travel": None}


def plan(project, camera, start, end, controls, timing="land"):
    fps = project["fps"]
    require(type(fps) is int and 1 <= fps <= 240, "invalid fps")
    require(type(start) is int and type(end) is int and 0 <= start < end, "bad frames")
    require(camera["kind"] == "camera" and str(camera["id"]).isdigit(), "need camera")
    require(not any(camera.get(k) for k in ("hidden", "locked", "parent")), "need free root camera")
    require(not project.get("groupPath"), "work at scene root")
    require(not any(t["keys"] for t in camera.get("keyframes", [])), "use a clean shot camera")
    require(camera["startMs"] <= frame_ms(start, fps) and
            frame_ms(end, fps) <= min(camera["endMs"], project["durationMs"]), "outside shot")
    base = [camera[k] for k in ("x", "y", "z")]
    require(len(controls) == 3 and all(len(p) == 2 for p in controls), "need three XY pairs")
    require(all(type(v) in (float, int) and math.isfinite(v)
                for v in base + [n for p in controls for n in p]), "invalid coordinates")
    a, b, c = controls
    require(any(n for p in controls for n in p), "empty move")
    curve = TIMING[timing]
    straight = all(abs(3*a[i]-c[i]) < 1e-8 and abs(3*b[i]-2*c[i]) < 1e-8 for i in range(2))
    # Preserve native graph handles for straight runs. Sample curves in frame time,
    # without easing every small interval back to a stop.
    def cubic(t, x, y, z):
        return 3*(1-t)**2*t*x + 3*(1-t)*t*t*y + t**3*z

    def progress(u):
        if not curve or u in (0, 1):
            return u
        x1, y1, x2, y2 = map(float, curve.split())
        lo, hi = 0., 1.
        for _ in range(24):
            m = (lo + hi) / 2
            if cubic(m, x1, x2, 1) < u:
                lo = m
            else:
                hi = m
        return cubic((lo + hi) / 2, y1, y2, 1)

    span = end - start
    require(straight or span >= 4, "allow at least four intervals for curved travel")
    steps = 1 if straight else min(span, 48)
    keys = []
    for j in range(steps + 1):
        offset = round(j * span / steps)
        t = progress(offset / span)
        xyz = list(base)
        for i, dim in enumerate(("width", "height")):
            xyz[i] += project[dim] * cubic(t, a[i], b[i], c[i])
        easing = "cubicBezier " + curve if straight and j and curve else "linear"
        keys.append(dict(frame=start+offset, value=xyz, easing=easing))
    return dict(dryRun=True, tracks=[dict(layerId=str(camera["id"]), property="location",
                                          mode="merge", keys=keys)])


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("project")
    p.add_argument("camera")
    p.add_argument("path", choices=PATHS)
    p.add_argument("start", type=int)
    p.add_argument("end", type=int)
    p.add_argument("--timing", choices=TIMING, default="land")
    p.add_argument("--controls", type=float, nargs=6, help="override path with ax ay bx by cx cy")
    p.add_argument("--mirror", action="store_true")
    p.add_argument("--amount", type=float, default=1)
    args = p.parse_args()
    points = PATHS[args.path] if not args.controls else list(zip(*[iter(args.controls)]*2))
    points = [[x * args.amount * (-1 if args.mirror else 1), y * args.amount] for x, y in points]
    try:
        print(json.dumps(plan(load(args.project), load(args.camera), args.start, args.end,
                              points, args.timing), allow_nan=False, indent=2))
    except (ValueError, TypeError, KeyError, OSError, OverflowError) as exc:
        p.error(str(exc))
