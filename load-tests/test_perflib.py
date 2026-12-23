"""Unit tests for perflib. Run: python3 -m unittest discover -s load-tests -p 'test_*.py'"""
import socket
import struct
import tempfile
import threading
import unittest
from pathlib import Path

import perflib
import sessions


class Statistics(unittest.TestCase):
    def test_nearest_rank_percentiles(self):
        values = list(range(1, 101))             # 1..100
        self.assertEqual(perflib.percentile(values, 50), 50)
        self.assertEqual(perflib.percentile(values, 95), 95)
        self.assertEqual(perflib.percentile(values, 99), 99)
        self.assertEqual(perflib.percentile(values, 100), 100)
        self.assertEqual(perflib.percentile([7], 99), 7)
        self.assertIsNone(perflib.percentile([], 50))

    def test_percentile_does_not_depend_on_order(self):
        self.assertEqual(perflib.percentile([5, 1, 4, 2, 3], 60), 3)

    def test_summary(self):
        s = perflib.summary([1.0, 2.0, 3.0, 4.0])
        self.assertEqual((s["n"], s["min"], s["p50"], s["max"], s["mean"]), (4, 1.0, 2.0, 4.0, 2.5))
        self.assertEqual(perflib.summary([]), {"n": 0})


class Prometheus(unittest.TestCase):
    TEXT_BEFORE = """# HELP http_server_requests_seconds
http_server_requests_seconds_bucket{method="GET",status="200",le="0.1"} 10.0
http_server_requests_seconds_bucket{method="GET",status="200",le="0.2"} 12.0
http_server_requests_seconds_bucket{method="GET",status="200",le="0.4"} 12.0
http_server_requests_seconds_bucket{method="GET",status="200",le="1.0"} 12.0
http_server_requests_seconds_bucket{method="GET",status="200",le="2.0"} 12.0
http_server_requests_seconds_count{method="GET",status="200"} 12.0
http_server_requests_seconds_sum{method="GET",status="200"} 0.6
http_server_requests_seconds_count{method="GET",status="429"} 3.0
http_server_requests_seconds_sum{method="GET",status="429"} 0.03
"""
    TEXT_AFTER = TEXT_BEFORE.replace('le="0.1"} 10.0', 'le="0.1"} 100.0') \
        .replace('le="0.2"} 12.0', 'le="0.2"} 111.0').replace('le="0.4"} 12.0', 'le="0.4"} 112.0') \
        .replace('le="1.0"} 12.0', 'le="1.0"} 112.0').replace('le="2.0"} 12.0', 'le="2.0"} 112.0') \
        .replace('_count{method="GET",status="200"} 12.0', '_count{method="GET",status="200"} 112.0') \
        .replace('_sum{method="GET",status="200"} 0.6', '_sum{method="GET",status="200"} 2.6')

    def test_parse_and_sum_with_labels(self):
        samples = perflib.parse_prometheus(self.TEXT_BEFORE)
        self.assertEqual(perflib.total(samples, "http_server_requests_seconds_count"), 15.0)
        self.assertEqual(perflib.total(samples, "http_server_requests_seconds_count", status="429"), 3.0)

    def test_http_delta(self):
        before = perflib.parse_prometheus(self.TEXT_BEFORE)
        after = perflib.parse_prometheus(self.TEXT_AFTER)
        delta = perflib.http_delta(before, after, status="200")
        self.assertEqual(delta["count"], 100)
        self.assertEqual(delta["meanMs"], 20.0)          # 2.0 s for 100 requests
        self.assertEqual(delta["under100ms"], 0.9)
        self.assertEqual(delta["under200ms"], 0.99)
        self.assertEqual(delta["under400ms"], 1.0)

    def test_match_filter(self):
        samples = perflib.parse_prometheus(self.TEXT_BEFORE)
        self.assertEqual(perflib.total(samples, "http_server_requests_seconds_count",
                                       match=lambda labels: labels["status"] != "429"), 12.0)

    def test_labels_with_escaped_quotes(self):
        samples = perflib.parse_prometheus('m{a="x\\"y",b="z"} 2\n')
        self.assertEqual(samples[0][1]["b"], "z")


