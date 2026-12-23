"""Find audible onsets in an export and compare them with intended contact frames.

Onset = the 5 ms block where level rises sharply above the recent level. It finds
hits and clicks, not soft swells or a beat grid. Listen as well.
"""
import argparse
import array
import json
import math
import re
import subprocess
import sys
from pathlib import Path

from generate_keyframes import require

RATE = 48000
HOP = 240  # 5 ms


def decode(path):
    cmd = ["ffmpeg", "-v", "error", "-nostdin", "-xerror", "-protocol_whitelist", "file", "-i", str(Path(path).resolve(strict=True)), "-map", "0:a:0",
           "-af", "aresample=48000:first_pts=0", "-ac", "1", "-ar", str(RATE), "-f", "s16le", "-"]
    done = subprocess.run(cmd, capture_output=True)
    require(done.returncode == 0, "FFmpeg could not decode an audio stream")
    samples = array.array("h")
    samples.frombytes(done.stdout[:len(done.stdout)//2*2])
    if sys.byteorder == "big":
        samples.byteswap()
    return samples


def onsets(samples, rise_db=9.0, floor_db=-42.0, gap=0.08):
    require(len(samples) >= HOP, "audio is too short")
    levels = []
    for i in range(0, len(samples)-HOP+1, HOP):
        block = samples[i:i+HOP]
        rms = math.sqrt(sum(v*v for v in block)/HOP)/32768
        levels.append(20*math.log10(max(rms, 1e-6)))
    found = []
    for i, level in enumerate(levels):
        before = levels[max(0, i-8):i] or [-120.0]
        if level >= floor_db and level-sum(before)/len(before) >= rise_db:
            at = i*HOP/RATE
            if not found or at-found[-1]["seconds"] >= gap:
                found.append(dict(seconds=round(at, 4), levelDb=round(level, 1)))
    return found


def compare(found, contact_frames, fps, early=1, late=2):
    """Offset of the nearest onset from each contact, in frames (positive = sound is late)."""
    require(math.isfinite(fps) and fps > 0 and contact_frames and all(f >= 0 for f in contact_frames), "give fps and at least one contact frame")
    rows = []
    for frame in contact_frames:
        if not found:
            rows.append(dict(frame=frame, offsetFrames=None, ok=False))
            continue
        nearest = min(found, key=lambda o: abs(o["seconds"]*fps-frame))
        offset = nearest["seconds"]*fps-frame
        rows.append(dict(frame=frame, offsetFrames=round(offset, 2), ok=-early <= offset <= late))
    return rows


def loudness(path):
    cmd = ["ffmpeg", "-nostats", "-nostdin", "-xerror", "-protocol_whitelist", "file", "-i", str(Path(path).resolve(strict=True)), "-map", "0:a:0",
           "-af", "ebur128=peak=true", "-f", "null", "-"]
    done = subprocess.run(cmd, capture_output=True, text=True, errors="replace")
    require(done.returncode == 0, "FFmpeg could not measure loudness")
    summary = done.stderr[done.stderr.rfind("Summary:"):]
    integrated = re.search(r"I:\s+(-?[\d.]+) LUFS", summary)
    peak = re.search(r"Peak:\s+(-?[\d.]+|-inf) dBFS", summary)
    return dict(integratedLufs=float(integrated.group(1)) if integrated else None,
                truePeakDbtp=None if not peak or peak.group(1) == "-inf" else float(peak.group(1)))


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("media")
    p.add_argument("--fps", type=float)
    p.add_argument("--contacts", type=int, nargs="*")
    p.add_argument("--rise-db", type=float, default=9.0)
    a = p.parse_args()
    try:
        found = onsets(decode(a.media), a.rise_db)
        out = dict(onsets=found, loudness=loudness(a.media))
        if a.contacts:
            require(a.fps, "--contacts needs --fps")
            out["contacts"] = compare(found, a.contacts, a.fps)
        print(json.dumps(out, indent=2))
    except (ValueError, OSError) as e:
        p.error(str(e))
