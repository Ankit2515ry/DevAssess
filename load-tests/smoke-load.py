#!/usr/bin/env python3
"""Lightweight local load smoke test (no Gatling/k6 download required).

Measures concurrency, p50/p95 latency, and status codes against the local gateway.
For the full 500-user AWS staging Gatling scenarios (start storm, terminal soak,
submission cliff), see docs/design/08_operations.md §8.5.

Usage:
  python3 load-tests/smoke-load.py [url] [requests] [concurrency]
Example:
  python3 load-tests/smoke-load.py http://127.0.0.1:8080/api/v1/me 100 10
"""

import collections
import concurrent.futures
import math
import sys
import time
import urllib.error
import urllib.request


def hit(url: str):
    t0 = time.perf_counter()
    try:
        with urllib.request.urlopen(url, timeout=10) as resp:
            resp.read()
            return resp.status, (time.perf_counter() - t0) * 1000
    except urllib.error.HTTPError as e:
        e.read()
        return e.code, (time.perf_counter() - t0) * 1000
    except Exception:
        return 0, (time.perf_counter() - t0) * 1000


def percentile(values, p):
    if not values:
        return 0.0
    s = sorted(values)
    idx = max(0, min(len(s) - 1, math.ceil(p * len(s)) - 1))
    return s[idx]


def main():
    url = sys.argv[1] if len(sys.argv) > 1 else "http://127.0.0.1:9080/actuator/health"
    total = int(sys.argv[2]) if len(sys.argv) > 2 else 100
    workers = int(sys.argv[3]) if len(sys.argv) > 3 else 10

    t_start = time.perf_counter()
    statuses = collections.Counter()
    latencies = []
    with concurrent.futures.ThreadPoolExecutor(max_workers=workers) as pool:
        for code, ms in pool.map(hit, [url] * total):
            statuses[code] += 1
            latencies.append(ms)
    elapsed = time.perf_counter() - t_start

    print(f"Target:      {url}")
    print(f"Requests:    {total} ({workers} concurrent) in {elapsed:.2f}s ({total / elapsed:.1f} req/s)")
    print(f"Statuses:    {dict(sorted(statuses.items()))}")
    print(f"Latency ms:  p50={percentile(latencies, 0.50):.1f}ms  p95={percentile(latencies, 0.95):.1f}ms  max={max(latencies):.1f}ms")


if __name__ == "__main__":
    main()
