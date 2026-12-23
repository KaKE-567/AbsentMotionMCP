"""Screen an edit for hard-to-read text, covered text and strong flashing.

These are screening heuristics. They do not certify accessibility compliance:
red flashes and regional analysis of a photosensitivity tool are not covered.
"""
import argparse
import json
import math
import subprocess
from pathlib import Path

from generate_keyframes import require

# Fractions of the frame to keep free. Platform layouts change; verify on device.
SAFE = {"reels-ad": dict(top=0.14, bottom=0.35, left=0.06, right=0.06),
        "title-5": dict(top=0.05, bottom=0.05, left=0.05, right=0.05)}


def reading(text, visible_frames, fps, cps=17.0, minimum=5/6):
    """Is a line on screen long enough? visible_frames counts settled, legible frames only."""
    require(fps > 0 and visible_frames >= 0 and cps > 0, "check fps, frames and rate")
    count = len(" ".join(str(text).split()))
    require(count > 0, "empty text")
    need = max(minimum, count/cps)
    have = visible_frames/fps
    return dict(characters=count, neededSeconds=round(need, 2), haveSeconds=round(have, 2),
                neededFrames=math.ceil(need*fps-1e-9), ok=have+1e-9 >= need)


def safe_box(box, width, height, profile="reels-ad"):
    """box is [left, top, right, bottom] in pixels, measured from a rendered frame."""
    require(width > 0 and height > 0, "invalid canvas")
    require(profile in SAFE and len(box) == 4 and box[0] < box[2] and box[1] < box[3], "check box and profile")
    m = SAFE[profile]
    limits = (m["left"]*width, m["top"]*height, (1-m["right"])*width, (1-m["bottom"])*height)
    over = dict(left=limits[0]-box[0], top=limits[1]-box[1], right=box[2]-limits[2], bottom=box[3]-limits[3])
    return dict(profile=profile, safeBox=[round(v) for v in limits],
                intrusionPx={k: round(v) for k, v in over.items() if v > 0},
                ok=all(v <= 0 for v in over.values()))


def _lut():
    return [c/255/12.92 if c/255 <= 0.04045 else ((c/255+0.055)/1.055)**2.4 for c in range(256)]


def flashes(frames, fps, width, height, area=0.25, delta=0.10, dark=0.80):
    """Count flashes per one-second window from raw RGB24 frames.

    A transition is a relative-luminance change of at least delta over at least
    `area` of the whole frame, where the darker pixel is below `dark`. A flash
    is a pair of opposing transitions. Slow ramps are accumulated per pixel.
    """
    require(fps > 0 and width > 0 and height > 0, "check video properties")
    lut = _lut()
    size = width*height
    low = high = None
    last, events = 0, []
    for n, raw in enumerate(frames):
        require(len(raw) == size*3, "bad frame size")
        lum = [0.2126*lut[raw[i]]+0.7152*lut[raw[i+1]]+0.0722*lut[raw[i+2]] for i in range(0, size*3, 3)]
        if low is None:
            low, high = lum[:], lum[:]
            continue
        up = down = 0
        for i, v in enumerate(lum):
            if last >= 0:       # after a rise, or at the start, watch for a fall
                high[i] = max(high[i], v)
                if high[i]-v >= delta and v < dark:
                    down += 1
            if last <= 0:       # after a fall, or at the start, watch for a rise
                low[i] = min(low[i], v)
                if v-low[i] >= delta and low[i] < dark:
                    up += 1
        direction = 1 if up >= area*size else (-1 if down >= area*size else 0)
        if direction and direction != last:
            events.append(n)
            last = direction
            low, high = lum[:], lum[:]
    require(low is not None and n >= 1, "need at least two frames")
    worst, where, end = 0, None, 0
    for i, first in enumerate(events):
        while end < len(events) and events[end]-first < fps:
            end += 1
        inside = end-i
        if inside//2 > worst:
            worst, where = inside//2, first
    return dict(transitionFrames=events, maxFlashesInOneSecond=worst, worstWindowStartFrame=where,
                review="stop and reduce flashing" if worst > 3 else
                ("check with a dedicated tool" if worst == 3 else "below review threshold in this limited screen"))


def video_frames(path, width=64, height=114, fps=None):
    cmd = ["ffmpeg", "-v", "error", "-nostdin", "-xerror", "-protocol_whitelist", "file", "-f", "mov", "-i", str(Path(path).resolve(strict=True)), "-map", "0:v:0"]
    vf = (f"fps={fps}," if fps else "") + f"scale={width}:{height}:flags=area,format=rgb24"
    cmd += ["-vf", vf, "-f", "rawvideo", "-"]
    proc = subprocess.Popen(cmd, stdout=subprocess.PIPE)
    size = width*height*3
    try:
        while True:
            raw = proc.stdout.read(size)
            if not raw:
                break
            require(len(raw) == size, "truncated video frame")
            yield raw
    finally:
        proc.stdout.close()
        if proc.wait() != 0:
            raise ValueError("FFmpeg could not decode the video")


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = p.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("reading")
    s.add_argument("text")
    s.add_argument("visible_frames", type=int)
    s.add_argument("fps", type=float)
    s.add_argument("--cps", type=float, default=17.0)
    s = sub.add_parser("safe")
    s.add_argument("box", type=float, nargs=4)
    s.add_argument("--size", type=int, nargs=2, default=[1080, 1920])
    s.add_argument("--profile", choices=sorted(SAFE), default="reels-ad")
    s = sub.add_parser("flash")
    s.add_argument("video")
    s.add_argument("--fps", type=int, required=True, help="frame rate to analyse, use the export fps")
    a = p.parse_args()
    try:
        if a.cmd == "reading":
            out = reading(a.text, a.visible_frames, a.fps, a.cps)
        elif a.cmd == "safe":
            out = safe_box(a.box, a.size[0], a.size[1], a.profile)
        else:
            require(1 <= a.fps <= 240, "invalid fps")
            out = flashes(video_frames(a.video, fps=a.fps), a.fps, 64, 114)
        print(json.dumps(out, indent=2))
    except (ValueError, OSError) as e:
        p.error(str(e))
