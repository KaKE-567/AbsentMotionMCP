import argparse
import base64
import getpass
import http.client
import json
import os
from pathlib import Path
import tempfile
import urllib.parse

FPS = 30
END = 3999
EASE_OUT = "cubicBezier 0.16 1 0.3 1"
EASE_IN = "cubicBezier 0.7 0 0.95 0.5"
SETTLE = "cubicBezier 0.22 1 0.36 1"
PAPER = "#F3F0E7"
INK = "#101011"
RED = "#FF4F31"


class Motion:
    def __init__(self, url, token):
        self.url = urllib.parse.urlsplit(url)
        if self.url.scheme != "http" or not self.url.hostname or self.url.username or self.url.query:
            raise ValueError("Use the HTTP address in Connection details without a token in the URL")
        self.token = token
        self.seq = 0

    def rpc(self, method, params, notification=False):
        self.seq += 1
        body = {"jsonrpc": "2.0", "method": method, "params": params}
        if not notification:
            body["id"] = self.seq
        conn = http.client.HTTPConnection(self.url.hostname, self.url.port or 80, timeout=120)
        try:
            conn.request("POST", self.url.path or "/mcp", json.dumps(body).encode(), {
                "Authorization": "Bearer " + self.token, "Content-Type": "application/json",
                "Accept": "application/json, text/event-stream",
            })
            response = conn.getresponse()
            data = response.read()
            if response.status == 401:
                raise RuntimeError("Authentication failed. Check the current token in Connection details.")
            if response.status != 200 and not (notification and response.status == 202):
                raise RuntimeError(f"{method} returned HTTP {response.status}")
            if notification:
                return
            reply = json.loads(data)
            if reply.get("id") != self.seq or "error" in reply:
                raise RuntimeError(f"{method} failed: {reply.get('error', 'unexpected id')}")
            return reply["result"]
        finally:
            conn.close()

    def check(self):
        self.rpc("initialize", {"protocolVersion": "2025-06-18", "capabilities": {},
                                "clientInfo": {"name": "motion-check", "version": "1"}})
        self.rpc("notifications/initialized", {}, notification=True)
        tools = self.rpc("tools/list", {})["tools"]
        schemas = {t["name"]: t.get("inputSchema") for t in tools}
        for name, schema in schemas.items():
            if not isinstance(schema, dict) or schema.get("type") != "object":
                raise RuntimeError(f"{name} has no usable inputSchema. Install the updated MCP test APK.")
        for name, field in [("keyframes_batch", "tracks"), ("frame_preview", "timesMs"),
                            ("speed_curve", "keepDuration"), ("camera_move", "move"),
                            ("layer_fit", "mode"), ("layer_split_many", "timesMs"), ("history_step", "action")]:
            if field not in schemas.get(name, {}).get("properties", {}):
                raise RuntimeError(f"Missing {name}.{field}. Check the installed MCP build.")
        print(f"Connected. {len(tools)} tool schemas received.")

    def call(self, name, **args):
        result = self.rpc("tools/call", {"name": name, "arguments": args})
        blocks = result["content"]
        text = next(b["text"] for b in blocks if b["type"] == "text")
        if result.get("isError"):
            raise RuntimeError(f"{name} failed: {text}")
        summary = json.loads(text)
        if name == "frame_preview":
            images = [base64.b64decode(b["data"], validate=True) for b in blocks if b["type"] == "image"]
            times = summary["timesMs"]
            if len(images) != len(times) or not all(img.startswith(b"\x89PNG\r\n\x1a\n") for img in images):
                raise RuntimeError("Preview response is missing PNG frames")
            folder = Path(tempfile.mkdtemp(prefix="motion-frames-", dir="."))
            for i, (ms, data) in enumerate(zip(times, images)):
                (folder / f"{i:02d}-{ms:04d}ms.png").write_bytes(data)
            print("Preview frames:", folder.resolve())
        return summary


