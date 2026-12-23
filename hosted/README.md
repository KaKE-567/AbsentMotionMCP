# Hosted AbsentMotion relay

Deploy render.yaml from the hosted-mcp branch using Render's New > Blueprint. Check the Free plan before confirming. Use one service instance and one worker. Verify GET /health returns {"ok": true}. That check covers only the server.

Use the generated MCP_KEY as a Bearer network secret in Antigravity scoped to the exact assigned hostname. Set AM_HOSTED_HOST to that hostname without scheme or path in the helper environment. Use examples/cloud.py from this branch. Run python3 examples/cloud.py remote HOST list with the assigned hostname in place of HOST. With no device attached expect HTTP 503. Keep DEVICE_KEY only in Render and the paired phone. Never send either key in chat or commit it. The hosting service handles plaintext project data inside the process.

Build 12 has no hosted adapter. A future phone client must open wss://HOST/device with Authorization Bearer DEVICE_KEY, answer WebSocket pings and reconnect after sleep. For each {"ticket":"...","request":RPC} dispatch RPC once to the local cloud-scoped editor with its private local credential and return {"ticket":"...","response":RESULT}. Preserve JSON-RPC IDs. Do not forward the remote key to the local editor. Stop must revoke the session and close the socket. Keep editing permissions off by default. Never replay an edit after a timeout or disconnect.

This is an HTTP bridge for the existing Antigravity helper, with a single in-flight RPC, 1 MiB requests and 12 MiB WebSocket replies. It has no persistent project storage or offline editing. Run python -m unittest -v from hosted with Python 3.12 and requirements installed.