class Events(unittest.TestCase):
    def test_server_sent_events(self):
        lines = [b"event: text\n", b'data: {"text":"Hi"}\n', b"\n", b": comment\n",
                 b"event:done\n", b"data:{\"left\":3}\n", b"\n"]
        self.assertEqual(list(perflib.sse_events(lines)),
                         [("text", '{"text":"Hi"}'), ("done", '{"left":3}')])

    def test_multiline_data_and_default_event(self):
        self.assertEqual(list(perflib.sse_events([b"data: a\r\n", b"data: b\r\n", b"\r\n"])),
                         [("message", "a\nb")])


class Cookie(unittest.TestCase):
    def test_reads_the_file_that_api_sh_writes(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "session-cookie"
            path.write_text('cookie = "RJSESSION=abc123; XSRF-TOKEN=dev"\n')
            self.assertEqual(perflib.load_cookie(path), "RJSESSION=abc123; XSRF-TOKEN=dev")

    def test_missing_cookie_explains_what_to_do(self):
        with self.assertRaises(SystemExit) as error:
            perflib.load_cookie(Path("/nonexistent/session-cookie"))
        self.assertIn("dev/api.sh login", str(error.exception))


class WebSocketFrames(unittest.TestCase):
    def test_accept_key_from_rfc_6455(self):
        self.assertEqual(perflib.accept_key("dGhlIHNhbXBsZSBub25jZQ=="), "s3pPLMBiTxaQ9kYGzzhZRbK+xOo=")

    def test_mask_is_its_own_inverse(self):
        key, data = b"\x01\x02\x03\x04", b"hello world"
        self.assertEqual(perflib.mask(perflib.mask(data, key), key), data)

    def test_client_frames_are_masked_and_server_frames_are_read(self):
        client_side, server_side = socket.socketpair()
        ws = perflib.WebSocket(None, sock=client_side)
        ws.send(b"\x01\x00\x01a", 0x2)
        head = server_side.recv(2)
        self.assertEqual(head[0], 0x82)                   # final binary frame
        self.assertEqual(head[1], 0x80 | 4)               # masked, 4 bytes
        key = server_side.recv(4)
        self.assertEqual(perflib.mask(server_side.recv(4), key), b"\x01\x00\x01a")

        long_text = "x" * 300                              # needs the 16-bit length
        server_side.sendall(perflib.encode_frame(long_text.encode(), 0x1))
        self.assertEqual(ws.recv(), (0x1, long_text.encode()))

        # a fragmented message, with a ping in between that the client must answer
        server_side.sendall(bytes([0x02, 2]) + b"ab")      # binary, not final
        server_side.sendall(bytes([0x89, 1]) + b"p")       # ping
        server_side.sendall(bytes([0x80, 1]) + b"c")       # continuation, final
        self.assertEqual(ws.recv(), (0x2, b"abc"))
        pong = server_side.recv(2)
        self.assertEqual(pong[0], 0x8A)
        ws.close()
        server_side.close()

    def test_a_timeout_in_the_middle_of_a_frame_loses_nothing(self):
        client_side, server_side = socket.socketpair()
        ws = perflib.WebSocket(None, sock=client_side)
        ws.settimeout(0.2)
        frame = perflib.encode_frame(b"\x01\x00\x01hello", 0x2)
        server_side.sendall(frame[:3])                     # header and one byte of the payload
        with self.assertRaises(TimeoutError):
            ws.recv()
        server_side.sendall(frame[3:])
        self.assertEqual(ws.recv(), (0x2, b"\x01\x00\x01hello"))
        server_side.close()
        client_side.close()

    def test_close_frame_raises(self):
        client_side, server_side = socket.socketpair()
        ws = perflib.WebSocket(None, sock=client_side)
        server_side.sendall(perflib.encode_frame(struct.pack("!H", 4401) + b"ticket", 0x8))
        with self.assertRaises(perflib.WsClosed) as error:
            ws.recv()
        self.assertIn("4401", str(error.exception))
        server_side.close()
        client_side.close()


class OpenLoad(unittest.TestCase):
    def test_keeps_the_rate_and_measures_from_the_planned_time(self):
        import http.server

        class Slow(http.server.BaseHTTPRequestHandler):
            protocol_version = "HTTP/1.1"

            def do_GET(self):
                body = b"{}"
                self.send_response(200)
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                self.wfile.write(body)

            def log_message(self, *args):
                pass

        server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Slow)
        threading.Thread(target=server.serve_forever, daemon=True).start()
        try:
            records = perflib.open_load("/x", rate=50, seconds=1, cookie="",
                                        base=f"http://127.0.0.1:{server.server_port}")
        finally:
            server.shutdown()                             # stops serve_forever
            server.server_close()                         # closes the listening socket
        self.assertEqual(len(records), 50)
        self.assertTrue(all(r["status"] == 200 for r in records))
        planned = [r["planned"] for r in records]
        self.assertAlmostEqual(planned[-1] - planned[0], 49 / 50, places=3)


