#!/usr/bin/env python3
"""P3.4 Submission end to end: the reference solution of todo-api-validation is submitted N times, one at a time.

  python3 load-tests/p3_submission.py [runs]          default 10

The client measures until the 'graded' event on /api/v1/submissions/{id}/events. The database
timestamps then split each submission: waiting before the grader started (packing the workspace,
Kafka, queue), grading, and saving the result. The SLO: 95% graded within 2 minutes (08 §3).
Submissions are limited to 6 per minute per user, so they are at least 12 s apart.
"""
import json
import sys
import threading
import time

import perflib
import sessions

OUT = perflib.out_dir("p3-submission")
SLO_SECONDS = 120
FINISHED = ("GRADED", "REJECTED", "FAILED")
STREAM_ROUTE = "submission-events"                     # the gateway route (and circuit breaker) of the stream


def upload_reference(api, sid):
    reference = perflib.ROOT / "dev/challenges/todo-api-validation/stacks/java/reference"
    changed = 0
    for file in sorted((reference / "src" / "main").rglob("*")):
        if not file.is_file():
            continue
        rel = file.relative_to(reference).as_posix()
        url = f"/api/v1/sessions/{sid}/files/{rel}"
        current = api.get(url, headers={"Accept": "*/*"})          # files come as application/octet-stream
        if current.status == 200 and current.body == file.read_bytes():
            continue
        headers = {"Content-Type": "application/octet-stream"}
        if current.status == 200 and current.headers.get("etag"):
            headers["If-Match"] = current.headers["etag"]
        saved = api.put(url, file.read_bytes(), headers=headers)
        if saved.status not in (200, 201, 204):
            raise RuntimeError(f"saving {rel} answered {perflib.problem(saved)}")
        changed += 1
    return changed


def submit_once(api, sid):
    t0 = time.perf_counter()
    answer = api.post(f"/api/v1/sessions/{sid}/submissions", {"kind": "MANUAL"}, idempotency=True)
    accepted = time.perf_counter() - t0
    if answer.status not in (200, 201, 202):
        return {"error": f"submitting answered {perflib.problem(answer)}"}
    submission = answer.json()
    conn, response = api.stream("GET", f"/api/v1/submissions/{submission['id']}/events")
    events, free = [], {}
    for event, data in perflib.sse_events(perflib.response_lines(response)):
        payload = json.loads(data) if data.startswith("{") else {}
        events.append({"t": round(time.perf_counter() - t0, 3), "event": event, "status": payload.get("status"),
                       "phase": payload.get("phase"), "score": payload.get("score")})
        if len(events) == 1:                          # our stream is open now; read without delaying it
            threading.Thread(target=lambda: free.setdefault("places", bulkhead_free(STREAM_ROUTE)),
                             daemon=True).start()
        if event == "graded" or payload.get("status") in FINISHED:
            break
    conn.close()
    final = api.get(f"/api/v1/submissions/{submission['id']}").json()["submission"]
    return {"id": submission["id"], "acceptedMs": round(accepted * 1000, 1),
            "clientSeconds": round(time.perf_counter() - t0, 3), "status": final["status"],
            "score": final["score"], "maxScore": final["maxScore"], "events": events,
            "bulkheadFreeWhileStreamOpen": free.get("places")}


def bulkhead_free(route):
    """Free places in the gateway's bulkhead for this route (Resilience4j's default allows 25 calls at once).
    Read while our events stream is open, it shows whether an open stream keeps its place."""
    for metric, labels, value in perflib.scrape(9080):
        if metric == "resilience4j_bulkhead_available_concurrent_calls" and labels.get("name") == route:
            return value
    return None


