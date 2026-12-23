DESCRIPTION = """Inspect specific decoded frames without retiming or stretching a local edit."""
import argparse
import json
from pathlib import Path
import subprocess


def strip(video, output, frames, columns=4):
    if not 2 <= len(frames) <= 24 or any(type(n) is not int or n < 0 for n in frames):
        raise ValueError("Choose 2 to 24 nonnegative integer frame indices")
    if frames != sorted(set(frames)) or not 1 <= columns <= 6:
        raise ValueError("Use increasing unique indices and 1 to 6 columns")
    if output.suffix.lower() != ".png":
        raise ValueError("Output must end in .png")
    columns = min(columns, len(frames))
    rows = (len(frames) + columns - 1) // columns
    ff = ["ffmpeg", "-nostdin", "-v", "error", "-xerror"]
    size = "320:320"
    match = "+".join(f"eq(n\\,{n})" for n in frames)
    vf = (f"select={match},scale={size}:force_original_aspect_ratio=decrease:flags=area,"
          f"pad={size}:(ow-iw)/2:(oh-ih)/2:color=0x292929,setsar=1,format=rgb24")
    data = subprocess.run(ff + ["-protocol_whitelist", "file", "-f", "mov", "-i",
        str(video.resolve(strict=True)), "-map", "0:v:0", "-vf", vf, "-vsync", "0",
        "-frames:v", str(len(frames)), "-f", "rawvideo", "-"], check=True, stdout=subprocess.PIPE).stdout
    if len(data) != 320 * 320 * 3 * len(frames):
        raise ValueError("Missing requested frames. Check the final decoded index")
    image = subprocess.run(ff + ["-f", "rawvideo", "-pix_fmt", "rgb24", "-s", "320x320",
        "-i", "-", "-vf", f"tile={columns}x{rows}:padding=3", "-frames:v", "1",
        "-c:v", "png", "-f", "image2pipe", "-"], input=data, check=True, stdout=subprocess.PIPE).stdout
    if not image.startswith(b"\x89PNG\r\n\x1a\n"):
        raise ValueError("No PNG received")
    with output.open("xb") as f:
        f.write(image)
    return {"png": str(output), "decodedFramesByRow": [frames[i:i+columns] for i in range(0,len(frames),columns)]}


if __name__ == "__main__":
    p = argparse.ArgumentParser(description=DESCRIPTION)
    p.add_argument("video", type=Path)
    p.add_argument("output", type=Path)
    p.add_argument("frames", type=int, nargs="+")
    p.add_argument("--columns", type=int, default=4)
    a = p.parse_args()
    try:
        print(json.dumps(strip(a.video, a.output, a.frames, a.columns)))
    except (OSError, subprocess.CalledProcessError, ValueError) as e:
        p.error(str(e))
