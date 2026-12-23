import argparse
import getpass
import hmac
import http.client
from http.server import BaseHTTPRequestHandler, HTTPServer
import json
import re
import secrets
import subprocess
import sys
import time
import urllib.request
import threading

HOST = r"[a-z0-9][a-z0-9-]{0,62}\.trycloudflare\.com"
READ = set("project_info layers_list layer_info shapes_list effects_list animations_list transitions_list".split())
EDIT = set("""text_add text_update shape_add layer_update layer_fit layer_duplicate layer_reorder
layer_trim layer_blend layer_mask layer_color layer_parent keyframes_batch keyframes_set
effect_add effect_update animation_add camera_add camera_move playhead_set project_save""".split())


def rpc(name, args):
    body = {"jsonrpc": "2.0", "id": 1, "method": "tools/list" if name == "list" else "tools/call"}
    if name != "list":
        body["params"] = {"name": name, "arguments": args}
    return body


def send(conn, body, token=None):
    headers = {"Content-Type": "application/json", "Accept": "application/json, text/event-stream"}
    if token:
        headers["Authorization"] = "Bearer " + token
    try:
        conn.request("POST", "/mcp", json.dumps(body, allow_nan=False).encode(), headers)
        response = conn.getresponse()
        if response.status not in (200, 202):
            raise ValueError(f"HTTP {response.status}. Check host, token and server.")
        data = response.read(24 * 1024 * 1024 + 1)
        if len(data) > 24 * 1024 * 1024:
            raise ValueError("Response too large. Request fewer frames.")
        return json.loads(data) if data else None
    finally:
        conn.close()


def relay(msg, allowed, local):
    if not isinstance(msg, dict) or msg.get("jsonrpc") != "2.0":
        raise ValueError()
    method = msg.get("method")
    if method == "tools/call":
        params = msg.get("params")
        if not isinstance(params, dict) or params.get("name") not in allowed:
            raise ValueError()
        if not isinstance(params.get("arguments", {}), dict):
            raise ValueError()
    elif method not in ("initialize", "notifications/initialized", "ping", "tools/list"):
        raise ValueError()
    reply = local(msg)
    if method == "tools/list":
        tools = reply["result"]["tools"]
        reply["result"]["tools"] = [t for t in tools if t["name"] in allowed]
    return reply


class Gate(BaseHTTPRequestHandler):
    timeout = 10

    def log_message(self, *args):
        pass

    def do_POST(self):
        if self.path != "/mcp" or self.headers.get("Origin") or time.monotonic() >= self.server.until:
            return self.send_error(403)
        auth = self.headers.get("Authorization", "").encode("latin1")
        if not hmac.compare_digest(auth, self.server.auth):
            return self.send_error(401)
        try:
            if self.headers.get_content_type() != "application/json" or "Transfer-Encoding" in self.headers:
                raise ValueError()
            length = int(self.headers.get("Content-Length", "0"))
            if not 0 < length <= 1048576:
                raise ValueError()
            msg = json.loads(self.rfile.read(length).decode())
            if time.monotonic() >= self.server.until:
                return self.send_error(403)
            result = relay(msg, self.server.allowed, self.server.local)
            data = json.dumps(result).encode() if result is not None else b""
        except (ValueError, TypeError, RecursionError, KeyError):
            return self.send_error(400, "Invalid or disabled request. Check local MCP authentication.")
        except (OSError, http.client.HTTPException):
            return self.send_error(502, "Check AbsentMotion on the phone")
        self.send_response(200 if data else 202)
        self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)


