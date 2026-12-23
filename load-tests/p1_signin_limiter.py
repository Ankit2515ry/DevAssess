#!/usr/bin/env python3
"""P1.6 Sign-in rate limit: 40 quick requests to the sign-in start (/oauth2/authorization/rj, as the web page uses), without a cookie.

Expected: 30 redirects (302) to identity-service, then 429 (devassess.rate-limit.sign-in-per-minute: 30 per IP).
Side effects: sign-in from this computer is blocked for the rest of that minute, and each
accepted request leaves an unused sign-in session in Valkey until it expires (8 hours).
"""
import http.client
import time

import perflib


def main():
    records = []
    for i in range(40):
        conn = http.client.HTTPConnection("127.0.0.1", 8080, timeout=10)
        start = time.perf_counter()
        conn.request("GET", "/oauth2/authorization/rj")
        answer = conn.getresponse()
        answer.read()
        records.append({"i": i + 1, "status": answer.status, "ms": round((time.perf_counter() - start) * 1000, 2)})
        conn.close()
    statuses = {}
    for r in records:
        statuses[r["status"]] = statuses.get(r["status"], 0) + 1
    first_429 = next((r["i"] for r in records if r["status"] == 429), None)
    result = {
        "test": "P1.6 sign-in rate limit", "env": perflib.env_record(), "statuses": statuses,
        "first429AtRequest": first_429, "expectedFirst429": 31,
        "redirectMs": perflib.summary([r["ms"] for r in records if r["status"] == 302], 2),
        "rejectedMs": perflib.summary([r["ms"] for r in records if r["status"] == 429], 2),
        "records": records,
    }
    path = perflib.write_json(perflib.RESULTS / "p1-6-signin-limiter.json", result)
    print(f"Statuses: {statuses}; first 429 at request {first_429} (expected 31)")
    print(f"302 latency ms: {result['redirectMs']}")
    print(f"429 latency ms: {result['rejectedMs']}")
    print(f"Saved {path.relative_to(perflib.ROOT)}")


if __name__ == "__main__":
    main()
