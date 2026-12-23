"""Shared helpers for the DevAssess performance scripts. Python standard library only.

Secrets: the session cookie is read from dev/.run/session-cookie (written by dev/api.sh login)
and only ever goes into request headers. Nothing here prints it or writes it to a file.
No script reads dev/.env or dev/.secrets/.
"""
from __future__ import annotations

import base64
import concurrent.futures
import csv
import hashlib
import http.client
import json
import math
import os
import platform
import re
import socket
import struct
import subprocess
import threading
import time
import urllib.parse
import uuid
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "load-tests" / "out"
RESULTS = ROOT / "docs" / "performance" / "results"
RUN = ROOT / "dev" / ".run"
COMPOSE = ["docker", "compose", "-f", str(ROOT / "dev" / "compose.yml")]
GATEWAY = os.environ.get("GATEWAY_URL", "http://127.0.0.1:8080")
ORIGIN = "http://localhost:5173"          # stream-gateway accepts WebSockets only from our page

CORE = ["identity-service", "challenge-service", "assessment-service", "workspace-service",
        "submission-service", "sandbox-node-agent", "grader-worker", "stream-gateway",
        "preview-proxy", "edge-gateway"]
BASE = ["discovery-server", "config-server"]
OPTIONAL = ["leaderboard-service", "notification-service", "activity-service", "ai-assistant-service"]
HEALTH_PORT = {"discovery-server": 8761, "config-server": 8888, "identity-service": 9001,
               "challenge-service": 8081, "assessment-service": 8082, "workspace-service": 8083,
               "submission-service": 8084, "sandbox-node-agent": 7071, "grader-worker": 8092,
               "stream-gateway": 9190, "preview-proxy": 9191, "edge-gateway": 9080,
               "leaderboard-service": 8085, "notification-service": 8088, "activity-service": 8086,
               "ai-assistant-service": 8087}


# ---------------------------------------------------------------- statistics

def percentile(values, p):
    """Nearest-rank percentile: the smallest sample that at least p percent of samples are <= to."""
    if not values:
        return None
    ordered = sorted(values)
    rank = max(1, math.ceil(p / 100 * len(ordered)))
    return ordered[min(rank, len(ordered)) - 1]


def summary(values, digits=1):
    """n, min, p50, p90, p95, p99, max and mean of a list of numbers."""
    if not values:
        return {"n": 0}
    out = {"n": len(values), "min": min(values)}
    for p in (50, 90, 95, 99):
        out[f"p{p}"] = percentile(values, p)
    out["max"] = max(values)
    out["mean"] = sum(values) / len(values)
    return {k: (round(v, digits) if isinstance(v, float) else v) for k, v in out.items()}


def median(values):
    return percentile(values, 50)


# ---------------------------------------------------------------- files and environment

def now_iso():
    return datetime.now(timezone.utc).isoformat(timespec="seconds")


def sh(command, timeout=60):
    """Runs a shell command and returns its standard output, or '' on any failure."""
    try:
        return subprocess.run(command, shell=True, capture_output=True, text=True, timeout=timeout,
                              cwd=ROOT).stdout.strip()
    except (subprocess.SubprocessError, OSError):
        return ""


