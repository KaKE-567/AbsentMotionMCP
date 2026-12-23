import argparse
import json
import math
import sys
from evaluate_edit import evaluate
from generate_keyframes import frame_ms, load, require
from motion_math import _batch, _track


def smooth(u):
    return u**3 * (10 + u * (-15 + 6*u))


def vec(v):
    require(isinstance(v, list) and len(v) == 3 and all(type(x) in (int, float) and math.isfinite(x) for x in v), "expected finite XYZ")
    return v


def facing(pitch, yaw):
    a, b = map(math.radians, (pitch, yaw))
    return [-math.cos(a)*math.sin(b), math.sin(a), math.cos(a)*math.cos(b)]


def focus_error(pose, target, size):
    x, y, z, pitch, yaw, fov = pose
    ray = facing(pitch, yaw)
    d = [a-b for a,b in zip(target, (x,y,z))]
    depth = sum(a*b for a,b in zip(d, ray))
    require(depth > 0, "target behind camera")
    transverse = math.dist(d, [depth*v for v in ray])
    focal = size/(2*math.tan(math.radians(fov/2)))
    return focal*transverse/depth, focal/depth


def interpolate(a, b, u):
    return [x+(y-x)*u for x,y in zip(a,b)]


def simplify(times, poses, targets, size, tolerance):
    kept = {0, len(times)-1}
    stack = [(0, len(times)-1)]
    def estimate(i,j,k):
        return interpolate(poses[i], poses[j], (times[k]-times[i])/(times[j]-times[i]))
    while stack:
        i,j = stack.pop()
        worst = 1
        cut = None
        for k in range(i+1,j):
            guess = estimate(i,j,k)
            drift, mag = focus_error(guess, targets[k], size)
            exact = focus_error(poses[k], targets[k], size)[1]
            error = max(drift, abs(mag/exact-1)*size/2, math.dist(guess[:3], poses[k][:3]))
            if error > worst*tolerance:
                worst = error/tolerance
                cut = k
        if cut is not None:
            kept.add(cut)
            stack.extend([(i,cut),(cut,j)])
    indices = sorted(kept)
    samples = [estimate(i,j,k) for i,j in zip(indices,indices[1:]) for k in range(i,j)] + [poses[-1]]
    return indices, samples


def plan(project, camera, spec):
    fps = project["fps"]
    start, end = spec["start"], spec["end"]
    require(type(fps) is int and 1 <= fps <= 240 and type(start) is int and type(end) is int and 0 <= start and 4 <= end-start <= 600, "use 4 to 600 intervals")
    require(camera["kind"] == "camera" and str(camera["id"]).isdigit() and not project.get("groupPath"), "root camera required")
    require(not any(camera.get(k) for k in ("parent","hidden","locked","keyframes")), "use a fresh free camera")
    require(camera["rotation"] == 0 and camera["tilt"] == [0,0], "begin facing forward with zero roll")
    require(spec.get("depthConfirmed") is True, "confirm perspective and depth on a disposable scene first")
    base = vec([camera[k] for k in "xyz"])
    lens = camera["fov"]
    size = max(project["width"], project["height"])
    require(size > 0 and .1 <= lens <= 179.9, "invalid lens or scene")
    target = vec(spec["target"])
    distance = target[2]-base[2]
    require(target[:2] == base[:2] and distance > 0, "start with target centred in front of camera")
    n = end-start
    yaw, pitch = spec.get("yaw",0), spec.get("pitch",0)
    ratio = spec.get("distanceRatio",1)
    tol = spec.get("tolerance",.35)
    require(abs(yaw) <= 65 and abs(pitch) <= 50 and .25 <= ratio <= 4 and .01 <= tol <= 3, "check angle, distance and tolerance")
    lock = spec.get("lockScale",False)
    require(type(lock) is bool, "lockScale must be boolean")
    times = [frame_ms(start+i, fps) for i in range(n+1)]
    targets = spec.get("samples", [target]*(n+1))
    require(len(targets) == n+1 and targets[0] == target, "supply one absolute world XYZ per frame including both ends")
    poses = []
    for i, point in enumerate(targets):
        vec(point)
        u = smooth(i/n)
        a,b = u*pitch,u*yaw
        factor = ratio**u
        ray = facing(a,b)
        pos = [p-distance*factor*v for p,v in zip(point,ray)]
        angle = math.degrees(2*math.atan(math.tan(math.radians(lens/2))/factor)) if lock else lens
        require(.1 <= angle <= 179.9, "FOV outside engine range")
        poses.append(vec(pos)+[a,b,angle])
    require(any(p != poses[0] for p in poses), "empty camera move")
    indices, samples = simplify(times, poses, targets, size, tol)
    tracks = []
    for prop, take in [("location",lambda p:p[:3]), ("tilt",lambda p:p[3:5]), ("fov",lambda p:p[5])]:
        values = [take(poses[i]) for i in indices]
        if any(v != values[0] for v in values):
            tracks.append(_track(camera["id"],prop,start,indices,values))
    require(tracks, "motion below tolerance")
    drift = [focus_error(p,t,size)[0] for p,t in zip(samples,targets)]
    steps = [math.dist(a[:3],b[:3]) for a,b in zip(samples,samples[1:])]
    result = _batch(tracks, sampledFrames=n+1, retainedFrames=len(indices),
                    maxPredictedDriftPx=max(drift), peakTravelFrame=start+1+steps.index(max(steps)),
                    worstDriftFrame=start+drift.index(max(drift)), visualReview="pending")
    check = evaluate(project,[camera],result["arguments"])
    require(not check["issues"], "snapshot preflight failed")
    return result


if __name__ == "__main__":
    p = argparse.ArgumentParser(description="Plan a target-centred camera move on a neutral root camera")
    for name in ("project","camera","spec"):
        p.add_argument(name)
    args = p.parse_args()
    try:
        result = plan(load(args.project),load(args.camera),load(args.spec))
        print(json.dumps(result["notes"],allow_nan=False),file=sys.stderr)
        print(json.dumps(result["arguments"],allow_nan=False))
    except (ValueError, TypeError, KeyError, ArithmeticError, OSError) as exc:
        p.error(str(exc))
