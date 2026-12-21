import argparse
import json
from pathlib import Path
import subprocess


def review(frames, rate=5, minimum=1.0):
    spans = []
    previous = None
    start = None
    count = 0
    for index, frame in enumerate(frames):
        if not frame or previous is not None and len(frame) != len(previous):
            raise ValueError("Incomplete frame")
        if previous is not None:
            fraction = sum(abs(a-b) >= 12 for a, b in zip(previous, frame)) / len(frame)
            if fraction < 0.05:
                if start is None:
                    start = index - 1
            elif start is not None:
                if index - 1 - start >= minimum * rate:
                    spans.append([start / rate, (index - 1) / rate])
                start = None
        count += 1
        previous = frame
    if count < 2:
        raise ValueError("Need at least two samples")
    if start is not None and count - 1 - start >= minimum * rate:
        spans.append([start / rate, (count - 1) / rate])
    return {"sampleCount": count, "sampleFps": rate, "lowChangeSeconds": spans}


def decode(path):
    args = ["ffmpeg", "-nostdin", "-v", "error", "-xerror", "-protocol_whitelist", "file",
            "-f", "mov", "-i", str(path.resolve(strict=True)), "-map", "0:v:0",
            "-vf", "fps=5,scale=96:96:flags=area,format=gray", "-f", "rawvideo", "-"]
    with subprocess.Popen(args, stdout=subprocess.PIPE) as process:
        while True:
            frame = process.stdout.read(96 * 96)
            if not frame:
                break
            if len(frame) != 96 * 96:
                process.kill()
                raise ValueError("Truncated frame")
            yield frame
        if process.wait():
            raise ValueError("FFmpeg could not decode this local video")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="Flag long low-change intervals in a local MP4 or MOV")
    parser.add_argument("video", type=Path)
    try:
        print(json.dumps(review(decode(parser.parse_args().video)), indent=2))
    except (OSError, ValueError) as error:
        parser.error(str(error))
