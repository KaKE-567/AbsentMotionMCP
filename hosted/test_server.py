import asyncio
import unittest
from aiohttp.test_utils import AioHTTPTestCase
from aiohttp import WSServerHandshakeError
from server import create_app

device, agent = "d"*40, "a"*40
auth = lambda key: {"Authorization": "Bearer "+key}
rpc = {"jsonrpc":"2.0", "method":"tools/list", "id":1}


class TestRelay(AioHTTPTestCase):
    async def get_application(self):
        return create_app(device, agent, timeout=0.5)

    async def post(self, key=agent, body=rpc):
        return await self.client.post("/mcp", json=body, headers=auth(key))

    async def phone(self):
        return await self.client.ws_connect("/device", headers=auth(device))

    async def test_health_and_offline(self):
        self.assertEqual((await self.client.get("/health")).status, 200)
        self.assertEqual((await self.post()).status, 503)

    async def test_keys(self):
        self.assertEqual((await self.post(device)).status, 401)
        with self.assertRaises(WSServerHandshakeError) as e:
            await self.client.ws_connect("/device", headers=auth(agent))
        self.assertEqual(e.exception.status, 401)

    async def test_forward(self):
        ws = await self.phone()
        task = asyncio.create_task(self.post())
        pkt = await ws.receive_json(timeout=2)
        self.assertEqual(pkt["request"], rpc)
        self.assertEqual((await self.post()).status, 429)
        reply = {"jsonrpc":"2.0","id":1,"result":{"tools":[]}}
        await ws.send_json({"ticket":pkt["ticket"],"response":reply})
        self.assertEqual(await (await task).json(), reply)
        await ws.close()

    async def test_disconnect_and_reconnect(self):
        ws = await self.phone()
        task = asyncio.create_task(self.post(body=dict(rpc,method="tools/call",params={"name":"synthetic"})))
        await ws.receive_json(timeout=2)
        await ws.close()
        self.assertEqual((await task).status, 502)
        ws = await self.phone()
        with self.assertRaises(TimeoutError):
            await ws.receive_json(timeout=0.1)
        await ws.close()

    async def test_timeout(self):
        ws = await self.phone()
        self.assertEqual((await self.post()).status, 504)
        await ws.close()

    async def test_duplicate(self):
        ws = await self.phone()
        with self.assertRaises(WSServerHandshakeError) as e:
            await self.phone()
        self.assertEqual(e.exception.status,409)
        await ws.close()

    async def test_invalid(self):
        self.assertEqual((await self.post(body=[])).status,400)
        self.assertEqual((await self.post(body=dict(rpc,method="unknown"))).status,400)
        with self.assertRaises(ValueError):
            create_app(device,device)
