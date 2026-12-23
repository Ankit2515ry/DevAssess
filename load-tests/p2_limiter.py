#!/usr/bin/env python3
"""P2.3 The general rate limit as a feature: one user sends 100 requests per second for 30 s.

The gateway must run with its normal limit (20 per second, burst 40, per user). Expected: about
40 accepted at once (the burst), then about 20 per second; the rest gets 429.
  python3 load-tests/p2_limiter.py [rate] [seconds]
"""
import csv
import sys
import time

import perflib

OUT = perflib.out_dir("p2-limiter")
PATH = "/api/v1/challenges"


def main():
    rate = float(sys.argv[1]) if len(sys.argv) > 1 else 100
    seconds = int(sys.argv[2]) if len(sys.argv) > 2 else 30
    probe = perflib.limit_probe(PATH)
    if probe.get(503):
        sys.exit(f"The probe got 503 {probe}: the route's circuit breaker is open, which is common just after "
                 "a restart. Wait 15 s and run again.")
    if not probe.get(429):
        if probe.get(200) == sum(probe.values()):
            sys.exit("No 429 among 100 requests in a second: the gateway runs with a raised limit. "
                     "Restart it normally: dev/services.sh stop edge-gateway; dev/services.sh start edge-gateway")
        sys.exit(f"The gateway did not answer as expected {probe}. Is it running, and are you signed in "
                 "(dev/api.sh login)?")
    time.sleep(5)                                     # the bucket fills up again (40 tokens at 20 per second)
    before = perflib.scrape(9080)
    records = perflib.open_load(PATH, rate=rate, seconds=seconds)
    after = perflib.scrape(9080)
    with (OUT / "requests.csv").open("w", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=list(records[0]))
        writer.writeheader()
        writer.writerows(records)
    statuses = {}
    for r in records:
        statuses[r["status"]] = statuses.get(r["status"], 0) + 1
    per_second = [0] * seconds
    for r in records:
        if r["status"] == 200 and 0 <= int(r["planned"]) < seconds:
            per_second[int(r["planned"])] += 1
    steady = per_second[3:]
    result = {
        "test": "P2.3 general rate limit", "env": perflib.env_record(), "path": PATH,
        "offeredRate": rate, "seconds": seconds, "statuses": statuses,
        "acceptedTotal": statuses.get(200, 0), "theoreticalMaxAccepted": 40 + 20 * seconds,
        "acceptedFirstSecond": per_second[0],
        "acceptedPerSecondSteady": round(sum(steady) / len(steady), 2) if steady else None,
        "acceptedPerSecond": per_second,
        "acceptedMs": perflib.summary([r["ms"] for r in records if r["status"] == 200], 1),
        "rejectedMs": perflib.summary([r["ms"] for r in records if r["status"] == 429], 1),
        "server429": perflib.http_delta(before, after, status="429"),
        "server200": perflib.http_delta(before, after, method="GET", status="200",
                                        match=lambda l: not l.get("uri", "").startswith("/actuator")),
        "clientSendDelayMs": perflib.summary([r["sendDelayMs"] for r in records], 2),
    }
    path = perflib.write_json(perflib.RESULTS / "p2-3-limiter.json", result)
    print(f"Statuses: {statuses}; accepted {result['acceptedTotal']} (at most {result['theoreticalMaxAccepted']})")
    print(f"First second: {per_second[0]} accepted; after that {result['acceptedPerSecondSteady']} per second")
    print(f"200 latency ms: {result['acceptedMs']}")
    print(f"429 latency ms: {result['rejectedMs']}")
    print(f"Saved {path.relative_to(perflib.ROOT)}")


if __name__ == "__main__":
    main()
