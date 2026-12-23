#!/usr/bin/env python3
"""P3.2 Terminal round trips over the WebSocket of a practice session (Java challenge).

  python3 load-tests/p3_terminal.py [samples] [label] [session_id]       defaults: 1000, quiet

ping: {"type":"ping"} -> {"type":"pong"}, answered by stream-gateway (browser <-> stream-gateway).
echo: one typed letter -> its echo from the shell in the sandbox (the whole path: stream-gateway,
node agent, tmux, bash and back). After each letter a backspace keeps the line short.
The design's SLO: 95% of round trips under 100 ms (08 §3). Without session_id, a session is started
and ended by the script.
"""
import json
import re
import sys
import time

import perflib
import sessions

OUT = perflib.out_dir("p3-terminal")
SLO_MS = 100
TERM = 1


def ping_rtts(ws, samples, per_second=10):
    rtts = []
    for i in range(samples):
        start = time.perf_counter()
        ws.send_json({"type": "ping", "ts": i})
        while True:
            kind, payload = ws.recv()
            if kind == 0x1:
                message = json.loads(payload)
                if message.get("type") == "pong" and message.get("ts") == i:
                    break
        rtts.append((time.perf_counter() - start) * 1000)
        time.sleep(max(0.0, 1 / per_second - (time.perf_counter() - start)))
    return rtts


# Terminal control sequences (CSI such as ESC[?25l, OSC such as ESC]0;title BEL, and two-byte ESC x). tmux
# sends them while it redraws, and some contain lowercase letters, so they are removed before matching.
CONTROL = re.compile(rb"\x1b\[[0-?]*[ -/]*[@-~]|\x1b[()*+][ -~]|\x1b\][^\x07\x1b]*(?:\x07|\x1b\\)|\x1b[@-_]")


def text_of(payload):
    return CONTROL.sub(b"", payload[3:])


def echo_rtts(ws, samples, per_second=5):
    rtts = []
    for i in range(samples):
        letter = bytes([ord("a") + i % 26])
        start = time.perf_counter()
        sessions.type_bytes(ws, TERM, letter)
        while True:
            kind, payload = ws.recv()
            if sessions.terminal_frame(kind, payload, TERM) and letter in text_of(payload):
                break
        rtts.append((time.perf_counter() - start) * 1000)
        sessions.type_bytes(ws, TERM, b"\x7f")               # backspace, so the line stays empty
        sessions.drain(ws, 0.05)                              # its echo, until 50 ms of quiet
        time.sleep(max(0.0, 1 / per_second - (time.perf_counter() - start)))
    return rtts


def main():
    samples = int(sys.argv[1]) if len(sys.argv) > 1 else 1000
    label = sys.argv[2] if len(sys.argv) > 2 else "quiet"
    given = sys.argv[3] if len(sys.argv) > 3 else None
    api = perflib.Api()
    if given:
        sid = given
    else:
        if sessions.open_sessions(api):
            sys.exit("An open session holds the sandbox; end it first, or pass its id as the third argument.")
        session, t0, _ = sessions.start_practice(api, "java")
        sid = session["id"]
        _, final = sessions.wait_ready(api, sid, t0)
        if final != "READY":
            sys.exit(f"The sandbox did not become READY ({final})")
    try:
        ws, _ = sessions.open_stream(api, sid)
        sessions.open_terminal(ws, TERM)
        sessions.drain(ws, 1.0)
        with perflib.Sampler(OUT / f"{label}.csv") as sampler:
            pings = ping_rtts(ws, samples)
            echoes = echo_rtts(ws, samples)
        ws.close()
    finally:
        if not given:                                         # the script started it, so it ends it
            sessions.end_session(api, sid)
    result = {
        "test": "P3.2 terminal round trip", "label": label, "env": perflib.env_record(), "sloMs": SLO_MS,
        "pingMs": perflib.summary(pings, 2), "echoMs": perflib.summary(echoes, 2),
        "pingUnderSlo": round(sum(1 for r in pings if r < SLO_MS) / len(pings), 4),
        "echoUnderSlo": round(sum(1 for r in echoes if r < SLO_MS) / len(echoes), 4),
        "resources": perflib.resource_summary(sampler.rows),
    }
    path = perflib.write_json(perflib.RESULTS / f"p3-2-terminal-{label}.json", result)
    print(f"ping (to stream-gateway) ms: {result['pingMs']}")
    print(f"echo (through the sandbox's shell) ms: {result['echoMs']}")
    print(f"under {SLO_MS} ms: ping {result['pingUnderSlo']}, echo {result['echoUnderSlo']}")
    print(f"Saved {path.relative_to(perflib.ROOT)}")


if __name__ == "__main__":
    main()