class TerminalText(unittest.TestCase):
    """The echo test must not mistake tmux's control sequences (some contain lowercase letters) for an echo."""

    def test_control_sequences_are_removed(self):
        import p3_terminal
        frame = lambda data: bytes([2, 0, 1]) + data
        self.assertEqual(p3_terminal.text_of(frame(b"\x1b[?25l\x1b[24;5Ha\x1b[?25h")), b"a")
        self.assertEqual(p3_terminal.text_of(frame(b"\x1b]0;bash: ~/app\x07\x1b(B\x1b[mx")), b"x")
        self.assertEqual(p3_terminal.text_of(frame(b"\x08\x1b[K")), b"\x08")
        self.assertNotIn(b"l", p3_terminal.text_of(frame(b"\x1b[?25l")))
        self.assertNotIn(b"h", p3_terminal.text_of(frame(b"\x1b[?1049h\x1b[?25h")))


class CapacityReport(unittest.TestCase):
    """p2_capacity reads Gatling's HTML report and the gateway's breaker counters."""

    ROW = ('<tr id="{id}" data-parent="{parent}">\n  <td class="total col-1"><span class="ellipsed-name">{name}</span>'
           '</td>\n' + "".join(f'  <td class="value total col-{c}">{{c{c}}}</td>\n' for c in range(2, 15)) + '</tr>')

    def row(self, id, parent, name, count, ko, p95):
        ok = int(str(count).replace(",", "")) - ko                  # Gatling writes 6,000 with a comma
        values = {f"c{c}": v for c, v in zip(range(2, 15), [count, ok, ko, 0, 1, 3, 9, 12, p95, 40, 90, 10, 5])}
        return self.ROW.format(id=id, parent=parent, name=name, **values)

    def test_parse_report_reads_groups_and_requests(self):
        import p2_capacity
        html = "<table>" + "".join([
            self.row("group_settle-1", "ROOT", "settle", 150, 7, 30),
            self.row("req_settle---settle-2", "group_settle-1", "settle catalog", 150, 7, 30),
            self.row("group_measure-3", "ROOT", "measure", "6,000", 2, 21),
            self.row("req_measure---catal-4", "group_measure-3", "catalog", "6,000", 2, 21),
        ]) + "</table>"
        with tempfile.TemporaryDirectory() as folder:
            Path(folder, "index.html").write_text(html)
            measure, requests, settle = p2_capacity.parse_report(Path(folder), 60)
        self.assertEqual((measure["count"], measure["ko"], measure["p95Ms"], measure["rps"]), (6000, 2, 21.0, 100.0))
        self.assertEqual(list(requests), ["catalog"])
        self.assertEqual((settle["count"], settle["ko"]), (150, 7))

    def test_breaker_delta_counts_calls_between_scrapes(self):
        import p2_capacity
        name = "resilience4j_circuitbreaker_calls_seconds_count"
        refused = "resilience4j_circuitbreaker_not_permitted_calls_total"
        before = [(name, {"name": "identity-service", "kind": "failed"}, 1.0),
                  (name, {"name": "identity-service", "kind": "successful"}, 10.0),
                  (refused, {"name": "identity-service", "kind": "not_permitted"}, 0.0)]
        after = [(name, {"name": "identity-service", "kind": "failed"}, 6.0),
                 (name, {"name": "identity-service", "kind": "successful"}, 110.0),
                 (refused, {"name": "identity-service", "kind": "not_permitted"}, 40.0)]
        delta = p2_capacity.breaker_delta(before, after, ["identity-service"])["identity-service"]
        self.assertEqual(delta, {"successful": 100, "failed": 5, "ignored": 0, "notPermitted": 40})


