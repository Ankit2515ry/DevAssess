#!/usr/bin/env python3
"""P3.3 Visible tests: time from "Run tests" to the result over the stream, per stack.

  python3 load-tests/p3_visible_tests.py [java_runs] [python_runs] [node_runs]      defaults: 10 5 5

The starter code is tested as it is, so some tests fail; only the time is measured.
"""
import json
import sys
import time

import perflib
import sessions

OUT = perflib.out_dir("p3-visible-tests")


def run_tests(api, ws, sid):
    t0 = time.perf_counter()
    answer = api.post(f"/api/v1/sessions/{sid}/visible-tests:run")
    if answer.status not in (200, 201, 202):
        return {"error": f"answered {perflib.problem(answer)}"}
    run_id = answer.json()["runId"]
    ws.settimeout(300)
    try:
        while True:
            kind, payload = ws.recv()
            if kind == 0x1:
                message = json.loads(payload)
                if message.get("type") == "test.result" and message.get("runId") == run_id:
                    return {"seconds": round(time.perf_counter() - t0, 3), "outcome": message["outcome"],
                            "passed": message["passed"], "failed": message["failed"]}
    finally:
        ws.settimeout(15)


def main():
    plan = {"java": int(sys.argv[1]) if len(sys.argv) > 1 else 10,
            "python": int(sys.argv[2]) if len(sys.argv) > 2 else 5,
            "node": int(sys.argv[3]) if len(sys.argv) > 3 else 5}
    api = perflib.Api()
    if sessions.open_sessions(api):
        sys.exit("An open session holds the sandbox; end it first.")
    results = {}
    with perflib.Sampler(OUT / "resources.csv") as sampler:
        for stack, count in plan.items():
            if count == 0:
                continue
            session, t0, _ = sessions.start_practice(api, stack)
            sid = session["id"]
            runs = []
            try:
                _, final = sessions.wait_ready(api, sid, t0)
                if final != "READY":
                    results[stack] = {"error": f"sandbox {final}"}
                    continue
                ws, _ = sessions.open_stream(api, sid)
                for run in range(1, count + 1):
                    runs.append(run_tests(api, ws, sid))
                    print(f"{stack} run {run}: {runs[-1]}")
                    ws.send_json({"type": "ping"})        # like the browser: stream-gateway closes a silent stream after 60 s
                    time.sleep(2)
                ws.close()
            except Exception as error:                    # keep what was measured, still end the session
                results[stack] = {"error": repr(error)[:300]}
            finally:
                sessions.end_session(api, sid)
            timed = [r["seconds"] for r in runs if "seconds" in r]
            # The first run in a new sandbox starts the build tool cold (for Java: Maven and the compiler).
            results[stack] = {**results.get(stack, {}), "runs": runs, "seconds": perflib.summary(timed, 2),
                              "firstRunSeconds": timed[0] if timed else None,
                              "laterRunsSeconds": perflib.summary(timed[1:], 2)}
            time.sleep(3)
    result = {"test": "P3.3 visible tests", "env": perflib.env_record(), "byStack": results,
              "resources": perflib.resource_summary(sampler.rows)}
    path = perflib.write_json(perflib.RESULTS / "p3-3-visible-tests.json", result)
    for stack, r in results.items():
        print(f"{stack}: {r.get('seconds', r.get('error'))}")
    print(f"Saved {path.relative_to(perflib.ROOT)}")


if __name__ == "__main__":
    main()