def database_split(ids):
    quoted = ",".join(f"'{i}'" for i in ids)
    rows = perflib.sql("submission", f"""
        select s.id, extract(epoch from s.submitted_at), extract(epoch from s.graded_at),
               extract(epoch from a.started_at), extract(epoch from a.finished_at), a.outcome
        from submissions s join grading_attempts a on a.submission_id = s.id and a.attempt = 1
        where s.id in ({quoted})""")
    split = {}
    for sid, submitted, graded, started, finished, outcome in rows:
        submitted, graded, started, finished = (float(x) if x else None for x in (submitted, graded, started, finished))
        split[sid] = {"waitBeforeGraderSeconds": round(started - submitted, 3) if started else None,
                      "gradingSeconds": round(finished - started, 3) if finished and started else None,
                      "savingSeconds": round(graded - finished, 3) if graded and finished else None,
                      "endToEndSeconds": round(graded - submitted, 3) if graded else None, "outcome": outcome}
    return split


def main():
    runs = int(sys.argv[1]) if len(sys.argv) > 1 else 10
    api = perflib.Api()
    if sessions.open_sessions(api):
        sys.exit("An open session holds the sandbox; end it first.")
    session, t0, _ = sessions.start_practice(api, "java")
    sid = session["id"]
    results = []
    try:
        _, final = sessions.wait_ready(api, sid, t0)
        if final != "READY":
            sys.exit(f"The sandbox did not become READY ({final})")
        changed = upload_reference(api, sid)
        print(f"Session {sid}: reference solution saved ({changed} files changed)")
        with perflib.Sampler(OUT / "resources.csv") as sampler:
            for run in range(1, runs + 1):
                start = time.perf_counter()
                results.append(submit_once(api, sid))
                r = results[-1]
                print(f"run {run}: {r.get('status')} {r.get('score')}/{r.get('maxScore')} after "
                      f"{r.get('clientSeconds')} s (accepted in {r.get('acceptedMs')} ms)"
                      f"{' ' + r['error'] if 'error' in r else ''}")
                time.sleep(max(2.0, 12 - (time.perf_counter() - start)))
    finally:
        sessions.end_session(api, sid)                    # also after an error, so no sandbox is left behind
    split = database_split([r["id"] for r in results if "id" in r])
    for r in results:
        r["database"] = split.get(r.get("id"))
    graded = [r for r in results if r.get("status") == "GRADED"]
    db = [r["database"] for r in graded if r.get("database")]
    result = {
        "test": "P3.4 submission end to end", "env": perflib.env_record(), "sloSeconds": SLO_SECONDS,
        "challenge": "todo-api-validation (java-spring-maven@1), reference solution", "runs": results,
        "clientSeconds": perflib.summary([r["clientSeconds"] for r in graded], 2),
        "acceptedMs": perflib.summary([r["acceptedMs"] for r in graded], 1),
        "databaseEndToEndSeconds": perflib.summary([d["endToEndSeconds"] for d in db if d["endToEndSeconds"]], 2),
        "waitBeforeGraderSeconds": perflib.summary([d["waitBeforeGraderSeconds"] for d in db
                                                     if d["waitBeforeGraderSeconds"] is not None], 2),
        "gradingSeconds": perflib.summary([d["gradingSeconds"] for d in db if d["gradingSeconds"]], 2),
        "savingSeconds": perflib.summary([d["savingSeconds"] for d in db if d["savingSeconds"] is not None], 3),
        "withinSlo": round(sum(1 for r in graded if r["clientSeconds"] <= SLO_SECONDS) / len(graded), 3)
        if graded else None,
        "bulkheadFreeWhileStreamOpen": [r.get("bulkheadFreeWhileStreamOpen") for r in results],
        "resources": perflib.resource_summary(sampler.rows),
    }
    path = perflib.write_json(perflib.RESULTS / "p3-4-submission.json", result)
    print(f"client end to end: {result['clientSeconds']}")
    print(f"wait before grader: {result['waitBeforeGraderSeconds']}; grading: {result['gradingSeconds']}; "
          f"saving: {result['savingSeconds']}")
    print(f"free places in the {STREAM_ROUTE} bulkhead while our one stream was open: "
          f"{result['bulkheadFreeWhileStreamOpen']} (25 = the stream holds none, 24 = it holds one)")
    print(f"Saved {path.relative_to(perflib.ROOT)}")


if __name__ == "__main__":
    main()
