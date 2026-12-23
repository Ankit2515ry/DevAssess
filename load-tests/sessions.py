"""Helpers for the end-to-end tests (P3): practice sessions, the workspace and the terminal stream."""
import json
import time

import perflib

STACKS = {"java": ("todo-api-validation", "java-spring-maven@1"),
          "python": ("library-loans", "python-django@1"),
          "node": ("rate-limiter", "node-express@1")}
OPEN = ("PROVISIONING", "ACTIVE", "SUBMITTING", "EXPIRING")


def open_sessions(api):
    answer = api.get("/api/v1/me/sessions?limit=50")
    if answer.status != 200:
        raise SystemExit(f"GET /api/v1/me/sessions answered {answer.status}. Is the sign-in still valid? "
                         "Run dev/api.sh login again.")
    return [s for s in answer.json()["items"] if s["status"] in OPEN]


def start_practice(api, stack):
    slug, profile = STACKS[stack]
    t0 = time.perf_counter()
    answer = api.post("/api/v1/sessions", {"challengeSlug": slug, "stackProfile": profile, "mode": "PRACTICE"},
                      idempotency=True)
    if answer.status not in (200, 201):
        raise RuntimeError(f"starting {slug} answered {perflib.problem(answer)}")
    return answer.json(), t0, time.perf_counter() - t0


def wait_ready(api, session_id, t0, timeout=300):
    """Polls the workspace every 0.2 s. Returns ({state: seconds since t0 when first seen}, last state)."""
    seen, state = {}, None
    deadline = time.perf_counter() + timeout
    while time.perf_counter() < deadline:
        answer = api.get(f"/api/v1/sessions/{session_id}/workspace")
        if answer.status == 200:
            state = answer.json()["state"]
            seen.setdefault(state, round(time.perf_counter() - t0, 3))
            if state in ("READY", "FAILED", "LOST", "DESTROYED"):
                return seen, state
        time.sleep(0.2)
    return seen, "TIMEOUT"


def wait_active(api, session_id, timeout=30):
    """Waits until the session is ACTIVE. The sandbox is READY a moment before that (assessment-service hears
    about READY through Kafka), and until then the session refuses some calls with 409 SESSION_NOT_ACTIVE.
    Returns the seconds waited."""
    t0 = time.perf_counter()
    while time.perf_counter() - t0 < timeout:
        answer = api.get(f"/api/v1/sessions/{session_id}")
        if answer.status == 200 and answer.json().get("status") == "ACTIVE":
            return round(time.perf_counter() - t0, 2)
        time.sleep(0.1)
    raise RuntimeError(f"session {session_id} not ACTIVE after {timeout} s")


def open_stream(api, session_id):
    """Stream ticket, WebSocket, auth, then the server's 'ready'. Returns (socket, timings in ms)."""
    t0 = time.perf_counter()
    answer = api.post(f"/api/v1/sessions/{session_id}/stream-tickets")
    if answer.status not in (200, 201):                # 201 Created: a new ticket
        raise RuntimeError(f"stream ticket answered {perflib.problem(answer)}")
    ticket = answer.json()
    t_ticket = time.perf_counter()
    ws = perflib.WebSocket(ticket["url"])
    ws.send_json({"type": "auth", "ticket": ticket["ticket"]})
    while True:
        kind, payload = ws.recv()
        if kind == 0x1:
            message = json.loads(payload)
            if message.get("type") == "ready":
                break
            if message.get("type") == "error":
                raise RuntimeError(f"stream error: {message}")
    done = time.perf_counter()
    return ws, {"ticketMs": round((t_ticket - t0) * 1000, 1), "connectToReadyMs": round((done - t_ticket) * 1000, 1)}


def terminal_frame(kind, payload, term_id):
    return kind == 0x2 and len(payload) >= 3 and ((payload[1] << 8) | payload[2]) == term_id


def open_terminal(ws, term_id=1, cols=120, rows=30, quiet=1.5, timeout=60):
    """Sends term.open, waits for the first output (the prompt) and then for quiet.
    Returns seconds from term.open to the first output, or None."""
    t0 = time.perf_counter()
    ws.send_json({"type": "term.open", "termId": term_id, "cols": cols, "rows": rows})
    first = None
    ws.settimeout(quiet)
    deadline = time.perf_counter() + timeout
    try:
        while time.perf_counter() < deadline:
            try:
                kind, payload = ws.recv()
            except TimeoutError:
                if first is not None:
                    break
                continue
            if first is None and terminal_frame(kind, payload, term_id):
                first = time.perf_counter() - t0
    finally:
        ws.settimeout(15)
    return first


def type_bytes(ws, term_id, data: bytes):
    """Typed input: 1 byte channel, 2 bytes terminal number, then the bytes (design 05 §10)."""
    ws.send(bytes([1, term_id >> 8, term_id & 0xFF]) + data, 0x2)


def drain(ws, seconds=0.5):
    """Reads and drops whatever arrives during the next seconds."""
    ws.settimeout(seconds)
    try:
        while True:
            ws.recv()
    except TimeoutError:
        pass
    finally:
        ws.settimeout(15)


def end_session(api, session_id, timeout=180):
    """Ends the session and waits until its sandbox is gone, so the next start has the node to itself.

    Only an ACTIVE practice session can be ended. Just after the sandbox is READY the session can still be
    PROVISIONING (assessment-service hears about READY through Kafka); :end then answers 409 SESSION_NOT_ACTIVE,
    so it is tried again until the session is ACTIVE."""
    t0 = time.perf_counter()
    deadline = t0 + timeout
    attempts = 0
    while True:
        attempts += 1
        answer = api.post(f"/api/v1/sessions/{session_id}:end")
        if answer.status != 409 or time.perf_counter() > deadline:
            break
        session = api.get(f"/api/v1/sessions/{session_id}")
        if session.status != 200 or session.json().get("status") not in ("PROVISIONING", "ACTIVE"):
            break                                        # already over: nothing left to end
        time.sleep(0.2)
    state = None
    while time.perf_counter() < deadline:
        workspace = api.get(f"/api/v1/sessions/{session_id}/workspace")
        state = workspace.json().get("state") if workspace.status == 200 and workspace.body else None
        if workspace.status != 200 or state in ("DESTROYED", "FAILED"):
            break
        time.sleep(0.5)
    return {"status": answer.status, "answer": perflib.problem(answer), "attempts": attempts, "lastState": state,
            "seconds": round(time.perf_counter() - t0, 2)}
