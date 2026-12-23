#!/usr/bin/env python3
"""P2.4 The circuit breaker as a feature: challenge-service stops during steady traffic, then returns.

15 requests per second to the catalog for 210 s. At 30 s the script stops challenge-service,
at 90 s it starts it again (dev/services.sh). Every request is logged, and the breaker's state is read
from the gateway's metrics twice a second (if Resilience4j publishes it).
  python3 load-tests/p2_breaker.py [rate] [seconds] [stop_at] [start_at]
"""
import csv
import subprocess
import sys
import threading
import time

import perflib

OUT = perflib.out_dir("p2-breaker")
PATH = "/api/v1/challenges"
SERVICE = "challenge-service"


def main():
    rate = float(sys.argv[1]) if len(sys.argv) > 1 else 15
    seconds = int(sys.argv[2]) if len(sys.argv) > 2 else 210
    stop_at = float(sys.argv[3]) if len(sys.argv) > 3 else 30
    start_at = float(sys.argv[4]) if len(sys.argv) > 4 else 90
    if SERVICE not in perflib.running_services():
        sys.exit("challenge-service is not running. Start the platform first: dev/services.sh start")
    marks, states, done = {}, [], threading.Event()
    t0 = time.perf_counter() + 0.5                    # second 0 of the load, shared with open_load

    def rel():
        return round(time.perf_counter() - t0, 2)

    def stop():
        marks["stopIssued"] = rel()
        subprocess.run(["dev/services.sh", "stop", SERVICE], cwd=perflib.ROOT, capture_output=True)
        marks["stopped"] = rel()

    def start():
        marks["startIssued"] = rel()
        subprocess.run(["dev/services.sh", "start", SERVICE], cwd=perflib.ROOT, capture_output=True)
        marks["healthy"] = rel()

    def watch_breaker():
        last = None
        while not done.is_set():
            samples = perflib.scrape(9080)
            state = next((labels["state"] for name, labels, value in samples
                          if name == "resilience4j_circuitbreaker_state" and labels.get("name") == SERVICE
                          and value == 1.0), None)
            if state != last:
                states.append({"t": rel(), "state": state})
                last = state
            time.sleep(0.5)

    watcher = threading.Thread(target=watch_breaker, daemon=True)
    watcher.start()
    records = perflib.open_load(PATH, rate=rate, seconds=seconds, events=[(stop_at, stop), (start_at, start)],
                                start=t0)
    done.set()
    watcher.join()
    if "healthy" not in marks:
        time.sleep(1)
    with (OUT / "requests.csv").open("w", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=list(records[0]))
        writer.writeheader()
        writer.writerows(records)
    statuses = {}
    for r in records:
        statuses[r["status"]] = statuses.get(r["status"], 0) + 1
    issued = marks.get("stopIssued", stop_at)
    before = [r for r in records if r["planned"] < issued]
    after_stop = [r for r in records if r["planned"] >= issued]
    first_error = next((r for r in after_stop if r["status"] != 200), None)
    opened = next((s["t"] for s in states if s["state"] == "open"), None)
    failed_before_open = [r for r in after_stop if r["status"] != 200 and opened is not None and r["planned"] < opened]
    while_open = [r for r in after_stop if r["status"] == 503 and opened is not None and r["planned"] >= opened
                  and r["planned"] < marks.get("startIssued", start_at)]
    healthy = marks.get("healthy")
    first_ok = next((r for r in records if r["status"] == 200 and healthy is not None and r["planned"] >= healthy),
                    None)
    result = {
        "test": "P2.4 circuit breaker", "env": perflib.env_record(), "path": PATH, "offeredRate": rate,
        "seconds": seconds, "marks": marks, "breakerStates": states, "statuses": statuses,
        "beforeStopMs": perflib.summary([r["ms"] for r in before if r["status"] == 200], 1),
        "firstErrorAfterStopSeconds": round(first_error["planned"] - issued, 2) if first_error else None,
        "breakerOpenedAfterStopSeconds": round(opened - issued, 2) if opened is not None else None,
        "failedCallsBeforeOpen": len(failed_before_open),
        "failedCallsBeforeOpenMs": perflib.summary([r["ms"] for r in failed_before_open], 1),
        "fallbackWhileOpenMs": perflib.summary([r["ms"] for r in while_open], 1),
        "startToHealthySeconds": round(healthy - marks["startIssued"], 2) if healthy else None,
        "healthyToFirstOkSeconds": round(first_ok["planned"] - healthy, 2) if first_ok else None,
        "slowestMs": perflib.summary([r["ms"] for r in records], 1),
    }
    path = perflib.write_json(perflib.RESULTS / "p2-4-breaker.json", result)
    print(f"Statuses: {statuses}")
    print(f"Marks: {marks}")
    print(f"Breaker states: {states}")
    print(f"First error {result['firstErrorAfterStopSeconds']} s after the stop; breaker open after "
          f"{result['breakerOpenedAfterStopSeconds']} s; {result['failedCallsBeforeOpen']} failed calls before that")
    print(f"503 while open: {result['fallbackWhileOpenMs']}")
    print(f"Start to healthy {result['startToHealthySeconds']} s; healthy to first 200 "
          f"{result['healthyToFirstOkSeconds']} s")
    print(f"Saved {path.relative_to(perflib.ROOT)}")


if __name__ == "__main__":
    main()