def demo(call):
    project = call("project_create", title="Hit Stop · Motion Study", width=1080, height=1920,
                   fps=FPS, bgColor=INK, open=True)["id"]

    def check_project():
        if call("project_info")["id"] != project:
            raise RuntimeError("The open project changed. Stopping the demo.")

    def text(word, x, y, size, color, face="Anton", weight=400):
        check_project()
        return call("text_add", text=word, size=size, color=color, x=x, y=y, align="center",
                    wrapWidth=1040, font=f"googlefonts?name={face}&weight={weight}", endMs=END)["layerId"]

    def shape(name, kind, x, y, w, h, color):
        check_project()
        return call("shape_add", label=name, shape=kind, x=x, y=y, width=w, height=h,
                    color=color, endMs=END)["layerId"]

    hit = text("HIT", 452, 686, 215, PAPER)
    stop = text("STOP", 540, 1250, 165, RED)
    dot = shape("Contact", ".circle", 901, 924, 156, 156, RED)
    rule = shape("Baseline", ".rect", 540, 1534, 880, 8, PAPER)
    label = text("MOTION STUDY   /   01", 333, 1622, 12, PAPER, "Space Mono", 700)
    rails = [shape(f"Echo {i+1}", ".rect", 901, 412 + 46*i, 154, 14, RED) for i in range(3)]
    tracks = []

    def track(layer, prop, *poses):
        keys = []
        for frame, value, *curve in poses:
            key = {"frame": frame, "value": value}
            if curve:
                key["easing"] = curve[0]
            keys.append(key)
        tracks.append({"layerId": layer, "property": prop, "keys": keys})

    track(hit, "location", (0, [-298, 686]), (11, [479, 686], EASE_OUT), (17, [452, 686], SETTLE),
          (29, [452, 686]), (30, [452, 657]), (33, [452, 657]), (45, [452, 686], SETTLE),
          (94, [452, 686]), (107, [1510, 686], EASE_IN))
    track(hit, "scale", (0, [1.21, 0.88]), (11, [0.95, 1.04], EASE_OUT), (17, 1, SETTLE))
    track(dot, "location", (0, [901, 159]), (9, [901, 159]), (30, [901, 924], EASE_IN),
          (33, [901, 924]), (41, [901, 732], EASE_OUT), (52, [901, 924], EASE_IN),
          (59, [901, 876], EASE_OUT), (65, [901, 924], EASE_IN), (84, [901, 924]), (99, [901, -110], EASE_IN))
    track(dot, "scale", (22, 1), (29, [0.72, 1.45], EASE_IN), (30, [1.28, 0.64]),
          (33, [1.28, 0.64]), (39, 1, SETTLE), (51, 1), (52, [1.11, 0.86]), (57, 1, SETTLE))
    track(stop, "location", (0, [540, 2150]), (20, [540, 2150]), (30, [540, 1218], EASE_IN),
          (33, [540, 1218]), (44, [540, 1250], SETTLE), (89, [540, 1250]), (102, [-540, 1250], EASE_IN))
    track(stop, "fillColor", (29, RED), (30, PAPER), (33, PAPER), (39, RED, EASE_OUT))
    for i, rail in enumerate(rails):
        track(rail, "scale", (13 + i*3, [0.001, 1]), (26 + i*3, [1, 1], EASE_OUT),
              (79 + i*3, [1, 1]), (87 + i*3, [0.001, 1], EASE_IN))
    track(rule, "scale", (27, [0.001, 1]), (48, [1, 1], SETTLE), (96, [1, 1]), (112, [0.001, 1], EASE_IN))
    track(label, "opacity", (37, 0), (52, 1, SETTLE), (95, 1), (109, 0, EASE_IN))
    check_project()
    call("keyframes_batch", tracks=tracks, dryRun=True)
    check_project()
    written = call("keyframes_batch", tracks=tracks, dryRun=False)
    if not written["changed"] or len(written["tracks"]) != len(tracks):
        raise RuntimeError("Motion was not applied")
    check_project()
    call("project_save")
    print(f"Saved project {project} with {len(tracks)} tracks. No video was exported.")
    check_project()
    call("frame_preview", timesMs=[(2*f + 1)*500 // FPS for f in (6, 18, 29, 30, 33, 41, 72, 100)])


def main():
    parser = argparse.ArgumentParser(description="Check the AbsentMotion MCP connection. Default is read-only.")
    parser.add_argument("--demo", action="store_true", help="Open and save a NEW demo project and write eight local PNG previews")
    args = parser.parse_args()
    token = os.environ.get("AM_MCP_TOKEN") or getpass.getpass("MCP token: ").strip()
    if not token:
        raise SystemExit("Missing MCP token")
    motion = Motion(os.environ.get("AM_MCP_URL", "http://127.0.0.1:8615/mcp"), token)
    motion.check()
    if args.demo:
        demo(motion.call)


if __name__ == "__main__":
    try:
        main()
    except (OSError, RuntimeError, ValueError, KeyError, http.client.HTTPException) as error:
        raise SystemExit(str(error)) from None