class TokenBucket(unittest.TestCase):
    """The normal general limit: burst 40, then 20 per second, refilled in whole seconds."""

    def test_a_full_bucket_lets_the_burst_through(self):
        self.assertEqual(perflib.token_bucket_allowed([0.1] * 50, rate=20, burst=40), 40)

    def test_tokens_come_once_a_second(self):
        times = [0.0] * 40 + [0.9] * 5 + [1.0] * 25
        self.assertEqual(perflib.token_bucket_allowed(times, rate=20, burst=40), 60)

    def test_100_requests_in_a_second_always_get_some_429(self):
        for start in (0.0, 0.25, 0.5, 0.75, 0.99):
            times = [start + i / 100 for i in range(100)]
            allowed = perflib.token_bucket_allowed(times, rate=20, burst=40)
            self.assertTrue(40 <= allowed <= 60, (start, allowed))

    def test_60_requests_in_a_second_can_all_pass(self):
        """Why the old probe of 60 requests could see no 429 even with the normal limit."""
        times = [0.5 + i / 60 for i in range(60)]
        self.assertEqual(perflib.token_bucket_allowed(times, rate=20, burst=40), 60)


class Problem(unittest.TestCase):
    def test_keeps_the_status_and_code(self):
        answer = perflib.Response(409, {}, b'{"status":409,"code":"SESSION_NOT_ACTIVE","detail":"x"}', 0.0)
        self.assertEqual(perflib.problem(answer), "409 SESSION_NOT_ACTIVE")

    def test_never_shows_the_body(self):
        answer = perflib.Response(201, {}, b'{"ticket":"abc","expiresIn":30}', 0.0)
        self.assertEqual(perflib.problem(answer), "201")
        self.assertEqual(perflib.problem(perflib.Response(502, {}, b"<html>bad gateway</html>", 0.0)), "502")


class EndSession(unittest.TestCase):
    @staticmethod
    def fake_api(posts, sessions_seen, workspaces):
        class FakeApi:
            def post(self, path):
                return posts.pop(0)

            def get(self, path):
                return (workspaces if path.endswith("/workspace") else sessions_seen).pop(0)
        return FakeApi()

    def test_tries_again_while_the_session_is_still_provisioning(self):
        api = self.fake_api([perflib.Response(409, {}, b'{"code":"SESSION_NOT_ACTIVE"}', 0.0),
                             perflib.Response(204, {}, b"", 0.0)],
                            [perflib.Response(200, {}, b'{"status":"PROVISIONING"}', 0.0)],
                            [perflib.Response(200, {}, b'{"state":"DESTROYED"}', 0.0)])
        result = sessions.end_session(api, "s1", timeout=5)
        self.assertEqual((result["status"], result["attempts"], result["lastState"]), (204, 2, "DESTROYED"))

    def test_stops_when_the_session_is_already_over(self):
        api = self.fake_api([perflib.Response(409, {}, b'{"code":"SESSION_NOT_ACTIVE"}', 0.0)],
                            [perflib.Response(200, {}, b'{"status":"COMPLETED"}', 0.0)],
                            [perflib.Response(404, {}, b"", 0.0)])
        result = sessions.end_session(api, "s1", timeout=5)
        self.assertEqual((result["answer"], result["attempts"]), ("409 SESSION_NOT_ACTIVE", 1))


class WaitActive(unittest.TestCase):
    def test_waits_until_the_session_is_active(self):
        seen = [perflib.Response(200, {}, b'{"status":"PROVISIONING"}', 0.0),
                perflib.Response(200, {}, b'{"status":"PROVISIONING"}', 0.0),
                perflib.Response(200, {}, b'{"status":"ACTIVE"}', 0.0)]

        class FakeApi:
            def get(self, path):
                return seen.pop(0)
        sessions.wait_active(FakeApi(), "s1", timeout=5)
        self.assertEqual(seen, [])


if __name__ == "__main__":
    unittest.main()