def phone(args):
    if not sys.stdin.isatty() or not sys.stdout.isatty():
        raise ValueError("Run interactively in Termux.")
    token = getpass.getpass("Local AbsentMotion token (hidden): ").strip()
    if not token:
        raise ValueError("A token is required.")

    def local(msg):
        return send(http.client.HTTPConnection("127.0.0.1", args.port, timeout=65), msg, token)

    try:
        send(http.client.HTTPConnection("127.0.0.1", args.port, timeout=5), rpc("list", {}))
    except ValueError as exc:
        if not str(exc).startswith("HTTP 401."):
            raise
    else:
        raise ValueError("Editor accepts unauthenticated requests. Set a token first.")
    names = {t["name"] for t in local(rpc("list", {}))["result"]["tools"]}
    if "project_info" not in names:
        raise ValueError("Missing project_info")
    allowed = READ.copy()
    if args.edit:
        allowed.update(EDIT)
    if args.preview:
        allowed.add("frame_preview")
    print("Cloudflare and the remote agent can process requested project data.")
    print("Allowed for 30 minutes:", ", ".join(sorted(names & allowed)))
    if args.edit:
        print("Edits and saves apply to whichever project is open. Keep a disposable copy open.")
    if input("Type START to open a temporary bridge: ") != "START":
        return
    secret = secrets.token_urlsafe(32)
    with HTTPServer(("127.0.0.1", 0), Gate) as server:
        server.timeout = 1
        server.allowed = allowed & names
        server.auth = ("Bearer " + secret).encode()
        server.local = local
        server.until = time.monotonic() + 1800
        url = "http://127.0.0.1:" + str(server.server_port)
        cmd = ["cloudflared", "tunnel", "--url", url]
        with subprocess.Popen(cmd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                              text=True, errors="replace") as child:
            try:
                for line in child.stdout:
                    found = re.search(r"https://(" + HOST + r")\b", line)
                    if found:
                        print("Exact network secret host:", found[1])
                        print("Temporary Bearer value (keep private):", secret)
                        print("Ctrl+C stops access. Delete the network secret afterwards.")
                        break
                else:
                    raise ValueError("No temporary URL. Check cloudflared, its configuration and connectivity.")
                def drain():
                    for _ in child.stdout:
                        pass

                threading.Thread(target=drain, daemon=True).start()
                while child.poll() is None and time.monotonic() < server.until:
                    server.handle_request()
                print("Session ended.")
            finally:
                if child.poll() is None:
                    child.terminate()
                    try:
                        child.wait(timeout=4)
                    except subprocess.TimeoutExpired:
                        child.kill()


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


def main():
    parser = argparse.ArgumentParser()
    sub = parser.add_subparsers(dest="mode", required=True)
    start = sub.add_parser("phone")
    start.add_argument("--port", type=int, default=8615)
    start.add_argument("--edit", action="store_true")
    start.add_argument("--preview", action="store_true")
    remote = sub.add_parser("remote")
    remote.add_argument("host")
    remote.add_argument("tool", nargs="?", default="list")
    remote.add_argument("arguments", nargs="?", default="{}")
    args = parser.parse_args()
    if args.mode == "phone":
        return phone(args)
    import os
    hosted = os.getenv("AM_HOSTED_HOST", "")
    is_hosted = args.host == hosted and re.fullmatch(r"[a-z0-9][a-z0-9-]{0,62}\.onrender\.com", hosted)
    if not is_hosted and not re.fullmatch(HOST, args.host) and not re.fullmatch(r"[a-z0-9][a-z0-9-]{0,62}\.(?:app\.)?lhr\.life", args.host):
        raise ValueError("Use the exact configured hostname without a scheme or path.")
    data = json.dumps(rpc(args.tool, json.loads(args.arguments)), allow_nan=False).encode()
    request = urllib.request.Request("https://" + args.host + "/mcp", data,
                                     {"Content-Type": "application/json", "Accept": "application/json"})
    opener = urllib.request.build_opener(NoRedirect)
    with opener.open(request, timeout=85) as response:
        result = json.load(response)
    print(json.dumps(result, ensure_ascii=False))
    if "error" in result or result.get("result", {}).get("isError"):
        sys.exit(1)


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        print("Stopped")
    except (OSError, ValueError, KeyError, http.client.HTTPException) as exc:
        sys.exit(str(exc))
