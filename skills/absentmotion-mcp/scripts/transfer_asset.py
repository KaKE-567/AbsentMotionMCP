import argparse
import base64
import hashlib
import json
from pathlib import Path
import re
import urllib.request

CHUNK = 512 * 1024
EXTENSIONS = set("png jpg jpeg webp wav mp3 m4a aac ogg flac ttf otf".split())


def transfer(call, path):
    path = Path(path)
    ext = path.suffix[1:].lower()
    if ext not in EXTENSIONS or not path.is_file():
        raise ValueError("Expected a supported image, audio or font file")
    size = path.stat().st_size
    if not 12 <= size <= 64 * 1024 * 1024:
        raise ValueError("Expected 12 bytes to 64 MiB")
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for data in iter(lambda: source.read(CHUNK), b""):
            digest.update(data)
        key = digest.hexdigest() + "." + ext
        offset = 0
        while offset < size:
            source.seek(offset)
            block = source.read(min(CHUNK, size - offset))
            if not block:
                raise ValueError("File changed during transfer")
            result = call("asset_upload", dict(assetId=key, size=size, offset=offset,
                          data=base64.b64encode(block).decode("ascii")))
            end = result.get("nextOffset")
            if (result.get("assetId") != key or type(end) is not int or not offset + len(block) <= end <= size
                    or result.get("ready") is not (end == size)):
                raise ValueError("Inconsistent phone acknowledgement")
            offset = end
    return result


def place(call, key, project, start=0, duration=None, label=None):
    if not project or call("project_info", {}).get("id") != project:
        raise ValueError("Wrong project. The staged file has not been imported.")
    args = dict(assetId=key, startMs=start)
    if duration is not None:
        args["durationMs"] = duration
    if label:
        args["label"] = label
    return call("asset_import", args)


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args):
        raise ValueError("Unexpected redirect")


def antigravity(host):
    if not re.fullmatch(r"[a-z0-9][a-z0-9-]{0,62}\.trycloudflare\.com", host):
        raise ValueError("Use the exact Cloud Mode hostname without a URL or token")
    opener = urllib.request.build_opener(NoRedirect)
    def call(name, arguments):
        data = json.dumps(dict(jsonrpc="2.0", id=1, method="tools/call",
                               params=dict(name=name, arguments=arguments))).encode()
        req = urllib.request.Request("https://" + host + "/mcp", data,
            {"Content-Type":"application/json", "Accept":"application/json, text/event-stream"})
        with opener.open(req, timeout=85) as response:
            message = json.loads(response.read(2 * 1024 * 1024))
        if "error" in message:
            raise ValueError(message["error"].get("message","MCP error"))
        result = message["result"]
        raw = result["content"][0]["text"]
        if result.get("isError"):
            raise ValueError(raw[:256])
        return json.loads(raw)
    return call


if __name__ == "__main__":
    p = argparse.ArgumentParser(description="Stage a file over Antigravity's host-scoped Bearer network secret")
    p.add_argument("host")
    p.add_argument("file", type=Path)
    p.add_argument("--project", help="Also import once into this open project. Omit to stage only.")
    p.add_argument("--start", type=int, default=0)
    p.add_argument("--duration", type=int, help="Image duration in ms")
    args = p.parse_args()
    try:
        call = antigravity(args.host)
        reply = transfer(call, args.file)
        print(json.dumps(reply), flush=True)
        if args.project:
            print(json.dumps(place(call, reply["assetId"], args.project, args.start, args.duration, args.file.stem[:80])))
    except (ValueError, OSError, KeyError, IndexError, TypeError) as err:
        p.error(str(err))
