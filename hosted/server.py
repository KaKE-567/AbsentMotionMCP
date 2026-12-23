"""Single-device, single-worker MCP relay. Never persist commands or replay edits."""
import asyncio
import hmac
import json
import os
import secrets

from aiohttp import WSMsgType, web

LIMIT = 1048576
MAX_REPLY = 12 * LIMIT


def create_app(device, agent, timeout=75):
    if min(len(device), len(agent)) < 32 or device == agent:
        raise ValueError("Set two independent random secrets of at least 32 characters")
    app = web.Application(client_max_size=LIMIT + 1)
    phone = None
    pending = {}

    def auth(request, key):
        if "Origin" in request.headers or request.query_string or not hmac.compare_digest(
            request.headers.get("Authorization", "").encode(), ("Bearer " + key).encode()
        ):
            raise web.HTTPUnauthorized()

    async def health(request):
        return web.json_response({"ok": True})

    async def connect(request):
        nonlocal phone
        auth(request, device)
        if phone is not None:
            raise web.HTTPConflict()
        socket = web.WebSocketResponse(max_msg_size=MAX_REPLY, heartbeat=25, compress=False)
        phone = socket
        try:
            await socket.prepare(request)
            async for msg in socket:
                if msg.type != WSMsgType.TEXT:
                    break
                try:
                    packet = json.loads(msg.data)
                    ticket = packet["ticket"]
                    response = packet["response"]
                    if not isinstance(response, dict) or response.get("jsonrpc") != "2.0":
                        break
                    future = pending.get(ticket)
                    if future and not future.done():
                        future.set_result(response)
                except (KeyError, ValueError, TypeError, RecursionError):
                    break
        finally:
            phone = None
            for f in pending.values():
                if not f.done():
                    f.set_result(None)
        return socket

    async def mcp(request):
        auth(request, agent)
        if request.content_type != "application/json":
            raise web.HTTPUnsupportedMediaType()
        raw = await request.read()
        if len(raw) > LIMIT:
            raise web.HTTPRequestEntityTooLarge(max_size=LIMIT, actual_size=len(raw))
        try:
            rpc = json.loads(raw.decode())
        except (ValueError, RecursionError):
            raise web.HTTPBadRequest()
        if not isinstance(rpc, dict) or rpc.get("jsonrpc") != "2.0" or rpc.get("method") not in (
            "initialize", "notifications/initialized", "ping", "tools/list", "tools/call"
        ):
            raise web.HTTPBadRequest()
        socket = phone
        if socket is None or not socket.prepared or socket.closed:
            raise web.HTTPServiceUnavailable(text="Phone offline")
        if pending:
            raise web.HTTPTooManyRequests(text="One call at a time")
        ticket = secrets.token_hex(16)
        f = pending[ticket] = asyncio.get_running_loop().create_future()
        try:
            async with asyncio.timeout(timeout):
                await socket.send_json({"ticket": ticket, "request": rpc})
                if rpc["method"] == "notifications/initialized":
                    return web.Response(status=202)
                reply = await f
                if reply is None or reply.get("id") != rpc.get("id"):
                    raise web.HTTPBadGateway(text="Connection lost or response mismatch. Check project before retrying.")
                return web.json_response(reply, headers={"Cache-Control": "no-store"})
        except TimeoutError:
            raise web.HTTPGatewayTimeout(text="Outcome unknown. Check project before retrying.")
        except (ConnectionError, RuntimeError):
            raise web.HTTPBadGateway(text="Device disconnected. Check project before retrying.")
        finally:
            pending.pop(ticket, None)

    app.router.add_get("/health", health)
    app.router.add_get("/device", connect)
    app.router.add_post("/mcp", mcp)
    return app


if __name__ == "__main__":
    web.run_app(create_app(os.environ["DEVICE_KEY"], os.environ["MCP_KEY"]),
                host="0.0.0.0", port=int(os.getenv("PORT", "10000")), access_log=None)