def write_json(path: Path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n")
    return path


def out_dir(name):
    path = OUT / name
    path.mkdir(parents=True, exist_ok=True)
    return path


def meminfo():
    values = {}
    for line in Path("/proc/meminfo").read_text().splitlines():
        key, _, rest = line.partition(":")
        values[key] = int(rest.split()[0]) * 1024          # bytes
    return values


def running_services():
    """Services started by dev/services.sh that are really running: {name: pid}."""
    found = {}
    for name in BASE + CORE + OPTIONAL + ["second-node"]:
        pid = service_pid(name)
        if pid:
            found[name] = pid
    return found


def service_pid(name):
    try:
        pid = int((RUN / f"{name}.pid").read_text().strip())
        cmdline = Path(f"/proc/{pid}/cmdline").read_bytes().replace(b"\0", b" ").decode()
    except (OSError, ValueError):
        return None
    return pid if f"/{name}.jar " in cmdline else None


def env_record():
    """What the numbers depend on: commit, hardware, versions, JVM flags, what was running."""
    mem = meminfo()
    cpu_model = next((line.split(":", 1)[1].strip() for line in Path("/proc/cpuinfo").read_text().splitlines()
                      if line.startswith("model name")), "")
    os_name = next((line.split("=", 1)[1].strip('"') for line in Path("/etc/os-release").read_text().splitlines()
                    if line.startswith("PRETTY_NAME=")), "")
    return {
        "recordedAt": now_iso(),
        "gitCommit": sh("git rev-parse --short HEAD"),
        "gitUncommittedFiles": len(sh("git status --porcelain").splitlines()),
        "cpuModel": cpu_model,
        "logicalCpus": os.cpu_count(),
        "memTotalGiB": round(mem["MemTotal"] / 2**30, 1),
        "swapTotalGiB": round(mem["SwapTotal"] / 2**30, 1),
        "swapUsedGiB": round((mem["SwapTotal"] - mem["SwapFree"]) / 2**30, 2),
        "kernel": platform.release(),
        "os": os_name,
        "java": sh("java -version 2>&1 | head -1"),
        "docker": sh("docker version --format '{{.Server.Version}}'"),
        "python": platform.python_version(),
        "gpu": sh("nvidia-smi --query-gpu=name,memory.total,driver_version --format=csv,noheader"),
        "serviceJvmFlags": "-Xmx256m (dev/services.sh)",
        "runningServices": sorted(running_services()),
        "runningContainers": sorted(sh("docker ps --format '{{.Names}}'").split()),
    }


# ---------------------------------------------------------------- HTTP

def load_cookie(path: Path = RUN / "session-cookie"):
    """The Cookie header from the file dev/api.sh login writes. Never print the result."""
    if not path.exists():
        raise SystemExit("No sign-in yet. Sign in on http://localhost:5173, then run: dev/api.sh login")
    match = re.search(r'cookie\s*=\s*"([^"]*)"', path.read_text())
    if not match or "RJSESSION=" not in match.group(1):
        raise SystemExit("dev/.run/session-cookie has no RJSESSION. Run: dev/api.sh login")
    return match.group(1)


@dataclass
class Response:
    status: int
    headers: dict
    body: bytes
    seconds: float

    def json(self):
        return json.loads(self.body) if self.body else None


def problem(answer):
    """A short, safe description of an unexpected answer: its status and Problem Details code.
    Never the raw body, which can hold a ticket or a token."""
    try:
        body = json.loads(answer.body) if answer.body else {}
    except ValueError:
        body = {}
    code = (body.get("code") or body.get("title") or "") if isinstance(body, dict) else ""
    return f"{answer.status} {code}".strip()


class Api:
    """Calls the gateway as the signed-in user over one keep-alive connection (not thread-safe)."""

    def __init__(self, base=GATEWAY, cookie=None, timeout=30):
        parts = urllib.parse.urlsplit(base)
        self.host, self.port, self.timeout = parts.hostname, parts.port or 80, timeout
        self.cookie = load_cookie() if cookie is None else cookie
        self.conn = None

    def _connection(self):
        if self.conn is None:
            self.conn = http.client.HTTPConnection(self.host, self.port, timeout=self.timeout)
        return self.conn

    def close(self):
        if self.conn:
            self.conn.close()
            self.conn = None

    def request(self, method, path, body=None, headers=None, idempotency=False):
        sent = {"Accept": "application/json, application/problem+json", "X-XSRF-TOKEN": "dev"}
        if self.cookie:
            sent["Cookie"] = self.cookie
        if body is not None and not isinstance(body, (bytes, bytearray)):
            body = json.dumps(body).encode()
            sent["Content-Type"] = "application/json"
        if idempotency:
            sent["Idempotency-Key"] = str(uuid.uuid4())
        sent.update(headers or {})
        for attempt in (1, 2):
            start = time.perf_counter()
            try:
                conn = self._connection()
                conn.request(method, path, body=body, headers=sent)
                answer = conn.getresponse()
                data = answer.read()
                return Response(answer.status, {k.lower(): v for k, v in answer.getheaders()}, data,
                                time.perf_counter() - start)
            except (http.client.RemoteDisconnected, ConnectionResetError, BrokenPipeError):
                self.close()                      # the server closed an idle keep-alive connection
                if attempt == 2:
                    raise

    def get(self, path, **kw):
        return self.request("GET", path, **kw)

    def post(self, path, body=None, **kw):
        return self.request("POST", path, body=body, **kw)

    def put(self, path, body=None, **kw):
        return self.request("PUT", path, body=body, **kw)

    def stream(self, method, path, body=None, accept="text/event-stream"):
        """Opens a Server-Sent Events stream on its own connection; returns (connection, response)."""
        conn = http.client.HTTPConnection(self.host, self.port, timeout=300)
        headers = {"Accept": accept + ", application/problem+json", "X-XSRF-TOKEN": "dev", "Cookie": self.cookie}
        if body is not None:
            body = json.dumps(body).encode()
            headers["Content-Type"] = "application/json"
        conn.request(method, path, body=body, headers=headers)
        return conn, conn.getresponse()


def sse_events(lines):
    """Parses Server-Sent Events from an iterable of byte lines; yields (event, data)."""
    event, data = None, []
    for raw in lines:
        line = raw.decode("utf-8", "replace").rstrip("\r\n")
        if not line:
            if data or event:
                yield event or "message", "\n".join(data)
            event, data = None, []
            continue
        if line.startswith(":"):
            continue
        field, _, value = line.partition(":")
        value = value[1:] if value.startswith(" ") else value
        if field == "event":
            event = value
        elif field == "data":
            data.append(value)
    if data or event:
        yield event or "message", "\n".join(data)


def response_lines(response):
    """Byte lines of an HTTP response as they arrive (works with chunked encoding)."""
    while True:
        line = response.readline()
        if not line:
            return
        yield line


# ---------------------------------------------------------------- open-model load (low rates)

def open_load(path, rate, seconds, cookie=None, workers=64, base=GATEWAY, events=None, start=None):
    """Sends GET path at a fixed rate (open model) and returns one record per request.

    Latency counts from the planned send time, so a slow server cannot slow the clock
    (no coordinated omission). events: list of (second, callable) run in their own thread.
    """
    local = threading.local()
    cookie = load_cookie() if cookie is None else cookie
    clients, lock = [], threading.Lock()

    def one(index, planned):
        if not hasattr(local, "api"):
            local.api = Api(base, cookie=cookie, timeout=30)
            with lock:
                clients.append(local.api)
        started = time.perf_counter()
        try:
            answer = local.api.get(path)
            status = answer.status
        except (OSError, http.client.HTTPException):
            local.api.close()
            status = 0
        done = time.perf_counter()
        return {"i": index, "planned": planned - t0, "sendDelayMs": (started - planned) * 1000,
                "status": status, "ms": (done - planned) * 1000}

    records, futures = [], []
    t0 = start if start is not None else time.perf_counter() + 0.2    # second 0; start shares the caller's clock
    for second, action in events or []:
        timer = threading.Timer(max(0.0, t0 - time.perf_counter() + second), action)
        timer.daemon = True
        timer.start()
    with concurrent.futures.ThreadPoolExecutor(max_workers=workers) as pool:
        for index in range(int(rate * seconds)):
            planned = t0 + index / rate
            pause = planned - time.perf_counter()
            if pause > 0:
                time.sleep(pause)
            futures.append(pool.submit(one, index, planned))
        for future in futures:
            records.append(future.result())
    for client in clients:
        client.close()
    return records


def limit_probe(path="/api/v1/challenges"):
    """Sends 100 requests within one second and counts the answers by status, e.g. {200: 60, 429: 40}.

    With the normal general limit at most 60 get through (see token_bucket_allowed), so some are always 429.
    With the raised limit none is. 503 means the route's circuit breaker refused, common just after a restart."""
    counts = {}
    for r in open_load(path, rate=100, seconds=1):
        counts[r["status"]] = counts.get(r["status"], 0) + 1
    return counts


def token_bucket_allowed(times, rate, burst):
    """How many requests sent at these times (in seconds) the gateway's limiter lets through.

    A model of Spring Cloud Gateway's request_rate_limiter.lua: a bucket of `burst` tokens that refills at
    `rate` per second. The script reads the time from Valkey in whole seconds, so tokens come in steps."""
    tokens, last, allowed = burst, None, 0
    for t in sorted(times):
        now = int(t)
        if last is not None:
            tokens = min(burst, tokens + max(0, now - last) * rate)
        last = now
        if tokens >= 1:
            tokens -= 1
            allowed += 1
    return allowed


# ---------------------------------------------------------------- Prometheus text format

_SAMPLE = re.compile(r'^([a-zA-Z_:][a-zA-Z0-9_:]*)(\{(.*)\})?\s+(\S+)')
_LABEL = re.compile(r'([a-zA-Z_][a-zA-Z0-9_]*)="((?:[^"\\]|\\.)*)"')


def parse_prometheus(text):
    """List of (name, labels dict, value) from the Prometheus text format."""
    samples = []
    for line in text.splitlines():
        if not line or line.startswith("#"):
            continue
        match = _SAMPLE.match(line)
        if not match:
            continue
        labels = dict(_LABEL.findall(match.group(3) or ""))
        try:
            value = float(match.group(4))
        except ValueError:
            continue
        samples.append((match.group(1), labels, value))
    return samples


def scrape(port, path="/actuator/prometheus"):
    try:
        conn = http.client.HTTPConnection("127.0.0.1", port, timeout=5)
        conn.request("GET", path)
        answer = conn.getresponse()
        text = answer.read().decode()
        conn.close()
        return parse_prometheus(text) if answer.status == 200 else []
    except OSError:
        return []


def total(samples, metric, /, match=None, **labels):
    """Sum of all samples of this metric whose labels include the given ones (and pass match).
    samples and metric are positional-only, so a label may be called "name" (Resilience4j uses one)."""
    return sum(value for n, l, value in samples
               if n == metric and all(l.get(k) == v for k, v in labels.items()) and (match is None or match(l)))


def http_delta(before, after, match=None, **labels):
    """Requests between two scrapes of http_server_requests: count, mean ms, share under each SLO bucket."""
    name = "http_server_requests_seconds"
    count = total(after, name + "_count", match, **labels) - total(before, name + "_count", match, **labels)
    seconds = total(after, name + "_sum", match, **labels) - total(before, name + "_sum", match, **labels)
    out = {"count": int(count), "meanMs": round(seconds / count * 1000, 2) if count else None}
    for le in ("0.1", "0.2", "0.4", "1.0", "2.0"):
        inside = (total(after, name + "_bucket", match, le=le, **labels)
                  - total(before, name + "_bucket", match, le=le, **labels))
        out[f"under{int(float(le) * 1000)}ms"] = round(inside / count, 4) if count else None
    return out


# ---------------------------------------------------------------- resource sampler

def _cpu_ticks():
    fields = Path("/proc/stat").read_text().splitlines()[0].split()[1:]
    values = [int(x) for x in fields]
    idle = values[3] + values[4]                 # idle + iowait
    return sum(values[:8]), idle


def _proc_cpu_seconds(pid):
    parts = Path(f"/proc/{pid}/stat").read_text().rsplit(")", 1)[1].split()
    return (int(parts[11]) + int(parts[12])) / os.sysconf("SC_CLK_TCK")      # utime + stime


def _proc_rss_mb(pid):
    for line in Path(f"/proc/{pid}/status").read_text().splitlines():
        if line.startswith("VmRSS:"):
            return int(line.split()[1]) / 1024
    return 0.0


def _pressure(kind):
    try:
        line = Path(f"/proc/pressure/{kind}").read_text().splitlines()[0]
        return float(dict(part.split("=") for part in line.split()[1:])["avg10"])
    except (OSError, KeyError, ValueError, IndexError):
        return None


def _containers():
    """{name: cgroup folder} of the running Docker containers (cgroup v2, systemd driver)."""
    found = {}
    for line in sh("docker ps --no-trunc --format '{{.ID}} {{.Names}}'").splitlines():
        cid, _, name = line.partition(" ")
        folder = Path(f"/sys/fs/cgroup/system.slice/docker-{cid}.scope")
        if folder.exists():
            found[name] = folder
    return found


def _cgroup(folder):
    usage = 0
    for line in (folder / "cpu.stat").read_text().splitlines():
        if line.startswith("usage_usec"):
            usage = int(line.split()[1])
    current = int((folder / "memory.current").read_text())
    inactive = 0
    for line in (folder / "memory.stat").read_text().splitlines():
        if line.startswith("inactive_file "):
            inactive = int(line.split()[1])
    return usage / 1e6, (current - inactive) / 2**20          # cpu seconds, MB like docker stats


class Sampler:
    """Every second: machine CPU, memory, swap, pressure; CPU and RSS per service JVM;
    CPU and memory per container; GPU memory and use. CPU 100 = one logical CPU busy.
    extra_pids: {name: pid}, or a function returning one (asked every second)."""

    def __init__(self, csv_path: Path, gpu=False, interval=1.0, extra_pids=None):
        self.csv_path, self.gpu, self.interval = csv_path, gpu, interval
        self.extra_pids = extra_pids or {}
        self.stop_flag = threading.Event()
        self.thread = threading.Thread(target=self._run, daemon=True)
        self.rows = []

    def __enter__(self):
        self.thread.start()
        return self

    def __exit__(self, *exc):
        self.stop_flag.set()
        self.thread.join()
        self.csv_path.parent.mkdir(parents=True, exist_ok=True)
        with self.csv_path.open("w", newline="") as f:
            writer = csv.writer(f)
            writer.writerow(["t", "kind", "name", "cpu", "mem_mb", "extra"])
            writer.writerows(self.rows)

    def _run(self):
        start = time.time()
        last_total, last_idle = _cpu_ticks()
        last_proc, last_cg, containers, refreshed = {}, {}, {}, 0.0
        last_t = time.time()
        while not self.stop_flag.wait(self.interval):
            t = time.time()
            dt = t - last_t
            last_t = t
            rel = round(t - start, 1)
            if t - refreshed > 10:
                containers, refreshed = _containers(), t
            cpu_total, idle = _cpu_ticks()
            busy = 100.0 * (1 - (idle - last_idle) / max(1, cpu_total - last_total)) * (os.cpu_count() or 1)
            last_total, last_idle = cpu_total, idle
            mem = meminfo()
            self.rows.append([rel, "host", "machine", round(busy, 1),
                              round((mem["MemTotal"] - mem["MemAvailable"]) / 2**20),
                              json.dumps({"swapMb": round((mem["SwapTotal"] - mem["SwapFree"]) / 2**20),
                                          "cpuPressure": _pressure("cpu"),
                                          "memPressure": _pressure("memory"),
                                          "load1": float(Path("/proc/loadavg").read_text().split()[0])})])
            pids = dict(running_services())
            pids.update(self.extra_pids() if callable(self.extra_pids) else self.extra_pids)
            for name, pid in pids.items():
                try:
                    seconds, rss = _proc_cpu_seconds(pid), _proc_rss_mb(pid)
                except OSError:
                    continue
                if name in last_proc and last_proc[name][0] == pid:
                    self.rows.append([rel, "jvm", name, round(100 * (seconds - last_proc[name][1]) / dt, 1),
                                      round(rss), ""])
                last_proc[name] = (pid, seconds)
            for name, folder in containers.items():
                try:
                    seconds, mb = _cgroup(folder)
                except OSError:
                    continue
                if name in last_cg:
                    self.rows.append([rel, "container", name, round(100 * (seconds - last_cg[name]) / dt, 1),
                                      round(mb), ""])
                last_cg[name] = seconds
            if self.gpu:
                line = sh("nvidia-smi --query-gpu=memory.used,utilization.gpu --format=csv,noheader,nounits", 5)
                if line:
                    used, util = (x.strip() for x in line.split(","))
                    self.rows.append([rel, "gpu", "gpu0", float(util), float(used), ""])


def resource_summary(rows, since=0.0, until=None):
    """Average and peak CPU and memory per (kind, name) between two times of a Sampler."""
    groups = {}
    for t, kind, name, cpu, mem, extra in rows:
        t = float(t)
        if t < since or (until is not None and t > until):
            continue
        groups.setdefault((kind, name), []).append((float(cpu), float(mem), extra))
    out = {}
    for (kind, name), values in sorted(groups.items()):
        cpus = [v[0] for v in values]
        mems = [v[1] for v in values]
        entry = {"cpuAvg": round(sum(cpus) / len(cpus), 1), "cpuMax": round(max(cpus), 1),
                 "memAvgMb": round(sum(mems) / len(mems)), "memMaxMb": round(max(mems))}
        if kind == "host":
            extras = [json.loads(v[2]) for v in values if v[2]]
            entry["swapMaxMb"] = max(e["swapMb"] for e in extras)
            pressures = [e["cpuPressure"] for e in extras if e["cpuPressure"] is not None]
            if pressures:
                entry["cpuPressureMax"] = max(pressures)
        out[f"{kind}:{name}"] = entry
    return out


# ---------------------------------------------------------------- WebSocket client (RFC 6455)

_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"


class WsClosed(Exception):
    pass


def accept_key(key):
    return base64.b64encode(hashlib.sha1((key + _GUID).encode()).digest()).decode()


def mask(data: bytes, key: bytes):
    if not data:
        return b""
    repeated = (key * (len(data) // 4 + 1))[:len(data)]
    return (int.from_bytes(data, "big") ^ int.from_bytes(repeated, "big")).to_bytes(len(data), "big")


def encode_frame(payload: bytes, opcode: int, key: bytes | None = None):
    """One final frame; client frames must be masked (key), server frames are not."""
    head = bytes([0x80 | opcode])
    bit = 0x80 if key else 0
    n = len(payload)
    if n < 126:
        head += bytes([bit | n])
    elif n < 65536:
        head += bytes([bit | 126]) + struct.pack("!H", n)
    else:
        head += bytes([bit | 127]) + struct.pack("!Q", n)
    return head + (key + mask(payload, key) if key else payload)


class WebSocket:
    """A small blocking WebSocket client: enough for one terminal stream."""

    def __init__(self, url, origin=ORIGIN, timeout=15, sock=None):
        self.buf, self.partial = b"", None
        if sock is not None:                     # tests: an already connected socket, no handshake
            self.sock = sock
            return
        parts = urllib.parse.urlsplit(url)
        host, port = parts.hostname, parts.port or 80
        target = (parts.path or "/") + (f"?{parts.query}" if parts.query else "")
        self.sock = socket.create_connection((host, port), timeout)
        self.sock.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
        key = base64.b64encode(os.urandom(16)).decode()
        self.sock.sendall((f"GET {target} HTTP/1.1\r\nHost: {host}:{port}\r\nUpgrade: websocket\r\n"
                           f"Connection: Upgrade\r\nSec-WebSocket-Key: {key}\r\nSec-WebSocket-Version: 13\r\n"
                           f"Origin: {origin}\r\n\r\n").encode())
        while b"\r\n\r\n" not in self.buf:
            chunk = self.sock.recv(4096)
            if not chunk:
                raise WsClosed("closed during the handshake")
            self.buf += chunk
        head, _, self.buf = self.buf.partition(b"\r\n\r\n")
        lines = head.decode("latin-1").split("\r\n")
        if " 101 " not in lines[0] + " ":
            raise WsClosed(f"handshake refused: {lines[0]}")
        headers = {k.strip().lower(): v.strip() for k, _, v in (line.partition(":") for line in lines[1:])}
        if headers.get("sec-websocket-accept") != accept_key(key):
            raise WsClosed("bad Sec-WebSocket-Accept")

    def settimeout(self, seconds):
        self.sock.settimeout(seconds)

    def _fill(self, n):
        while len(self.buf) < n:
            chunk = self.sock.recv(65536)
            if not chunk:
                raise WsClosed("connection closed")
            self.buf += chunk

    def _frame(self):
        """One whole frame as (fin, opcode, payload). Bytes leave the buffer only when the frame is
        complete, so a read timeout in the middle of a frame loses nothing."""
        self._fill(2)
        b1, b2 = self.buf[0], self.buf[1]
        n, pos = b2 & 0x7F, 2
        if n == 126:
            self._fill(4)
            n, pos = struct.unpack("!H", self.buf[2:4])[0], 4
        elif n == 127:
            self._fill(10)
            n, pos = struct.unpack("!Q", self.buf[2:10])[0], 10
        key = None
        if b2 & 0x80:
            self._fill(pos + 4)
            key, pos = self.buf[pos:pos + 4], pos + 4
        self._fill(pos + n)
        payload, self.buf = self.buf[pos:pos + n], self.buf[pos + n:]
        return b1 & 0x80, b1 & 0x0F, mask(payload, key) if key else payload

    def send(self, payload: bytes, opcode=0x2):
        self.sock.sendall(encode_frame(payload, opcode, os.urandom(4)))

    def send_text(self, text: str):
        self.send(text.encode(), 0x1)

    def send_json(self, message):
        self.send_text(json.dumps(message))

    def recv(self):
        """The next text or binary message as (opcode, payload); answers pings itself.
        A socket timeout raises TimeoutError and keeps any half-received message for the next call."""
        while True:
            fin, opcode, payload = self._frame()
            if opcode == 0x9:
                self.send(payload, 0xA)
                continue
            if opcode == 0xA:
                continue
            if opcode == 0x8:
                code = struct.unpack("!H", payload[:2])[0] if len(payload) >= 2 else None
                raise WsClosed(f"closed by the server: {code} {payload[2:].decode('utf-8', 'replace')}")
            if opcode in (0x1, 0x2):
                self.partial = (opcode, payload)
            elif opcode == 0x0 and self.partial:
                self.partial = (self.partial[0], self.partial[1] + payload)
            if fin and self.partial:
                message, self.partial = self.partial, None
                return message

    def close(self):
        try:
            self.send(struct.pack("!H", 1000), 0x8)
        except OSError:
            pass
        self.sock.close()


# ---------------------------------------------------------------- database (read-only queries)

def sql(database, query):
    """Runs a read-only query with psql in the postgres container; rows as lists of strings."""
    done = subprocess.run(COMPOSE + ["exec", "-T", "postgres", "psql", "-U", "postgres", "-d", database,
                                     "-XAtq", "-F", "\t", "-v", "ON_ERROR_STOP=1"],
                          input=query, capture_output=True, text=True, cwd=ROOT)
    if done.returncode:
        raise RuntimeError(f"psql failed: {done.stderr.strip()[:300]}")
    return [line.split("\t") for line in done.stdout.splitlines() if line]
