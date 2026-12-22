"""Render original mono PCM sound cues at frame offsets. Standard library only."""
import argparse
from array import array
import json
import math
from pathlib import Path
import random
import sys
import wave

RATE = 48000
# seconds, attack, exponential decay, partial frequency ratios
VOICES = {
    "tap": (.105, .001, 46, (1, 2.71)),
    "bell": (1.65, .006, 3.3, (1, 2, 3.01)),
    "pad": (3.8, .32, .57, (1, 1.004, 2)),
    "hit": (.58, .003, 9, (1, 2)),
    "sweep": (.45, .31, 1, ()),
}


def render(plan, dest):
    fps, frames = plan["fps"], plan["frames"]
    if not 1 <= fps <= 240 or type(frames) is not int or not 0 < frames <= fps * 120:
        raise ValueError("Use 1–240 fps and up to 120 seconds")
    size = round(frames * RATE / fps)
    mix = array("f", [0]) * size
    rng = random.Random(121)
    for frame, voice, hz, gain in plan["cues"]:
        if (type(frame) is not int or not 0 <= frame < frames or voice not in VOICES
                or not 30 <= hz <= 4000 or not 0 < gain <= 1):
            raise ValueError("Invalid cue at frame " + str(frame))
        seconds, attack, decay, ratios = VOICES[voice]
        start = round(frame * RATE / fps)
        count = min(round(seconds * RATE), size - start)
        noise = 0.
        for i in range(count):
            t = i / RATE
            phase = math.tau * hz * t
            if voice == "hit":
                phase += 14 * (1 - math.exp(-44 * t))
            if voice == "sweep":
                noise += (rng.uniform(-1, 1) - noise) * min(.95, hz / RATE * (1 + 20*t))
                sample = noise * math.sin(math.pi * t / seconds) ** 2
            else:
                sample = sum(math.sin(phase * r) / (j + 1) ** 2 for j, r in enumerate(ratios))
            env = min(1, t / attack, (count - i - 1) / (RATE * .06))
            mix[start + i] += gain * sample * env * math.exp(-decay * t)
    peak = max(map(abs, mix))
    if peak == 0:
        raise ValueError("No audible cues")
    pcm = array("h", (round(x * 29000 / max(1, peak)) for x in mix))
    if sys.byteorder != "little":
        pcm.byteswap()
    with open(dest, "xb") as stream, wave.open(stream, "wb") as out:
        out.setparams((1, 2, RATE, size, "NONE", "NONE"))
        out.writeframes(pcm.tobytes())


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("plan", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    render(json.loads(args.plan.read_text(encoding="utf8")), args.output)
