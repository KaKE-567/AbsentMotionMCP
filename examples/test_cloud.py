import http.client
import threading
import time
import unittest
from cloud import Gate, HTTPServer, READ, EDIT, rpc, send


class BridgeTest(unittest.TestCase):
    def setUp(self):
        self.calls = []
        server = self.server = HTTPServer(("127.0.0.1", 0), Gate)
        server.allowed = READ
        server.auth = b"Bearer temporary"
        server.until = time.monotonic() + 60

        def local(msg):
            self.calls.append(msg)
            return {"result": {"tools": [{"name": n} for n in ("project_info", "project_save", "layer_delete")]}}

        server.local = local
        threading.Thread(target=server.serve_forever, args=(0.01,), daemon=True).start()
        self.addCleanup(server.server_close)
        self.addCleanup(server.shutdown)

    def conn(self):
        return http.client.HTTPConnection(*self.server.server_address, timeout=3)

    def test_scope(self):
        result = send(self.conn(), rpc("list", {}), "temporary")
        self.assertEqual(result["result"]["tools"], [{"name": "project_info"}])
        send(self.conn(), rpc("project_info", {}), "temporary")
        self.server.allowed = READ | EDIT
        send(self.conn(), rpc("project_save", {}), "temporary")
        self.assertEqual(len(self.calls), 3)

    def test_deny(self):
        for name in ("project_save", "device_media_list", "layer_delete", "frame_preview", "project_open"):
            with self.assertRaisesRegex(ValueError, "HTTP 400"):
                send(self.conn(), rpc(name, {}), "temporary")
        with self.assertRaisesRegex(ValueError, "HTTP 400"):
            send(self.conn(), [rpc("project_save", {})], "temporary")
        for token in (None, "wrong"):
            with self.assertRaisesRegex(ValueError, "HTTP 401"):
                send(self.conn(), rpc("list", {}), token)
        self.server.until = 0
        with self.assertRaisesRegex(ValueError, "HTTP 403"):
            send(self.conn(), rpc("list", {}), "temporary")
        self.assertFalse(self.calls)


if __name__ == "__main__":
    unittest.main()
